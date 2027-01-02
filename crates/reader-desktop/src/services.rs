//! Network/crypto/OPDS/AI/quote-card services with explicit consent.

use crate::model::{CustomReaderTheme, ProviderConfig, SyncConfig};
use aes_gcm::aead::{Aead, KeyInit};
use aes_gcm::{Aes256Gcm, Nonce};
use base64::Engine as _;
use image::{ImageBuffer, Rgba};
use quick_xml::events::Event;
use quick_xml::Reader;
use rand::RngCore;
use serde::{Deserialize, Serialize};
use std::time::Duration;

const HTTP_TIMEOUT: Duration = Duration::from_secs(20);

pub fn is_local_endpoint(url: &str) -> bool {
    let host = url
        .split("://")
        .nth(1)
        .unwrap_or(url)
        .split('/')
        .next()
        .unwrap_or("")
        .split(':')
        .next()
        .unwrap_or("");
    matches!(host, "localhost" | "127.0.0.1" | "::1" | "0.0.0.0")
        || host.starts_with("192.168.")
        || host.starts_with("10.")
}

pub fn http_get(url: &str) -> Result<String, String> {
    ureq::get(url)
        .timeout(HTTP_TIMEOUT)
        .call()
        .map_err(|e| format!("GET failed: {e}"))?
        .into_string()
        .map_err(|e| format!("Cannot read response: {e}"))
}
pub fn http_get_bytes(url: &str, user: &str, pass: &str) -> Result<Vec<u8>, String> {
    let mut req = ureq::get(url).timeout(HTTP_TIMEOUT);
    if !user.is_empty() {
        let creds = base64::engine::general_purpose::STANDARD.encode(format!("{user}:{pass}"));
        req = req.set("Authorization", &format!("Basic {creds}"));
    }
    let resp = req.call().map_err(|e| format!("Download failed: {e}"))?;
    use std::io::Read;
    let mut out = Vec::new();
    resp.into_reader()
        .read_to_end(&mut out)
        .map_err(|e| format!("Cannot read response: {e}"))?;
    Ok(out)
}
pub fn http_post_json(url: &str, headers: &[(&str, &str)], body: &str) -> Result<String, String> {
    let mut req = ureq::post(url).timeout(HTTP_TIMEOUT);
    for (k, v) in headers {
        req = req.set(k, v);
    }
    req.send_string(body)
        .map_err(|e| format!("POST failed: {e}"))?
        .into_string()
        .map_err(|e| format!("Cannot read response: {e}"))
}
pub fn http_put(url: &str, user: &str, pass: &str, body: &[u8]) -> Result<String, String> {
    let mut req = ureq::put(url)
        .timeout(HTTP_TIMEOUT)
        .set("Content-Type", "application/octet-stream");
    if !user.is_empty() {
        let creds = base64::engine::general_purpose::STANDARD.encode(format!("{user}:{pass}"));
        req = req.set("Authorization", &format!("Basic {creds}"));
    }
    req.send_bytes(body)
        .map_err(|e| format!("Upload failed: {e}"))?
        .into_string()
        .map_err(|e| format!("Cannot read response: {e}"))
}

#[derive(Debug, Clone)]
pub struct OpdsEntry {
    pub title: String,
    pub author: String,
    pub summary: String,
    pub download_url: Option<String>,
    pub feed_url: Option<String>,
    pub format: String,
}

