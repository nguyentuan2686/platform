//! Google Drive upload of the daily report (Drive v3 REST, three calls): refresh an access token with the owner's
//! OAuth refresh token (scope `drive.file`), look the file up by name in the target folder, then multipart-update it
//! or multipart-create it there. A re-run of a day therefore replaces its file instead of adding a copy.
//! No token, secret or response body ever reaches an error or a log: errors name the step and the status code only.

use anyhow::Context as _;
use async_trait::async_trait;
use serde_json::{json, Value};

use crate::application::{ReportUploadPort, Uploaded};

pub const DEFAULT_TOKEN_URL: &str = "https://oauth2.googleapis.com/token";
pub const DEFAULT_API_URL: &str = "https://www.googleapis.com";
const XLSX_MIME: &str = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
const BOUNDARY: &str = "bao-cao-boundary-7d1f";

/// The owner's OAuth client and refresh token plus the folder id. Secrets: never logged (see `Debug`).
#[derive(Clone, PartialEq, Eq)]
pub struct DriveConfig {
    pub client_id: String,
    pub client_secret: String,
    pub refresh_token: String,
    pub folder_id: String,
    pub token_url: String,
    pub api_url: String,
}

impl std::fmt::Debug for DriveConfig {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("DriveConfig")
            .field("folder_id", &self.folder_id)
            .field("token_url", &self.token_url)
            .field("api_url", &self.api_url)
            .finish_non_exhaustive()
    }
}

pub struct DriveUploader {
    client: reqwest::Client,
    cfg: DriveConfig,
}

/// A Drive id or our own file name: letters, digits, `-`, `_`, `.` only, so it is safe inside a `q` string.
fn safe(s: &str) -> bool {
    !s.is_empty()
        && s.bytes()
            .all(|b| b.is_ascii_alphanumeric() || b"-_.".contains(&b))
}

/// `multipart/related` body: JSON metadata, then the file.
fn multipart(metadata: &Value, bytes: &[u8]) -> Vec<u8> {
    let mut body = Vec::with_capacity(bytes.len() + 512);
    body.extend_from_slice(
        format!(
            "--{BOUNDARY}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n{metadata}\r\n"
        )
        .as_bytes(),
    );
    body.extend_from_slice(format!("--{BOUNDARY}\r\nContent-Type: {XLSX_MIME}\r\n\r\n").as_bytes());
    body.extend_from_slice(bytes);
    body.extend_from_slice(format!("\r\n--{BOUNDARY}--\r\n").as_bytes());
    body
}

fn ok(
    res: Result<reqwest::Response, reqwest::Error>,
    step: &str,
) -> anyhow::Result<reqwest::Response> {
    let res = res
        .map_err(reqwest::Error::without_url)
        .with_context(|| format!("google drive {step}"))?;
    let status = res.status();
    if !status.is_success() {
        anyhow::bail!("google drive {step} answered {}", status.as_u16());
    }
    Ok(res)
}

impl DriveUploader {
    pub fn new(client: reqwest::Client, cfg: DriveConfig) -> anyhow::Result<Self> {
        if !safe(&cfg.folder_id) {
            anyhow::bail!("GDRIVE_FOLDER_ID must be a Drive folder id (letters, digits, - and _)");
        }
        Ok(Self { client, cfg })
    }

    async fn access_token(&self) -> anyhow::Result<String> {
        let form = [
            ("client_id", self.cfg.client_id.as_str()),
            ("client_secret", self.cfg.client_secret.as_str()),
            ("refresh_token", self.cfg.refresh_token.as_str()),
            ("grant_type", "refresh_token"),
        ];
        let res = ok(
            self.client
                .post(&self.cfg.token_url)
                .form(&form)
                .send()
                .await,
            "token refresh",
        )?;
        let v: Value = res
            .json()
            .await
            .map_err(reqwest::Error::without_url)
            .context("google drive token response")?;
        v["access_token"]
            .as_str()
            .map(str::to_owned)
            .context("google drive token response has no access_token")
    }

