//! Pure-Rust document parsers ported from the Android Kotlin engines and Readest reference.

pub mod legacy;
pub mod media;

use crate::html::{html_to_plain_text, parse_html, sanitize_html, span_text, Block};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::fs;
use std::io::Read;
use std::path::{Path, PathBuf};
use zip::ZipArchive;

/// 20 MiB cap for a single archive entry (mirrors Android `ArchiveSanitizer`).
pub const MAX_SINGLE_ENTRY_BYTES: u64 = 20 * 1024 * 1024;
/// 120 MiB cumulative decompression cap.
pub const MAX_TOTAL_UNCOMPRESSED_BYTES: u64 = 120 * 1024 * 1024;
/// Maximum ZIP entry count.
pub const MAX_ENTRY_COUNT: usize = 4_000;
/// Maximum supported input file size.
pub const MAX_FILE_BYTES: u64 = 80 * 1024 * 1024;

/// Decoded RGBA image for CBZ pages and embedded book illustrations.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ImageData {
    pub width: u32,
    pub height: u32,
    /// RGBA8 pixels, row-major.
    pub rgba: Vec<u8>,
}

/// A single reading unit (chapter, section, or page).
#[derive(Debug, Clone, Default)]
pub struct Chapter {
    pub title: String,
    pub html: String,
    pub plain: String,
    pub word_count: u64,
    /// Images referenced by the chapter, keyed by `src`.
    pub images: HashMap<String, ImageData>,
    /// Full-page image for comic/PDF raster formats.
    pub page_image: Option<ImageData>,
}

/// Fully parsed book ready for the reader UI.
#[derive(Debug, Clone, Default)]
pub struct ParsedDocument {
    pub title: String,
    pub author: String,
    pub format: String,
    pub chapters: Vec<Chapter>,
}

impl ParsedDocument {
    /// Total word count across all chapters.
    pub fn total_words(&self) -> u64 {
        self.chapters.iter().map(|c| c.word_count).sum()
    }
}

/// Creates a chapter from already-sanitized HTML and its plain text.
pub fn chapter_from_html(title: String, html: &str, plain: &str) -> Chapter {
    Chapter {
        title,
        html: html.to_owned(),
        plain: plain.to_owned(),
        word_count: count_words(plain),
        images: HashMap::new(),
        page_image: None,
    }
}

/// Counts whitespace-separated words.
pub fn count_words(text: &str) -> u64 {
    text.split_whitespace().filter(|s| !s.is_empty()).count() as u64
}

/// Escapes HTML special characters for generated chapter markup.
pub fn escape_html(text: &str) -> String {
    text.replace('&', "&amp;")
        .replace('<', "&lt;")
        .replace('>', "&gt;")
        .replace('"', "&quot;")
}

