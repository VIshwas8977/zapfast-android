//! Dedicated Tokio worker thread wrapping `whatsapp-rust`, tuned for low RAM
//! and older ARM tablet CPUs.
//!
//! Architecture follows crmne/zapfast's decoupled Command/Event bridge so the
//! UI never touches protobufs, network I/O, or SQLite directly.

use std::collections::HashSet;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

use tokio::sync::mpsc;
use whatsapp_rust::download::MediaType;
use whatsapp_rust::features::PresencePolicy;
use whatsapp_rust::media::{DocumentOptions, ImageOptions, document_message, image_message};
use whatsapp_rust::pair::NATIVE_CAMERA_DEEP_LINK_PREFIX;
use whatsapp_rust::pair_code::PairCodeOptions;
use whatsapp_rust::prelude::{
    Bot, BotHandle, Client, Jid, MessageBuilderExt, MessageExt, SendOptions, wa,
};
use whatsapp_rust::send::RevokeType;
use whatsapp_rust::store::SqliteStore;
use whatsapp_rust::types::events as wa_events;
use whatsapp_rust::types::message::MessageInfo;
use whatsapp_rust::types::presence::{ChatActivity, ReceiptType};
use whatsapp_rust::upload::UploadOptions;
use whatsapp_rust::wacore::download::Downloadable;
use whatsapp_rust::wacore::history_sync::{HistorySyncStream, MAX_DECOMPRESSED};
use whatsapp_rust::wacore::store::DevicePropsOverride;
use whatsapp_rust::wacore_binary::jid::JidExt;
use whatsapp_rust::waproto::protobuf::Message as _;

use crate::archive::{Archive, StoredMessage, strip_device};
use crate::model::{
    CoreError, CoreEvent, DeliveryStatus, LinkState, MessageKind, preview_for,
};

const CHAT_LIST_LIMIT: usize = 200;
const MESSAGE_PAGE_SIZE: usize = 50;
const MAX_MEDIA_BYTES: u64 = 64 * 1024 * 1024;
const AVATAR_STALE_SECS: u64 = 24 * 60 * 60;

pub type EventCallback = Arc<dyn Fn(CoreEvent) + Send + Sync + 'static>;

enum Command {
    Start,
    Relink,
    Unlink,
    RequestPairCode {
        phone_number: String,
    },
    LoadChats {
        query: String,
    },
    LoadMessages {
        chat_id: String,
        before_timestamp: Option<i64>,
    },
    SearchMessages {
        query: String,
    },
    SendText {
        chat_id: String,
        text: String,
        quoted_id: Option<String>,
    },
    SendImageFile {
        chat_id: String,
        path: PathBuf,
        caption: Option<String>,
        quoted_id: Option<String>,
    },
    SendDocumentFile {
        chat_id: String,
        path: PathBuf,
        file_name: Option<String>,
        caption: Option<String>,
        quoted_id: Option<String>,
    },
    EditText {
        chat_id: String,
        message_id: String,
        new_text: String,
    },
    DeleteForEveryone {
        chat_id: String,
        message_id: String,
    },
    SendReaction {
        chat_id: String,
        message_id: String,
        emoji: String,
    },
    MarkRead {
        chat_id: String,
    },
    SetTyping {
        chat_id: String,
        typing: bool,
    },
    DownloadMedia {
        chat_id: String,
        message_id: String,
    },
    FetchAvatar {
        chat_id: String,
    },
    InternalSent {
        chat_id: String,
        message_id: String,
        error: Option<String>,
    },
    InternalAvatarReady {
        chat_id: String,
        path: Option<PathBuf>,
    },
    InternalMediaReady {
        chat_id: String,
        message_id: String,
        result: Result<PathBuf, String>,
    },
    Shutdown,
}

enum RuntimeEvent {
    WhatsApp(Arc<wa_events::Event>),
}

struct BridgeHandler {
    tx: mpsc::UnboundedSender<RuntimeEvent>,
}

impl wa_events::EventHandler for BridgeHandler {
    fn handle_event(&self, event: Arc<wa_events::Event>) {
        let _ = self.tx.send(RuntimeEvent::WhatsApp(event));
    }
}

/// Thread-safe handle to the headless WhatsApp worker thread.
pub struct ZapFastEngine {
    commands: mpsc::UnboundedSender<Command>,
    stopped: Arc<AtomicBool>,
    thread: Option<std::thread::JoinHandle<()>>,
}

impl ZapFastEngine {
    pub fn start(
        data_dir: PathBuf,
        cache_dir: PathBuf,
        callback: EventCallback,
    ) -> Result<Self, CoreError> {
        let _ = rustls::crypto::ring::default_provider().install_default();
        std::fs::create_dir_all(&data_dir).map_err(|e| CoreError::Storage {
            detail: e.to_string(),
        })?;
        std::fs::create_dir_all(&cache_dir).map_err(|e| CoreError::Storage {
            detail: e.to_string(),
        })?;

        let (cmd_tx, cmd_rx) = mpsc::unbounded_channel();
        let (wa_tx, wa_rx) = mpsc::unbounded_channel();
        let stopped = Arc::new(AtomicBool::new(false));
        let stopped_clone = Arc::clone(&stopped);
        let worker_tx = cmd_tx.clone();

        let thread = std::thread::Builder::new()
            .name("zapfast-worker".into())
            .spawn(move || {
                // Keep thread count tight for old tablet CPUs and 3 GB RAM,
                // with 4 lazy blocking threads so DNS + SQLite + HTTP never starve.
                let runtime = match tokio::runtime::Builder::new_multi_thread()
                    .worker_threads(2)
                    .max_blocking_threads(4)
                    .enable_all()
                    .build()
                {
                    Ok(rt) => rt,
                    Err(e) => {
                        callback(CoreEvent::LinkChanged {
                            state: LinkState::Failed {
                                reason: format!("Runtime init failed: {e}"),
                            },
                        });
                        stopped_clone.store(true, Ordering::Release);
                        return;
                    }
                };
                runtime.block_on(async move {
                    let mut worker = match Worker::new(
                        data_dir,
                        cache_dir,
                        worker_tx,
                        wa_tx,
                        callback.clone(),
                    ) {
                        Ok(w) => w,
                        Err(e) => {
                            callback(CoreEvent::LinkChanged {
                                state: LinkState::Failed {
                                    reason: format!("Archive open failed: {e}"),
                                },
                            });
                            return;
                        }
                    };
                    worker.run(cmd_rx, wa_rx).await;
                });
                stopped_clone.store(true, Ordering::Release);
            })
            .map_err(|e| CoreError::Protocol {
                detail: format!("Could not spawn worker thread: {e}"),
            })?;

        let _ = cmd_tx.send(Command::Start);
        Ok(Self {
            commands: cmd_tx,
            stopped,
            thread: Some(thread),
        })
    }

    fn send(&self, cmd: Command) -> Result<(), CoreError> {
        if self.stopped.load(Ordering::Acquire) {
            return Err(CoreError::Stopped);
        }
        self.commands.send(cmd).map_err(|_| CoreError::Stopped)
    }

    pub fn load_chats(&self, query: String) -> Result<(), CoreError> {
        self.send(Command::LoadChats { query })
    }

    pub fn load_messages(&self, chat_id: String, before_timestamp: Option<i64>) -> Result<(), CoreError> {
        self.send(Command::LoadMessages {
            chat_id,
            before_timestamp,
        })
    }

    pub fn search_messages(&self, query: String) -> Result<(), CoreError> {
        self.send(Command::SearchMessages { query })
    }

    pub fn request_pair_code(&self, phone_number: String) -> Result<(), CoreError> {
        let digits: String = phone_number.chars().filter(|c| c.is_ascii_digit()).collect();
        if digits.len() < 7 {
            return Err(CoreError::InvalidInput {
                detail: "Enter a full phone number including country code".into(),
            });
        }
        self.send(Command::RequestPairCode {
            phone_number: digits,
        })
    }

    pub fn relink(&self) -> Result<(), CoreError> {
        self.send(Command::Relink)
    }

    pub fn unlink(&self) -> Result<(), CoreError> {
        self.send(Command::Unlink)
    }

