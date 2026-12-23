//! Memory-lean SQLite archive tuned for low-RAM Android tablets.
//!
//! Inspired by crmne/zapfast's archive design: batched writes during history
//! sync, LID-to-PN canonicalization, indexed time pagination, and raw protobuf
//! retention for lazy downloads and replies.

use std::collections::HashMap;
use std::path::{Path, PathBuf};

use anyhow::{Context, Result};
use rusqlite::{Connection, OptionalExtension, params};

use crate::model::{
    ChatSummary, DeliveryStatus, MessageKind, MessageRow, ReactionEntry, format_reactions,
    kind_from_str, kind_to_str, preview_for,
};

const SCHEMA: &str = "
CREATE TABLE IF NOT EXISTS chats (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL DEFAULT '',
    is_group INTEGER NOT NULL DEFAULT 0,
    last_activity INTEGER NOT NULL DEFAULT 0,
    unread INTEGER NOT NULL DEFAULT 0,
    archived INTEGER NOT NULL DEFAULT 0,
    pinned INTEGER NOT NULL DEFAULT 0,
    last_preview TEXT NOT NULL DEFAULT '',
    last_from_me INTEGER NOT NULL DEFAULT 0,
    last_status INTEGER NOT NULL DEFAULT 0,
    avatar_path TEXT
);
CREATE INDEX IF NOT EXISTS chats_sort ON chats (archived, pinned DESC, last_activity DESC);

CREATE TABLE IF NOT EXISTS messages (
    chat_id TEXT NOT NULL,
    id TEXT NOT NULL,
    sender_id TEXT NOT NULL,
    sender_name TEXT,
    from_me INTEGER NOT NULL DEFAULT 0,
    timestamp INTEGER NOT NULL DEFAULT 0,
    kind TEXT NOT NULL DEFAULT 'text',
    body TEXT NOT NULL DEFAULT '',
    media_path TEXT,
    mime_type TEXT,
    file_name TEXT,
    file_size INTEGER NOT NULL DEFAULT 0,
    status INTEGER NOT NULL DEFAULT 0,
    quoted_id TEXT,
    quoted_sender TEXT,
    quoted_summary TEXT,
    reactions TEXT NOT NULL DEFAULT '[]',
    edited INTEGER NOT NULL DEFAULT 0,
    raw BLOB,
    PRIMARY KEY (chat_id, id)
);
CREATE INDEX IF NOT EXISTS messages_by_time ON messages (chat_id, timestamp DESC, id DESC);

CREATE TABLE IF NOT EXISTS contacts (
    id TEXT PRIMARY KEY,
    full_name TEXT,
    push_name TEXT
);

CREATE TABLE IF NOT EXISTS lids (
    lid TEXT PRIMARY KEY,
    pn TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS meta (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
);
";

pub struct Archive {
    conn: Connection,
    in_batch: bool,
    lid_cache: HashMap<String, String>,
    avatar_dir: PathBuf,
}

pub struct StoredMessage<'a> {
    pub id: &'a str,
    pub chat_id: &'a str,
    pub sender_id: &'a str,
    pub sender_name: Option<&'a str>,
    pub from_me: bool,
    pub timestamp: i64,
    pub kind: MessageKind,
    pub body: &'a str,
    pub media_path: Option<&'a str>,
    pub thumb_path: Option<&'a str>,
    pub mime_type: Option<&'a str>,
    pub file_name: Option<&'a str>,
    pub file_size: i64,
    pub status: DeliveryStatus,
    pub quoted_id: Option<&'a str>,
    pub quoted_sender: Option<&'a str>,
    pub quoted_summary: Option<&'a str>,
    pub raw: Option<&'a [u8]>,
}

