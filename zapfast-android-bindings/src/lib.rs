//! UniFFI Android bindings for `zapfast-core` (inspired by crmne/zapfast).

use std::path::PathBuf;
use std::sync::{Arc, Mutex};

use zapfast_core::{
    ChannelItem as CoreChannel, ChatSummary as CoreChat, CommunityItem as CoreCommunity,
    CommunitySubgroupItem as CoreSubgroup, CoreError, CoreEvent as InnerEvent,
    DeliveryStatus as CoreStatus, LinkState as CoreLinkState, MessageKind as CoreKind,
    MessageRow as CoreMessage, SharedMediaItem as CoreShared, StatusItem as CoreStatusItem,
    StorageInfo as CoreStorageInfo, ZapFastEngine,
};

uniffi::setup_scaffolding!();

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum ZapError {
    #[error("Storage error: {detail}")]
    Storage { detail: String },
    #[error("Protocol error: {detail}")]
    Protocol { detail: String },
    #[error("Invalid input: {detail}")]
    InvalidInput { detail: String },
    #[error("Not connected to WhatsApp")]
    NotConnected,
    #[error("Engine is stopped")]
    Stopped,
}

impl From<CoreError> for ZapError {
    fn from(err: CoreError) -> Self {
        match err {
            CoreError::Storage { detail } => Self::Storage { detail },
            CoreError::Protocol { detail } => Self::Protocol { detail },
            CoreError::InvalidInput { detail } => Self::InvalidInput { detail },
            CoreError::NotConnected => Self::NotConnected,
            CoreError::Stopped => Self::Stopped,
        }
    }
}

#[derive(Clone, Debug, uniffi::Enum)]
pub enum LinkState {
    Starting,
    Unlinked {
        qr_payload: Option<String>,
        pair_code: Option<String>,
        pairing_phone: Option<String>,
    },
    Connecting,
    Connected,
    Disconnected {
        reason: String,
    },
    LoggedOut,
    Failed {
        reason: String,
    },
}

impl From<CoreLinkState> for LinkState {
    fn from(s: CoreLinkState) -> Self {
        match s {
            CoreLinkState::Starting => Self::Starting,
            CoreLinkState::Unlinked {
                qr_payload,
                pair_code,
                pairing_phone,
            } => Self::Unlinked {
                qr_payload,
                pair_code,
                pairing_phone,
            },
            CoreLinkState::Connecting => Self::Connecting,
            CoreLinkState::Connected => Self::Connected,
            CoreLinkState::Disconnected { reason } => Self::Disconnected { reason },
            CoreLinkState::LoggedOut => Self::LoggedOut,
            CoreLinkState::Failed { reason } => Self::Failed { reason },
        }
    }
}

#[derive(Clone, Copy, Debug, uniffi::Enum)]
pub enum DeliveryStatus {
    Pending,
    Sent,
    Delivered,
    Read,
    Played,
    Failed,
}

impl From<CoreStatus> for DeliveryStatus {
    fn from(s: CoreStatus) -> Self {
        match s {
            CoreStatus::Pending => Self::Pending,
            CoreStatus::Sent => Self::Sent,
            CoreStatus::Delivered => Self::Delivered,
            CoreStatus::Read => Self::Read,
            CoreStatus::Played => Self::Played,
            CoreStatus::Failed => Self::Failed,
        }
    }
}

#[derive(Clone, Copy, Debug, uniffi::Enum)]
pub enum MessageKind {
    Text,
    Image,
    Video,
    Audio,
    Document,
    Sticker,
    Location,
    Revoked,
    Unsupported,
}

