//! Happy Eyeballs (RFC 8305) WebSocket transport for WhatsApp, adapted from
//! crmne/zapfast's `src/transport.rs`.
//!
//! Android Wi-Fi networks frequently return IPv6 addresses first even when
//! IPv6 has no route past the gateway. Racing interleaved IPv6/IPv4 addresses
//! with a 250 ms head start ensures instant IPv4 fallback instead of hanging
//! indefinitely on "Connecting to WhatsApp...". Also reports live dial/TLS/WS
//! status and errors back to the UI so connection issues are never silent.

use std::collections::VecDeque;
use std::net::SocketAddr;
use std::sync::{Arc, OnceLock};
use std::time::Duration;

use tokio::net::TcpStream;
use whatsapp_rust::transport::{
    Connector, Transport, TransportEvent, TransportFactory, default_tls_connector, from_websocket,
};
use whatsapp_rust::wacore::net::{TransportError, WHATSAPP_WEB_ORIGIN, WHATSAPP_WEB_WS_URL};

const HEAD_START: Duration = Duration::from_millis(250);
const CONNECT_TIMEOUT: Duration = Duration::from_secs(15);

pub type StatusCallback = Arc<dyn Fn(String) + Send + Sync + 'static>;
pub type Link = (
    Arc<dyn Transport>,
    whatsapp_rust::async_channel::Receiver<TransportEvent>,
);

pub fn interleave(addrs: Vec<SocketAddr>) -> Vec<SocketAddr> {
    let mut prefer_v6 = addrs.first().is_some_and(SocketAddr::is_ipv6);
    let mut v6 = VecDeque::new();
    let mut v4 = VecDeque::new();
    for addr in addrs {
        if addr.is_ipv6() {
            v6.push_back(addr);
        } else {
            v4.push_back(addr);
        }
    }
    let mut ordered = Vec::with_capacity(v6.len() + v4.len());
    loop {
        let next = if prefer_v6 {
            v6.pop_front().or_else(|| v4.pop_front())
        } else {
            v4.pop_front().or_else(|| v6.pop_front())
        };
        let Some(addr) = next else {
            return ordered;
        };
        ordered.push(addr);
        prefer_v6 = !prefer_v6;
    }
}

#[derive(Default)]
struct Attempts(Vec<tokio::task::JoinHandle<()>>);

impl Attempts {
    fn start(&mut self, handle: tokio::task::JoinHandle<()>) {
        self.0.push(handle);
    }
}

impl Drop for Attempts {
    fn drop(&mut self) {
        for handle in &self.0 {
            handle.abort();
        }
    }
}

async fn dial_race(addrs: Vec<SocketAddr>) -> std::io::Result<(TcpStream, SocketAddr)> {
    let (tx, mut rx) = tokio::sync::mpsc::channel(addrs.len().max(1));
    let mut remaining = addrs.into_iter();
    let mut running = Attempts::default();
    let mut failures = Vec::new();
    let mut last_kind = std::io::ErrorKind::Other;
    let mut in_flight = 0usize;
    let mut exhausted = false;
    let mut next_start = tokio::time::Instant::now();

    loop {
        while !exhausted && tokio::time::Instant::now() >= next_start {
            let Some(addr) = remaining.next() else {
                exhausted = true;
                break;
            };
            in_flight += 1;
            next_start = tokio::time::Instant::now() + HEAD_START;
            let tx = tx.clone();
            running.start(tokio::spawn(async move {
                let res = tokio::time::timeout(CONNECT_TIMEOUT, TcpStream::connect(addr))
                    .await
                    .unwrap_or_else(|_| {
                        Err(std::io::Error::new(
                            std::io::ErrorKind::TimedOut,
                            "TCP connect timed out",
                        ))
                    });
                let _ = tx.send((addr, res)).await;
            }));
        }
        if in_flight == 0 {
            if exhausted {
                let msg = if failures.is_empty() {
                    "host resolved to no address".to_owned()
                } else {
                    format!("no address answered: {}", failures.join("; "))
                };
                return Err(std::io::Error::new(last_kind, msg));
            }
            next_start = tokio::time::Instant::now();
            continue;
        }
        tokio::select! {
            biased;
            answer = rx.recv() => match answer {
                Some((addr, Ok(stream))) => {
                    let _ = stream.set_nodelay(true);
                    return Ok((stream, addr));
                }
                Some((addr, Err(err))) => {
                    log::info!("could not connect to {addr}: {err}");
                    last_kind = err.kind();
                    failures.push(format!("{addr}: {err}"));
                    in_flight -= 1;
                    next_start = tokio::time::Instant::now();
                }
                None => in_flight = 0,
            },
            _ = tokio::time::sleep_until(next_start), if !exhausted => {}
        }
    }
}