pub fn parse_opds_feed(xml: &str) -> Vec<OpdsEntry> {
    let mut reader = Reader::from_str(xml);
    reader.config_mut().trim_text(false);
    let mut entries = Vec::new();
    let mut in_entry = false;
    let mut tag = String::new();
    let mut text = String::new();
    let mut entry = OpdsEntry {
        title: String::new(),
        author: String::new(),
        summary: String::new(),
        download_url: None,
        feed_url: None,
        format: String::new(),
    };
    loop {
        match reader.read_event() {
            Ok(Event::Start(e)) => {
                text.clear();
                if e.name().as_ref() == b"entry" {
                    in_entry = true;
                    entry = OpdsEntry {
                        title: String::new(),
                        author: String::new(),
                        summary: String::new(),
                        download_url: None,
                        feed_url: None,
                        format: String::new(),
                    };
                } else if in_entry {
                    tag = String::from_utf8_lossy(e.name().as_ref()).into_owned();
                }
            }
            Ok(Event::Empty(e)) if in_entry && e.name().as_ref() == b"link" => {
                text.clear();
                collect_link(&e, &mut entry);
            }
            Ok(Event::Text(e)) if in_entry => {
                text.push_str(&String::from_utf8_lossy(&e));
            }
            Ok(Event::CData(e)) if in_entry => {
                text.push_str(&String::from_utf8_lossy(&e));
            }
            Ok(Event::GeneralRef(e)) if in_entry => {
                text.push('&');
                text.push_str(&String::from_utf8_lossy(&e));
                text.push(';');
            }
            Ok(Event::End(e)) if in_entry => {
                let name = e.name().as_ref().to_vec();
                match name.as_slice() {
                    b"title" => {
                        if tag == "title" || entry.title.is_empty() {
                            entry.title = decode_xml_entities(text.trim());
                        }
                    }
                    b"name" => {
                        if entry.author.is_empty() {
                            entry.author = decode_xml_entities(text.trim());
                        }
                    }
                    b"summary" | b"content" => {
                        entry.summary = decode_xml_entities(text.trim());
                    }
                    b"entry" => {
                        if !entry.title.is_empty()
                            && (entry.download_url.is_some() || entry.feed_url.is_some())
                        {
                            entries.push(entry.clone());
                        }
                        in_entry = false;
                    }
                    _ => {}
                }
                text.clear();
                tag.clear();
            }
            Ok(Event::Eof) | Err(_) => break,
            _ => {}
        }
    }
    entries
}
fn collect_link(e: &quick_xml::events::BytesStart<'_>, entry: &mut OpdsEntry) {
    let mut href = String::new();
    let mut rel = String::new();
    let mut ty = String::new();
    for attr in e.attributes().flatten() {
        let val = String::from_utf8_lossy(&attr.value).into_owned();
        match attr.key.as_ref() {
            b"href" => href = val,
            b"rel" => rel = val,
            b"type" => ty = val,
            _ => {}
        }
    }
    if href.is_empty() {
        return;
    }
    let is_acq = rel.contains("acquisition")
        || ty.contains("epub")
        || ty.contains("pdf")
        || ty.contains("text/");
    if is_acq {
        entry.download_url = Some(href);
        if ty.contains("epub") {
            entry.format = "EPUB".into();
        } else if ty.contains("pdf") {
            entry.format = "PDF".into();
        } else if ty.contains("html") {
            entry.format = "HTML".into();
        } else if ty.contains("plain") {
            entry.format = "TXT".into();
        }
    } else if (rel.is_empty() || rel.contains("subsection") || rel.contains("collection"))
        && entry.feed_url.is_none()
        && (ty.contains("atom") || ty.is_empty())
    {
        entry.feed_url = Some(href);
    }
}
fn decode_xml_entities(s: &str) -> String {
    s.replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
}

pub fn chat_completion(
    provider: &ProviderConfig,
    system: &str,
    history: &[(String, String)],
) -> Result<String, String> {
    if provider.endpoint.trim().is_empty() {
        return Err("Provider endpoint is empty.".into());
    }
    let mut messages = vec![serde_json::json!({"role":"system","content":system})];
    for (role, content) in history {
        messages.push(serde_json::json!({"role":role,"content":content}));
    }
    let body = serde_json::json!({"model":provider.model,"messages":messages,"temperature":0.4,"max_tokens":900}).to_string();
    let auth = format!("Bearer {}", provider.api_key.trim());
    let mut headers: Vec<(&str, &str)> = vec![("Content-Type", "application/json")];
    if !provider.api_key.trim().is_empty() {
        headers.push(("Authorization", auth.as_str()));
    }
    let raw = http_post_json(&provider.endpoint, &headers, &body)?;
    let value: serde_json::Value =
        serde_json::from_str(&raw).map_err(|e| format!("Invalid provider JSON: {e}"))?;
    value
        .get("choices")
        .and_then(|c| c.get(0))
        .and_then(|c| c.get("message"))
        .and_then(|m| m.get("content"))
        .and_then(|c| c.as_str())
        .map(|s| s.trim().to_owned())
        .ok_or_else(|| "Provider response contained no message content.".into())
}

fn urlencode(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for b in s.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                out.push(b as char)
            }
            b' ' => out.push('+'),
            _ => out.push_str(&format!("%{b:02X}")),
        }
    }
    out
}