impl From<CoreKind> for MessageKind {
    fn from(k: CoreKind) -> Self {
        match k {
            CoreKind::Text => Self::Text,
            CoreKind::Image => Self::Image,
            CoreKind::Video => Self::Video,
            CoreKind::Audio => Self::Audio,
            CoreKind::Document => Self::Document,
            CoreKind::Sticker => Self::Sticker,
            CoreKind::Location => Self::Location,
            CoreKind::Revoked => Self::Revoked,
            CoreKind::Unsupported => Self::Unsupported,
        }
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ChatItem {
    pub id: String,
    pub name: String,
    pub is_group: bool,
    pub last_activity: i64,
    pub unread: i64,
    pub archived: bool,
    pub pinned: bool,
    pub pinned_at: i64,
    pub muted: bool,
    pub last_preview: String,
    pub last_from_me: bool,
    pub last_status: DeliveryStatus,
    pub avatar_path: Option<String>,
}

impl From<CoreChat> for ChatItem {
    fn from(c: CoreChat) -> Self {
        Self {
            id: c.id,
            name: c.name,
            is_group: c.is_group,
            last_activity: c.last_activity,
            unread: c.unread,
            archived: c.archived,
            pinned: c.pinned,
            pinned_at: c.pinned_at,
            muted: c.muted,
            last_preview: c.last_preview,
            last_from_me: c.last_from_me,
            last_status: c.last_status.into(),
            avatar_path: c.avatar_path,
        }
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct MessageItem {
    pub id: String,
    pub chat_id: String,
    pub sender_id: String,
    pub sender_name: Option<String>,
    pub from_me: bool,
    pub timestamp: i64,
    pub kind: MessageKind,
    pub body: String,
    pub media_path: Option<String>,
    pub thumb_path: Option<String>,
    pub mime_type: Option<String>,
    pub file_name: Option<String>,
    pub file_size: i64,
    pub status: DeliveryStatus,
    pub quoted_id: Option<String>,
    pub quoted_sender: Option<String>,
    pub quoted_summary: Option<String>,
    pub reactions_summary: String,
    pub edited: bool,
    pub starred: bool,
    pub has_downloadable_media: bool,
}

impl From<CoreMessage> for MessageItem {
    fn from(m: CoreMessage) -> Self {
        Self {
            id: m.id,
            chat_id: m.chat_id,
            sender_id: m.sender_id,
            sender_name: m.sender_name,
            from_me: m.from_me,
            timestamp: m.timestamp,
            kind: m.kind.into(),
            body: m.body,
            media_path: m.media_path,
            thumb_path: m.thumb_path,
            mime_type: m.mime_type,
            file_name: m.file_name,
            file_size: m.file_size,
            status: m.status.into(),
            quoted_id: m.quoted_id,
            quoted_sender: m.quoted_sender,
            quoted_summary: m.quoted_summary,
            reactions_summary: m.reactions_summary,
            edited: m.edited,
            starred: m.starred,
            has_downloadable_media: m.has_downloadable_media,
        }
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct CommunitySubgroup {
    pub id: String,
    pub name: String,
    pub participant_count: u32,
    pub is_announcement: bool,
    pub avatar_path: Option<String>,
}

impl From<CoreSubgroup> for CommunitySubgroup {
    fn from(s: CoreSubgroup) -> Self {
        Self {
            id: s.id,
            name: s.name,
            participant_count: s.participant_count,
            is_announcement: s.is_announcement,
            avatar_path: s.avatar_path,
        }
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct CommunityItem {
    pub id: String,
    pub name: String,
    pub description: Option<String>,
    pub participant_count: u32,
    pub avatar_path: Option<String>,
    pub subgroups: Vec<CommunitySubgroup>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ChannelItem {
    pub id: String,
    pub name: String,
    pub description: Option<String>,
    pub subscriber_count: u64,
    pub avatar_path: Option<String>,
    pub muted: bool,
}

impl From<CoreChannel> for ChannelItem {
    fn from(c: CoreChannel) -> Self {
        Self {
            id: c.id,
            name: c.name,
            description: c.description,
            subscriber_count: c.subscriber_count,
            avatar_path: c.avatar_path,
            muted: c.muted,
        }
    }
}

impl From<CoreCommunity> for CommunityItem {
    fn from(c: CoreCommunity) -> Self {
        Self {
            id: c.id,
            name: c.name,
            description: c.description,
            participant_count: c.participant_count,
            avatar_path: c.avatar_path,
            subgroups: c.subgroups.into_iter().map(Into::into).collect(),
        }
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct StatusItem {
    pub id: String,
    pub sender_id: String,
    pub sender_name: String,
    pub timestamp: i64,
    pub kind: MessageKind,
    pub body: String,
    pub media_path: Option<String>,
    pub background_argb: Option<u32>,
}

impl From<CoreStatusItem> for StatusItem {
    fn from(s: CoreStatusItem) -> Self {
        Self {
            id: s.id,
            sender_id: s.sender_id,
            sender_name: s.sender_name,
            timestamp: s.timestamp,
            kind: s.kind.into(),
            body: s.body,
            media_path: s.media_path,
            background_argb: s.background_argb,
        }
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct SharedMediaItem {
    pub message_id: String,
    pub chat_id: String,
    pub kind: MessageKind,
    pub body: String,
    pub media_path: Option<String>,
    pub thumb_path: Option<String>,
    pub file_name: Option<String>,
    pub file_size: i64,
    pub timestamp: i64,
}

impl From<CoreShared> for SharedMediaItem {
    fn from(s: CoreShared) -> Self {
        Self {
            message_id: s.message_id,
            chat_id: s.chat_id,
            kind: s.kind.into(),
            body: s.body,
            media_path: s.media_path,
            thumb_path: s.thumb_path,
            file_name: s.file_name,
            file_size: s.file_size,
            timestamp: s.timestamp,
        }
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct StorageInfo {
    pub images_bytes: u64,
    pub images_count: u64,
    pub videos_bytes: u64,
    pub videos_count: u64,
    pub docs_bytes: u64,
    pub docs_count: u64,
    pub avatars_bytes: u64,
    pub thumbs_bytes: u64,
    pub total_bytes: u64,
    pub archive_path: String,
}

impl From<CoreStorageInfo> for StorageInfo {
    fn from(i: CoreStorageInfo) -> Self {
        Self {
            images_bytes: i.images_bytes,
            images_count: i.images_count,
            videos_bytes: i.videos_bytes,
            videos_count: i.videos_count,
            docs_bytes: i.docs_bytes,
            docs_count: i.docs_count,
            avatars_bytes: i.avatars_bytes,
            thumbs_bytes: i.thumbs_bytes,
            total_bytes: i.total_bytes,
            archive_path: i.archive_path,
        }
    }
}

#[derive(Clone, Debug, uniffi::Enum)]
pub enum ZapEvent {
    LinkChanged {
        state: LinkState,
    },
    SyncProgress {
        syncing: bool,
        percent: u32,
    },
    ChatsUpdated {
        chats: Vec<ChatItem>,
    },
    ArchivedChatsUpdated {
        chats: Vec<ChatItem>,
    },
    ChatUpdated {
        chat: ChatItem,
    },
    MessagesLoaded {
        chat_id: String,
        messages: Vec<MessageItem>,
        has_more: bool,
        prepend: bool,
    },
    MessageChanged {
        item: MessageItem,
    },
    StarredUpdated {
        messages: Vec<MessageItem>,
    },
    CommunitiesUpdated {
        communities: Vec<CommunityItem>,
    },
    ChannelsUpdated {
        channels: Vec<ChannelItem>,
    },
    StatusesUpdated {
        statuses: Vec<StatusItem>,
    },
    ChatSharedUpdated {
        chat_id: String,
        items: Vec<SharedMediaItem>,
    },
    BlocklistUpdated {
        ids: Vec<String>,
    },
    StorageUpdated {
        info: StorageInfo,
    },
    TypingChanged {
        chat_id: String,
        sender_name: Option<String>,
        typing: bool,
    },
    AvatarUpdated {
        chat_id: String,
        path: String,
    },
    MediaUpdated {
        chat_id: String,
        message_id: String,
        path: String,
    },
    Notice {
        text: String,
    },
}

impl From<InnerEvent> for ZapEvent {
    fn from(ev: InnerEvent) -> Self {
        match ev {
            InnerEvent::LinkChanged { state } => Self::LinkChanged {
                state: state.into(),
            },
            InnerEvent::SyncProgress { syncing, percent } => {
                Self::SyncProgress { syncing, percent }
            }
            InnerEvent::ChatsUpdated { chats } => Self::ChatsUpdated {
                chats: chats.into_iter().map(Into::into).collect(),
            },
            InnerEvent::ArchivedChatsUpdated { chats } => Self::ArchivedChatsUpdated {
                chats: chats.into_iter().map(Into::into).collect(),
            },
            InnerEvent::ChatUpdated { chat } => Self::ChatUpdated { chat: chat.into() },
            InnerEvent::MessagesLoaded {
                chat_id,
                messages,
                has_more,
                prepend,
            } => Self::MessagesLoaded {
                chat_id,
                messages: messages.into_iter().map(Into::into).collect(),
                has_more,
                prepend,
            },
            InnerEvent::MessageChanged { message } => Self::MessageChanged {
                item: message.into(),
            },
            InnerEvent::StarredUpdated { messages } => Self::StarredUpdated {
                messages: messages.into_iter().map(Into::into).collect(),
            },
            InnerEvent::CommunitiesUpdated { communities } => Self::CommunitiesUpdated {
                communities: communities.into_iter().map(Into::into).collect(),
            },
            InnerEvent::ChannelsUpdated { channels } => Self::ChannelsUpdated {
                channels: channels.into_iter().map(Into::into).collect(),
            },
            InnerEvent::StatusesUpdated { statuses } => Self::StatusesUpdated {
                statuses: statuses.into_iter().map(Into::into).collect(),
            },
            InnerEvent::ChatSharedUpdated { chat_id, items } => Self::ChatSharedUpdated {
                chat_id,
                items: items.into_iter().map(Into::into).collect(),
            },
            InnerEvent::BlocklistUpdated { ids } => Self::BlocklistUpdated { ids },
            InnerEvent::StorageUpdated { info } => Self::StorageUpdated { info: info.into() },
            InnerEvent::TypingChanged {
                chat_id,
                sender_name,
                typing,
            } => Self::TypingChanged {
                chat_id,
                sender_name,
                typing,
            },
            InnerEvent::AvatarUpdated { chat_id, path } => Self::AvatarUpdated { chat_id, path },
            InnerEvent::MediaUpdated {
                chat_id,
                message_id,
                path,
            } => Self::MediaUpdated {
                chat_id,
                message_id,
                path,
            },
            InnerEvent::Notice { text } => Self::Notice { text },
        }
    }
}

#[uniffi::export(callback_interface)]
pub trait ZapEventListener: Send + Sync + 'static {
    fn on_event(&self, event: ZapEvent);
}

#[derive(uniffi::Object)]
pub struct ZapFastBridge {
    engine: Mutex<Option<ZapFastEngine>>,
}

#[uniffi::export]
impl ZapFastBridge {
    #[uniffi::constructor]
    pub fn new(
        data_dir: String,
        cache_dir: String,
        listener: Box<dyn ZapEventListener>,
    ) -> Result<Arc<Self>, ZapError> {
        #[cfg(target_os = "android")]
        android_logger::init_once(
            android_logger::Config::default()
                .with_max_level(log::LevelFilter::Info)
                .with_tag("ZapFastRust"),
        );

        let callback: Arc<dyn Fn(InnerEvent) + Send + Sync + 'static> =
            Arc::new(move |ev: InnerEvent| {
                listener.on_event(ev.into());
            });

        let engine =
            ZapFastEngine::start(PathBuf::from(data_dir), PathBuf::from(cache_dir), callback)?;
        Ok(Arc::new(Self {
            engine: Mutex::new(Some(engine)),
        }))
    }

    pub fn load_chats(&self, query: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.load_chats(query))
    }

    pub fn load_messages(
        &self,
        chat_id: String,
        before_timestamp: Option<i64>,
    ) -> Result<(), ZapError> {
        self.with_engine(|e| e.load_messages(chat_id, before_timestamp))
    }

    pub fn fetch_older_from_phone(&self, chat_id: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.fetch_older_from_phone(chat_id))
    }

    pub fn search_messages(&self, query: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.search_messages(query))
    }

    pub fn request_pair_code(&self, phone_number: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.request_pair_code(phone_number))
    }

    pub fn relink(&self) -> Result<(), ZapError> {
        self.with_engine(|e| e.relink())
    }

    pub fn unlink(&self) -> Result<(), ZapError> {
        self.with_engine(|e| e.unlink())
    }

    pub fn send_text(
        &self,
        chat_id: String,
        text: String,
        quoted_id: Option<String>,
    ) -> Result<(), ZapError> {
        self.with_engine(|e| e.send_text(chat_id, text, quoted_id))
    }

    pub fn send_image_file(
        &self,
        chat_id: String,
        path: String,
        caption: Option<String>,
        quoted_id: Option<String>,
    ) -> Result<(), ZapError> {
        self.with_engine(|e| e.send_image_file(chat_id, path, caption, quoted_id))
    }

    pub fn send_document_file(
        &self,
        chat_id: String,
        path: String,
        file_name: Option<String>,
        caption: Option<String>,
        quoted_id: Option<String>,
    ) -> Result<(), ZapError> {
        self.with_engine(|e| e.send_document_file(chat_id, path, file_name, caption, quoted_id))
    }

    pub fn edit_text(
        &self,
        chat_id: String,
        message_id: String,
        new_text: String,
    ) -> Result<(), ZapError> {
        self.with_engine(|e| e.edit_text(chat_id, message_id, new_text))
    }

    pub fn delete_for_everyone(&self, chat_id: String, message_id: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.delete_for_everyone(chat_id, message_id))
    }

    pub fn send_reaction(
        &self,
        chat_id: String,
        message_id: String,
        emoji: String,
    ) -> Result<(), ZapError> {
        self.with_engine(|e| e.send_reaction(chat_id, message_id, emoji))
    }

    pub fn mark_read(&self, chat_id: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.mark_read(chat_id))
    }

    pub fn set_typing(&self, chat_id: String, typing: bool) -> Result<(), ZapError> {
        self.with_engine(|e| e.set_typing(chat_id, typing))
    }

    pub fn download_media(&self, chat_id: String, message_id: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.download_media(chat_id, message_id))
    }

    pub fn fetch_avatar(&self, chat_id: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.fetch_avatar(chat_id))
    }

    pub fn fetch_full_avatar(&self, chat_id: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.fetch_full_avatar(chat_id))
    }

    pub fn load_archived_chats(&self) -> Result<(), ZapError> {
        self.with_engine(|e| e.load_archived_chats())
    }

    pub fn load_starred(&self) -> Result<(), ZapError> {
        self.with_engine(|e| e.load_starred())
    }

    pub fn load_communities(&self) -> Result<(), ZapError> {
        self.with_engine(|e| e.load_communities())
    }

    pub fn refresh_communities(&self) -> Result<(), ZapError> {
        self.with_engine(|e| e.refresh_communities())
    }

    pub fn load_channels(&self) -> Result<(), ZapError> {
        self.with_engine(|e| e.load_channels())
    }

    pub fn refresh_channels(&self) -> Result<(), ZapError> {
        self.with_engine(|e| e.refresh_channels())
    }

    pub fn fetch_channel_messages(&self, channel_id: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.fetch_channel_messages(channel_id))
    }

    pub fn load_statuses(&self) -> Result<(), ZapError> {
        self.with_engine(|e| e.load_statuses())
    }

    pub fn load_chat_shared(&self, chat_id: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.load_chat_shared(chat_id))
    }

    pub fn load_storage_info(&self) -> Result<(), ZapError> {
        self.with_engine(|e| e.load_storage_info())
    }

    pub fn clear_cache(&self) -> Result<(), ZapError> {
        self.with_engine(|e| e.clear_cache())
    }

    pub fn set_pinned(&self, chat_id: String, pinned: bool) -> Result<(), ZapError> {
        self.with_engine(|e| e.set_pinned(chat_id, pinned))
    }

    pub fn set_archived(&self, chat_id: String, archived: bool) -> Result<(), ZapError> {
        self.with_engine(|e| e.set_archived(chat_id, archived))
    }

    pub fn set_muted(&self, chat_id: String, muted: bool) -> Result<(), ZapError> {
        self.with_engine(|e| e.set_muted(chat_id, muted))
    }

    pub fn rename_chat(&self, chat_id: String, name: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.rename_chat(chat_id, name))
    }

    pub fn set_starred(
        &self,
        chat_id: String,
        message_id: String,
        starred: bool,
    ) -> Result<(), ZapError> {
        self.with_engine(|e| e.set_starred(chat_id, message_id, starred))
    }

    pub fn fetch_blocklist(&self) -> Result<(), ZapError> {
        self.with_engine(|e| e.fetch_blocklist())
    }

    pub fn set_blocked(&self, chat_id: String, blocked: bool) -> Result<(), ZapError> {
        self.with_engine(|e| e.set_blocked(chat_id, blocked))
    }

    pub fn leave_group(&self, chat_id: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.leave_group(chat_id))
    }

    pub fn delete_chat(&self, chat_id: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.delete_chat(chat_id))
    }

