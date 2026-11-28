//! Outbound HTTP: the shared client and the Telegram Bot API (messenger).
//!
//! The bot token is part of the Telegram URL, so no error from here ever carries a URL: reqwest errors are stripped
//! with `without_url`, and status failures name the status code only.

use std::time::Duration;

use anyhow::Context as _;
use async_trait::async_trait;
use serde_json::json;

use crate::application::MessengerPort;

/// Per-request bound: a hung upstream must not stall the outbox sender or the daily report.
pub const REQUEST_TIMEOUT: Duration = Duration::from_secs(10);

/// One HTTP client for all outbound calls (TLS via rustls + ring; system roots of the image).
pub fn http_client() -> anyhow::Result<reqwest::Client> {
    // catch-ok: Err only means a provider is already installed for this process, which is what we need.
    let _ = rustls::crypto::ring::default_provider().install_default();
    reqwest::Client::builder()
        .timeout(REQUEST_TIMEOUT)
        .build()
        .map_err(reqwest::Error::without_url)
        .context("building the HTTP client")
}

/// Sends to one chat through `<api>/bot<token>/sendMessage` (plain text, no link previews).
pub struct TelegramMessenger {
    client: reqwest::Client,
    url: String,
    chat_id: String,
}

impl TelegramMessenger {
    pub fn new(client: reqwest::Client, api_url: &str, token: &str, chat_id: &str) -> Self {
        Self {
            client,
            url: format!("{}/bot{token}/sendMessage", api_url.trim_end_matches('/')),
            chat_id: chat_id.to_owned(),
        }
    }
}

impl std::fmt::Debug for TelegramMessenger {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("TelegramMessenger")
            .field("url", &"<redacted>")
            .finish_non_exhaustive()
    }
}

#[async_trait]
impl MessengerPort for TelegramMessenger {
    async fn send(&self, text: &str) -> anyhow::Result<()> {
        let body = json!({"chat_id": self.chat_id, "text": text, "link_preview_options": {"is_disabled": true}});
        let res = self
            .client
            .post(&self.url)
            .json(&body)
            .send()
            .await
            .map_err(reqwest::Error::without_url)
            .context("telegram sendMessage")?;
        let status = res.status();
        if !status.is_success() {
            anyhow::bail!("telegram sendMessage answered {}", status.as_u16());
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use std::sync::{Arc, Mutex};

    use axum::extract::State;
    use axum::http::StatusCode;
    use axum::routing::post;
    use axum::{Json, Router};
    use serde_json::Value;

    use super::*;

    type Seen = Arc<Mutex<Vec<String>>>;

    /// Fake Telegram Bot API on a random port; records the bodies it was sent.
    async fn upstream(telegram_status: u16) -> (String, Seen) {
        let seen: Seen = Arc::default();
        let app = Router::new()
            .route(
                "/botTOKEN-SECRET/sendMessage",
                post(
                    move |State(s): State<Seen>, Json(b): Json<Value>| async move {
                        s.lock().unwrap().push(b.to_string());
                        StatusCode::from_u16(telegram_status).unwrap()
                    },
                ),
            )
            .with_state(seen.clone());
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        tokio::spawn(async move { axum::serve(listener, app).await.unwrap() });
        (url, seen)
    }

    #[tokio::test]
    async fn telegram_posts_plain_text_to_the_chat() {
        let (url, seen) = upstream(200).await;
        let m = TelegramMessenger::new(http_client().unwrap(), &url, "TOKEN-SECRET", "7076");
        m.send("💰 Nạp tiền").await.unwrap();
        let body: Value = serde_json::from_str(&seen.lock().unwrap()[0]).unwrap();
        assert_eq!(body["chat_id"], "7076");
        assert_eq!(body["text"], "💰 Nạp tiền");
        assert!(!format!("{m:?}").contains("TOKEN-SECRET"));
    }

    #[tokio::test]
    async fn telegram_errors_never_carry_the_token() {
        let (url, _) = upstream(502).await;
        let err = TelegramMessenger::new(http_client().unwrap(), &url, "TOKEN-SECRET", "1")
            .send("x")
            .await
            .unwrap_err();
        let msg = format!("{err:#}");
        assert!(
            msg.contains("502") && !msg.contains("TOKEN-SECRET"),
            "{msg}"
        );

        // connection refused: reqwest would print the URL (with the token) unless stripped
        let err = TelegramMessenger::new(
            http_client().unwrap(),
            "http://127.0.0.1:9",
            "TOKEN-SECRET",
            "1",
        )
        .send("x")
        .await
        .unwrap_err();
        let msg = format!("{err:#} {err:?}");
        assert!(!msg.contains("TOKEN-SECRET"), "{msg}");
    }
}
