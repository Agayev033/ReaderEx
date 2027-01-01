//! CBZ comic archive and PDF document engines.

use super::{
    chapter_from_html, decode_image_scaled, escape_html, Chapter, ImageData, ParsedDocument,
    SafeZip,
};
use std::collections::HashMap;
use std::io::Read;

/// Image extensions accepted in CBZ archives (mirrors Android `CbzParser`).
const IMAGE_EXTS: &[&str] = &["jpg", "jpeg", "png", "webp", "gif"];

/// Lists CBZ page entries in natural (numeric-aware) order.
pub fn list_cbz_pages(bytes: &[u8]) -> Result<Vec<String>, String> {
    let mut zip = SafeZip::open(bytes)?;
    let mut pages: Vec<String> = zip
        .entry_names()
        .into_iter()
        .filter(|name| {
            let clean = name.replace('\\', "/");
            if clean.starts_with('/') || clean.contains("__MACOSX/") {
                return false;
            }
            if clean.split('/').any(|s| s == "..") {
                return false;
            }
            let base = clean.rsplit('/').next().unwrap_or(&clean);
            if base.starts_with('.') {
                return false;
            }
            let ext = base
                .rsplit_once('.')
                .map(|(_, e)| e.to_ascii_lowercase())
                .unwrap_or_default();
            IMAGE_EXTS.contains(&ext.as_str())
        })
        .collect();
    pages.sort_by(|a, b| natural_compare(&a.to_ascii_lowercase(), &b.to_ascii_lowercase()));
    Ok(pages)
}

fn natural_compare(a: &str, b: &str) -> std::cmp::Ordering {
    let mut ia = 0usize;
    let mut ib = 0usize;
    loop {
        match (token_at(a, ia), token_at(b, ib)) {
            (None, None) => return std::cmp::Ordering::Equal,
            (None, Some(_)) => return std::cmp::Ordering::Less,
            (Some(_), None) => return std::cmp::Ordering::Greater,
            (Some((ta, da)), Some((tb, db))) => {
                let ord = if da && db {
                    ta.parse::<u64>()
                        .ok()
                        .zip(tb.parse::<u64>().ok())
                        .map(|(x, y)| x.cmp(&y))
                        .unwrap_or_else(|| ta.cmp(tb))
                } else {
                    ta.cmp(tb)
                };
                if ord != std::cmp::Ordering::Equal {
                    return ord;
                }
                ia += ta.len();
                ib += tb.len();
            }
        }
    }
}

fn token_at(s: &str, start: usize) -> Option<(&str, bool)> {
    if start >= s.len() {
        return None;
    }
    let rest = &s[start..];
    let first = rest.chars().next()?;
    let is_digit = first.is_ascii_digit();
    let len = rest
        .find(|c: char| c.is_ascii_digit() != is_digit)
        .unwrap_or(rest.len());
    Some((&rest[..len], is_digit))
}

/// Decodes one CBZ page into RGBA pixels, downsampling to `max_dimension_px`.
#[allow(dead_code)]
pub fn decode_cbz_page(
    bytes: &[u8],
    page_index: usize,
    max_dimension_px: u32,
) -> Option<ImageData> {
    let pages = list_cbz_pages(bytes).ok()?;
    let entry = pages.get(page_index)?;
    let mut zip = SafeZip::open(bytes).ok()?;
    let raw = zip.read_entry(entry).ok().flatten()?;
    if raw.len() > 20 * 1024 * 1024 {
        return None;
    }
    decode_image_scaled(&raw, max_dimension_px)
}

/// Parses a CBZ archive with one chapter per page.
pub fn parse_cbz(bytes: &[u8], fallback_title: &str) -> Result<ParsedDocument, String> {
    let pages = list_cbz_pages(bytes)?;
    if pages.is_empty() {
        return Err("CBZ archive contains no supported images.".to_owned());
    }
    let mut zip = SafeZip::open(bytes)?;
    let chapters = pages
        .iter()
        .enumerate()
        .map(|(idx, name)| {
            let mut ch = Chapter {
                title: format!(
                    "Page {} — {}",
                    idx + 1,
                    name.rsplit('/').next().unwrap_or(name)
                ),
                html: String::new(),
                plain: format!("Comic page {} of {}", idx + 1, pages.len()),
                word_count: 0,
                images: HashMap::new(),
                page_image: None,
            };
            if let Ok(Some(raw)) = zip.read_entry(name) {
                ch.page_image = decode_image_scaled(&raw, 1800);
            }
            ch
        })
        .collect();
    Ok(ParsedDocument {
        title: fallback_title.to_owned(),
        author: String::new(),
        format: "CBZ".to_owned(),
        chapters,
    })
}