impl Archive {
    pub fn open(path: &Path, avatar_dir: PathBuf) -> Result<Self> {
        if let Some(parent) = path.parent() {
            std::fs::create_dir_all(parent)?;
        }
        std::fs::create_dir_all(&avatar_dir)?;
        let conn = Connection::open(path).context("open archive db")?;
        conn.busy_timeout(std::time::Duration::from_secs(5))?;
        // Tuned for low-RAM tablet flash storage: fast WAL, ~8 MiB page cache cap.
        conn.execute_batch(
            "PRAGMA journal_mode = WAL;
             PRAGMA synchronous = NORMAL;
             PRAGMA temp_store = MEMORY;
             PRAGMA cache_size = -8192;
             PRAGMA foreign_keys = OFF;",
        )?;
        conn.execute_batch(SCHEMA)?;
        // Additive migration for inline photo/video preview thumbnails.
        let _ = conn.execute("ALTER TABLE messages ADD COLUMN thumb_path TEXT", []);

        let mut lid_cache = HashMap::new();
        {
            let mut stmt = conn.prepare("SELECT lid, pn FROM lids")?;
            let rows = stmt.query_map([], |row| {
                Ok((row.get::<_, String>(0)?, row.get::<_, String>(1)?))
            })?;
            for row in rows.flatten() {
                lid_cache.insert(row.0, row.1);
            }
        }

        // Keep contact names synchronized across previously ingested chats.
        if let Ok(mut stmt) = conn.prepare(
            "SELECT id, COALESCE(NULLIF(full_name, ''), NULLIF(push_name, '')) FROM contacts",
        ) {
            let entries: Vec<(String, String)> = stmt
                .query_map([], |row| {
                    Ok((row.get::<_, String>(0)?, row.get::<_, Option<String>>(1)?))
                })
                .ok()
                .into_iter()
                .flatten()
                .flatten()
                .filter_map(|(id, best)| Some((id, best?)))
                .collect();
            drop(stmt);
            for (id, best) in entries {
                let fallback = short_jid(&id);
                let _ = conn.execute(
                    "UPDATE chats SET name = ?2
                     WHERE id = ?1 AND (name = '' OR name = ?1 OR name = ?3 OR name LIKE '+%')",
                    params![id, best, fallback],
                );
            }
        }

        Ok(Self {
            conn,
            in_batch: false,
            lid_cache,
            avatar_dir,
        })
    }

    pub fn begin_batch(&mut self) -> Result<()> {
        if !self.in_batch {
            self.conn.execute_batch("BEGIN IMMEDIATE;")?;
            self.in_batch = true;
        }
        Ok(())
    }

    pub fn commit_batch(&mut self) -> Result<()> {
        if self.in_batch {
            self.conn.execute_batch("COMMIT;")?;
            self.in_batch = false;
        }
        Ok(())
    }

    pub fn rollback_batch(&mut self) {
        if self.in_batch {
            let _ = self.conn.execute_batch("ROLLBACK;");
            self.in_batch = false;
        }
    }

    pub fn set_meta(&self, key: &str, value: &str) -> Result<()> {
        self.conn.execute(
            "INSERT INTO meta (key, value) VALUES (?1, ?2)
             ON CONFLICT(key) DO UPDATE SET value = excluded.value",
            params![key, value],
        )?;
        Ok(())
    }

    pub fn meta(&self, key: &str) -> Option<String> {
        self.conn
            .query_row("SELECT value FROM meta WHERE key = ?1", [key], |row| {
                row.get(0)
            })
            .optional()
            .ok()
            .flatten()
    }

    pub fn map_lid(&mut self, lid: &str, pn: &str) -> Result<()> {
        let lid = strip_device(lid);
        let pn = strip_device(pn);
        if lid.is_empty() || pn.is_empty() || !lid.ends_with("@lid") || pn.ends_with("@lid") {
            return Ok(());
        }
        if self.lid_cache.get(&lid).map(String::as_str) == Some(pn.as_str()) {
            return Ok(());
        }
        self.lid_cache.insert(lid.clone(), pn.clone());
        self.conn.execute(
            "INSERT INTO lids (lid, pn) VALUES (?1, ?2)
             ON CONFLICT(lid) DO UPDATE SET pn = excluded.pn",
            params![lid, pn],
        )?;
        Ok(())
    }

    pub fn canonical(&self, jid: &str) -> String {
        let clean = strip_device(jid);
        if let Some(pn) = self.lid_cache.get(&clean) {
            return pn.clone();
        }
        clean
    }