    pub fn send_text(
        &self,
        chat_id: String,
        text: String,
        quoted_id: Option<String>,
    ) -> Result<(), CoreError> {
        if text.trim().is_empty() {
            return Ok(());
        }
        self.send(Command::SendText {
            chat_id,
            text,
            quoted_id,
        })
    }

    pub fn send_image_file(
        &self,
        chat_id: String,
        path: String,
        caption: Option<String>,
        quoted_id: Option<String>,
    ) -> Result<(), CoreError> {
        self.send(Command::SendImageFile {
            chat_id,
            path: PathBuf::from(path),
            caption: caption.filter(|c| !c.trim().is_empty()),
            quoted_id,
        })
    }

    pub fn send_document_file(
        &self,
        chat_id: String,
        path: String,
        file_name: Option<String>,
        caption: Option<String>,
        quoted_id: Option<String>,
    ) -> Result<(), CoreError> {
        self.send(Command::SendDocumentFile {
            chat_id,
            path: PathBuf::from(path),
            file_name,
            caption: caption.filter(|c| !c.trim().is_empty()),
            quoted_id,
        })
    }

    pub fn edit_text(
        &self,
        chat_id: String,
        message_id: String,
        new_text: String,
    ) -> Result<(), CoreError> {
        if new_text.trim().is_empty() {
            return Ok(());
        }
        self.send(Command::EditText {
            chat_id,
            message_id,
            new_text,
        })
    }

    pub fn delete_for_everyone(&self, chat_id: String, message_id: String) -> Result<(), CoreError> {
        self.send(Command::DeleteForEveryone {
            chat_id,
            message_id,
        })
    }

    pub fn send_reaction(
        &self,
        chat_id: String,
        message_id: String,
        emoji: String,
    ) -> Result<(), CoreError> {
        self.send(Command::SendReaction {
            chat_id,
            message_id,
            emoji,
        })
    }

    pub fn mark_read(&self, chat_id: String) -> Result<(), CoreError> {
        self.send(Command::MarkRead { chat_id })
    }

    pub fn set_typing(&self, chat_id: String, typing: bool) -> Result<(), CoreError> {
        self.send(Command::SetTyping { chat_id, typing })
    }

    pub fn download_media(&self, chat_id: String, message_id: String) -> Result<(), CoreError> {
        self.send(Command::DownloadMedia {
            chat_id,
            message_id,
        })
    }

    pub fn fetch_avatar(&self, chat_id: String) -> Result<(), CoreError> {
        self.send(Command::FetchAvatar { chat_id })
    }

    pub fn shutdown(&mut self) {
        self.stopped.store(true, Ordering::Release);
        let _ = self.commands.send(Command::Shutdown);
        if let Some(handle) = self.thread.take() {
            let _ = handle.join();
        }
    }
}

impl Drop for ZapFastEngine {
    fn drop(&mut self) {
        self.shutdown();
    }
}

struct Worker {
    data_dir: PathBuf,
    media_dir: PathBuf,
    thumb_dir: PathBuf,
    archive: Archive,
    commands: mpsc::UnboundedSender<Command>,
    wa_sender: mpsc::UnboundedSender<RuntimeEvent>,
    callback: EventCallback,
    client: Option<Arc<Client>>,
    handle: Option<BotHandle>,
    status: LinkState,
    qr: Option<String>,
    pair_code: Option<String>,
    pairing_phone: Option<String>,
    me_pn: Option<String>,
    me_lid: Option<String>,
    avatar_inflight: HashSet<String>,
    avatar_missing: HashSet<String>,
    avatar_sem: Arc<tokio::sync::Semaphore>,
    media_inflight: HashSet<(String, String)>,
    syncing: bool,
    sync_deadline: Option<Instant>,
    last_chat_query: String,
}

impl Worker {
    fn new(
        data_dir: PathBuf,
        cache_dir: PathBuf,
        commands: mpsc::UnboundedSender<Command>,
        wa_sender: mpsc::UnboundedSender<RuntimeEvent>,
        callback: EventCallback,
    ) -> anyhow::Result<Self> {
        let media_dir = cache_dir.join("media");
        let thumb_dir = cache_dir.join("thumbs");
        let avatar_dir = cache_dir.join("avatars");
        std::fs::create_dir_all(&media_dir)?;
        std::fs::create_dir_all(&thumb_dir)?;
        std::fs::create_dir_all(&avatar_dir)?;
        let archive = Archive::open(&data_dir.join("archive.db"), avatar_dir)?;
        // Backfill inline photo/video preview thumbnails for already-synced messages.
        for (chat_id, msg_id, raw) in archive.media_missing_thumbs(150) {
            if let Ok(proto) = wa::Message::decode_from_slice(&raw)
                && let Some(bytes) = extract_thumbnail(proto.get_base_message())
                && let Some(path) = save_thumbnail(&thumb_dir, &msg_id, bytes)
            {
                let _ = archive.set_thumb_path(&chat_id, &msg_id, &path);
            }
        }
        let me_pn = archive.meta("me_pn");
        let me_lid = archive.meta("me_lid");
        Ok(Self {
            data_dir,
            media_dir,
            thumb_dir,
            archive,
            commands,
            wa_sender,
            callback,
            client: None,
            handle: None,
            status: LinkState::Starting,
            qr: None,
            pair_code: None,
            pairing_phone: None,
            me_pn,
            me_lid,
            avatar_inflight: HashSet::new(),
            avatar_missing: HashSet::new(),
            avatar_sem: Arc::new(tokio::sync::Semaphore::new(3)),
            media_inflight: HashSet::new(),
            syncing: false,
            sync_deadline: None,
            last_chat_query: String::new(),
        })
    }

    async fn run(
        &mut self,
        mut cmd_rx: mpsc::UnboundedReceiver<Command>,
        mut wa_rx: mpsc::UnboundedReceiver<RuntimeEvent>,
    ) {
        // Emit cached chats immediately on cold start for desktop-like instant open.
        self.emit_chats();
        let mut tick = tokio::time::interval(Duration::from_secs(2));
        tick.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Skip);

