//! Lightweight headless WhatsApp core for Android tablets, inspired by crmne/zapfast.

pub mod archive;
pub mod model;
pub mod transport;
pub mod worker;

pub use model::{
    ChatSummary, CoreError, CoreEvent, DeliveryStatus, LinkState, MessageKind, MessageRow,
};
pub use worker::ZapFastEngine;