    pub fn upsert_contact(&self, id: &str, full_name: Option<&str>, push_name: Option<&str>) -> Result<()> {
        let id = self.canonical(id);
        if id.is_empty() {
            return Ok(());
        }
        self.conn.execute(
            "INSERT INTO contacts (id, full_name, push_name) VALUES (?1, ?2, ?3)
             ON CONFLICT(id) DO UPDATE SET
               full_name = COALESCE(NULLIF(excluded.full_name, ''), contacts.full_name),
               push_name = COALESCE(NULLIF(excluded.push_name, ''), contacts.push_name)",
            params![id, full_name, push_name],
        )?;
        if let Some(best) = full_name
            .filter(|s| !s.trim().is_empty())
            .or_else(|| push_name.filter(|s| !s.trim().is_empty()))
        {
            let fallback = short_jid(&id);
            let _ = self.conn.execute(
                "UPDATE chats SET name = ?2
                 WHERE id = ?1 AND (name = '' OR name = ?1 OR name = ?3 OR name LIKE '+%' OR name = 'Group')",
                params![id, best, fallback],
            );
        }
        Ok(())
    }

    pub fn display_name(&self, id: &str) -> String {
        let id = self.canonical(id);
        if let Ok(Some((full, push))) = self
            .conn
            .query_row(
                "SELECT full_name, push_name FROM contacts WHERE id = ?1",
                [&id],
                |row| Ok((row.get::<_, Option<String>>(0)?, row.get::<_, Option<String>>(1)?)),
            )
            .optional()
        {
            if let Some(name) = full.filter(|s| !s.trim().is_empty()) {
                return name;
            }
            if let Some(name) = push.filter(|s| !s.trim().is_empty()) {
                return name;
            }
        }
        short_jid(&id)
    }

    pub fn ensure_chat(&self, id: &str, name: Option<&str>, is_group: bool) -> Result<()> {
        let id = self.canonical(id);
        let fallback_name = name
            .filter(|s| !s.trim().is_empty())
            .map(str::to_owned)
            .unwrap_or_else(|| {
                if is_group {
                    "Group".to_owned()
                } else {
                    self.display_name(&id)
                }
            });
        self.conn.execute(
            "INSERT INTO chats (id, name, is_group) VALUES (?1, ?2, ?3)
             ON CONFLICT(id) DO UPDATE SET
               name = CASE
                   WHEN ?4 IS NOT NULL AND ?4 <> '' THEN ?4
                   WHEN chats.name = '' THEN excluded.name
                   ELSE chats.name
               END,
               is_group = MAX(chats.is_group, excluded.is_group)",
            params![id, fallback_name, is_group as i64, name],
        )?;
        Ok(())
    }

    pub fn store_message(&self, msg: &StoredMessage<'_>, bump_unread: bool) -> Result<bool> {
        let is_group = msg.chat_id.ends_with("@g.us");
        self.ensure_chat(msg.chat_id, None, is_group)?;
        let changed = self.conn.execute(
            "INSERT INTO messages (
                chat_id, id, sender_id, sender_name, from_me, timestamp,
                kind, body, media_path, thumb_path, mime_type, file_name, file_size,
                status, quoted_id, quoted_sender, quoted_summary, raw
             ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13, ?14, ?15, ?16, ?17, ?18)
             ON CONFLICT(chat_id, id) DO UPDATE SET
                status = CASE
                    WHEN excluded.status = 5 AND messages.status > 0 THEN messages.status
                    WHEN excluded.status > messages.status THEN excluded.status
                    ELSE messages.status
                END,
                media_path = COALESCE(messages.media_path, excluded.media_path),
                thumb_path = COALESCE(messages.thumb_path, excluded.thumb_path),
                raw = COALESCE(messages.raw, excluded.raw)",
            params![
                msg.chat_id,
                msg.id,
                msg.sender_id,
                msg.sender_name,
                msg.from_me as i64,
                msg.timestamp,
                kind_to_str(msg.kind),
                msg.body,
                msg.media_path,
                msg.thumb_path,
                msg.mime_type,
                msg.file_name,
                msg.file_size,
                msg.status as i32,
                msg.quoted_id,
                msg.quoted_sender,
                msg.quoted_summary,
                msg.raw,
            ],
        )?;