        loop {
            tokio::select! {
                Some(cmd) = cmd_rx.recv() => {
                    if matches!(cmd, Command::Shutdown) {
                        self.stop_bot().await;
                        break;
                    }
                    self.handle_command(cmd).await;
                }
                Some(ev) = wa_rx.recv() => {
                    match ev {
                        RuntimeEvent::WhatsApp(event) => {
                            self.handle_wa_event(event).await;
                        }
                    }
                }
                _ = tick.tick() => {
                    if let Some(deadline) = self.sync_deadline && Instant::now() >= deadline {
                        self.sync_deadline = None;
                        if self.syncing {
                            self.syncing = false;
                            self.emit(CoreEvent::SyncProgress { syncing: false, percent: 100 });
                            self.emit_chats();
                        }
                    }
                }
            }
        }
    }

    fn emit(&self, event: CoreEvent) {
        (self.callback)(event);
    }

    fn set_status(&mut self, state: LinkState) {
        if self.status != state {
            self.status = state.clone();
            self.emit(CoreEvent::LinkChanged { state });
        }
    }

    fn unlinked_state(&self) -> LinkState {
        LinkState::Unlinked {
            qr_payload: self.qr.clone(),
            pair_code: self.pair_code.clone(),
            pairing_phone: self.pairing_phone.clone(),
        }
    }

    fn me(&self) -> String {
        self.me_pn
            .clone()
            .or_else(|| self.me_lid.clone())
            .unwrap_or_default()
    }

    fn is_me(&self, id: &str) -> bool {
        let clean = self.archive.canonical(id);
        self.me_pn.as_deref() == Some(clean.as_str())
            || self.me_lid.as_deref() == Some(clean.as_str())
    }

    fn emit_chats(&self) {
        let chats = self
            .archive
            .list_chats(&self.last_chat_query, CHAT_LIST_LIMIT);
        self.emit(CoreEvent::ChatsUpdated { chats });
    }

    fn emit_chat(&self, chat_id: &str) {
        if let Some(chat) = self.archive.chat(chat_id) {
            self.emit(CoreEvent::ChatUpdated { chat });
        }
    }

    async fn stop_bot(&mut self) {
        self.client = None;
        if let Some(handle) = self.handle.take() {
            handle.abort();
        }
    }

    async fn start_bot(&mut self) {
        self.stop_bot().await;
        let session_path = self.data_dir.join("session.db");
        let store = match SqliteStore::open(&session_path.to_string_lossy()).await {
            Ok(store) => store,
            Err(e) => {
                self.set_status(LinkState::Failed {
                    reason: format!("Could not open device store: {e}"),
                });
                return;
            }
        };
        let sender = self.wa_sender.clone();
        // Also backfill contact names from history sync conversations & push_names.
        let status_cb = self.callback.clone();
        let transport_factory = crate::transport::HappyEyeballsTransportFactory::new(Arc::new(
            move |text| {
                status_cb(CoreEvent::Notice { text });
            },
        ));
        let bot = Bot::builder()
            .with_backend(store)
            .with_presence_policy(PresencePolicy::Manual)
            .with_transport_factory(transport_factory)
            .with_device_props(
                DevicePropsOverride::new()
                    .with_os("ZapFast Tablet (Android)".to_owned())
                    .with_version(app_version())
                    .with_platform_type(wa::device_props::PlatformType::DESKTOP),
            )
            .with_event_handler(BridgeHandler { tx: sender })
            .build()
            .await;

        match bot {
            Ok(bot) => {
                let handle = bot.spawn();
                self.client = Some(handle.client());
                self.handle = Some(handle);
                self.set_status(LinkState::Connecting);
            }
            Err(e) => {
                self.set_status(LinkState::Failed {
                    reason: format!("Could not start WhatsApp client: {e}"),
                });
            }
        }
    }

    async fn handle_command(&mut self, cmd: Command) {
        match cmd {
            Command::Start | Command::Relink => {
                self.qr = None;
                self.pair_code = None;
                self.pairing_phone = None;
                self.start_bot().await;
            }
            Command::Unlink => {
                if let Some(client) = self.client.clone() {
                    let _ = client.logout().await;
                }
                self.stop_bot().await;
                self.qr = None;
                self.pair_code = None;
                self.pairing_phone = None;
                self.me_pn = None;
                self.me_lid = None;
                let _ = self.archive.clear_all();
                let _ = std::fs::remove_file(self.data_dir.join("session.db"));
                let _ = std::fs::remove_file(self.data_dir.join("session.db-wal"));
                let _ = std::fs::remove_file(self.data_dir.join("session.db-shm"));
                self.emit_chats();
                self.set_status(LinkState::LoggedOut);
            }
            Command::RequestPairCode { phone_number } => {
                let Some(client) = self.client.clone() else {
                    self.emit(CoreEvent::Notice {
                        text: "Not connected to WhatsApp yet".into(),
                    });
                    return;
                };
                self.pairing_phone = Some(phone_number.clone());
                self.pair_code = None;
                self.set_status(self.unlinked_state());
                let commands = self.commands.clone();
                let callback = self.callback.clone();
                tokio::spawn(async move {
                    match client
                        .pair_with_code(PairCodeOptions {
                            phone_number,
                            ..Default::default()
                        })
                        .await
                    {
                        Ok(code) => {
                            let _ = code;
                            // Wait for E::PairingCode event or relink if needed.
                        }
                        Err(e) => {
                            callback(CoreEvent::Notice {
                                text: format!("Pairing code error: {e}"),
                            });
                            let _ = commands.send(Command::Relink);
                        }
                    }
                });
            }
            Command::LoadChats { query } => {
                self.last_chat_query = query;
                self.emit_chats();
            }
            Command::LoadMessages {
                chat_id,
                before_timestamp,
            } => {
                let chat_id = self.archive.canonical(&chat_id);
                let (messages, has_more) =
                    self.archive
                        .load_messages(&chat_id, before_timestamp, MESSAGE_PAGE_SIZE);
                self.emit(CoreEvent::MessagesLoaded {
                    chat_id,
                    messages,
                    has_more,
                    prepend: before_timestamp.is_some(),
                });
            }
            Command::SearchMessages { query } => {
                let hits = self.archive.search_messages(&query, 50);
                self.emit(CoreEvent::MessagesLoaded {
                    chat_id: "__search__".to_owned(),
                    messages: hits,
                    has_more: false,
                    prepend: false,
                });
            }
            Command::SendText {
                chat_id,
                text,
                quoted_id,
            } => {
                self.send_text(chat_id, text, quoted_id);
            }
            Command::SendImageFile {
                chat_id,
                path,
                caption,
                quoted_id,
            } => {
                self.send_media_file(chat_id, path, None, caption, quoted_id, true);
            }
            Command::SendDocumentFile {
                chat_id,
                path,
                file_name,
                caption,
                quoted_id,
            } => {
                self.send_media_file(chat_id, path, file_name, caption, quoted_id, false);
            }
            Command::EditText {
                chat_id,
                message_id,
                new_text,
            } => {
                self.edit_text(chat_id, message_id, new_text);
            }
            Command::DeleteForEveryone {
                chat_id,
                message_id,
            } => {
                self.delete_for_everyone(chat_id, message_id);
            }
            Command::SendReaction {
                chat_id,
                message_id,
                emoji,
            } => {
                self.send_reaction(chat_id, message_id, emoji);
            }
            Command::MarkRead { chat_id } => {
                self.mark_read(chat_id);
            }
            Command::SetTyping { chat_id, typing } => {
                let (Some(client), Some(jid)) = (self.client.clone(), parse_jid(&chat_id)) else {
                    return;
                };
                tokio::spawn(async move {
                    let _ = if typing {
                        client.chatstate().send_composing(&jid).await
                    } else {
                        client.chatstate().send_paused(&jid).await
                    };
                });
            }
            Command::DownloadMedia {
                chat_id,
                message_id,
            } => {
                self.download_media(chat_id, message_id);
            }
            Command::FetchAvatar { chat_id } => {
                self.fetch_avatar(chat_id);
            }
            Command::InternalSent {
                chat_id,
                message_id,
                error,
            } => {
                let status = if error.is_some() {
                    DeliveryStatus::Failed
                } else {
                    DeliveryStatus::Sent
                };
                let _ = self.archive.update_status(&chat_id, &message_id, status);
                if let Some(msg) = self.archive.message(&chat_id, &message_id) {
                    self.emit(CoreEvent::MessageChanged { message: msg });
                }
                self.emit_chat(&chat_id);
                if let Some(err) = error {
                    self.emit(CoreEvent::Notice {
                        text: format!("Send failed: {err}"),
                    });
                }
            }
            Command::InternalAvatarReady { chat_id, path } => {
                self.avatar_inflight.remove(&chat_id);
                if let Some(path) = path {
                    self.avatar_missing.remove(&chat_id);
                    let path_str = path.to_string_lossy().to_string();
                    let _ = self.archive.set_avatar_path(&chat_id, &path_str);
                    self.emit(CoreEvent::AvatarUpdated {
                        chat_id,
                        path: path_str,
                    });
                } else {
                    self.avatar_missing.insert(chat_id);
                }
            }
            Command::InternalMediaReady {
                chat_id,
                message_id,
                result,
            } => {
                self.media_inflight.remove(&(chat_id.clone(), message_id.clone()));
                match result {
                    Ok(path) => {
                        let path_str = path.to_string_lossy().to_string();
                        let _ = self.archive.set_media_path(&chat_id, &message_id, &path_str);
                        self.emit(CoreEvent::MediaUpdated {
                            chat_id: chat_id.clone(),
                            message_id: message_id.clone(),
                            path: path_str,
                        });
                        if let Some(msg) = self.archive.message(&chat_id, &message_id) {
                            self.emit(CoreEvent::MessageChanged { message: msg });
                        }
                    }
                    Err(e) => {
                        self.emit(CoreEvent::Notice {
                            text: format!("Download failed: {e}"),
                        });
                    }
                }
            }
            Command::Shutdown => {}
        }
    }

    async fn handle_wa_event(&mut self, event: Arc<wa_events::Event>) {
        use wa_events::Event as E;
        match &*event {
            E::PairingQrCode(qr) => {
                self.qr = Some(format!("{NATIVE_CAMERA_DEEP_LINK_PREFIX}{}", qr.code));
                self.set_status(self.unlinked_state());
            }
            E::PairingCode(code) => {
                self.pair_code = Some(code.code.clone());
                self.set_status(self.unlinked_state());
            }
            E::PairingCodeError(error) => {
                self.pair_code = None;
                self.pairing_phone = None;
                self.emit(CoreEvent::Notice {
                    text: format!("Could not link by phone number: {}", error.error),
                });
                self.set_status(self.unlinked_state());
                if self.qr.is_none() {
                    let _ = self.commands.send(Command::Relink);
                }
            }
            E::PairingQrCodesExhausted(exhausted) => {
                self.qr = None;
                self.set_status(self.unlinked_state());
                if exhausted.disconnected {
                    let _ = self.commands.send(Command::Relink);
                }
            }
            E::PairSuccess(pair) => {
                self.qr = None;
                self.pair_code = None;
                self.pairing_phone = None;
                self.remember_identity(Some(pair.id.to_string()), Some(pair.lid.to_string()));
                self.set_status(LinkState::Connecting);
            }
            E::Connected(_) => {
                if let Some(client) = &self.client {
                    let pn = client.pn().map(|j| j.to_string());
                    let lid = client.lid().map(|j| j.to_string());
                    self.remember_identity(pn, lid);
                }
                self.avatar_missing.clear();
                self.set_status(LinkState::Connected);
                self.emit_chats();
                self.queue_missing_avatars(50);
            }
            E::Disconnected(disconnected) => {
                let reason = disconnected.reason.to_string();
                log::warn!("whatsapp disconnected: {reason}");
                if matches!(self.status, LinkState::Connected | LinkState::Connecting) {
                    self.set_status(LinkState::Disconnected { reason });
                } else {
                    self.emit(CoreEvent::Notice {
                        text: format!("Disconnected: {reason}"),
                    });
                }
            }
            E::ConnectFailure(failure) => {
                let detail = failure
                    .message
                    .as_deref()
                    .map(|m| format!(": {m}"))
                    .unwrap_or_default();
                let msg = format!("Connection failed ({:?}){detail}", failure.reason);
                log::warn!("{msg}");
                if failure.reason.is_logged_out() {
                    self.set_status(LinkState::LoggedOut);
                } else {
                    self.emit(CoreEvent::Notice { text: msg });
                }
            }
            E::TemporaryBan(ban) => {
                self.set_status(LinkState::Failed {
                    reason: format!("WhatsApp temporarily blocked this account ({:?})", ban.code),
                });
            }
            E::LoggedOut(_) => {
                self.stop_bot().await;
                self.qr = None;
                self.pair_code = None;
                self.pairing_phone = None;
                self.set_status(LinkState::LoggedOut);
            }
            E::StreamReplaced(_) => {
                self.emit(CoreEvent::Notice {
                    text: "Another WhatsApp session replaced this one".into(),
                });
            }
            E::ClientOutdated(_) => {
                self.set_status(LinkState::Failed {
                    reason: "WhatsApp rejected this protocol version. Please update the app.".into(),
                });
            }
            E::Messages(batch) => {
                let _ = self.archive.begin_batch();
                let mut touched_chats = HashSet::new();
                for inbound in batch.messages.iter() {
                    if let Some(chat_id) = self.ingest_message(&inbound.message, &inbound.info) {
                        touched_chats.insert(chat_id);
                    }
                }
                let _ = self.archive.commit_batch();
                for chat_id in touched_chats {
                    self.emit_chat(&chat_id);
                }
            }
            E::Receipt(receipt) => {
                let chat_id = self.archive.canonical(&receipt.source.chat.to_string());
                let status = match receipt.r#type {
                    ReceiptType::Delivered | ReceiptType::Inactive => DeliveryStatus::Delivered,
                    ReceiptType::Read => DeliveryStatus::Read,
                    ReceiptType::Played => DeliveryStatus::Played,
                    ReceiptType::ReadSelf | ReceiptType::PlayedSelf => {
                        let _ = self.archive.mark_chat_read(&chat_id);
                        self.emit_chat(&chat_id);
                        return;
                    }
                    _ => return,
                };
                for id in &receipt.message_ids {
                    if self
                        .archive
                        .update_status(&chat_id, id, status)
                        .unwrap_or(false)
                        && let Some(msg) = self.archive.message(&chat_id, id)
                    {
                        self.emit(CoreEvent::MessageChanged { message: msg });
                    }
                }
                self.emit_chat(&chat_id);
            }
            E::ChatPresence(presence) => {
                let sender = self.archive.canonical(&presence.source.sender.to_string());
                if self.is_me(&sender) {
                    return;
                }
                let chat_id = self.archive.canonical(&presence.source.chat.to_string());
                let typing = matches!(
                    presence.state,
                    ChatActivity::Typing | ChatActivity::RecordingAudio
                );
                let name = Some(self.archive.display_name(&sender));
                self.emit(CoreEvent::TypingChanged {
                    chat_id,
                    sender_name: name,
                    typing,
                });
            }
            E::ContactUpdate(update) => {
                let id = update.jid.to_string();
                let full = update.action.full_name.as_deref();
                let _ = self.archive.upsert_contact(&id, full, None);
                self.emit_chat(&self.archive.canonical(&id));
            }
            E::HistorySync(lazy) => {
                if !matches!(self.status, LinkState::Connected) {
                    self.set_status(LinkState::Connected);
                }
                self.on_history_sync(lazy).await;
            }
            E::OfflineSyncCompleted(_) => {
                if !matches!(self.status, LinkState::Connected) {
                    self.set_status(LinkState::Connected);
                }
                self.emit_chats();
                self.queue_missing_avatars(50);
            }
            E::PictureUpdate(update) => {
                let id = self.archive.canonical(&update.jid.to_string());
                if !update.removed {
                    self.fetch_avatar(id);
                }
            }
            E::MarkChatAsReadUpdate(update) => {
                let chat_id = self.archive.canonical(&update.jid.to_string());
                if update.action.read.unwrap_or(true) {
                    let _ = self.archive.mark_chat_read(&chat_id);
                    self.emit_chat(&chat_id);
                }
            }
            _ => {}
        }
    }

    fn remember_identity(&mut self, pn: Option<String>, lid: Option<String>) {
        if let Some(pn) = pn.map(|s| strip_device(&s)) {
            let _ = self.archive.set_meta("me_pn", &pn);
            self.me_pn = Some(pn);
        }
        if let Some(lid) = lid.map(|s| strip_device(&s)) {
            let _ = self.archive.set_meta("me_lid", &lid);
            self.me_lid = Some(lid);
        }
        if let (Some(lid), Some(pn)) = (self.me_lid.clone(), self.me_pn.clone()) {
            let _ = self.archive.map_lid(&lid, &pn);
        }
    }

    async fn on_history_sync(&mut self, lazy: &wa_events::LazyHistorySync) {
        let on_demand = lazy.peer_data_request_session_id().is_some() || lazy.sync_type() == 6;
        if !on_demand && matches!(lazy.sync_type(), 0 | 2 | 3) {
            self.syncing = true;
            self.sync_deadline = Some(Instant::now() + Duration::from_secs(12));
            let pct = lazy.progress().unwrap_or(0).min(100);
            self.emit(CoreEvent::SyncProgress {
                syncing: true,
                percent: pct,
            });
        }
        let compressed = lazy.compressed_bytes().clone();
        let parsed = tokio::task::spawn_blocking(move || parse_history_chunk(&compressed)).await;
        match parsed {
            Ok(Ok(chunk)) => {
                if self.archive.begin_batch().is_ok() {
                    for (lid, pn) in chunk.lids {
                        let _ = self.archive.map_lid(&lid, &pn);
                    }
                    for (jid, push) in chunk.push_names {
                        let _ = self.archive.upsert_contact(&jid, None, Some(&push));
                    }
                    for chat in chunk.chats {
                        let chat_id = self.archive.canonical(&chat.id);
                        let is_group = chat_id.ends_with("@g.us");
                        let _ = self
                            .archive
                            .ensure_chat(&chat_id, chat.name.as_deref(), is_group);
                        for msg in chat.messages {
                            let sender = self.archive.canonical(&msg.sender);
                            let thumb_path = msg
                                .thumb_bytes
                                .as_deref()
                                .and_then(|bytes| save_thumbnail(&self.thumb_dir, &msg.id, bytes));
                            let stored = StoredMessage {
                                id: &msg.id,
                                chat_id: &chat_id,
                                sender_id: &sender,
                                sender_name: msg.sender_name.as_deref(),
                                from_me: msg.from_me,
                                timestamp: msg.timestamp,
                                kind: msg.kind,
                                body: &msg.body,
                                media_path: None,
                                thumb_path: thumb_path.as_deref(),
                                mime_type: msg.mime_type.as_deref(),
                                file_name: msg.file_name.as_deref(),
                                file_size: msg.file_size,
                                status: msg.status,
                                quoted_id: msg.quoted_id.as_deref(),
                                quoted_sender: msg.quoted_sender.as_deref(),
                                quoted_summary: msg.quoted_summary.as_deref(),
                                raw: Some(&msg.raw),
                            };
                            let _ = self.archive.store_message(&stored, false);
                        }
                    }
                    let _ = self.archive.commit_batch();
                }
                self.emit_chats();
            }
            Ok(Err(err)) => {
                log::warn!("history sync parse failed: {err}");
            }
            Err(err) => {
                log::warn!("history sync join failed: {err}");
            }
        }
    }

    fn ingest_message(&mut self, message: &wa::Message, info: &MessageInfo) -> Option<String> {
        let base = message.get_base_message();
        let chat_id = self.archive.canonical(&info.source.chat.to_string());
        let sender_id = self.archive.canonical(&info.source.sender.to_string());

        if let Some(alt) = info.source.sender_alt.as_ref() {
            let sender_str = info.source.sender.to_string();
            let alt_str = alt.to_string();
            if sender_str.contains("@lid") && alt_str.contains("@s.whatsapp.net") {
                let _ = self.archive.map_lid(&sender_str, &alt_str);
            } else if alt_str.contains("@lid") && sender_str.contains("@s.whatsapp.net") {
                let _ = self.archive.map_lid(&alt_str, &sender_str);
            }
        }

        // Handle reaction updates
        if let Some(reaction) = base.reaction_message.as_option() {
            let target_id = reaction
                .key
                .as_option()
                .and_then(|k| k.id.as_deref())
                .unwrap_or_default();
            if !target_id.is_empty() {
                let emoji = reaction.text.as_deref().unwrap_or_default();
                if self
                    .archive
                    .set_reaction(&chat_id, target_id, &sender_id, emoji)
                    .unwrap_or(false)
                    && let Some(updated) = self.archive.message(&chat_id, target_id)
                {
                    self.emit(CoreEvent::MessageChanged { message: updated });
                }
            }
            return None;
        }

        // Handle protocol messages (revoke / edit)
        if let Some(proto) = base.protocol_message.as_option() {
            let target_id = proto
                .key
                .as_option()
                .and_then(|k| k.id.as_deref())
                .unwrap_or_default();
            if !target_id.is_empty() {
                if let Some(edited) = proto.edited_message.as_option() {
                    if let Some(new_text) = edited.get_base_message().text_content() {
                        if self
                            .archive
                            .update_body(&chat_id, target_id, new_text, true)
                            .unwrap_or(false)
                            && let Some(updated) = self.archive.message(&chat_id, target_id)
                        {
                            self.emit(CoreEvent::MessageChanged { message: updated });
                        }
                    }
                    return Some(chat_id);
                }
                if proto.r#type == Some(wa::message::protocol_message::Type::REVOKE) {
                    if self
                        .archive
                        .revoke_message(&chat_id, target_id)
                        .unwrap_or(false)
                        && let Some(updated) = self.archive.message(&chat_id, target_id)
                    {
                        self.emit(CoreEvent::MessageChanged { message: updated });
                    }
                    return Some(chat_id);
                }
            }
            return None;
        }

        let (kind, body, mime_type, file_name, file_size) = classify_message(base)?;
        let raw = message.encode_to_vec();
        let (quoted_id, quoted_sender, quoted_summary) = extract_quote(base);
        let push_name = (!info.push_name.trim().is_empty()).then_some(info.push_name.as_str());
        if !info.source.is_from_me && push_name.is_some() {
            let _ = self.archive.upsert_contact(&sender_id, None, push_name);
        }
        let sender_name = if info.source.is_from_me {
            None
        } else {
            push_name
                .map(str::to_owned)
                .or_else(|| Some(self.archive.display_name(&sender_id)))
        };
        let status = if info.source.is_from_me {
            DeliveryStatus::Sent
        } else {
            DeliveryStatus::Delivered
        };
        let msg_id = info.id.to_string();
        let thumb_path = extract_thumbnail(base)
            .and_then(|bytes| save_thumbnail(&self.thumb_dir, &msg_id, bytes));
        let stored = StoredMessage {
            id: &msg_id,
            chat_id: &chat_id,
            sender_id: &sender_id,
            sender_name: sender_name.as_deref(),
            from_me: info.source.is_from_me,
            timestamp: info.timestamp.as_secs(),
            kind,
            body: &body,
            media_path: None,
            thumb_path: thumb_path.as_deref(),
            mime_type: mime_type.as_deref(),
            file_name: file_name.as_deref(),
            file_size,
            status,
            quoted_id: quoted_id.as_deref(),
            quoted_sender: quoted_sender.as_deref(),
            quoted_summary: quoted_summary.as_deref(),
            raw: Some(&raw),
        };
        let _ = self.archive.store_message(&stored, true);
        if let Some(row) = self.archive.message(&chat_id, &msg_id) {
            self.emit(CoreEvent::MessageChanged { message: row });
        }
        Some(chat_id)
    }

    fn send_text(&mut self, chat_id: String, text: String, quoted_id: Option<String>) {
        let chat_id = self.archive.canonical(&chat_id);
        let (Some(client), Some(jid)) = (self.client.clone(), parse_jid(&chat_id)) else {
            self.emit(CoreEvent::Notice {
                text: "Not connected to WhatsApp".into(),
            });
            return;
        };
        let (context, quoted_sender, quoted_summary) =
            self.build_quote(&chat_id, &jid, quoted_id.as_deref());
        let message = match context {
            Some(ctx) => wa::Message::text_with_context(text.clone(), ctx),
            None => wa::Message::text(text.clone()),
        };
        let id = client.generate_message_id().into_string();
        let raw = message.encode_to_vec();
        let me = self.me();
        let stored = StoredMessage {
            id: &id,
            chat_id: &chat_id,
            sender_id: &me,
            sender_name: None,
            from_me: true,
            timestamp: now_secs(),
            kind: MessageKind::Text,
            body: &text,
            media_path: None,
            thumb_path: None,
            mime_type: None,
            file_name: None,
            file_size: 0,
            status: DeliveryStatus::Pending,
            quoted_id: quoted_id.as_deref(),
            quoted_sender: quoted_sender.as_deref(),
            quoted_summary: quoted_summary.as_deref(),
            raw: Some(&raw),
        };
        let _ = self.archive.store_message(&stored, false);
        if let Some(row) = self.archive.message(&chat_id, &id) {
            self.emit(CoreEvent::MessageChanged { message: row });
        }
        self.emit_chat(&chat_id);

        let commands = self.commands.clone();
        tokio::spawn(async move {
            let result = async {
                let message_id =
                    whatsapp_rust::MessageId::new(&id).map_err(|e| e.to_string())?;
                let options = SendOptions::default().with_message_id(message_id);
                client
                    .send(whatsapp_rust::SendRequest::new(&jid, message).with_options(options))
                    .await
                    .map_err(|e| e.to_string())?;
                Ok::<(), String>(())
            }
            .await;
            let _ = commands.send(Command::InternalSent {
                chat_id,
                message_id: id,
                error: result.err(),
            });
        });
    }

    fn send_media_file(
        &mut self,
        chat_id: String,
        path: PathBuf,
        file_name: Option<String>,
        caption: Option<String>,
        quoted_id: Option<String>,
        as_image: bool,
    ) {
        let chat_id = self.archive.canonical(&chat_id);
        let (Some(client), Some(jid)) = (self.client.clone(), parse_jid(&chat_id)) else {
            self.emit(CoreEvent::Notice {
                text: "Not connected to WhatsApp".into(),
            });
            return;
        };
        let (context, quoted_sender, quoted_summary) =
            self.build_quote(&chat_id, &jid, quoted_id.as_deref());
        let commands = self.commands.clone();
        let me = self.me();
        let caption_text = caption.clone().unwrap_or_default();
        let path_str = path.to_string_lossy().to_string();
        let guessed_name = file_name.or_else(|| {
            path.file_name()
                .map(|n| n.to_string_lossy().to_string())
        });
        let mime = mime_guess2::from_path(&path)
            .first_or_octet_stream()
            .essence_str()
            .to_owned();
        let id = client.generate_message_id().into_string();
        let file_size = std::fs::metadata(&path).map(|m| m.len() as i64).unwrap_or(0);
        let kind = if as_image {
            MessageKind::Image
        } else {
            MessageKind::Document
        };

        let stored = StoredMessage {
            id: &id,
            chat_id: &chat_id,
            sender_id: &me,
            sender_name: None,
            from_me: true,
            timestamp: now_secs(),
            kind,
            body: &caption_text,
            media_path: Some(&path_str),
            thumb_path: None,
            mime_type: Some(&mime),
            file_name: guessed_name.as_deref(),
            file_size,
            status: DeliveryStatus::Pending,
            quoted_id: quoted_id.as_deref(),
            quoted_sender: quoted_sender.as_deref(),
            quoted_summary: quoted_summary.as_deref(),
            raw: None,
        };
        let _ = self.archive.store_message(&stored, false);
        if let Some(row) = self.archive.message(&chat_id, &id) {
            self.emit(CoreEvent::MessageChanged { message: row });
        }
        self.emit_chat(&chat_id);

        tokio::spawn(async move {
            let result = async {
                let bytes = tokio::fs::read(&path).await.map_err(|e| e.to_string())?;
                if as_image {
                    let upload = client
                        .upload(bytes.clone(), MediaType::Image, UploadOptions::default())
                        .await
                        .map_err(|e| e.to_string())?;
                    let mut opts = ImageOptions::default().with_mimetype(mime);
                    if let Some(cap) = caption {
                        opts = opts.with_caption(cap);
                    }
                    let mut msg = image_message(upload, opts);
                    if let Some(ctx) = context {
                        let _ = msg.set_context_info(ctx);
                    }
                    let message_id =
                        whatsapp_rust::MessageId::new(&id).map_err(|e| e.to_string())?;
                    client
                        .send(
                            whatsapp_rust::SendRequest::new(&jid, msg)
                                .with_options(SendOptions::default().with_message_id(message_id)),
                        )
                        .await
                        .map_err(|e| e.to_string())?;
                } else {
                    let upload = client
                        .upload(bytes, MediaType::Document, UploadOptions::default())
                        .await
                        .map_err(|e| e.to_string())?;
                    let mut opts = DocumentOptions::default().with_mimetype(mime);
                    if let Some(name) = guessed_name {
                        opts = opts.with_file_name(name);
                    }
                    if let Some(cap) = caption {
                        opts = opts.with_caption(cap);
                    }
                    let mut msg = document_message(upload, opts);
                    if let Some(ctx) = context {
                        let _ = msg.set_context_info(ctx);
                    }
                    let message_id =
                        whatsapp_rust::MessageId::new(&id).map_err(|e| e.to_string())?;
                    client
                        .send(
                            whatsapp_rust::SendRequest::new(&jid, msg)
                                .with_options(SendOptions::default().with_message_id(message_id)),
                        )
                        .await
                        .map_err(|e| e.to_string())?;
                }
                Ok::<(), String>(())
            }
            .await;
            let _ = commands.send(Command::InternalSent {
                chat_id,
                message_id: id,
                error: result.err(),
            });
        });
    }

    fn edit_text(&mut self, chat_id: String, message_id: String, new_text: String) {
        let chat_id = self.archive.canonical(&chat_id);
        let (Some(client), Some(jid)) = (self.client.clone(), parse_jid(&chat_id)) else {
            self.emit(CoreEvent::Notice {
                text: "Not connected to WhatsApp".into(),
            });
            return;
        };
        let _ = self.archive.update_body(&chat_id, &message_id, &new_text, true);
        if let Some(row) = self.archive.message(&chat_id, &message_id) {
            self.emit(CoreEvent::MessageChanged { message: row });
        }
        let message = wa::Message::text(new_text);
        let callback = self.callback.clone();
        tokio::spawn(async move {
            if let Err(e) = client
                .edit_message_raw(
                    jid,
                    message_id,
                    message,
                    whatsapp_rust::EditOptions::default(),
                )
                .await
            {
                callback(CoreEvent::Notice {
                    text: format!("Could not edit message: {e}"),
                });
            }
        });
    }

    fn delete_for_everyone(&mut self, chat_id: String, message_id: String) {
        let chat_id = self.archive.canonical(&chat_id);
        let (Some(client), Some(jid)) = (self.client.clone(), parse_jid(&chat_id)) else {
            self.emit(CoreEvent::Notice {
                text: "Not connected to WhatsApp".into(),
            });
            return;
        };
        let _ = self.archive.revoke_message(&chat_id, &message_id);
        if let Some(row) = self.archive.message(&chat_id, &message_id) {
            self.emit(CoreEvent::MessageChanged { message: row });
        }
        self.emit_chat(&chat_id);
        let callback = self.callback.clone();
        tokio::spawn(async move {
            if let Err(e) = client
                .revoke_message_raw(jid, message_id, RevokeType::Sender)
                .await
            {
                callback(CoreEvent::Notice {
                    text: format!("Could not delete message: {e}"),
                });
            }
        });
    }

    fn send_reaction(&mut self, chat_id: String, message_id: String, emoji: String) {
        let chat_id = self.archive.canonical(&chat_id);
        let (Some(client), Some(jid)) = (self.client.clone(), parse_jid(&chat_id)) else {
            return;
        };
        let Some(target) = self.archive.message(&chat_id, &message_id) else {
            return;
        };
        let me = self.me();
        let _ = self.archive.set_reaction(&chat_id, &message_id, &me, &emoji);
        if let Some(updated) = self.archive.message(&chat_id, &message_id) {
            self.emit(CoreEvent::MessageChanged { message: updated });
        }
        let mut key = wa::MessageKey::default();
        key.remote_jid = Some(chat_id);
        key.from_me = Some(target.from_me);
        key.id = Some(message_id);
        key.participant = (jid.is_group() && !target.from_me).then_some(target.sender_id);
        tokio::spawn(async move {
            let _ = client.send_reaction_raw(jid, key, &emoji).await;
        });
    }

    fn mark_read(&mut self, chat_id: String) {
        let chat_id = self.archive.canonical(&chat_id);
        let ids = self.archive.mark_chat_read(&chat_id).unwrap_or_default();
        self.emit_chat(&chat_id);
        if ids.is_empty() {
            return;
        }
        let (Some(client), Some(jid)) = (self.client.clone(), parse_jid(&chat_id)) else {
            return;
        };
        let is_group = jid.is_group();
        tokio::spawn(async move {
            if is_group {
                for (id, sender) in ids {
                    let sender_jid = parse_jid(&sender);
                    let id_refs = [id.as_str()];
                    let _ = client.mark_as_read(&jid, sender_jid.as_ref(), &id_refs).await;
                }
            } else {
                let owned: Vec<String> = ids.into_iter().map(|(id, _)| id).collect();
                let refs: Vec<&str> = owned.iter().map(String::as_str).collect();
                let _ = client.mark_as_read(&jid, None, &refs).await;
            }
        });
    }

    fn download_media(&mut self, chat_id: String, message_id: String) {
        let chat_id = self.archive.canonical(&chat_id);
        let key = (chat_id.clone(), message_id.clone());
        if self.media_inflight.contains(&key) {
            return;
        }
        let Some(client) = self.client.clone() else {
            self.emit(CoreEvent::Notice {
                text: "Not connected to WhatsApp".into(),
            });
            return;
        };
        let Some(raw) = self.archive.raw_message(&chat_id, &message_id) else {
            return;
        };
        let Ok(proto) = wa::Message::decode_from_slice(&raw) else {
            return;
        };
        let base = proto.get_base_message().clone();
        let meta = self.archive.message(&chat_id, &message_id);
        let ext = extension_for(
            meta.as_ref().and_then(|m| m.mime_type.as_deref()),
            meta.as_ref().and_then(|m| m.file_name.as_deref()),
        );
        let mut safe_id = String::with_capacity(message_id.len());
        for ch in message_id.chars() {
            if ch.is_ascii_alphanumeric() || ch == '-' || ch == '_' {
                safe_id.push(ch);
            } else {
                safe_id.push('_');
            }
        }
        let target = self.media_dir.join(format!("{safe_id}.{ext}"));
        if target.exists() {
            let path_str = target.to_string_lossy().to_string();
            let _ = self.archive.set_media_path(&chat_id, &message_id, &path_str);
            self.emit(CoreEvent::MediaUpdated {
                chat_id,
                message_id,
                path: path_str,
            });
            return;
        }
        self.media_inflight.insert(key);
        let commands = self.commands.clone();
        tokio::spawn(async move {
            let result = async {
                let downloadable: Box<dyn Downloadable + Send + Sync> =
                    if let Some(m) = base.image_message.as_option() {
                        Box::new(m.clone())
                    } else if let Some(m) = base.video_message.as_option() {
                        Box::new(m.clone())
                    } else if let Some(m) = base.ptv_message.as_option() {
                        Box::new(m.clone())
                    } else if let Some(m) = base.audio_message.as_option() {
                        Box::new(m.clone())
                    } else if let Some(m) = base.document_message.as_option() {
                        Box::new(m.clone())
                    } else if let Some(m) = base.sticker_message.as_option() {
                        Box::new(m.clone())
                    } else {
                        return Err("No downloadable media in message".to_owned());
                    };
                if downloadable.file_length().is_some_and(|len| len > MAX_MEDIA_BYTES) {
                    return Err("File exceeds 64 MiB limit".to_owned());
                }
                let file = std::fs::File::create(&target).map_err(|e| e.to_string())?;
                client
                    .download_to_writer(downloadable.as_ref(), file, Default::default())
                    .await
                    .map_err(|e| e.to_string())?;
                Ok(target)
            }
            .await;
            let _ = commands.send(Command::InternalMediaReady {
                chat_id,
                message_id,
                result,
            });
        });
    }

    fn queue_missing_avatars(&mut self, limit: usize) {
        let missing = self.archive.chats_missing_avatars(limit);
        for chat_id in missing {
            self.fetch_avatar(chat_id);
        }
    }

    fn fetch_avatar(&mut self, chat_id: String) {
        let chat_id = self.archive.canonical(&chat_id);
        if self.avatar_inflight.contains(&chat_id) || self.avatar_missing.contains(&chat_id) {
            return;
        }
        let path = self.archive.avatar_file_for(&chat_id);
        if let Ok(meta) = std::fs::metadata(&path)
            && meta.len() > 0
            && meta
                .modified()
                .ok()
                .and_then(|m| m.elapsed().ok())
                .is_some_and(|age| age.as_secs() < AVATAR_STALE_SECS)
        {
            let path_str = path.to_string_lossy().to_string();
            let _ = self.archive.set_avatar_path(&chat_id, &path_str);
            self.emit(CoreEvent::AvatarUpdated {
                chat_id,
                path: path_str,
            });
            return;
        }
        let Some(client) = self.client.clone() else {
            return;
        };
        if !client.is_socket_connected() {
            return;
        }
        let mut candidates: Vec<Jid> = parse_jid(&chat_id).into_iter().collect();
        for lid in self.archive.lids_for_pn(&chat_id) {
            if let Some(lid_jid) = parse_jid(&lid) {
                candidates.push(lid_jid);
            }
        }
        if candidates.is_empty() {
            return;
        }
        self.avatar_inflight.insert(chat_id.clone());
        let commands = self.commands.clone();
        let sem = Arc::clone(&self.avatar_sem);
        tokio::spawn(async move {
            let _permit = sem.acquire_owned().await.ok();
            let fetched = async {
                let mut found_url: Option<String> = None;
                'search: for jid in &candidates {
                    let target = if jid.is_group() {
                        whatsapp_rust::ProfilePictureTarget::Group(jid)
                    } else {
                        whatsapp_rust::ProfilePictureTarget::Contact(jid)
                    };
                    for size in [
                        whatsapp_rust::ProfilePictureType::Preview,
                        whatsapp_rust::ProfilePictureType::Full,
                    ] {
                        let request = whatsapp_rust::ProfilePictureRequest::new(target.clone(), size);
                        if let Ok(lookup) = client.pictures().lookup(request).await
                            && let Some(pic) = lookup.into_found()
                        {
                            found_url = Some(pic.url);
                            break 'search;
                        }
                    }
                }
                let Some(url) = found_url else {
                    return Ok::<Option<PathBuf>, String>(None);
                };
                let bytes = tokio::task::spawn_blocking(move || {
                    ureq::get(&url)
                        .call()
                        .and_then(|mut resp| resp.body_mut().read_to_vec())
                        .map_err(|e| e.to_string())
                })
                .await
                .map_err(|e| e.to_string())??;
                tokio::fs::write(&path, &bytes)
                    .await
                    .map_err(|e| e.to_string())?;
                Ok(Some(path))
            }
            .await;
            let _ = commands.send(Command::InternalAvatarReady {
                chat_id,
                path: fetched.ok().flatten(),
            });
        });
    }

    fn build_quote(
        &self,
        chat_id: &str,
        chat_jid: &Jid,
        quoted_id: Option<&str>,
    ) -> (Option<wa::ContextInfo>, Option<String>, Option<String>) {
        let Some(qid) = quoted_id else {
            return (None, None, None);
        };
        let Some(row) = self.archive.message(chat_id, qid) else {
            return (None, None, None);
        };
        let Some(raw) = self.archive.raw_message(chat_id, qid) else {
            return (None, None, None);
        };
        let Ok(original) = wa::Message::decode_from_slice(&raw) else {
            return (None, None, None);
        };
        let Some(sender_jid) = parse_jid(&row.sender_id) else {
            return (None, None, None);
        };
        let context = whatsapp_rust::wacore::proto_helpers::build_quote_context_with_info(
            row.id.clone(),
            &sender_jid,
            chat_jid,
            chat_jid,
            &original,
        );
        let qsender = if row.from_me {
            "You".to_owned()
        } else {
            row.sender_name
                .clone()
                .unwrap_or_else(|| self.archive.display_name(&row.sender_id))
        };
        let summary = preview_for(row.kind, &row.body, row.file_name.as_deref());
        (Some(context), Some(qsender), Some(summary))
    }
}