pub fn translate_text(
    provider: &ProviderConfig,
    text: &str,
    source_lang: &str,
    target_lang: &str,
) -> Result<String, String> {
    let source = if source_lang == "auto" {
        "auto"
    } else {
        source_lang
    };
    if provider.kind == "deepl" {
        let mut form = format!(
            "text={}&target_lang={}",
            urlencode(text),
            urlencode(&target_lang.to_uppercase())
        );
        if source != "auto" {
            form.push_str(&format!(
                "&source_lang={}",
                urlencode(&source.to_uppercase())
            ));
        }
        let auth = format!("DeepL-Auth-Key {}", provider.api_key.trim());
        let raw = http_post_json(
            &provider.endpoint,
            &[
                ("Content-Type", "application/x-www-form-urlencoded"),
                ("Authorization", &auth),
            ],
            &form,
        )?;
        let v: serde_json::Value =
            serde_json::from_str(&raw).map_err(|e| format!("Invalid DeepL JSON: {e}"))?;
        return v
            .get("translations")
            .and_then(|t| t.get(0))
            .and_then(|t| t.get("text"))
            .and_then(|t| t.as_str())
            .map(|s| s.to_owned())
            .ok_or_else(|| "DeepL returned no translation.".into());
    }
    let prompt = format!("Translate the following text from {} to {}. Return only the translation, with no commentary.\n\n{}", source, target_lang, text);
    chat_completion(
        provider,
        "You are a precise literary translator. Preserve tone and formatting.",
        &[("user".into(), prompt)],
    )
}

pub fn lookup_wiktionary(word: &str, lang: &str) -> Result<String, String> {
    let url = format!("https://{lang}.wiktionary.org/w/api.php?action=query&prop=extracts&explaintext=1&format=json&redirects=1&titles={}", urlencode(word));
    let raw = http_get(&url)?;
    let v: serde_json::Value =
        serde_json::from_str(&raw).map_err(|e| format!("Invalid Wiktionary JSON: {e}"))?;
    v.get("query")
        .and_then(|q| q.get("pages"))
        .and_then(|p| p.as_object())
        .and_then(|pages| pages.values().next())
        .and_then(|page| page.get("extract"))
        .and_then(|e| e.as_str())
        .map(|s| s.chars().take(1800).collect())
        .ok_or_else(|| "No Wiktionary entry found.".into())
}

pub fn webdav_upload(sync: &SyncConfig, payload: &str) -> Result<(), String> {
    if sync.webdav_url.trim().is_empty() {
        return Err("Set a WebDAV URL in Settings → Sync first.".into());
    }
    http_put(
        &sync.webdav_url,
        &sync.webdav_user,
        &sync.webdav_password,
        payload.as_bytes(),
    )?;
    Ok(())
}
pub fn webdav_download(sync: &SyncConfig) -> Result<String, String> {
    if sync.webdav_url.trim().is_empty() {
        return Err("Set a WebDAV URL in Settings → Sync first.".into());
    }
    let bytes = http_get_bytes(&sync.webdav_url, &sync.webdav_user, &sync.webdav_password)?;
    String::from_utf8(bytes).map_err(|e| format!("Backup is not UTF-8: {e}"))
}
pub fn koreader_sync(sync: &SyncConfig, book_title: &str, progress: f32) -> Result<String, String> {
    if sync.koreader_url.trim().is_empty() {
        return Err("Set a KOReader sync URL in Settings → Sync first.".into());
    }
    let body = serde_json::json!({"book":book_title,"progress":progress}).to_string();
    let mut req = ureq::post(&sync.koreader_url)
        .timeout(HTTP_TIMEOUT)
        .set("Content-Type", "application/json");
    if !sync.koreader_user.is_empty() {
        let creds = base64::engine::general_purpose::STANDARD
            .encode(format!("{}:{}", sync.koreader_user, sync.koreader_password));
        req = req.set("Authorization", &format!("Basic {creds}"));
    }
    req.send_string(&body)
        .map_err(|e| format!("KOReader sync failed: {e}"))?
        .into_string()
        .map_err(|e| format!("Cannot read sync response: {e}"))
}

