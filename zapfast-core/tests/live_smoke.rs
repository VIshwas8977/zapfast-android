use std::sync::Arc;
use std::time::Duration;
use zapfast_core::{CoreEvent, LinkState, ZapFastEngine};

#[test]
#[ignore]
fn live_connect_smoke() {
    let dir = std::env::temp_dir().join("zapfast_live_smoke");
    let _ = std::fs::remove_dir_all(&dir);
    let data = dir.join("data");
    let cache = dir.join("cache");

    let (tx, rx) = std::sync::mpsc::channel();
    let cb = Arc::new(move |ev: CoreEvent| {
        println!("[EVENT] {ev:?}");
        let _ = tx.send(ev);
    });

    let mut engine = ZapFastEngine::start(data, cache, cb).expect("start engine");
    let deadline = std::time::Instant::now() + Duration::from_secs(20);
    while std::time::Instant::now() < deadline {
        match rx.recv_timeout(Duration::from_secs(2)) {
            Ok(CoreEvent::LinkChanged {
                state: LinkState::Unlinked { qr_payload: Some(qr), .. },
            }) => {
                println!("GOT QR PAYLOAD LEN={}", qr.len());
                break;
            }
            Ok(other) => {
                let _ = other;
            }
            Err(_) => {}
        }
    }
    engine.shutdown();
    let _ = std::fs::remove_dir_all(&dir);
}