pub struct HappyEyeballsTransportFactory {
    url: String,
    connector: OnceLock<Connector>,
    on_status: StatusCallback,
}

impl HappyEyeballsTransportFactory {
    pub fn new(on_status: StatusCallback) -> Self {
        Self {
            url: WHATSAPP_WEB_WS_URL.to_owned(),
            connector: OnceLock::new(),
            on_status,
        }
    }

    async fn dial(&self) -> Result<Link, anyhow::Error> {
        let uri: http::Uri = self.url.parse()?;
        let host = uri.host().unwrap_or("web.whatsapp.com").to_owned();
        let port = uri.port_u16().unwrap_or(443);

        (self.on_status)(format!("Resolving {host}…"));
        let addrs = interleave(
            tokio::time::timeout(
                Duration::from_secs(10),
                tokio::net::lookup_host((host.as_str(), port)),
            )
            .await
            .map_err(|_| anyhow::anyhow!("DNS lookup timed out for {host}"))?
            .map_err(|e| anyhow::anyhow!("DNS failed for {host}: {e}"))?
            .collect(),
        );
        if addrs.is_empty() {
            anyhow::bail!("{host} resolved to no address");
        }
        log::info!("dialing {host} across {} candidate addresses", addrs.len());

        let (stream, addr) = dial_race(addrs)
            .await
            .map_err(|e| anyhow::anyhow!("Could not reach {host}: {e}"))?;

        let connector = match self.connector.get() {
            Some(c) => c,
            None => {
                let fresh = default_tls_connector()?;
                self.connector.get_or_init(|| fresh)
            }
        };

        (self.on_status)(format!("TLS handshake with {addr}…"));
        let tls_stream = tokio::time::timeout(CONNECT_TIMEOUT, connector.wrap(&host, stream))
            .await
            .map_err(|_| anyhow::anyhow!("TLS handshake timed out with {addr}"))?
            .map_err(|e| anyhow::anyhow!("TLS failed with {addr}: {e}"))?;

        (self.on_status)("Opening WhatsApp WebSocket…".to_owned());
        let (ws, _) = tokio::time::timeout(
            CONNECT_TIMEOUT,
            tokio_websockets::ClientBuilder::from_uri(uri)
                .add_header(
                    http::header::ORIGIN,
                    http::HeaderValue::from_static(WHATSAPP_WEB_ORIGIN),
                )?
                .connect_on(tls_stream),
        )
        .await
        .map_err(|_| anyhow::anyhow!("WebSocket upgrade timed out"))?
        .map_err(|e| anyhow::anyhow!("WebSocket upgrade failed: {e}"))?;

        log::info!("connected to WhatsApp via {addr}");
        (self.on_status)("Connected to server — waiting for QR code…".to_owned());
        Ok(from_websocket(ws))
    }
}

#[whatsapp_rust::async_trait]
impl TransportFactory for HappyEyeballsTransportFactory {
    async fn create_transport(&self) -> Result<Link, TransportError> {
        match self.dial().await {
            Ok(link) => Ok(link),
            Err(err) => {
                let msg = err.to_string();
                log::warn!("transport dial failed: {msg}");
                (self.on_status)(msg.clone());
                Err(err.into())
            }
        }
    }
}
