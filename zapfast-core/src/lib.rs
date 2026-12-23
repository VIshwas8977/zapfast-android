//! Lightweight headless WhatsApp core for Android tablets, inspired by crmne/zapfast.

pub mod archive;
pub mod model;
pub mod transport;
pub mod worker;

pub use model::{
    ChannelItem, ChatSummary, CommunityItem, CommunitySubgroupItem, CoreError, CoreEvent,
    DeliveryStatus, LinkState, MessageKind, MessageRow, SharedMediaItem, StatusItem, StorageInfo,
};
pub use worker::ZapFastEngine;