        let preview = preview_for(msg.kind, msg.body, msg.file_name);
        let unread_delta = if bump_unread && !msg.from_me { 1 } else { 0 };
        self.conn.execute(
            "UPDATE chats SET
                last_preview = CASE WHEN ?2 >= last_activity THEN ?3 ELSE last_preview END,
                last_from_me = CASE WHEN ?2 >= last_activity THEN ?4 ELSE last_from_me END,
                last_status = CASE WHEN ?2 >= last_activity THEN ?5 ELSE last_status END,
                last_activity = MAX(last_activity, ?2),
                unread = unread + ?6
             WHERE id = ?1",
            params![
                msg.chat_id,
                msg.timestamp,
                preview,
                msg.from_me as i64,
                msg.status as i32,
                unread_delta,
            ],
        )?;
        Ok(changed > 0)
    }

    pub fn update_status(&self, chat_id: &str, msg_id: &str, status: DeliveryStatus) -> Result<bool> {
        let updated = self.conn.execute(
            "UPDATE messages SET status = ?3
             WHERE chat_id = ?1 AND id = ?2 AND (status < ?3 OR (?3 = 5 AND status = 0))",
            params![chat_id, msg_id, status as i32],
        )?;
        if updated > 0 {
            let _ = self.conn.execute(
                "UPDATE chats SET last_status = ?2 WHERE id = ?1 AND last_from_me = 1",
                params![chat_id, status as i32],
            );
        }
        Ok(updated > 0)
    }

    pub fn update_body(&self, chat_id: &str, msg_id: &str, body: &str, edited: bool) -> Result<bool> {
        let updated = self.conn.execute(
            "UPDATE messages SET body = ?3, edited = ?4 WHERE chat_id = ?1 AND id = ?2",
            params![chat_id, msg_id, body, edited as i64],
        )?;
        Ok(updated > 0)
    }

    pub fn revoke_message(&self, chat_id: &str, msg_id: &str) -> Result<bool> {
        let updated = self.conn.execute(
            "UPDATE messages SET kind = 'revoked', body = '', media_path = NULL, raw = NULL
             WHERE chat_id = ?1 AND id = ?2",
            params![chat_id, msg_id],
        )?;
        Ok(updated > 0)
    }

    pub fn set_reaction(&self, chat_id: &str, msg_id: &str, sender: &str, emoji: &str) -> Result<bool> {
        let existing: Option<String> = self
            .conn
            .query_row(
                "SELECT reactions FROM messages WHERE chat_id = ?1 AND id = ?2",
                params![chat_id, msg_id],
                |row| row.get(0),
            )
            .optional()?;
        let Some(json) = existing else {
            return Ok(false);
        };
        let mut entries: Vec<ReactionEntry> = serde_json::from_str(&json).unwrap_or_default();
        entries.retain(|item| item.sender != sender);
        if !emoji.is_empty() {
            entries.push(ReactionEntry {
                sender: sender.to_owned(),
                emoji: emoji.to_owned(),
            });
        }
        let encoded = serde_json::to_string(&entries).unwrap_or_else(|_| "[]".to_owned());
        self.conn.execute(
            "UPDATE messages SET reactions = ?3 WHERE chat_id = ?1 AND id = ?2",
            params![chat_id, msg_id, encoded],
        )?;
        Ok(true)
    }

    pub fn set_media_path(&self, chat_id: &str, msg_id: &str, path: &str) -> Result<()> {
        self.conn.execute(
            "UPDATE messages SET media_path = ?3 WHERE chat_id = ?1 AND id = ?2",
            params![chat_id, msg_id, path],
        )?;
        Ok(())
    }

    pub fn set_thumb_path(&self, chat_id: &str, msg_id: &str, path: &str) -> Result<()> {
        self.conn.execute(
            "UPDATE messages SET thumb_path = ?3 WHERE chat_id = ?1 AND id = ?2",
            params![chat_id, msg_id, path],
        )?;
        Ok(())
    }

    pub fn media_missing_thumbs(&self, limit: usize) -> Vec<(String, String, Vec<u8>)> {
        let Ok(mut stmt) = self.conn.prepare(
            "SELECT chat_id, id, raw FROM messages
             WHERE thumb_path IS NULL AND raw IS NOT NULL AND kind IN ('image', 'video')
             ORDER BY timestamp DESC LIMIT ?1",
        ) else {
            return Vec::new();
        };
        stmt.query_map(params![limit as i64], |row| {
            Ok((
                row.get::<_, String>(0)?,
                row.get::<_, String>(1)?,
                row.get::<_, Vec<u8>>(2)?,
            ))
        })
        .ok()
        .into_iter()
        .flatten()
        .flatten()
        .collect()
    }

    pub fn lids_for_pn(&self, pn: &str) -> Vec<String> {
        self.lid_cache
            .iter()
            .filter_map(|(lid, mapped_pn)| (mapped_pn == pn).then(|| lid.clone()))
            .collect()
    }

    pub fn chats_missing_avatars(&self, limit: usize) -> Vec<String> {
        let Ok(mut stmt) = self.conn.prepare(
            "SELECT id FROM chats
             WHERE archived = 0 AND (avatar_path IS NULL OR avatar_path = '')
             ORDER BY pinned DESC, last_activity DESC
             LIMIT ?1",
        ) else {
            return Vec::new();
        };
        stmt.query_map(params![limit as i64], |row| row.get::<_, String>(0))
            .ok()
            .into_iter()
            .flatten()
            .flatten()
            .collect()
    }

    pub fn set_avatar_path(&self, chat_id: &str, path: &str) -> Result<()> {
        self.conn.execute(
            "UPDATE chats SET avatar_path = ?2 WHERE id = ?1",
            params![chat_id, path],
        )?;
        Ok(())
    }

    pub fn avatar_file_for(&self, chat_id: &str) -> PathBuf {
        let mut safe = String::with_capacity(chat_id.len());
        for ch in chat_id.chars() {
            if ch.is_ascii_alphanumeric() || ch == '-' || ch == '_' {
                safe.push(ch);
            } else {
                safe.push('_');
            }
        }
        self.avatar_dir.join(format!("{safe}.jpg"))
    }

    pub fn mark_chat_read(&self, chat_id: &str) -> Result<Vec<(String, String)>> {
        let unread: i64 = self
            .conn
            .query_row(
                "SELECT unread FROM chats WHERE id = ?1",
                [chat_id],
                |row| row.get(0),
            )
            .optional()?
            .unwrap_or(0);
        let limit = unread.clamp(0, 50);
        let mut ids = Vec::new();
        if limit > 0 {
            let mut stmt = self.conn.prepare(
                "SELECT id, sender_id FROM messages
                 WHERE chat_id = ?1 AND from_me = 0
                 ORDER BY timestamp DESC LIMIT ?2",
            )?;
            let rows = stmt.query_map(params![chat_id, limit], |row| {
                Ok((row.get::<_, String>(0)?, row.get::<_, String>(1)?))
            })?;
            for row in rows.flatten() {
                ids.push(row);
            }
        }
        self.conn
            .execute("UPDATE chats SET unread = 0 WHERE id = ?1", [chat_id])?;
        Ok(ids)
    }

    pub fn raw_message(&self, chat_id: &str, msg_id: &str) -> Option<Vec<u8>> {
        self.conn
            .query_row(
                "SELECT raw FROM messages WHERE chat_id = ?1 AND id = ?2",
                params![chat_id, msg_id],
                |row| row.get::<_, Option<Vec<u8>>>(0),
            )
            .optional()
            .ok()
            .flatten()
            .flatten()
    }

    pub fn message(&self, chat_id: &str, msg_id: &str) -> Option<MessageRow> {
        self.conn
            .query_row(
                "SELECT id, chat_id, sender_id, sender_name, from_me, timestamp,
                        kind, body, media_path, thumb_path, mime_type, file_name, file_size,
                        status, quoted_id, quoted_sender, quoted_summary, reactions,
                        edited, raw IS NOT NULL
                 FROM messages WHERE chat_id = ?1 AND id = ?2",
                params![chat_id, msg_id],
                row_to_message,
            )
            .optional()
            .ok()
            .flatten()
    }

    pub fn chat(&self, chat_id: &str) -> Option<ChatSummary> {
        self.conn
            .query_row(
                "SELECT id, name, is_group, last_activity, unread, archived, pinned,
                        last_preview, last_from_me, last_status, avatar_path
                 FROM chats WHERE id = ?1",
                [chat_id],
                row_to_chat,
            )
            .optional()
            .ok()
            .flatten()
    }

    pub fn list_chats(&self, query: &str, limit: usize) -> Vec<ChatSummary> {
        let q = query.trim().to_lowercase();
        let mut results = Vec::new();
        let sql = if q.is_empty() {
            "SELECT id, name, is_group, last_activity, unread, archived, pinned,
                    last_preview, last_from_me, last_status, avatar_path
             FROM chats
             WHERE archived = 0
             ORDER BY pinned DESC, last_activity DESC
             LIMIT ?1"
        } else {
            "SELECT id, name, is_group, last_activity, unread, archived, pinned,
                    last_preview, last_from_me, last_status, avatar_path
             FROM chats
             WHERE lower(name) LIKE ?2 OR lower(last_preview) LIKE ?2 OR lower(id) LIKE ?2
             ORDER BY pinned DESC, last_activity DESC
             LIMIT ?1"
        };
        let Ok(mut stmt) = self.conn.prepare(sql) else {
            return results;
        };
        let pattern = format!("%{q}%");
        let mapped = if q.is_empty() {
            stmt.query_map(params![limit as i64], row_to_chat)
        } else {
            stmt.query_map(params![limit as i64, pattern], row_to_chat)
        };
        if let Ok(rows) = mapped {
            for row in rows.flatten() {
                results.push(row);
            }
        }
        results
    }

    pub fn load_messages(
        &self,
        chat_id: &str,
        before_timestamp: Option<i64>,
        limit: usize,
    ) -> (Vec<MessageRow>, bool) {
        let fetch = limit.saturating_add(1) as i64;
        let sql = if before_timestamp.is_some() {
            "SELECT id, chat_id, sender_id, sender_name, from_me, timestamp,
                    kind, body, media_path, thumb_path, mime_type, file_name, file_size,
                    status, quoted_id, quoted_sender, quoted_summary, reactions,
                    edited, raw IS NOT NULL
             FROM messages
             WHERE chat_id = ?1 AND timestamp < ?2
             ORDER BY timestamp DESC, id DESC
             LIMIT ?3"
        } else {
            "SELECT id, chat_id, sender_id, sender_name, from_me, timestamp,
                    kind, body, media_path, thumb_path, mime_type, file_name, file_size,
                    status, quoted_id, quoted_sender, quoted_summary, reactions,
                    edited, raw IS NOT NULL
             FROM messages
             WHERE chat_id = ?1
             ORDER BY timestamp DESC, id DESC
             LIMIT ?2"
        };
        let Ok(mut stmt) = self.conn.prepare(sql) else {
            return (Vec::new(), false);
        };
        let mut rows = Vec::new();
        let iter = if let Some(ts) = before_timestamp {
            stmt.query_map(params![chat_id, ts, fetch], row_to_message)
        } else {
            stmt.query_map(params![chat_id, fetch], row_to_message)
        };
        if let Ok(mapped) = iter {
            for row in mapped.flatten() {
                rows.push(row);
            }
        }
        let has_more = rows.len() > limit;
        if has_more {
            rows.truncate(limit);
        }
        rows.reverse();
        (rows, has_more)
    }

    pub fn search_messages(&self, query: &str, limit: usize) -> Vec<MessageRow> {
        let q = query.trim().to_lowercase();
        if q.is_empty() {
            return Vec::new();
        }
        let pattern = format!("%{q}%");
        let Ok(mut stmt) = self.conn.prepare(
            "SELECT id, chat_id, sender_id, sender_name, from_me, timestamp,
                    kind, body, media_path, thumb_path, mime_type, file_name, file_size,
                    status, quoted_id, quoted_sender, quoted_summary, reactions,
                    edited, raw IS NOT NULL
             FROM messages
             WHERE kind <> 'revoked' AND lower(body) LIKE ?1
             ORDER BY timestamp DESC
             LIMIT ?2",
        ) else {
            return Vec::new();
        };
        stmt.query_map(params![pattern, limit as i64], row_to_message)
            .map(|iter| iter.flatten().collect())
            .unwrap_or_default()
    }

    pub fn clear_all(&self) -> Result<()> {
        self.conn.execute_batch(
            "DELETE FROM chats;
             DELETE FROM messages;
             DELETE FROM contacts;
             DELETE FROM lids;
             DELETE FROM meta;",
        )?;
        Ok(())
    }
}