    async fn find(&self, token: &str, name: &str) -> anyhow::Result<Option<String>> {
        let q = format!(
            "name = '{name}' and '{}' in parents and trashed = false",
            self.cfg.folder_id
        );
        let res = ok(
            self.client
                .get(format!("{}/drive/v3/files", self.cfg.api_url))
                .bearer_auth(token)
                .query(&[
                    ("q", q.as_str()),
                    ("fields", "files(id)"),
                    ("spaces", "drive"),
                    ("pageSize", "10"),
                ])
                .send()
                .await,
            "files.list",
        )?;
        let v: Value = res
            .json()
            .await
            .map_err(reqwest::Error::without_url)
            .context("google drive files.list response")?;
        Ok(v["files"]
            .as_array()
            .and_then(|f| f.first())
            .and_then(|f| f["id"].as_str())
            .map(str::to_owned))
    }
}

#[async_trait]
impl ReportUploadPort for DriveUploader {
    async fn upload(&self, name: &str, bytes: Vec<u8>) -> anyhow::Result<Uploaded> {
        if !safe(name) {
            anyhow::bail!("report file name {name:?} is not a plain name");
        }
        let token = self.access_token().await?;
        let content_type = format!("multipart/related; boundary={BOUNDARY}");
        let upload = format!("{}/upload/drive/v3/files", self.cfg.api_url);
        match self.find(&token, name).await? {
            Some(id) if safe(&id) => {
                let body = multipart(&json!({"name": name}), &bytes);
                ok(
                    self.client
                        .patch(format!("{upload}/{id}"))
                        .bearer_auth(&token)
                        .query(&[("uploadType", "multipart")])
                        .header(reqwest::header::CONTENT_TYPE, &content_type)
                        .body(body)
                        .send()
                        .await,
                    "files.update",
                )?;
                Ok(Uploaded::Replaced)
            }
            Some(_) => anyhow::bail!("google drive files.list returned an unexpected id"),
            None => {
                let meta =
                    json!({"name": name, "parents": [self.cfg.folder_id], "mimeType": XLSX_MIME});
                ok(
                    self.client
                        .post(&upload)
                        .bearer_auth(&token)
                        .query(&[("uploadType", "multipart")])
                        .header(reqwest::header::CONTENT_TYPE, &content_type)
                        .body(multipart(&meta, &bytes))
                        .send()
                        .await,
                    "files.create",
                )?;
                Ok(Uploaded::Created)
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use std::sync::{Arc, Mutex};

    use axum::body::Bytes;
    use axum::extract::{Path, Query, State};
    use axum::http::{HeaderMap, StatusCode};
    use axum::routing::{get, patch, post};
    use axum::{Json, Router};

    use super::*;

    #[derive(Default)]
    struct Fake {
        /// name -> (id, bytes)
        files: Mutex<Vec<(String, String, Vec<u8>)>>,
        calls: Mutex<Vec<String>>,
    }

    async fn drive(token_status: u16) -> (String, Arc<Fake>) {
        let fake = Arc::new(Fake::default());
        let app = Router::new()
            .route(
                "/token",
                post(move |State(f): State<Arc<Fake>>, body: Bytes| async move {
                    let text = String::from_utf8_lossy(&body).to_string();
                    let get = |k: &str| {
                        text.split('&')
                            .find_map(|kv| kv.strip_prefix(&format!("{k}=")))
                            .unwrap_or_default()
                            .to_owned()
                    };
                    f.calls.lock().unwrap().push(format!(
                        "token grant={} rt_ok={}",
                        get("grant_type"),
                        get("refresh_token") == "RT-SECRET"
                    ));
                    (
                        StatusCode::from_u16(token_status).unwrap(),
                        Json(json!({"access_token": "AT-1", "expires_in": 3599})),
                    )
                }),
            )
            .route(
                "/drive/v3/files",
                get(
                    |State(f): State<Arc<Fake>>,
                     headers: HeaderMap,
                     Query(q): Query<Vec<(String, String)>>| async move {
                        let qs = q
                            .iter()
                            .find(|(k, _)| k == "q")
                            .map_or_default(|(_, v)| v.clone());
                        f.calls.lock().unwrap().push(format!(
                            "list auth={} q={qs}",
                            headers["authorization"].to_str().unwrap()
                        ));
                        let files: Vec<Value> = f
                            .files
                            .lock()
                            .unwrap()
                            .iter()
                            .filter(|(n, _, _)| qs.contains(&format!("name = '{n}'")))
                            .map(|(_, id, _)| json!({"id": id}))
                            .collect();
                        Json(json!({"files": files}))
                    },
                ),
            )
            .route(
                "/upload/drive/v3/files",
                post(
                    |State(f): State<Arc<Fake>>, headers: HeaderMap, body: Bytes| async move {
                        let text = String::from_utf8_lossy(&body).to_string();
                        let name = if text.contains("bao-cao-2026-11-28.xlsx") {
                            "bao-cao-2026-11-28.xlsx"
                        } else {
                            "?"
                        };
                        f.calls.lock().unwrap().push(format!(
                            "create parents_ok={} ct={}",
                            text.contains("\"parents\":[\"FOLDER_1\"]"),
                            headers["content-type"].to_str().unwrap()
                        ));
                        f.files
                            .lock()
                            .unwrap()
                            .push((name.into(), "ID-1".into(), body.to_vec()));
                        Json(json!({"id": "ID-1"}))
                    },
                ),
            )
            .route(
                "/upload/drive/v3/files/{id}",
                patch(
                    |State(f): State<Arc<Fake>>, Path(id): Path<String>, body: Bytes| async move {
                        f.calls.lock().unwrap().push(format!("update {id}"));
                        for file in f.files.lock().unwrap().iter_mut() {
                            if file.1 == id {
                                file.2 = body.to_vec();
                            }
                        }
                        Json(json!({"id": id}))
                    },
                ),
            )
            .with_state(fake.clone());
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        tokio::spawn(async move { axum::serve(listener, app).await.unwrap() });
        (url, fake)
    }

    fn cfg(url: &str) -> DriveConfig {
        DriveConfig {
            client_id: "CID".into(),
            client_secret: "CS-SECRET".into(),
            refresh_token: "RT-SECRET".into(),
            folder_id: "FOLDER_1".into(),
            token_url: format!("{url}/token"),
            api_url: url.to_owned(),
        }
    }

    fn uploader(url: &str) -> DriveUploader {
        DriveUploader::new(crate::adapters::outbound::http_client().unwrap(), cfg(url)).unwrap()
    }

    #[tokio::test]
    async fn first_upload_creates_in_the_folder_then_a_rerun_replaces() {
        let (url, fake) = drive(200).await;
        let u = uploader(&url);
        assert_eq!(
            u.upload("bao-cao-2026-11-28.xlsx", b"v1".to_vec())
                .await
                .unwrap(),
            Uploaded::Created
        );
        assert_eq!(
            u.upload("bao-cao-2026-11-28.xlsx", b"v2".to_vec())
                .await
                .unwrap(),
            Uploaded::Replaced
        );
        let files = fake.files.lock().unwrap();
        assert_eq!(files.len(), 1, "never duplicated");
        let body = String::from_utf8_lossy(&files[0].2).to_string();
        assert!(
            body.contains("\r\nv2\r\n") && body.contains(XLSX_MIME),
            "{body}"
        );
        let calls = fake.calls.lock().unwrap().clone();
        assert_eq!(calls[0], "token grant=refresh_token rt_ok=true");
        assert_eq!(calls[1], "list auth=Bearer AT-1 q=name = 'bao-cao-2026-11-28.xlsx' and 'FOLDER_1' in parents and trashed = false");
        assert!(
            calls[2].starts_with("create parents_ok=true ct=multipart/related; boundary="),
            "{}",
            calls[2]
        );
        assert_eq!(calls[5], "update ID-1");
    }

    #[tokio::test]
    async fn a_refused_token_is_an_error_without_secrets() {
        let (url, _) = drive(400).await;
        let err = uploader(&url)
            .upload("bao-cao-2026-11-28.xlsx", vec![])
            .await
            .unwrap_err();
        let msg = format!("{err:#} {err:?}");
        assert!(msg.contains("token refresh answered 400"), "{msg}");
        for secret in ["RT-SECRET", "CS-SECRET", "AT-1"] {
            assert!(!msg.contains(secret), "{msg}");
        }
        let err = uploader("http://127.0.0.1:9")
            .upload("bao-cao-2026-11-28.xlsx", vec![])
            .await
            .unwrap_err();
        assert!(!format!("{err:#} {err:?}").contains("RT-SECRET"));
    }

    #[test]
    fn unsafe_names_and_folder_ids_are_refused() {
        let client = crate::adapters::outbound::http_client().unwrap();
        let bad = DriveConfig {
            folder_id: "x' or name contains '".into(),
            ..cfg("http://h")
        };
        assert!(DriveUploader::new(client.clone(), bad).is_err());
        assert!(!format!("{:?}", cfg("http://h")).contains("SECRET"));
        assert!(safe("bao-cao-2026-11-28.xlsx") && !safe("a b") && !safe(""));
    }
}