#[derive(Debug, Serialize, Deserialize)]
struct BackupEnvelope {
    v: u32,
    salt: String,
    nonce: String,
    ct: String,
    #[serde(default)]
    label: String,
}
fn derive_key(password: &str, salt: &[u8]) -> Result<[u8; 32], String> {
    use argon2::Argon2;
    let mut key = [0u8; 32];
    Argon2::default()
        .hash_password_into(password.as_bytes(), salt, &mut key)
        .map_err(|e| format!("Key derivation failed: {e}"))?;
    Ok(key)
}
pub fn encrypt_backup(plaintext: &str, password: &str, label: &str) -> Result<String, String> {
    if password.is_empty() {
        return Err("Enter a backup passphrase.".into());
    }
    let mut salt = [0u8; 16];
    let mut nonce = [0u8; 12];
    let mut rng = rand::rngs::OsRng;
    rng.fill_bytes(&mut salt);
    rng.fill_bytes(&mut nonce);
    let key = derive_key(password, &salt)?;
    let cipher = Aes256Gcm::new_from_slice(&key).map_err(|e| format!("Cipher error: {e}"))?;
    let ct = cipher
        .encrypt(Nonce::from_slice(&nonce), plaintext.as_bytes())
        .map_err(|_| "Encryption failed.".to_owned())?;
    let env = BackupEnvelope {
        v: 1,
        salt: base64::engine::general_purpose::STANDARD.encode(salt),
        nonce: base64::engine::general_purpose::STANDARD.encode(nonce),
        ct: base64::engine::general_purpose::STANDARD.encode(ct),
        label: label.to_owned(),
    };
    serde_json::to_string_pretty(&env).map_err(|e| format!("Backup JSON error: {e}"))
}
pub fn decrypt_backup(envelope_json: &str, password: &str) -> Result<String, String> {
    let env: BackupEnvelope =
        serde_json::from_str(envelope_json).map_err(|e| format!("Invalid backup format: {e}"))?;
    if env.v != 1 {
        return Err(format!("Unsupported backup version: {}", env.v));
    }
    let salt = base64::engine::general_purpose::STANDARD
        .decode(&env.salt)
        .map_err(|_| "Invalid backup salt.".to_owned())?;
    let nonce = base64::engine::general_purpose::STANDARD
        .decode(&env.nonce)
        .map_err(|_| "Invalid backup nonce.".to_owned())?;
    let ct = base64::engine::general_purpose::STANDARD
        .decode(&env.ct)
        .map_err(|_| "Invalid backup ciphertext.".to_owned())?;
    let key = derive_key(password, &salt)?;
    let cipher = Aes256Gcm::new_from_slice(&key).map_err(|e| format!("Cipher error: {e}"))?;
    let plain = cipher
        .decrypt(Nonce::from_slice(&nonce), ct.as_slice())
        .map_err(|_| "Wrong passphrase or corrupted backup.".to_owned())?;
    String::from_utf8(plain).map_err(|_| "Decrypted backup is not valid text.".into())
}

pub type Rgb = (u8, u8, u8);

pub fn theme_custom_rgb(theme: &CustomReaderTheme) -> (Rgb, Rgb, Rgb) {
    let parse = |s: &str| {
        let s = s.trim().trim_start_matches('#');
        if s.len() != 6 {
            return None;
        }
        Some((
            u8::from_str_radix(&s[0..2], 16).ok()?,
            u8::from_str_radix(&s[2..4], 16).ok()?,
            u8::from_str_radix(&s[4..6], 16).ok()?,
        ))
    };
    (
        parse(&theme.bg).unwrap_or((250, 246, 238)),
        parse(&theme.fg).unwrap_or((28, 27, 23)),
        parse(&theme.accent).unwrap_or((27, 77, 67)),
    )
}