fn row_to_chat(row: &rusqlite::Row<'_>) -> rusqlite::Result<ChatSummary> {
    let id: String = row.get(0)?;
    let stored_name: String = row.get(1)?;
    let is_group = row.get::<_, i64>(2)? != 0;
    let name = if stored_name.trim().is_empty() {
        short_jid(&id)
    } else {
        stored_name
    };
    Ok(ChatSummary {
        id,
        name,
        is_group,
        last_activity: row.get(3)?,
        unread: row.get(4)?,
        archived: row.get::<_, i64>(5)? != 0,
        pinned: row.get::<_, i64>(6)? != 0,
        last_preview: row.get(7)?,
        last_from_me: row.get::<_, i64>(8)? != 0,
        last_status: DeliveryStatus::from_i32(row.get(9)?),
        avatar_path: row.get(10)?,
    })
}

fn row_to_message(row: &rusqlite::Row<'_>) -> rusqlite::Result<MessageRow> {
    let kind = kind_from_str(&row.get::<_, String>(6)?);
    let media_path: Option<String> = row.get(8)?;
    let thumb_path: Option<String> = row.get(9)?;
    let reactions_json: String = row.get(17)?;
    let reactions: Vec<ReactionEntry> = serde_json::from_str(&reactions_json).unwrap_or_default();
    let has_raw: bool = row.get(19)?;
    let downloadable = has_raw
        && matches!(
            kind,
            MessageKind::Image
                | MessageKind::Video
                | MessageKind::Audio
                | MessageKind::Document
                | MessageKind::Sticker
        );
    Ok(MessageRow {
        id: row.get(0)?,
        chat_id: row.get(1)?,
        sender_id: row.get(2)?,
        sender_name: row.get(3)?,
        from_me: row.get::<_, i64>(4)? != 0,
        timestamp: row.get(5)?,
        kind,
        body: row.get(7)?,
        media_path,
        thumb_path,
        mime_type: row.get(10)?,
        file_name: row.get(11)?,
        file_size: row.get(12)?,
        status: DeliveryStatus::from_i32(row.get(13)?),
        quoted_id: row.get(14)?,
        quoted_sender: row.get(15)?,
        quoted_summary: row.get(16)?,
        reactions_summary: format_reactions(&reactions),
        edited: row.get::<_, i64>(18)? != 0,
        has_downloadable_media: downloadable,
    })
}

pub fn strip_device(jid: &str) -> String {
    let Some((user, domain)) = jid.split_once('@') else {
        return jid.to_owned();
    };
    let clean_user = user.split(':').next().unwrap_or(user);
    format!("{clean_user}@{domain}")
}

pub fn short_jid(jid: &str) -> String {
    let clean = strip_device(jid);
    let user = clean.split('@').next().unwrap_or(&clean);
    if clean.ends_with("@s.whatsapp.net") && user.chars().all(|c| c.is_ascii_digit()) {
        format!("+{user}")
    } else {
        user.to_owned()
    }
}