struct ParsedHistoryChunk {
    chats: Vec<ParsedHistoryChat>,
    push_names: Vec<(String, String)>,
    lids: Vec<(String, String)>,
}

struct ParsedHistoryChat {
    id: String,
    name: Option<String>,
    messages: Vec<ParsedHistoryMsg>,
}

struct ParsedHistoryMsg {
    id: String,
    sender: String,
    sender_name: Option<String>,
    from_me: bool,
    timestamp: i64,
    kind: MessageKind,
    body: String,
    mime_type: Option<String>,
    file_name: Option<String>,
    file_size: i64,
    status: DeliveryStatus,
    quoted_id: Option<String>,
    quoted_sender: Option<String>,
    quoted_summary: Option<String>,
    thumb_bytes: Option<Vec<u8>>,
    raw: Vec<u8>,
}

fn parse_history_chunk(compressed: &[u8]) -> Result<ParsedHistoryChunk, String> {
    let mut stream = HistorySyncStream::new(compressed, MAX_DECOMPRESSED);
    let mut chats = Vec::new();
    loop {
        let conv = match stream.next_conversation() {
            Ok(Some(c)) => c,
            Ok(None) => break,
            Err(e) => return Err(e.to_string()),
        };
        let chat_id = conv.id.clone();
        let name = conv
            .name
            .clone()
            .filter(|s| !s.trim().is_empty())
            .or_else(|| conv.display_name.clone().filter(|s| !s.trim().is_empty()));
        let mut messages = Vec::with_capacity(conv.messages.len());
        for entry in conv.messages {
            let Some(web) = entry.message.into_option() else {
                continue;
            };
            let Some(key) = web.key.as_option() else {
                continue;
            };
            let Some(id) = key.id.clone().filter(|s| !s.is_empty()) else {
                continue;
            };
            let from_me = key.from_me.unwrap_or(false);
            let sender = key
                .participant
                .clone()
                .or_else(|| web.participant.clone())
                .unwrap_or_else(|| chat_id.clone());
            let timestamp = web.message_timestamp.unwrap_or(0) as i64;
            let Some(msg) = web.message.into_option() else {
                continue;
            };
            let base = msg.get_base_message();
            let Some((kind, body, mime_type, file_name, file_size)) = classify_message(base) else {
                continue;
            };
            let (quoted_id, quoted_sender, quoted_summary) = extract_quote(base);
            let status = if from_me {
                DeliveryStatus::Sent
            } else {
                DeliveryStatus::Delivered
            };
            let thumb_bytes = extract_thumbnail(base).map(|b| b.to_vec());
            let raw = msg.encode_to_vec();
            messages.push(ParsedHistoryMsg {
                id,
                sender,
                sender_name: web.push_name.filter(|s| !s.trim().is_empty()),
                from_me,
                timestamp,
                kind,
                body,
                mime_type,
                file_name,
                file_size,
                status,
                quoted_id,
                quoted_sender,
                quoted_summary,
                thumb_bytes,
                raw,
            });
        }
        chats.push(ParsedHistoryChat {
            id: chat_id,
            name,
            messages,
        });
    }
    let remainder = stream.remainder().map_err(|e| e.to_string())?;
    let push_names = remainder
        .pushnames
        .iter()
        .filter_map(|p| Some((p.id.clone()?, p.pushname.clone()?)))
        .collect();
    let lids = remainder
        .phone_number_to_lid_mappings
        .iter()
        .filter_map(|m| Some((m.lid_jid.clone()?, m.pn_jid.clone()?)))
        .collect();
    Ok(ParsedHistoryChunk {
        chats,
        push_names,
        lids,
    })
}