/// Detects a book format from its file extension.
pub fn detect_format(path: &Path) -> String {
    let ext = path
        .extension()
        .and_then(|e| e.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();
    match ext.as_str() {
        "epub" => "EPUB",
        "pdf" => "PDF",
        "fb2" => "FB2",
        "cbz" => "CBZ",
        "cbr" => "CBZ",
        "mobi" | "prc" => "MOBI",
        "azw3" | "azw" => "AZW3",
        "djvu" | "djv" => "DJVU",
        "docx" => "DOCX",
        "odt" => "ODT",
        "rtf" => "RTF",
        "html" | "htm" | "xhtml" => "HTML",
        "md" | "markdown" => "MD",
        _ => "TXT",
    }
    .to_owned()
}

/// Computes a lowercase hex SHA-256 digest of a file.
pub fn sha256_file(path: &Path) -> Result<String, String> {
    use sha2::{Digest, Sha256};
    let mut hasher = Sha256::new();
    let mut file = fs::File::open(path).map_err(|e| e.to_string())?;
    let mut buf = [0u8; 8192];
    loop {
        let n = file.read(&mut buf).map_err(|e| e.to_string())?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(hex::encode(hasher.finalize()))
}

/// Parses a document using the format detected from its extension.
pub fn parse_document(path: &Path) -> Result<ParsedDocument, String> {
    let meta = fs::metadata(path).map_err(|e| format!("Cannot read file: {e}"))?;
    if meta.len() == 0 || meta.len() > MAX_FILE_BYTES {
        return Err("File is empty or exceeds the 80 MB limit.".to_owned());
    }
    let bytes = fs::read(path).map_err(|e| e.to_string())?;
    let format = detect_format(path);
    let fallback = path
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("Untitled")
        .replace('_', " ")
        .trim()
        .to_owned();
    let fallback = if fallback.is_empty() {
        "Untitled".to_owned()
    } else {
        fallback.clone()
    };
    let mut doc = match format.as_str() {
        "EPUB" => parse_epub(&bytes, &fallback),
        "FB2" => legacy::parse_fb2(&bytes, &fallback),
        "MOBI" | "AZW3" => legacy::parse_mobi(&bytes, &fallback),
        "DJVU" => legacy::parse_djvu(&bytes, &fallback),
        "RTF" => legacy::parse_rtf(&bytes, &fallback),
        "DOCX" => parse_docx(&bytes, &fallback),
        "ODT" => parse_odt(&bytes, &fallback),
        "CBZ" => media::parse_cbz(&bytes, &fallback),
        "PDF" => media::parse_pdf(&bytes, &fallback),
        "HTML" => {
            let text = String::from_utf8_lossy(&bytes);
            let clean = sanitize_html(&text);
            let body = html_to_plain_text(&clean);
            let title = extract_html_title(&text).unwrap_or_else(|| fallback.clone());
            Ok(ParsedDocument {
                title: title.clone(),
                author: String::new(),
                format,
                chapters: vec![chapter_from_html(title, &clean, &body)],
            })
        }
        _ => {
            let text = String::from_utf8_lossy(&bytes).into_owned();
            let is_markdown = format == "MD";
            let chapters = split_text_markdown(&text, &fallback, is_markdown);
            Ok(ParsedDocument {
                title: text
                    .lines()
                    .find(|l| l.starts_with("# "))
                    .map(|l| l.trim_start_matches("# ").trim().to_owned())
                    .filter(|t| !t.is_empty())
                    .unwrap_or_else(|| fallback.clone()),
                author: String::new(),
                format,
                chapters,
            })
        }
    }?;
    if doc.title.trim().is_empty() {
        doc.title = fallback;
    }
    if doc.chapters.is_empty() {
        return Err("Document contains no readable text.".to_owned());
    }
    Ok(doc)
}

/// Extracts the document title from an HTML `<title>` element.
fn extract_html_title(raw: &str) -> Option<String> {
    let lower = raw.to_ascii_lowercase();
    let open = lower.find("<title")?;
    let gt = lower[open..].find('>')? + open;
    let close = lower[gt..].find("</title")? + gt;
    let title = crate::html::decode_entities(raw[gt + 1..close].trim());
    let title = title.split_whitespace().collect::<Vec<_>>().join(" ");
    (!title.is_empty()).then_some(title)
}

fn split_text_markdown(raw: &str, fallback: &str, is_markdown: bool) -> Vec<Chapter> {
    let mut sections: Vec<(String, String)> = Vec::new();
    let mut title = fallback.to_owned();
    let mut body = String::new();
    for line in raw.lines() {
        if let Some(heading) = line.strip_prefix("## ") {
            if !body.trim().is_empty() {
                sections.push((title.clone(), body.clone()));
                body.clear();
            }
            title = heading.trim().to_owned();
            if title.is_empty() {
                title = format!("Section {}", sections.len() + 1);
            }
        } else if line.starts_with("# ") && sections.is_empty() && body.trim().is_empty() {
            title = line.trim_start_matches("# ").trim().to_owned();
        } else {
            body.push_str(line);
            body.push('\n');
        }
    }
    if !body.trim().is_empty() {
        sections.push((title, body));
    }
    if sections.is_empty() {
        let clean = raw.trim();
        return vec![chapter_from_html(
            fallback.to_owned(),
            &text_to_html(clean, is_markdown),
            clean,
        )];
    }
    sections
        .into_iter()
        .map(|(t, b)| {
            let text = b.trim();
            chapter_from_html(t, &text_to_html(text, is_markdown), text)
        })
        .collect()
}

fn text_to_html(text: &str, markdown: bool) -> String {
    text.split("\n\n")
        .map(str::trim)
        .filter(|p| !p.is_empty())
        .map(|p| {
            if markdown {
                let html = if let Some(quote) = p.strip_prefix("> ") {
                    format!("<blockquote>{}</blockquote>", markdown_inline(quote))
                } else if p
                    .lines()
                    .all(|l| l.trim_start().starts_with("- ") || l.trim_start().starts_with("* "))
                {
                    let items = p
                        .lines()
                        .map(|l| {
                            format!("<li>{}</li>", markdown_inline(l.trim_start()[2..].trim()))
                        })
                        .collect::<String>();
                    format!("<ul>{items}</ul>")
                } else {
                    format!("<p>{}</p>", markdown_inline(p).replace('\n', "<br/>"))
                };
                sanitize_html(&html)
            } else {
                format!("<p>{}</p>", escape_html(p).replace('\n', "<br/>"))
            }
        })
        .collect::<Vec<_>>()
        .join("\n")
}

fn markdown_inline(text: &str) -> String {
    let mut out = String::with_capacity(text.len());
    let mut chars = text.chars().peekable();
    let mut bold = false;
    let mut italic = false;
    let mut code = false;
    while let Some(c) = chars.next() {
        if c == '`' {
            out.push_str(if code { "</code>" } else { "<code>" });
            code = !code;
            continue;
        }
        if code {
            out.push_str(&escape_html(&c.to_string()));
            continue;
        }
        if c == '*' && chars.peek() == Some(&'*') {
            chars.next();
            out.push_str(if bold { "</strong>" } else { "<strong>" });
            bold = !bold;
            continue;
        }
        if c == '_' || (c == '*' && !bold) {
            out.push_str(if italic { "</em>" } else { "<em>" });
            italic = !italic;
            continue;
        }
        if c == '[' {
            let label: String = chars.clone().take_while(|&ch| ch != ']').collect();
            if label.len() <= 200 {
                let skip = label.chars().count() + 1;
                for _ in 0..skip {
                    chars.next();
                }
                if chars.next() == Some('(') {
                    let url: String = chars.clone().take_while(|&ch| ch != ')').collect();
                    for _ in 0..url.chars().count() + 1 {
                        chars.next();
                    }
                    let safe = url.starts_with("http://") || url.starts_with("https://");
                    if safe {
                        out.push_str(&format!(
                            "<a href=\"{}\">{}</a>",
                            escape_html(&url),
                            escape_html(&label)
                        ));
                    } else {
                        out.push_str(&escape_html(&label));
                    }
                    continue;
                }
            }
        }
        out.push_str(&escape_html(&c.to_string()));
    }
    if bold {
        out.push_str("</strong>");
    }
    if italic {
        out.push_str("</em>");
    }
    if code {
        out.push_str("</code>");
    }
    out
}

/// Safe ZIP reader enforcing entry count, path hygiene, and decompression limits.
pub struct SafeZip<'a> {
    archive: ZipArchive<std::io::Cursor<&'a [u8]>>,
    /// Exact normalized path -> archive index.
    entries: HashMap<String, usize>,
    /// Lowercase normalized path -> archive index (case-insensitive fallback).
    lower_entries: HashMap<String, usize>,
    total_read: u64,
}

impl<'a> SafeZip<'a> {
    pub fn open(bytes: &'a [u8]) -> Result<Self, String> {
        let mut archive = ZipArchive::new(std::io::Cursor::new(bytes))
            .map_err(|e| format!("Invalid ZIP archive: {e}"))?;
        if archive.len() > MAX_ENTRY_COUNT {
            return Err("Archive contains too many entries.".to_owned());
        }
        let mut entries = HashMap::new();
        let mut lower_entries = HashMap::new();
        for idx in 0..archive.len() {
            let name = match archive.by_index(idx) {
                Ok(f) => f
                    .name()
                    .replace('\\', "/")
                    .trim_start_matches('/')
                    .to_owned(),
                Err(e) => return Err(format!("Invalid ZIP entry: {e}")),
            };
            lower_entries
                .entry(name.to_ascii_lowercase())
                .or_insert(idx);
            entries.insert(name, idx);
        }
        Ok(Self {
            archive,
            entries,
            lower_entries,
            total_read: 0,
        })
    }

    pub fn entry_names(&mut self) -> Vec<String> {
        self.entries.keys().cloned().collect()
    }

    /// Reads one entry by exact or case-insensitive normalized path.
    pub fn read_entry(&mut self, entry_path: &str) -> Result<Option<Vec<u8>>, String> {
        let normalized = entry_path.trim_start_matches('/').replace('\\', "/");
        validate_archive_name(&normalized)
            .map_err(|e| format!("Unsafe archive path rejected ({entry_path}): {e}"))?;
        let idx = self
            .entries
            .get(&normalized)
            .or_else(|| self.lower_entries.get(&normalized.to_ascii_lowercase()))
            .copied();
        let Some(idx) = idx else { return Ok(None) };
        let mut file = self.archive.by_index(idx).map_err(|e| e.to_string())?;
        if file.size() > MAX_SINGLE_ENTRY_BYTES {
            return Err("Archive entry exceeds the 20 MB limit.".to_owned());
        }
        let mut out = Vec::with_capacity(file.size() as usize);
        let mut buf = [0u8; 8192];
        loop {
            let n = file.read(&mut buf).map_err(|e| e.to_string())?;
            if n == 0 {
                break;
            }
            if (out.len() as u64) + (n as u64) > MAX_SINGLE_ENTRY_BYTES
                || self.total_read + (n as u64) > MAX_TOTAL_UNCOMPRESSED_BYTES
            {
                return Err("Archive exceeds decompression safety limits.".to_owned());
            }
            out.extend_from_slice(&buf[..n]);
            self.total_read += n as u64;
        }
        Ok(Some(out))
    }
}

/// Resolves a relative EPUB href against the OPF directory with traversal protection.
pub fn resolve_relative(opf_dir: &str, href: &str) -> String {
    let href = href
        .split('#')
        .next()
        .unwrap_or(href)
        .split('?')
        .next()
        .unwrap_or(href);
    let href = percent_decode(href);
    if opf_dir.is_empty() {
        return href.trim_start_matches('/').to_owned();
    }
    let combined = format!("{opf_dir}/{href}");
    let mut parts: Vec<&str> = Vec::new();
    for segment in combined.split('/') {
        match segment {
            "" | "." => {}
            ".." => {
                parts.pop();
            }
            other => parts.push(other),
        }
    }
    parts.join("/")
}

fn percent_decode(input: &str) -> String {
    let bytes = input.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            if let Ok(s) = std::str::from_utf8(&bytes[i + 1..i + 3]) {
                if let Ok(hex_val) = u8::from_str_radix(s, 16) {
                    out.push(hex_val);
                    i += 3;
                    continue;
                }
            }
        }
        out.push(bytes[i]);
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}