/// Renders a shareable quote card as PNG (900x1100) with a simple built-in bitmap font.
pub fn render_quote_card(quote: &str, book: &str, accent_hex: &str) -> Result<Vec<u8>, String> {
    let (w, h) = (900u32, 1100u32);
    let accent = {
        let s = accent_hex.trim().trim_start_matches('#');
        if s.len() == 6 {
            (
                u8::from_str_radix(&s[0..2], 16).unwrap_or(27),
                u8::from_str_radix(&s[2..4], 16).unwrap_or(77),
                u8::from_str_radix(&s[4..6], 16).unwrap_or(67),
            )
        } else {
            (27, 77, 67)
        }
    };
    let mut img = ImageBuffer::<Rgba<u8>, Vec<u8>>::new(w, h);
    for y in 0..h {
        for x in 0..w {
            let t = y as f32 / h as f32;
            img.put_pixel(
                x,
                y,
                Rgba([
                    (250.0 - 7.0 * t) as u8,
                    (246.0 - 10.0 * t) as u8,
                    (238.0 - 16.0 * t) as u8,
                    255,
                ]),
            );
        }
    }
    let mut fill = |x: u32, y: u32, ww: u32, hh: u32, c: (u8, u8, u8)| {
        for yy in y..(y + hh).min(h) {
            for xx in x..(x + ww).min(w) {
                img.put_pixel(xx, yy, Rgba([c.0, c.1, c.2, 255]));
            }
        }
    };
    fill(72, 90, 14, 860, accent);
    fill(72, 90, 820, 3, (227, 218, 201));
    fill(72, 980, 820, 3, (227, 218, 201));
    let lines = wrap_text(quote, 48);
    let mut y = 170u32;
    for line in lines.iter().take(14) {
        draw_text(&mut img, line, 120, y, (28, 27, 23), 3);
        y += 54;
    }
    draw_text(&mut img, "ReaderEX", 120, 1008, accent, 2);
    draw_text(
        &mut img,
        &format!("— {}", book.chars().take(44).collect::<String>()),
        120,
        1042,
        (93, 89, 79),
        2,
    );
    let mut out = std::io::Cursor::new(Vec::new());
    image::DynamicImage::ImageRgba8(img)
        .write_to(&mut out, image::ImageFormat::Png)
        .map_err(|e| format!("Cannot encode quote card: {e}"))?;
    Ok(out.into_inner())
}
fn wrap_text(text: &str, max_chars: usize) -> Vec<String> {
    let mut lines = Vec::new();
    for para in text.split('\n') {
        let mut cur = String::new();
        for word in para.split_whitespace() {
            if !cur.is_empty() && cur.chars().count() + word.chars().count() + 1 > max_chars {
                lines.push(cur);
                cur = String::new();
            }
            if !cur.is_empty() {
                cur.push(' ');
            }
            cur.push_str(word);
        }
        if !cur.is_empty() {
            lines.push(cur);
        }
    }
    lines
}
const FONT: [&str; 57] = [
    "01110 10001 10001 11111 10001 10001 10001",
    "11110 10001 10001 11110 10001 10001 11110",
    "01110 10001 10000 10000 10000 10001 01110",
    "11110 10001 10001 10001 10001 10001 11110",
    "11111 10000 10000 11110 10000 10000 11111",
    "11111 10000 10000 11110 10000 10000 10000",
    "01110 10001 10000 10111 10001 10001 01111",
    "10001 10001 10001 11111 10001 10001 10001",
    "01110 00100 00100 00100 00100 00100 01110",
    "00111 00010 00010 00010 10010 10010 01100",
    "10001 10010 10100 11000 10100 10010 10001",
    "10000 10000 10000 10000 10000 10000 11111",
    "10001 11011 10101 10101 10001 10001 10001",
    "10001 11001 10101 10011 10001 10001 10001",
    "01110 10001 10001 10001 10001 10001 01110",
    "11110 10001 10001 11110 10000 10000 10000",
    "01110 10001 10001 10001 10101 10010 01101",
    "11110 10001 10001 11110 10100 10010 10001",
    "01111 10000 10000 01110 00001 00001 11110",
    "11111 00100 00100 00100 00100 00100 00100",
    "10001 10001 10001 10001 10001 10001 01110",
    "10001 10001 10001 10001 10001 01010 00100",
    "10001 10001 10001 10101 10101 10101 01010",
    "10001 10001 01010 00100 01010 10001 10001",
    "10001 10001 01010 00100 00100 00100 00100",
    "11111 00001 00010 00100 01000 10000 11111",
    "00100 01110 10101 00100 00100 00100 00100",
    "00100 00100 00100 00000 00100 00100 00100",
    "00000 00100 00100 00000 00100 00100 00000",
    "00100 01010 10001 00000 00000 00000 00000",
    "00000 00000 00000 00000 00000 01100 01100",
    "00000 00000 01110 00001 01111 10001 01111",
    "10000 10000 11110 10001 10001 10001 11110",
    "00000 00000 01110 10000 10000 10000 01110",
    "00001 00001 01111 10001 10001 10001 01111",
    "00000 00000 01110 10001 11111 10000 01110",
    "00110 01001 01000 11100 01000 01000 01000",
    "00000 01111 10001 10001 01111 00001 01110",
    "10000 10000 11110 10001 10001 10001 10001",
    "00100 00000 01100 00100 00100 00100 01110",
    "00010 00000 00110 00010 00010 10010 01100",
    "10000 10000 10010 10100 11000 10100 10010",
    "01100 00100 00100 00100 00100 00100 01110",
    "00000 00000 11010 10101 10101 10101 10101",
    "00000 00000 11110 10001 10001 10001 10001",
    "00000 00000 01110 10001 10001 10001 01110",
    "00000 00000 11110 10001 11110 10000 10000",
    "00000 00000 01111 10001 01111 00001 00001",
    "00000 00000 10110 11001 10000 10000 10000",
    "00000 00000 01111 10000 01110 00001 11110",
    "01000 01000 11100 01000 01000 01001 00110",
    "00000 00000 10001 10001 10001 10011 01101",
    "00000 00000 10001 10001 10001 01010 00100",
    "00000 00000 10001 10001 10101 10101 01010",
    "00000 00000 10001 01010 00100 01010 10001",
    "00000 00000 10001 10001 01111 00001 01110",
    "00000 00000 11111 00010 00100 01000 11111",
];
fn glyph(ch: char) -> Option<usize> {
    let idx = match ch {
        'A'..='Z' => (ch as u8 - b'A') as usize,
        '+' => 26,
        '-' => 27,
        ':' => 28,
        '\'' => 29,
        '.' => 30,
        'a'..='z' => 31 + (ch as u8 - b'a') as usize,
        _ => return None,
    };
    (idx < FONT.len()).then_some(idx)
}
fn draw_text(
    img: &mut ImageBuffer<Rgba<u8>, Vec<u8>>,
    text: &str,
    x0: u32,
    y0: u32,
    color: (u8, u8, u8),
    scale: u32,
) {
    let mut x = x0;
    for ch in text.chars() {
        if ch == ' ' {
            x += 6 * scale;
            continue;
        }
        if let Some(idx) = glyph(ch) {
            for (row, bits) in FONT[idx].split_whitespace().enumerate() {
                for (col, bit) in bits.chars().enumerate() {
                    if bit == '1' {
                        for dy in 0..scale {
                            for dx in 0..scale {
                                let px = x + col as u32 * scale + dx;
                                let py = y0 + row as u32 * scale + dy;
                                if px < img.width() && py < img.height() {
                                    img.put_pixel(px, py, Rgba([color.0, color.1, color.2, 255]));
                                }
                            }
                        }
                    }
                }
            }
        }
        x += 6 * scale;
        if x > img.width().saturating_sub(6 * scale) {
            break;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_opds_feed_entries() {
        let xml = r#"<?xml version="1.0" encoding="UTF-8"?>
        <feed xmlns="http://www.w3.org/2005/Atom">
          <entry>
            <title>Pride &amp; Prejudice</title>
            <author><name>Jane Austen</name></author>
            <summary>A classic novel</summary>
            <link rel="http://opds-spec.org/acquisition" href="https://example.com/pride.epub" type="application/epub+zip"/>
          </entry>
          <entry>
            <title>More books</title>
            <link rel="subsection" href="https://example.com/feed.atom" type="application/atom+xml"/>
          </entry>
        </feed>"#;
        let entries = parse_opds_feed(xml);
        assert_eq!(entries.len(), 2);
        assert_eq!(entries[0].title, "Pride & Prejudice");
        assert_eq!(entries[0].author, "Jane Austen");
        assert_eq!(entries[0].format, "EPUB");
        assert_eq!(
            entries[0].download_url.as_deref(),
            Some("https://example.com/pride.epub")
        );
        assert_eq!(
            entries[1].feed_url.as_deref(),
            Some("https://example.com/feed.atom")
        );
    }

    #[test]
    fn encrypted_backup_roundtrip() {
        let plain = r#"{"books":[{"title":"Test"}]}"#;
        let env = encrypt_backup(plain, "correct horse battery staple", "unit test").unwrap();
        assert!(!env.contains("Test"));
        assert_eq!(
            decrypt_backup(&env, "correct horse battery staple").unwrap(),
            plain
        );
        assert!(decrypt_backup(&env, "wrong passphrase").is_err());
        assert!(encrypt_backup(plain, "", "unit test").is_err());
    }

    #[test]
    fn detects_local_endpoints() {
        assert!(is_local_endpoint(
            "http://127.0.0.1:11434/v1/chat/completions"
        ));
        assert!(is_local_endpoint("http://localhost:8080/opds"));
        assert!(!is_local_endpoint(
            "https://api.openai.com/v1/chat/completions"
        ));
    }

    #[test]
    fn renders_quote_card_png() {
        let png = render_quote_card("A quiet place to read", "ReaderEX Test", "#1B4D43").unwrap();
        assert!(png.starts_with(b"\x89PNG\r\n\x1a\n"));
        assert!(png.len() > 1000);
    }
}