fn classify_message(
    base: &wa::Message,
) -> Option<(MessageKind, String, Option<String>, Option<String>, i64)> {
    if let Some(text) = base.text_content() {
        return Some((MessageKind::Text, text.to_owned(), None, None, 0));
    }
    if let Some(img) = base.image_message.as_option() {
        return Some((
            MessageKind::Image,
            img.caption.clone().unwrap_or_default(),
            img.mimetype.clone(),
            None,
            img.file_length.unwrap_or(0) as i64,
        ));
    }
    if let Some(vid) = base
        .video_message
        .as_option()
        .or(base.ptv_message.as_option())
    {
        return Some((
            MessageKind::Video,
            vid.caption.clone().unwrap_or_default(),
            vid.mimetype.clone(),
            None,
            vid.file_length.unwrap_or(0) as i64,
        ));
    }
    if let Some(audio) = base.audio_message.as_option() {
        return Some((
            MessageKind::Audio,
            String::new(),
            audio.mimetype.clone(),
            None,
            audio.file_length.unwrap_or(0) as i64,
        ));
    }
    if let Some(doc) = base.document_message.as_option() {
        return Some((
            MessageKind::Document,
            doc.caption.clone().unwrap_or_default(),
            doc.mimetype.clone(),
            doc.file_name.clone(),
            doc.file_length.unwrap_or(0) as i64,
        ));
    }
    if let Some(sticker) = base.sticker_message.as_option() {
        return Some((
            MessageKind::Sticker,
            String::new(),
            sticker.mimetype.clone(),
            None,
            sticker.file_length.unwrap_or(0) as i64,
        ));
    }
    if let Some(loc) = base.location_message.as_option() {
        let label = loc
            .name
            .clone()
            .or_else(|| loc.address.clone())
            .unwrap_or_else(|| {
                format!(
                    "{:.5}, {:.5}",
                    loc.degrees_latitude.unwrap_or(0.0),
                    loc.degrees_longitude.unwrap_or(0.0)
                )
            });
        return Some((MessageKind::Location, label, None, None, 0));
    }
    None
}