/// Parses an EPUB 2/3 archive with metadata, spine, TOC headings, and images.
pub fn parse_epub(bytes: &[u8], fallback_title: &str) -> Result<ParsedDocument, String> {
    let mut zip = SafeZip::open(bytes)?;
    let container = zip
        .read_entry("META-INF/container.xml")?
        .ok_or("Invalid EPUB: missing META-INF/container.xml.")?;
    let opf_path = extract_rootfile_path(&String::from_utf8_lossy(&container))
        .ok_or("Invalid EPUB: no OPF rootfile in container.xml.")?;
    let opf_dir = opf_path.rsplit_once('/').map(|(d, _)| d).unwrap_or("");
    let opf = zip
        .read_entry(&opf_path)?
        .ok_or("Invalid EPUB: missing package document.")?;
    let opf_text = String::from_utf8_lossy(&opf);

    let mut title = String::new();
    let mut author = String::new();
    let mut manifest: HashMap<String, String> = HashMap::new();
    let mut spine: Vec<String> = Vec::new();
    let mut reader = quick_xml::Reader::from_str(&opf_text);
    reader.config_mut().trim_text(true);
    let mut buf = Vec::new();
    loop {
        match reader.read_event_into(&mut buf) {
            Ok(quick_xml::events::Event::Start(e)) | Ok(quick_xml::events::Event::Empty(e)) => {
                let local = local_name(e.name().as_ref());
                match local.as_str() {
                    "title" if title.is_empty() => {
                        if let Ok(text) = reader.read_text(e.name()) {
                            title = text_content(&text).trim().to_owned();
                        }
                    }
                    "creator" if author.is_empty() => {
                        if let Ok(text) = reader.read_text(e.name()) {
                            author = text_content(&text).trim().to_owned();
                        }
                    }
                    "item" => {
                        let mut id = String::new();
                        let mut href = String::new();
                        let mut media = String::new();
                        for attr in e.attributes().flatten() {
                            match local_name(attr.key.as_ref()).as_str() {
                                "id" => id = decode_attr_bytes(&attr.value),
                                "href" => href = decode_attr_bytes(&attr.value),
                                "media-type" => media = decode_attr_bytes(&attr.value),
                                _ => {}
                            }
                        }
                        if !id.is_empty()
                            && !href.is_empty()
                            && (media.contains("html") || media.contains("xml") || media.is_empty())
                        {
                            manifest.insert(id, href);
                        }
                    }
                    "itemref" => {
                        for attr in e.attributes().flatten() {
                            if local_name(attr.key.as_ref()) == "idref" {
                                spine.push(decode_attr_bytes(&attr.value));
                            }
                        }
                    }
                    _ => {}
                }
            }
            Ok(quick_xml::events::Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
        buf.clear();
    }

    let mut chapters = Vec::new();
    for idref in &spine {
        let Some(href) = manifest.get(idref) else {
            continue;
        };
        let resolved = resolve_relative(opf_dir, href);
        let Some(raw) = zip.read_entry(&resolved).ok().flatten() else {
            continue;
        };
        let html = sanitize_html(&String::from_utf8_lossy(&raw));
        let plain = html_to_plain_text(&html);
        if plain.trim().is_empty() {
            continue;
        }
        let mut chapter =
            chapter_from_html(format!("Chapter {}", chapters.len() + 1), &html, &plain);
        let doc = parse_html(&html);
        if let Some(Block::Heading(_, spans)) = doc
            .blocks
            .iter()
            .find(|b| matches!(b, Block::Heading(_, _)))
        {
            let heading = span_text(spans).trim().to_owned();
            if !heading.is_empty() {
                chapter.title = heading.chars().take(90).collect();
            }
        }
        let chapter_dir = resolved.rsplit_once('/').map(|(d, _)| d).unwrap_or("");
        for image_src in &doc.image_sources {
            if image_src.to_ascii_lowercase().starts_with("http")
                || image_src.to_ascii_lowercase().starts_with("data:")
            {
                continue;
            }
            let candidates = [
                resolve_relative(chapter_dir, image_src),
                resolve_relative(opf_dir, image_src),
                image_src.trim_start_matches('/').to_owned(),
            ];
            for path in &candidates {
                if let Ok(Some(bytes)) = zip.read_entry(path) {
                    if let Some(data) = decode_image(&bytes) {
                        chapter.images.insert(image_src.clone(), data);
                    }
                    break;
                }
            }
        }
        chapters.push(chapter);
    }
    if chapters.is_empty() {
        return Err("EPUB contains no readable chapters.".to_owned());
    }
    Ok(ParsedDocument {
        title: if title.is_empty() {
            fallback_title.to_owned()
        } else {
            title
        },
        author,
        format: "EPUB".to_owned(),
        chapters,
    })
}

fn extract_rootfile_path(container: &str) -> Option<String> {
    let mut reader = quick_xml::Reader::from_str(container);
    let mut buf = Vec::new();
    loop {
        match reader.read_event_into(&mut buf) {
            Ok(quick_xml::events::Event::Empty(e)) | Ok(quick_xml::events::Event::Start(e)) => {
                if local_name(e.name().as_ref()) == "rootfile" {
                    for attr in e.attributes().flatten() {
                        if local_name(attr.key.as_ref()) == "full-path" {
                            let value = decode_attr_bytes(&attr.value).trim().to_owned();
                            if !value.is_empty() {
                                return Some(value);
                            }
                        }
                    }
                }
            }
            Ok(quick_xml::events::Event::Eof) | Err(_) => break,
            _ => {}
        }
        buf.clear();
    }
    None
}

/// Strips XML namespace prefixes from tag/attribute names.
pub fn local_name(raw: &[u8]) -> String {
    let s = String::from_utf8_lossy(raw);
    s.rsplit_once(':')
        .map(|(_, local)| local)
        .unwrap_or(&s)
        .to_ascii_lowercase()
}

/// Decodes XML text events, unescaping entities.
pub fn text_content(text: &quick_xml::events::BytesText<'_>) -> String {
    let decoded = text.decode().unwrap_or_default();
    match quick_xml::escape::unescape(&decoded) {
        Ok(cow) => cow.into_owned(),
        Err(_) => decoded.into_owned(),
    }
}

fn decode_attr_bytes(value: &[u8]) -> String {
    let raw = String::from_utf8_lossy(value);
    let unescaped = match quick_xml::escape::unescape(&raw) {
        Ok(cow) => cow.into_owned(),
        Err(_) => raw.into_owned(),
    };
    percent_decode(&unescaped)
}

/// Maximum dimension of any decoded illustration or scanned page.
pub const MAX_IMAGE_DIMENSION: u32 = 2048;

/// Decodes image bytes into RGBA8 for egui textures, downsampling oversized images.
pub fn decode_image(bytes: &[u8]) -> Option<ImageData> {
    decode_image_scaled(bytes, MAX_IMAGE_DIMENSION)
}

/// Decodes image bytes and caps the longest side to `max_dimension_px` to bound texture memory.
pub fn decode_image_scaled(bytes: &[u8], max_dimension_px: u32) -> Option<ImageData> {
    let img = image::load_from_memory(bytes).ok()?;
    let max_side = img.width().max(img.height());
    let img = if max_side > max_dimension_px {
        let ratio = max_dimension_px as f32 / max_side as f32;
        let w = ((img.width() as f32 * ratio).round() as u32).max(1);
        let h = ((img.height() as f32 * ratio).round() as u32).max(1);
        img.resize(w, h, image::imageops::FilterType::Triangle)
    } else {
        img
    };
    let rgba = img.to_rgba8();
    Some(ImageData {
        width: rgba.width(),
        height: rgba.height(),
        rgba: rgba.into_raw(),
    })
}

/// Parses DOCX (`word/document.xml`) into heading-delimited chapters.
pub fn parse_docx(bytes: &[u8], fallback_title: &str) -> Result<ParsedDocument, String> {
    let mut zip = SafeZip::open(bytes)?;
    let raw = zip
        .read_entry("word/document.xml")?
        .ok_or("Invalid DOCX: missing word/document.xml.")?;
    let mut sections: Vec<(String, Vec<String>)> = Vec::new();
    let mut current_title = fallback_title.to_owned();
    let mut current_paras = Vec::new();
    let mut para_buf = String::new();
    let mut in_paragraph = false;
    let mut in_text = false;
    let mut is_heading = false;

    let xml = String::from_utf8_lossy(&raw);
    let mut reader = quick_xml::Reader::from_str(&xml);
    reader.config_mut().trim_text(false);
    let mut buf = Vec::new();
    loop {
        match reader.read_event_into(&mut buf) {
            Ok(quick_xml::events::Event::Start(e)) => {
                match local_name(e.name().as_ref()).as_str() {
                    "p" => {
                        in_paragraph = true;
                        is_heading = false;
                        para_buf.clear();
                    }
                    "pstyle" if in_paragraph => {
                        for attr in e.attributes().flatten() {
                            if local_name(attr.key.as_ref()) == "val" {
                                let style = decode_attr_bytes(&attr.value);
                                if style.to_ascii_lowercase().contains("heading")
                                    || style.eq_ignore_ascii_case("title")
                                {
                                    is_heading = true;
                                }
                            }
                        }
                    }
                    "t" if in_paragraph => in_text = true,
                    "tab" if in_paragraph => para_buf.push(' '),
                    "br" if in_paragraph => para_buf.push('\n'),
                    _ => {}
                }
            }
            Ok(quick_xml::events::Event::Text(e)) if in_text => {
                para_buf.push_str(&text_content(&e));
            }
            Ok(quick_xml::events::Event::End(e)) => match local_name(e.name().as_ref()).as_str() {
                "t" => in_text = false,
                "p" => {
                    let text = para_buf.trim().to_owned();
                    if !text.is_empty() {
                        if is_heading && text.chars().count() <= 140 {
                            if !current_paras.is_empty() {
                                sections.push((
                                    std::mem::take(&mut current_title),
                                    std::mem::take(&mut current_paras),
                                ));
                            }
                            current_title = text;
                        } else {
                            current_paras.push(text);
                        }
                    }
                    in_paragraph = false;
                    in_text = false;
                    para_buf.clear();
                }
                _ => {}
            },
            Ok(quick_xml::events::Event::Eof) | Err(_) => break,
            _ => {}
        }
        buf.clear();
    }
    if !current_paras.is_empty() {
        sections.push((current_title, current_paras));
    }
    build_sections_document(sections, fallback_title, "DOCX")
}

/// Parses ODT (`content.xml`) into heading-delimited chapters.
pub fn parse_odt(bytes: &[u8], fallback_title: &str) -> Result<ParsedDocument, String> {
    let mut zip = SafeZip::open(bytes)?;
    let raw = zip
        .read_entry("content.xml")?
        .ok_or("Invalid ODT: missing content.xml.")?;
    let mut sections: Vec<(String, Vec<String>)> = Vec::new();
    let mut current_title = fallback_title.to_owned();
    let mut current_paras = Vec::new();
    let mut block_depth = 0u32;
    let mut current_is_heading = false;
    let mut buf_text = String::new();

    let xml = String::from_utf8_lossy(&raw);
    let mut reader = quick_xml::Reader::from_str(&xml);
    reader.config_mut().trim_text(false);
    let mut buf = Vec::new();
    loop {
        match reader.read_event_into(&mut buf) {
            Ok(quick_xml::events::Event::Start(e)) => {
                match local_name(e.name().as_ref()).as_str() {
                    "h" => {
                        block_depth += 1;
                        if block_depth == 1 {
                            current_is_heading = true;
                            buf_text.clear();
                        }
                    }
                    "p" => {
                        block_depth += 1;
                        if block_depth == 1 {
                            current_is_heading = false;
                            buf_text.clear();
                        }
                    }
                    "line-break" if block_depth > 0 => buf_text.push('\n'),
                    "tab" | "s" if block_depth > 0 => buf_text.push(' '),
                    _ => {}
                }
            }
            Ok(quick_xml::events::Event::Text(e)) if block_depth > 0 => {
                buf_text.push_str(&text_content(&e));
            }
            Ok(quick_xml::events::Event::End(e)) => {
                let name = local_name(e.name().as_ref());
                if name == "h" || name == "p" {
                    if block_depth == 1 {
                        let text = buf_text.trim().to_owned();
                        if !text.is_empty() {
                            if current_is_heading && text.chars().count() <= 140 {
                                if !current_paras.is_empty() {
                                    sections.push((
                                        std::mem::take(&mut current_title),
                                        std::mem::take(&mut current_paras),
                                    ));
                                }
                                current_title = text;
                            } else {
                                current_paras.push(text);
                            }
                        }
                    }
                    block_depth = block_depth.saturating_sub(1);
                }
            }
            Ok(quick_xml::events::Event::Eof) | Err(_) => break,
            _ => {}
        }
        buf.clear();
    }
    if !current_paras.is_empty() {
        sections.push((current_title, current_paras));
    }
    build_sections_document(sections, fallback_title, "ODT")
}

fn build_sections_document(
    sections: Vec<(String, Vec<String>)>,
    fallback_title: &str,
    format: &str,
) -> Result<ParsedDocument, String> {
    let chapters = sections
        .into_iter()
        .enumerate()
        .map(|(idx, (title, paras))| {
            let plain = paras.join("\n\n");
            let html = paras
                .iter()
                .map(|p| format!("<p>{}</p>", escape_html(p).replace('\n', "<br/>")))
                .collect::<Vec<_>>()
                .join("\n");
            chapter_from_html(
                if title.is_empty() {
                    format!("Section {}", idx + 1)
                } else {
                    title
                },
                &html,
                &plain,
            )
        })
        .collect::<Vec<_>>();
    if chapters.is_empty() {
        return Err(format!("{format} contains no readable paragraphs."));
    }
    Ok(ParsedDocument {
        title: fallback_title.to_owned(),
        author: String::new(),
        format: format.to_owned(),
        chapters,
    })
}

/// Validates that a relative archive entry path stays inside its sandbox.
pub fn validate_archive_name(name: &str) -> Result<PathBuf, String> {
    security_core::safe_archive_destination(Path::new("/sandbox"), name).map_err(|e| e.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use std::time::{SystemTime, UNIX_EPOCH};

    fn temp_path(ext: &str) -> PathBuf {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        std::env::temp_dir().join(format!("readerex-test-{nanos}.{ext}"))
    }

    #[test]
    fn parses_markdown_with_headings_and_inline_styles() {
        let path = temp_path("md");
        fs::write(&path, "# My Book\n\n## First\n\nHello **world** and *friends*.\n\n## Second\n\n- one\n- two\n").unwrap();
        let doc = parse_document(&path).unwrap();
        let _ = fs::remove_file(&path);
        assert_eq!(doc.title, "My Book");
        assert_eq!(doc.chapters.len(), 2);
        assert_eq!(doc.chapters[0].title, "First");
        assert!(doc.chapters[0].html.contains("<strong>world</strong>"));
        assert!(doc.chapters[1].html.contains("<ul>"));
    }

    #[test]
    fn parses_html_title_and_ignores_unsafe_markup() {
        let path = temp_path("html");
        fs::write(&path, "<html><head><title>Café &amp; Tea</title></head><body><p>Hello</p><script>alert(1)</script></body></html>").unwrap();
        let doc = parse_document(&path).unwrap();
        let _ = fs::remove_file(&path);
        assert_eq!(doc.title, "Café & Tea");
        assert!(doc.chapters[0].html.contains("Hello"));
        assert!(!doc.chapters[0].html.contains("<script"));
    }

    #[test]
    fn parses_epub_container_with_multiple_chapters() {
        let mut zip = zip::ZipWriter::new(std::io::Cursor::new(Vec::new()));
        zip.start_file(
            "META-INF/container.xml",
            zip::write::SimpleFileOptions::default(),
        )
        .unwrap();
        zip.write_all(b"<?xml version=\"1.0\"?><container><rootfiles><rootfile full-path=\"OEBPS/content.opf\"/></rootfiles></container>").unwrap();
        zip.start_file(
            "OEBPS/content.opf",
            zip::write::SimpleFileOptions::default(),
        )
        .unwrap();
        zip.write_all(b"<?xml version=\"1.0\"?><package><metadata><dc:title>EPUB Sample</dc:title><dc:creator>Ada</dc:creator></metadata><manifest><item id=\"c1\" href=\"Text/ch1.xhtml\"/><item id=\"c2\" href=\"Text/ch2.xhtml\"/></manifest><spine><itemref idref=\"c1\"/><itemref idref=\"c2\"/></spine></package>").unwrap();
        zip.start_file(
            "OEBPS/Text/ch1.xhtml",
            zip::write::SimpleFileOptions::default(),
        )
        .unwrap();
        zip.write_all(b"<html><body><h1>Chapter One</h1><p>Some text here.</p></body></html>")
            .unwrap();
        zip.start_file(
            "OEBPS/Text/ch2.xhtml",
            zip::write::SimpleFileOptions::default(),
        )
        .unwrap();
        zip.write_all(b"<html><body><h1>Chapter Two</h1><p>More text here.</p></body></html>")
            .unwrap();
        let bytes = zip.finish().unwrap().into_inner();
        let path = temp_path("epub");
        fs::write(&path, &bytes).unwrap();
        let doc = parse_document(&path).unwrap();
        let _ = fs::remove_file(&path);
        assert_eq!(doc.title, "EPUB Sample");
        assert_eq!(doc.author, "Ada");
        assert_eq!(doc.chapters.len(), 2);
        assert_eq!(doc.chapters[0].title, "Chapter One");
        assert!(doc.chapters[1].plain.contains("More text here"));
    }

    #[test]
    fn rejects_empty_files() {
        let path = temp_path("txt");
        fs::write(&path, "").unwrap();
        assert!(parse_document(&path).is_err());
        let _ = fs::remove_file(&path);
    }
}