/// Parses PDF page count, metadata, embedded text, and page images.
pub fn parse_pdf(bytes: &[u8], fallback_title: &str) -> Result<ParsedDocument, String> {
    let mut doc = lopdf::Document::load_mem(bytes).map_err(|e| format!("Invalid PDF: {e}"))?;
    if doc.is_encrypted() {
        let _ = doc.decrypt("");
    }
    let page_ids: Vec<lopdf::ObjectId> = doc.page_iter().collect();
    if page_ids.is_empty() {
        return Err("PDF contains no pages.".to_owned());
    }
    let title = doc
        .catalog()
        .ok()
        .and_then(|c| c.get(b"Title").ok())
        .and_then(|o| o.as_str().ok())
        .and_then(|s| String::from_utf8(s.to_vec()).ok())
        .map(|s| s.trim().to_owned())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| fallback_title.to_owned());
    let author = doc
        .catalog()
        .ok()
        .and_then(|c| c.get(b"Author").ok())
        .and_then(|o| o.as_str().ok())
        .and_then(|s| String::from_utf8(s.to_vec()).ok())
        .unwrap_or_default();

    let mut chapters = Vec::with_capacity(page_ids.len());
    for (idx, page_id) in page_ids.iter().enumerate() {
        let content = doc.get_page_content(*page_id).unwrap_or_default();
        let text = extract_pdf_text(&doc, *page_id, &content);
        let mut ch = chapter_from_html(
            format!("Page {}", idx + 1),
            &text
                .split("\n\n")
                .map(|p| format!("<p>{}</p>", escape_html(p).replace('\n', "<br/>")))
                .collect::<Vec<_>>()
                .join("\n"),
            &text,
        );
        if text.trim().is_empty() {
            // Scanned page: show the largest embedded raster image if present.
            let images = doc.get_page_images(*page_id).unwrap_or_default();
            let mut best: Option<(usize, ImageData)> = None;
            for img in images {
                let Some(pixels) = decode_pdf_image(&img) else {
                    continue;
                };
                let area = pixels.width.saturating_mul(pixels.height) as usize;
                if best.as_ref().is_none_or(|(a, _)| area > *a) {
                    best = Some((area, pixels));
                }
            }
            ch.page_image = best.map(|(_, data)| data);
            ch.plain = format!("PDF page {} (image)", idx + 1);
        }
        chapters.push(ch);
    }
    Ok(ParsedDocument {
        title,
        author,
        format: "PDF".to_owned(),
        chapters,
    })
}

/// Decodes a PDF XObject image (DCTDecode=JPEG, FlateDecode=raw RGB/Gray, JPX=JPEG2000).
fn decode_pdf_image(img: &lopdf::xobject::PdfImage<'_>) -> Option<ImageData> {
    if img.width <= 0 || img.height <= 0 {
        return None;
    }
    let filters = img.filters.as_deref().unwrap_or(&[]);
    let is_jpeg = filters.iter().any(|f| f == "DCTDecode" || f == "DCT");
    let is_jpx = filters.iter().any(|f| f == "JPXDecode");
    if is_jpeg || is_jpx {
        return decode_image_scaled(img.content, super::MAX_IMAGE_DIMENSION);
    }
    const MAX_RAW_IMAGE_BYTES: usize = 64 * 1024 * 1024;
    let bytes = if filters.iter().any(|f| f == "FlateDecode" || f == "Fl") {
        let decoder = flate2::read::ZlibDecoder::new(img.content);
        let mut out = Vec::new();
        decoder
            .take(MAX_RAW_IMAGE_BYTES as u64)
            .read_to_end(&mut out)
            .ok()?;
        out
    } else {
        img.content.to_vec()
    };
    let w = img.width as u32;
    let h = img.height as u32;
    let bpc = img.bits_per_component.unwrap_or(8);
    let cs = img
        .color_space
        .as_deref()
        .unwrap_or("DeviceRGB")
        .to_ascii_lowercase();
    let channels = if cs.contains("rgb") {
        3
    } else if cs.contains("cmyk") {
        4
    } else {
        1
    };
    if bpc != 8 {
        return None;
    }
    let needed = (w as usize)
        .saturating_mul(h as usize)
        .saturating_mul(channels);
    if bytes.len() < needed {
        return None;
    }
    let mut rgba = Vec::with_capacity((w as usize) * (h as usize) * 4);
    for px in bytes[..needed].chunks_exact(channels) {
        let (r, g, b) = match channels {
            1 => {
                let v = if cs.contains("gray") || cs.contains("g") {
                    px[0]
                } else {
                    255 - px[0]
                };
                (v, v, v)
            }
            3 => (px[0], px[1], px[2]),
            4 => {
                let (c, m, y, k) = (px[0] as u16, px[1] as u16, px[2] as u16, px[3] as u16);
                (
                    ((255 - c) * (255 - k) / 255) as u8,
                    ((255 - m) * (255 - k) / 255) as u8,
                    ((255 - y) * (255 - k) / 255) as u8,
                )
            }
            _ => (0, 0, 0),
        };
        rgba.extend_from_slice(&[r, g, b, 255]);
    }
    Some(ImageData {
        width: w,
        height: h,
        rgba,
    })
}