fn extract_thumbnail(base: &wa::Message) -> Option<&[u8]> {
    if let Some(bytes) = base
        .image_message
        .as_option()
        .and_then(|m| m.jpeg_thumbnail.as_deref())
        .filter(|b| !b.is_empty())
    {
        return Some(bytes);
    }
    if let Some(bytes) = base
        .video_message
        .as_option()
        .and_then(|m| m.jpeg_thumbnail.as_deref())
        .filter(|b| !b.is_empty())
    {
        return Some(bytes);
    }
    if let Some(bytes) = base
        .ptv_message
        .as_option()
        .and_then(|m| m.jpeg_thumbnail.as_deref())
        .filter(|b| !b.is_empty())
    {
        return Some(bytes);
    }
    None
}

fn save_thumbnail(thumb_dir: &Path, msg_id: &str, bytes: &[u8]) -> Option<String> {
    let mut safe = String::with_capacity(msg_id.len());
    for ch in msg_id.chars() {
        if ch.is_ascii_alphanumeric() || ch == '-' || ch == '_' {
            safe.push(ch);
        } else {
            safe.push('_');
        }
    }
    let path = thumb_dir.join(format!("{safe}.jpg"));
    if !path.exists() {
        std::fs::write(&path, bytes).ok()?;
    }
    Some(path.to_string_lossy().to_string())
}