    pub fn exit_and_delete_group(&self, chat_id: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.exit_and_delete_group(chat_id))
    }

    pub fn unfollow_channel(&self, channel_id: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.unfollow_channel(channel_id))
    }

    pub fn delete_channel(&self, channel_id: String) -> Result<(), ZapError> {
        self.with_engine(|e| e.delete_channel(channel_id))
    }

    pub fn set_auto_download_photos(&self, enabled: bool) -> Result<(), ZapError> {
        self.with_engine(|e| e.set_auto_download_photos(enabled))
    }

    pub fn set_send_read_receipts(&self, enabled: bool) -> Result<(), ZapError> {
        self.with_engine(|e| e.set_send_read_receipts(enabled))
    }

    pub fn set_send_typing(&self, enabled: bool) -> Result<(), ZapError> {
        self.with_engine(|e| e.set_send_typing(enabled))
    }

    pub fn set_keep_archived(&self, enabled: bool) -> Result<(), ZapError> {
        self.with_engine(|e| e.set_keep_archived(enabled))
    }

    pub fn shutdown(&self) {
        if let Ok(mut guard) = self.engine.lock()
            && let Some(mut engine) = guard.take()
        {
            engine.shutdown();
        }
    }
}

impl ZapFastBridge {
    fn with_engine<F>(&self, f: F) -> Result<(), ZapError>
    where
        F: FnOnce(&ZapFastEngine) -> Result<(), CoreError>,
    {
        let guard = self.engine.lock().map_err(|_| ZapError::Stopped)?;
        let Some(engine) = guard.as_ref() else {
            return Err(ZapError::Stopped);
        };
        f(engine).map_err(Into::into)
    }
}
