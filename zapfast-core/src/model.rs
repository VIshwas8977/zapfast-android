use serde::{Deserialize, Serialize};
use thiserror::Error;

#[derive(Debug, Error)]
pub enum CoreError {
    #[error("storage error: {detail}")]
    Storage { detail: String },
    #[error("protocol error: {detail}")]
    Protocol { detail: String },
    #[error("invalid argument: {detail}")]
    InvalidInput { detail: String },
    #[error("not connected to WhatsApp")]
    NotConnected,
    #[error("engine is stopped")]
    Stopped,
}

#[derive(Clone, Debug, PartialEq, Eq)]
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

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[repr(i32)]
pub enum DeliveryStatus {
    Pending = 0,
    Sent = 1,
    Delivered = 2,
    Read = 3,
    Played = 4,
    Failed = 5,
}

impl DeliveryStatus {
    pub fn from_i32(value: i32) -> Self {
        match value {
            1 => Self::Sent,
            2 => Self::Delivered,
            3 => Self::Read,
            4 => Self::Played,
            5 => Self::Failed,
            _ => Self::Pending,
        }
    }

    pub fn max(self, other: Self) -> Self {
        if (self as i32) == 5 || (other as i32) == 5 {
            return if (other as i32) > 0 && (other as i32) != 5 {
                other
            } else {
                self
            };
        }
        if (other as i32) > (self as i32) {
            other
        } else {
            self
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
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

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct ReactionEntry {
    pub sender: String,
    pub emoji: String,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct ChatSummary {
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

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct MessageRow {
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

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct CommunitySubgroupItem {
    pub id: String,
    pub name: String,
    pub participant_count: u32,
    pub is_announcement: bool,
    pub avatar_path: Option<String>,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct CommunityItem {
    pub id: String,
    pub name: String,
    pub description: Option<String>,
    pub participant_count: u32,
    pub avatar_path: Option<String>,
    pub subgroups: Vec<CommunitySubgroupItem>,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct ChannelItem {
    pub id: String,
    pub name: String,
    pub description: Option<String>,
    pub subscriber_count: u64,
    pub avatar_path: Option<String>,
    pub muted: bool,
}

#[derive(Clone, Debug, PartialEq, Eq)]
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

#[derive(Clone, Debug, PartialEq, Eq)]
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

#[derive(Clone, Debug, Default, PartialEq, Eq)]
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

#[derive(Clone, Debug)]
pub enum CoreEvent {
    LinkChanged {
        state: LinkState,
    },
    SyncProgress {
        syncing: bool,
        percent: u32,
    },
    ChatsUpdated {
        chats: Vec<ChatSummary>,
    },
    ArchivedChatsUpdated {
        chats: Vec<ChatSummary>,
    },
    ChatUpdated {
        chat: ChatSummary,
    },
    MessagesLoaded {
        chat_id: String,
        messages: Vec<MessageRow>,
        has_more: bool,
        prepend: bool,
    },
    MessageChanged {
        message: MessageRow,
    },
    StarredUpdated {
        messages: Vec<MessageRow>,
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

pub fn format_reactions(reactions: &[ReactionEntry]) -> String {
    if reactions.is_empty() {
        return String::new();
    }
    let mut counts: Vec<(&str, usize)> = Vec::new();
    for entry in reactions {
        if entry.emoji.is_empty() {
            continue;
        }
        if let Some((_, count)) = counts.iter_mut().find(|(emoji, _)| *emoji == entry.emoji) {
            *count += 1;
        } else {
            counts.push((entry.emoji.as_str(), 1));
        }
    }
    counts
        .into_iter()
        .map(|(emoji, count)| {
            if count > 1 {
                format!("{emoji} {count}")
            } else {
                emoji.to_owned()
            }
        })
        .collect::<Vec<_>>()
        .join(" ")
}

pub fn kind_to_str(kind: MessageKind) -> &'static str {
    match kind {
        MessageKind::Text => "text",
        MessageKind::Image => "image",
        MessageKind::Video => "video",
        MessageKind::Audio => "audio",
        MessageKind::Document => "document",
        MessageKind::Sticker => "sticker",
        MessageKind::Location => "location",
        MessageKind::Revoked => "revoked",
        MessageKind::Unsupported => "unsupported",
    }
}

pub fn kind_from_str(value: &str) -> MessageKind {
    match value {
        "text" => MessageKind::Text,
        "image" => MessageKind::Image,
        "video" => MessageKind::Video,
        "audio" => MessageKind::Audio,
        "document" => MessageKind::Document,
        "sticker" => MessageKind::Sticker,
        "location" => MessageKind::Location,
        "revoked" => MessageKind::Revoked,
        _ => MessageKind::Unsupported,
    }
}

pub fn preview_for(kind: MessageKind, body: &str, file_name: Option<&str>) -> String {
    match kind {
        MessageKind::Text => body.replace('\n', " "),
        MessageKind::Image => {
            if body.is_empty() {
                "Photo".to_owned()
            } else {
                format!("Photo: {}", body.replace('\n', " "))
            }
        }
        MessageKind::Video => {
            if body.is_empty() {
                "Video".to_owned()
            } else {
                format!("Video: {}", body.replace('\n', " "))
            }
        }
        MessageKind::Audio => "Voice / audio".to_owned(),
        MessageKind::Document => file_name
            .filter(|name| !name.is_empty())
            .map(|name| format!("File: {name}"))
            .unwrap_or_else(|| "Document".to_owned()),
        MessageKind::Sticker => "Sticker".to_owned(),
        MessageKind::Location => "Location".to_owned(),
        MessageKind::Revoked => "Message deleted".to_owned(),
        MessageKind::Unsupported => "Unsupported message".to_owned(),
    }
}