fn extract_quote(base: &wa::Message) -> (Option<String>, Option<String>, Option<String>) {
    let ctx = base
        .extended_text_message
        .as_option()
        .and_then(|m| m.context_info.as_option())
        .or_else(|| {
            base.image_message
                .as_option()
                .and_then(|m| m.context_info.as_option())
        })
        .or_else(|| {
            base.video_message
                .as_option()
                .and_then(|m| m.context_info.as_option())
        })
        .or_else(|| {
            base.audio_message
                .as_option()
                .and_then(|m| m.context_info.as_option())
        })
        .or_else(|| {
            base.document_message
                .as_option()
                .and_then(|m| m.context_info.as_option())
        });
    let Some(ctx) = ctx else {
        return (None, None, None);
    };
    let qid = ctx.stanza_id.clone().filter(|s| !s.is_empty());
    let qsender = ctx.participant.clone().filter(|s| !s.is_empty());
    let qsummary = ctx
        .quoted_message
        .as_option()
        .and_then(|q| q.get_base_message().text_content().map(str::to_owned));
    (qid, qsender, qsummary)
}

fn parse_jid(raw: &str) -> Option<Jid> {
    raw.parse::<Jid>().ok()
}

fn now_secs() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

fn app_version() -> wa::device_props::AppVersion {
    let mut proto = wa::device_props::AppVersion::default();
    proto.primary = Some(0);
    proto.secondary = Some(22);
    proto.tertiary = Some(1);
    proto
}

fn extension_for(mime: Option<&str>, file_name: Option<&str>) -> String {
    if let Some(name) = file_name
        && let Some(ext) = Path::new(name).extension().and_then(|e| e.to_str())
        && !ext.is_empty()
    {
        return ext.to_ascii_lowercase();
    }
    match mime.unwrap_or_default() {
        "image/jpeg" => "jpg",
        "image/png" => "png",
        "image/webp" => "webp",
        "video/mp4" => "mp4",
        "audio/ogg" | "audio/ogg; codecs=opus" => "ogg",
        "audio/mpeg" => "mp3",
        "audio/mp4" => "m4a",
        "application/pdf" => "pdf",
        _ => "bin",
    }
    .to_owned()
}