/// Extracts text from a PDF page content stream (Tj, TJ, ', " operators) with font encodings.
fn extract_pdf_text(doc: &lopdf::Document, page_id: lopdf::ObjectId, content: &[u8]) -> String {
    let fonts = doc.get_page_fonts(page_id).unwrap_or_default();
    let mut encodings: HashMap<String, lopdf::Encoding<'_>> = HashMap::new();
    let mut fallback_font = String::new();
    for (name, fdict) in &fonts {
        if let Ok(enc) = fdict.get_font_encoding(doc) {
            let key = String::from_utf8_lossy(name).into_owned();
            if fallback_font.is_empty() {
                fallback_font = key.clone();
            }
            encodings.insert(key, enc);
        }
    }
    let tokens = tokenize_pdf(content);
    let mut out = String::new();
    let mut in_text = false;
    let mut current_font = String::new();
    let mut idx = 0;
    while idx < tokens.len() {
        if let PdfToken::Op(op) = &tokens[idx] {
            match op.as_str() {
                "BT" => {
                    in_text = true;
                    if !out.is_empty() {
                        out.push('\n');
                    }
                }
                "ET" => in_text = false,
                "Tf" if idx >= 1 => {
                    if let PdfToken::Op(name) = &tokens[idx - 1] {
                        current_font = name.clone();
                        if !encodings.contains_key(name) {
                            if let Some((_, fdict)) =
                                fonts.iter().find(|(n, _)| n.as_slice() == name.as_bytes())
                            {
                                if let Ok(enc) = fdict.get_font_encoding(doc) {
                                    encodings.insert(name.clone(), enc);
                                }
                            }
                        }
                    }
                }
                "T*" if in_text => out.push('\n'),
                "Tj" | "'" | "\"" if in_text && idx > 0 => {
                    if let PdfToken::String(bytes) = &tokens[idx - 1] {
                        out.push_str(&decode_pdf_string(
                            bytes,
                            &encodings,
                            &fallback_font,
                            &current_font,
                        ));
                        if op == "'" || op == "\"" {
                            out.push('\n');
                        }
                    }
                }
                "TJ" if in_text && idx > 0 => {
                    if let PdfToken::Array(items) = &tokens[idx - 1] {
                        for item in items {
                            match item {
                                PdfToken::String(bytes) => out.push_str(&decode_pdf_string(
                                    bytes,
                                    &encodings,
                                    &fallback_font,
                                    &current_font,
                                )),
                                PdfToken::Number(n) if *n < -180.0 => out.push(' '),
                                _ => {}
                            }
                        }
                    }
                }
                _ => {}
            }
        }
        idx += 1;
    }
    let mut clean = String::new();
    for line in out.lines() {
        let line = line.split_whitespace().collect::<Vec<_>>().join(" ");
        if line.is_empty() {
            if !clean.is_empty() && !clean.ends_with("\n\n") {
                clean.push_str("\n\n");
            }
        } else {
            clean.push_str(&line);
            clean.push('\n');
        }
    }
    clean.trim().to_owned()
}

fn decode_pdf_string(
    bytes: &[u8],
    encodings: &HashMap<String, lopdf::Encoding<'_>>,
    fallback_font: &str,
    font: &str,
) -> String {
    if bytes.len() >= 2 && bytes[0] == 0xFE && bytes[1] == 0xFF {
        let units: Vec<u16> = bytes[2..]
            .as_chunks::<2>()
            .0
            .iter()
            .map(|p| u16::from_be_bytes([p[0], p[1]]))
            .collect();
        return String::from_utf16_lossy(&units);
    }
    if let Some(enc) = encodings.get(font).or_else(|| encodings.get(fallback_font)) {
        if let Ok(s) = enc.bytes_to_string(bytes) {
            return s;
        }
    }
    String::from_utf8_lossy(bytes).into_owned()
}

#[derive(Debug, Clone)]
enum PdfToken {
    Op(String),
    String(Vec<u8>),
    Array(Vec<PdfToken>),
    Number(f32),
    Other,
}

fn tokenize_pdf(content: &[u8]) -> Vec<PdfToken> {
    let mut tokens = Vec::new();
    let mut i = 0;
    while i < content.len() {
        let b = content[i];
        if b.is_ascii_whitespace() {
            i += 1;
            continue;
        }
        match b {
            b'%' => {
                while i < content.len() && content[i] != b'\n' {
                    i += 1;
                }
            }
            b'(' => {
                let mut depth = 1usize;
                let mut esc = false;
                let mut out = Vec::new();
                i += 1;
                while i < content.len() && depth > 0 {
                    let c = content[i];
                    if esc {
                        let decoded = match c {
                            b'n' => Some(b'\n'),
                            b'r' => Some(b'\r'),
                            b't' => Some(b'\t'),
                            b'b' => Some(b'\x08'),
                            b'f' => Some(b'\x0C'),
                            b'\\' | b'(' | b')' => Some(c),
                            b'0'..=b'7' => {
                                let end = (i + 1..(i + 4).min(content.len()))
                                    .take_while(|&j| (b'0'..=b'7').contains(&content[j]))
                                    .last()
                                    .unwrap_or(i);
                                let oct: String =
                                    content[i..=end].iter().map(|&x| x as char).collect();
                                i = end;
                                Some(u8::from_str_radix(&oct, 8).unwrap_or(c))
                            }
                            _ => Some(c),
                        };
                        if let Some(d) = decoded {
                            out.push(d);
                        }
                        esc = false;
                        i += 1;
                    } else if c == b'\\' {
                        esc = true;
                        i += 1;
                    } else if c == b'(' {
                        depth += 1;
                        out.push(c);
                        i += 1;
                    } else if c == b')' {
                        depth -= 1;
                        if depth > 0 {
                            out.push(c);
                        }
                        i += 1;
                    } else {
                        out.push(c);
                        i += 1;
                    }
                }
                tokens.push(PdfToken::String(out));
            }
            b'<' => {
                if i + 1 < content.len() && content[i + 1] == b'<' {
                    i += 2;
                    let mut depth = 1usize;
                    while i < content.len() && depth > 0 {
                        if content[i..].starts_with(b"<<") {
                            depth += 1;
                            i += 2;
                        } else if content[i..].starts_with(b">>") {
                            depth -= 1;
                            i += 2;
                        } else {
                            i += 1;
                        }
                    }
                    tokens.push(PdfToken::Other);
                } else {
                    i += 1;
                    let start = i;
                    while i < content.len() && content[i] != b'>' {
                        i += 1;
                    }
                    let hex: String = content[start..i]
                        .iter()
                        .filter(|c| !c.is_ascii_whitespace())
                        .map(|&c| c as char)
                        .collect();
                    let mut out = Vec::new();
                    for pair in hex.as_bytes().chunks(2) {
                        let s = std::str::from_utf8(pair).unwrap_or("0");
                        let pad = if pair.len() == 1 {
                            format!("{s}0")
                        } else {
                            s.to_owned()
                        };
                        if let Ok(v) = u8::from_str_radix(&pad, 16) {
                            out.push(v);
                        }
                    }
                    tokens.push(PdfToken::String(out));
                    i += 1;
                }
            }
            b'[' => {
                i += 1;
                let mut items = Vec::new();
                while i < content.len() && content[i] != b']' {
                    let start = i;
                    let mut depth = 0usize;
                    while i < content.len() {
                        match content[i] {
                            b'(' => depth += 1,
                            b')' => depth = depth.saturating_sub(1),
                            b' ' | b'\n' | b'\r' | b'\t' | b']' if depth == 0 => break,
                            _ => {}
                        }
                        i += 1;
                    }
                    let piece = &content[start..i];
                    if !piece.is_empty() {
                        items.extend(tokenize_pdf(piece));
                    }
                    while i < content.len() && content[i].is_ascii_whitespace() {
                        i += 1;
                    }
                }
                if i < content.len() {
                    i += 1;
                }
                tokens.push(PdfToken::Array(items));
            }
            b']' | b'/' | b'>' => {
                i += 1;
                tokens.push(PdfToken::Other);
            }
            _ => {
                let start = i;
                while i < content.len()
                    && !content[i].is_ascii_whitespace()
                    && !matches!(content[i], b'(' | b')' | b'<' | b'>' | b'[' | b']' | b'/')
                {
                    i += 1;
                }
                let word = &content[start..i];
                if let Ok(s) = std::str::from_utf8(word) {
                    if s.starts_with(|c: char| c.is_ascii_digit() || c == '-' || c == '+') {
                        if let Ok(n) = s.parse::<f32>() {
                            tokens.push(PdfToken::Number(n));
                            continue;
                        }
                    }
                    tokens.push(PdfToken::Op(s.to_owned()));
                } else {
                    tokens.push(PdfToken::Other);
                }
            }
        }
    }
    tokens
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn natural_sorts_numeric_pages() {
        let mut names = vec!["page10.jpg", "page2.jpg", "page1.jpg", "page20.jpg"];
        names.sort_by(|a, b| natural_compare(a, b));
        assert_eq!(
            names,
            vec!["page1.jpg", "page2.jpg", "page10.jpg", "page20.jpg"]
        );
    }
}
