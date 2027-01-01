//! Ported FB2, MOBI/AZW3, DjVu, and RTF parsers (mirrors Android Kotlin implementations).

use super::{chapter_from_html, count_words, escape_html, Chapter, ParsedDocument, MAX_FILE_BYTES};
use crate::html::{html_to_plain_text, sanitize_html};
use flate2::read::ZlibDecoder;
use std::io::Read;

fn read_u16_be(b: &[u8], off: usize) -> Result<u16, String> {
    let s = b.get(off..off + 2).ok_or("Unexpected end of file")?;
    Ok(u16::from_be_bytes([s[0], s[1]]))
}

fn read_u32_be(b: &[u8], off: usize) -> Result<u32, String> {
    let s = b.get(off..off + 4).ok_or("Unexpected end of file")?;
    Ok(u32::from_be_bytes([s[0], s[1], s[2], s[3]]))
}

fn read_u32_le(b: &[u8], off: usize) -> Result<u32, String> {
    let s = b.get(off..off + 4).ok_or("Unexpected end of file")?;
    Ok(u32::from_le_bytes([s[0], s[1], s[2], s[3]]))
}

fn collapse_whitespace(text: &str) -> String {
    text.split_whitespace().collect::<Vec<_>>().join(" ")
}

/// Parses FictionBook 2 XML (no DTD/external entity expansion).
pub fn parse_fb2(bytes: &[u8], fallback_title: &str) -> Result<ParsedDocument, String> {
    if bytes.len() < 32 || bytes.len() as u64 > 20 * 1024 * 1024 {
        return Err("FB2 file is empty or exceeds the 20 MB limit.".to_owned());
    }
    let xml = String::from_utf8_lossy(bytes);
    if xml.len() > 20 * 1024 * 1024 {
        return Err("FB2 XML exceeds the 20 MB limit.".to_owned());
    }
    let mut reader = quick_xml::Reader::from_str(&xml);
    reader.config_mut().trim_text(false);
    let mut buf = Vec::new();

    let mut in_title_info = false;
    let mut in_author = false;
    let mut in_book_title = false;
    let mut in_first = false;
    let mut in_last = false;
    let mut in_body = false;
    let mut section_depth = 0u32;
    let mut in_section_title = false;
    let mut in_paragraph = false;
    let mut cur_book_title = String::new();
    let mut cur_first = String::new();
    let mut cur_last = String::new();
    let mut cur_section_title = String::new();
    let mut cur_paragraph = String::new();
    let mut cur_paragraphs: Vec<String> = Vec::new();
    let mut authors: Vec<String> = Vec::new();
    let mut book_title = String::new();
    let mut chapters: Vec<Chapter> = Vec::new();

    let flush_section = |chapters: &mut Vec<Chapter>,
                         cur_paragraphs: &mut Vec<String>,
                         cur_section_title: &mut String,
                         in_section_title: bool| {
        if cur_paragraphs.is_empty() {
            return;
        }
        let heading = if in_section_title {
            format!("{} {}", cur_section_title.trim(), cur_paragraphs.join(" "))
                .trim()
                .to_owned()
        } else {
            cur_section_title.trim().to_owned()
        };
        let heading = if heading.is_empty() {
            format!("Chapter {}", chapters.len() + 1)
        } else {
            collapse_whitespace(&heading)
        };
        let plain = cur_paragraphs.join("\n\n").trim().to_owned();
        let mut html = format!("<h2>{}</h2>\n", escape_html(&heading));
        for p in cur_paragraphs.iter() {
            html.push_str(&format!("<p>{}</p>\n", escape_html(p)));
        }
        chapters.push(chapter_from_html(heading, html.trim(), &plain));
        cur_section_title.clear();
        cur_paragraphs.clear();
    };

    loop {
        match reader.read_event_into(&mut buf) {
            Ok(quick_xml::events::Event::Start(e)) => {
                let tag = super::local_name(e.name().as_ref());
                match tag.as_str() {
                    "title-info" => in_title_info = true,
                    "author" if in_title_info => {
                        in_author = true;
                        cur_first.clear();
                        cur_last.clear();
                    }
                    "book-title" if in_title_info => {
                        in_book_title = true;
                        cur_book_title.clear();
                    }
                    "first-name" if in_author => in_first = true,
                    "last-name" if in_author => in_last = true,
                    "body" => in_body = true,
                    "section" if in_body => {
                        if section_depth >= 1 && !cur_paragraphs.is_empty() {
                            flush_section(
                                &mut chapters,
                                &mut cur_paragraphs,
                                &mut cur_section_title,
                                in_section_title,
                            );
                        }
                        section_depth += 1;
                    }
                    "title" if in_body && section_depth >= 1 => in_section_title = true,
                    "p" | "v" if in_body => {
                        in_paragraph = true;
                        cur_paragraph.clear();
                    }
                    _ => {}
                }
            }
            Ok(quick_xml::events::Event::Text(e)) => {
                let text = super::text_content(&e);
                if in_book_title && book_title.is_empty() {
                    cur_book_title.push_str(&text);
                }
                if in_first {
                    cur_first.push_str(&text);
                }
                if in_last {
                    cur_last.push_str(&text);
                }
                if in_body {
                    if in_paragraph {
                        cur_paragraph.push_str(&text);
                    } else if in_section_title {
                        cur_section_title.push_str(&text);
                    }
                }
            }
            Ok(quick_xml::events::Event::End(e)) => {
                let tag = super::local_name(e.name().as_ref());
                match tag.as_str() {
                    "title-info" => in_title_info = false,
                    "author" if in_author => {
                        let name = [cur_first.trim(), cur_last.trim()]
                            .into_iter()
                            .filter(|s| !s.is_empty())
                            .collect::<Vec<_>>()
                            .join(" ");
                        if !name.is_empty() {
                            authors.push(name);
                        }
                        in_author = false;
                    }
                    "book-title" => {
                        if book_title.is_empty() {
                            book_title = collapse_whitespace(&cur_book_title);
                        }
                        in_book_title = false;
                    }
                    "first-name" => in_first = false,
                    "last-name" => in_last = false,
                    "title" if in_section_title => in_section_title = false,
                    "p" | "v" if in_paragraph => {
                        let line = collapse_whitespace(&cur_paragraph);
                        if !line.is_empty() {
                            if in_section_title {
                                if !cur_section_title.is_empty() {
                                    cur_section_title.push(' ');
                                }
                                cur_section_title.push_str(&line);
                            } else {
                                cur_paragraphs.push(line);
                            }
                        }
                        in_paragraph = false;
                    }
                    "section" if in_body => {
                        flush_section(
                            &mut chapters,
                            &mut cur_paragraphs,
                            &mut cur_section_title,
                            in_section_title,
                        );
                        section_depth = section_depth.saturating_sub(1);
                    }
                    "body" if in_body => {
                        flush_section(
                            &mut chapters,
                            &mut cur_paragraphs,
                            &mut cur_section_title,
                            in_section_title,
                        );
                        in_body = false;
                    }
                    _ => {}
                }
            }
            Ok(quick_xml::events::Event::Eof) | Err(_) => break,
            _ => {}
        }
        buf.clear();
    }
    if chapters.is_empty() {
        return Err("FB2 contains no readable sections.".to_owned());
    }
    let mut unique_authors = Vec::new();
    for a in authors {
        if !unique_authors.contains(&a) {
            unique_authors.push(a);
        }
    }
    Ok(ParsedDocument {
        title: if book_title.is_empty() {
            fallback_title.to_owned()
        } else {
            book_title
        },
        author: unique_authors.join(", "),
        format: "FB2".to_owned(),
        chapters,
    })
}

/// Decodes MOBI text according to the MOBI header encoding field and BOMs.
fn decode_mobi_text(bytes: &[u8], encoding: u32) -> String {
    if bytes.is_empty() {
        return String::new();
    }
    let utf16be = bytes.len() >= 2 && bytes[0] == 0xFE && bytes[1] == 0xFF;
    let utf16le = bytes.len() >= 2 && bytes[0] == 0xFF && bytes[1] == 0xFE;
    let utf8_bom = bytes.len() >= 3 && bytes[0] == 0xEF && bytes[1] == 0xBB && bytes[2] == 0xBF;
    let is_utf16 = encoding == 1200 || utf16be || utf16le;
    let mut end = bytes.len();
    if is_utf16 {
        while end >= 2 && bytes[end - 1] == 0 && bytes[end - 2] == 0 {
            end -= 2;
        }
    } else {
        while end > 0 && bytes[end - 1] == 0 {
            end -= 1;
        }
    }
    let clean = &bytes[..end];
    let text = if encoding == 65001 || utf8_bom {
        String::from_utf8_lossy(clean).into_owned()
    } else if utf16be {
        decode_utf16(clean, true)
    } else if encoding == 1200 || utf16le {
        decode_utf16(clean, false)
    } else {
        decode_cp1252(clean)
    };
    text.strip_prefix('\u{FEFF}').unwrap_or(&text).to_owned()
}

fn decode_utf16(bytes: &[u8], big_endian: bool) -> String {
    let mut units = Vec::with_capacity(bytes.len() / 2);
    for pair in bytes.as_chunks::<2>().0 {
        units.push(if big_endian {
            u16::from_be_bytes([pair[0], pair[1]])
        } else {
            u16::from_le_bytes([pair[0], pair[1]])
        });
    }
    String::from_utf16_lossy(&units)
}

fn decode_cp1252(bytes: &[u8]) -> String {
    const TABLE: [char; 32] = [
        '\u{20AC}', '\u{0081}', '\u{201A}', '\u{0192}', '\u{201E}', '\u{2026}', '\u{2020}',
        '\u{2021}', '\u{02C6}', '\u{2030}', '\u{0160}', '\u{2039}', '\u{0152}', '\u{008D}',
        '\u{017D}', '\u{008F}', '\u{0090}', '\u{2018}', '\u{2019}', '\u{201C}', '\u{201D}',
        '\u{2022}', '\u{2013}', '\u{2014}', '\u{02DC}', '\u{2122}', '\u{0161}', '\u{203A}',
        '\u{0153}', '\u{009D}', '\u{017E}', '\u{0178}',
    ];
    let mut out = String::with_capacity(bytes.len());
    for &b in bytes {
        if (0x80..=0x9F).contains(&b) {
            out.push(TABLE[(b - 0x80) as usize]);
        } else {
            out.push(b as char);
        }
    }
    out
}

/// PalmDOC LZ77 stream decompression (compression type 1).
fn decode_palmdoc(src: &[u8]) -> Result<Vec<u8>, String> {
    const MAX_OUT: usize = 120 * 1024 * 1024;
    let mut out: Vec<u8> = Vec::with_capacity(src.len() * 2);
    let mut i = 0;
    while i < src.len() {
        let c = src[i];
        i += 1;
        match c {
            0 => out.push(0),
            1..=8 => {
                let n = (c as usize).min(src.len() - i);
                out.extend_from_slice(&src[i..i + n]);
                i += n;
            }
            9..=0x7F => out.push(c),
            0x80..=0xBF => {
                if i >= src.len() {
                    break;
                }
                let b2 = src[i];
                i += 1;
                let pair = (((c as u16) << 8) | b2 as u16) & 0x3FFF;
                let distance = (pair >> 3) as usize;
                let length = (pair & 0x07) as usize + 3;
                if distance == 0 || distance > out.len() {
                    out.resize(out.len() + length, b' ');
                } else {
                    let start = out.len() - distance;
                    for k in 0..length {
                        let byte = out[start + (k % distance)];
                        out.push(byte);
                    }
                }
            }
            _ => {
                out.push(b' ');
                out.push(c ^ 0x80);
            }
        }
        if out.len() > MAX_OUT {
            return Err("MOBI decompression exceeds the 120 MB limit.".to_owned());
        }
    }
    Ok(out)
}

/// Splits sanitized MOBI HTML at chapter headings or form feeds into ~3500-word chapters.
fn build_mobi_chapters(raw_html: &str) -> Vec<Chapter> {
    let sanitized = sanitize_html(raw_html);
    let lower = sanitized.to_ascii_lowercase();
    let mut raw_sections = Vec::new();
    let mut start = 0;
    let mut idx = 0;
    while idx < sanitized.len() {
        if lower[idx..].starts_with("<h") {
            let after = idx + 2;
            let level_end = sanitized[after..]
                .find(|c: char| !c.is_ascii_digit())
                .map(|p| after + p)
                .unwrap_or(after);
            if level_end > after && level_end - after <= 6 {
                let next = sanitized.get(level_end..).unwrap_or("");
                if next.starts_with('>') || next.starts_with(char::is_whitespace) {
                    if start < idx && !sanitized[start..idx].trim().is_empty() {
                        raw_sections.push(sanitized[start..idx].trim().to_owned());
                    }
                    start = idx;
                    idx = level_end;
                    continue;
                }
            }
        }
        idx += sanitized[idx..]
            .chars()
            .next()
            .map(char::len_utf8)
            .unwrap_or(1);
    }
    if start < sanitized.len() && !sanitized[start..].trim().is_empty() {
        raw_sections.push(sanitized[start..].trim().to_owned());
    }
    let candidates = if raw_sections.len() > 1 {
        raw_sections
    } else {
        sanitized
            .split('\u{000C}')
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_owned)
            .collect()
    };
    let mut out: Vec<Chapter> = Vec::new();
    for section in candidates {
        let plain = html_to_plain_text(&section);
        if plain.trim().is_empty() {
            continue;
        }
        let heading = extract_heading(&section)
            .map(|h| html_to_plain_text(&h))
            .map(|h| collapse_whitespace(&h))
            .map(|h| h.chars().take(120).collect::<String>())
            .filter(|h| !h.is_empty());
        let paras: Vec<String> = plain
            .split('\n')
            .map(collapse_whitespace)
            .filter(|s| !s.is_empty())
            .collect();
        // Chunk into ~3500 word chapters.
        let mut chunks: Vec<Vec<String>> = Vec::new();
        let mut current: Vec<String> = Vec::new();
        let mut words = 0u64;
        for p in paras {
            let count = count_words(&p);
            if words + count > 3_500 && !current.is_empty() {
                chunks.push(std::mem::take(&mut current));
                words = 0;
            }
            current.push(p);
            words += count;
        }
        if !current.is_empty() {
            chunks.push(current);
        }
        for (chunk_idx, chunk) in chunks.iter().enumerate() {
            let title = match (&heading, chunks.len()) {
                (Some(h), 1) => h.clone(),
                (Some(h), _) => format!("{h} (Part {})", chunk_idx + 1),
                (None, _) => format!("Chapter {}", out.len() + 1),
            };
            let mut html = format!("<h2>{}</h2>\n", escape_html(&title));
            for p in chunk {
                html.push_str(&format!("<p>{}</p>\n", escape_html(p)));
            }
            let full_plain = chunk.join("\n\n");
            out.push(chapter_from_html(title, html.trim(), &full_plain));
        }
    }
    out
}

fn extract_heading(html: &str) -> Option<String> {
    let lower = html.to_ascii_lowercase();
    let open = lower.find("<h")?;
    let after = open + 2;
    let level_end = html[after..]
        .find(|c: char| !c.is_ascii_digit())
        .map(|p| after + p)?;
    if level_end <= after || level_end - after > 6 {
        return None;
    }
    let rest = html.get(level_end..)?;
    if !rest.starts_with('>') && !rest.starts_with(char::is_whitespace) {
        return None;
    }
    let gt = rest.find('>')?;
    let content_start = level_end + gt + 1;
    let end = lower[content_start..].find("</h")? + content_start;
    Some(html[content_start..end].to_owned())
}

/// Parses MOBI / AZW3 (KF8) Palm database files.
pub fn parse_mobi(bytes: &[u8], fallback_title: &str) -> Result<ParsedDocument, String> {
    if bytes.len() < 128 || bytes.len() as u64 > 60 * 1024 * 1024 {
        return Err("MOBI/AZW3 file is empty or exceeds the 60 MB limit.".to_owned());
    }
    let record_count = read_u16_be(bytes, 76)? as usize;
    if !(2..=8_000).contains(&record_count) {
        return Err("Invalid MOBI/AZW3 Palm database record count.".to_owned());
    }
    let mut offsets = Vec::with_capacity(record_count);
    for i in 0..record_count {
        offsets.push(read_u32_be(bytes, 78 + i * 8)? as u64);
    }
    let mut lengths = vec![0u64; record_count];
    for i in 0..record_count {
        let end = if i + 1 < record_count {
            offsets[i + 1]
        } else {
            bytes.len() as u64
        };
        lengths[i] = end.saturating_sub(offsets[i]);
    }
    if offsets[0] + lengths[0] > bytes.len() as u64 {
        return Err("Corrupt MOBI/AZW3 Palm record directory.".to_owned());
    }
    let rec0_len = lengths[0].min(4 * 1024 * 1024) as usize;
    let rec0 = &bytes[offsets[0] as usize..offsets[0] as usize + rec0_len];
    if rec0.len() < 16 {
        return Err("Corrupt MOBI/AZW3 PalmDOC header.".to_owned());
    }
    let compression = read_u16_be(rec0, 0)?;
    let text_record_count = (read_u16_be(rec0, 8)? as usize).min(record_count - 1);
    let mut title = String::from_utf8_lossy(&bytes[..31.min(bytes.len())])
        .trim_matches(|c| c == '\0' || c == ' ')
        .to_owned();
    let mut author = String::new();
    let mut encoding = 1252u32;
    let mut exth_flags = 0u64;
    if rec0.len() >= 20 && &rec0[16..20] == b"MOBI" {
        let mobi_len = read_u32_be(rec0, 20)? as usize;
        if !(24..=rec0.len() - 16).contains(&mobi_len) {
            return Err("Corrupt MOBI/AZW3 header length.".to_owned());
        }
        encoding = read_u32_be(rec0, 28)?;
        if mobi_len >= 92 {
            let name_off = read_u32_be(rec0, 84)? as usize;
            let name_len = read_u32_be(rec0, 88)? as usize;
            if 16usize.saturating_add(name_off).saturating_add(name_len) <= rec0.len() {
                let full =
                    decode_mobi_text(&rec0[16 + name_off..16 + name_off + name_len], encoding);
                if !full.trim().is_empty() {
                    title = full;
                }
            }
        }
        if mobi_len >= 132 {
            exth_flags = read_u32_be(rec0, 128)? as u64;
        }
        if exth_flags & 0x40 != 0 {
            let exth_start = 16 + mobi_len;
            if exth_start + 12 <= rec0.len() && &rec0[exth_start..exth_start + 4] == b"EXTH" {
                let exth_len = read_u32_be(rec0, exth_start + 4)? as usize;
                let record_total = read_u32_be(rec0, exth_start + 8)? as usize;
                if !(12..=rec0.len() - exth_start).contains(&exth_len) {
                    return Err("Corrupt MOBI/AZW3 EXTH header.".to_owned());
                }
                let mut cursor = exth_start + 12;
                for _ in 0..record_total {
                    if cursor + 8 > exth_start + exth_len {
                        break;
                    }
                    let kind = read_u32_be(rec0, cursor)?;
                    let rec_len = read_u32_be(rec0, cursor + 4)? as usize;
                    if rec_len < 8 || cursor + rec_len > exth_start + exth_len {
                        break;
                    }
                    let data = decode_mobi_text(&rec0[cursor + 8..cursor + rec_len], encoding);
                    let data = data.trim();
                    match kind {
                        100 | 503 => {
                            if !data.is_empty() {
                                title = data.to_owned();
                            }
                        }
                        101 if !data.is_empty() => {
                            author = data.to_owned();
                        }
                        _ => {}
                    }
                    cursor += rec_len;
                }
            }
        }
    }
    if compression == 2 {
        return Err("HUFF/CDIC-compressed MOBI is not supported.".to_owned());
    }
    if !matches!(compression, 0 | 1 | 17480) {
        return Err(format!(
            "Unsupported MOBI/AZW3 compression type ({compression})."
        ));
    }
    let mut raw_html = String::with_capacity(64 * 1024);
    let mut total = 0usize;
    for i in 1..=text_record_count {
        if i >= record_count {
            break;
        }
        let off = offsets[i] as usize;
        let len = (lengths[i] as usize).min(120 * 1024 * 1024 - total);
        if off + len > bytes.len() {
            return Err("MOBI/AZW3 record exceeds file bounds.".to_owned());
        }
        let rec = &bytes[off..off + len];
        if rec.is_empty() {
            return Err(format!("MOBI/AZW3 text record {i} is empty."));
        }
        total += len;
        let chunk = if compression == 1 {
            decode_mobi_text(&decode_palmdoc(rec)?, encoding)
        } else {
            decode_mobi_text(rec, encoding)
        };
        raw_html.push_str(&chunk);
    }
    let chapters = build_mobi_chapters(&raw_html);
    if chapters.is_empty() {
        return Err("MOBI/AZW3 contains no readable chapters.".to_owned());
    }
    Ok(ParsedDocument {
        title: if title.trim().is_empty() {
            fallback_title.to_owned()
        } else {
            title
        },
        author,
        format: if compression == 17480 { "AZW3" } else { "MOBI" }.to_owned(),
        chapters,
    })
}

/// Parses DjVu IFF/EAF OCR text chunks into 8-page chapters.
pub fn parse_djvu(bytes: &[u8], fallback_title: &str) -> Result<ParsedDocument, String> {
    if bytes.len() < 32 || bytes.len() as u64 > MAX_FILE_BYTES {
        return Err("DjVu file is empty or exceeds the 80 MB limit.".to_owned());
    }
    if &bytes[0..4] != b"AT&T" || &bytes[4..8] != b"FORM" {
        return Err("Invalid DjVu header.".to_owned());
    }
    let form_type = &bytes[12..16];
    if form_type != b"DJVU" && form_type != b"DJVM" {
        return Err("Unsupported DjVu FORM type.".to_owned());
    }
    let mut page_texts: Vec<String> = Vec::new();
    let mut total_text_bytes = 0usize;
    let end = bytes.len();
    if form_type == b"DJVM" {
        let mut pos = 16usize;
        while pos + 8 <= end {
            let id = &bytes[pos..pos + 4];
            let len = read_u32_be(bytes, pos + 4)? as usize;
            let body = pos + 8;
            if body.saturating_add(len) > end {
                break;
            }
            if id == b"FORM" && len >= 4 && &bytes[body..body + 4] == b"DJVU" {
                total_text_bytes += collect_page_text(
                    bytes,
                    body + 4,
                    body + len,
                    &mut page_texts,
                    total_text_bytes,
                )?;
            }
            pos = body + len + (len & 1);
        }
    } else {
        let _ = collect_page_text(bytes, 16, end, &mut page_texts, 0)?;
    }
    let non_blank: Vec<String> = page_texts
        .into_iter()
        .map(|t| t.trim().to_owned())
        .filter(|t| !t.is_empty())
        .collect();
    if non_blank.is_empty() {
        return Err(
            "Image-only DjVu file has no OCR text layer; install libdjvulibre for page rendering."
                .to_owned(),
        );
    }
    let title = if !fallback_title.trim().is_empty() {
        fallback_title.to_owned()
    } else {
        non_blank[0]
            .lines()
            .find(|l| l.trim().len() >= 3 && l.trim().len() <= 140)
            .map(|l| l.trim().to_owned())
            .unwrap_or_else(|| "DjVu Document".to_owned())
    };
    let mut chapters = Vec::new();
    for (start, slice) in non_blank.chunks(8).enumerate() {
        let page_start = start * 8;
        let mut paras: Vec<String> = Vec::new();
        for page in slice {
            for p in page.split("\n\n") {
                let clean = collapse_whitespace(p);
                if !clean.is_empty() {
                    paras.push(clean);
                }
            }
        }
        let heading = paras
            .iter()
            .find(|p| p.len() >= 3 && p.len() <= 120 && !p.ends_with('.'))
            .cloned()
            .unwrap_or_else(|| format!("Pages {}–{}", page_start + 1, page_start + slice.len()));
        let plain = paras.join("\n\n");
        let mut html = format!("<h2>{}</h2>\n", escape_html(&heading));
        for p in &paras {
            html.push_str(&format!("<p>{}</p>\n", escape_html(p)));
        }
        chapters.push(chapter_from_html(heading, html.trim(), &plain));
    }
    Ok(ParsedDocument {
        title,
        author: String::new(),
        format: "DJVU".to_owned(),
        chapters,
    })
}

fn collect_page_text(
    bytes: &[u8],
    start: usize,
    end: usize,
    texts: &mut Vec<String>,
    already: usize,
) -> Result<usize, String> {
    const MAX_CHUNK_BYTES: usize = 16 * 1024 * 1024;
    const MAX_TEXT_BYTES: usize = 40 * 1024 * 1024;
    let mut total = already;
    let mut pos = start;
    let mut page = String::new();
    while pos + 8 <= end {
        let id = &bytes[pos..pos + 4];
        let len = read_u32_be(bytes, pos + 4)? as usize;
        let body = pos + 8;
        if len > MAX_CHUNK_BYTES || body + len > end {
            break;
        }
        if id == b"TXTa" || id == b"TXTz" {
            let payload = &bytes[body..body + len];
            let data = if id == b"TXTz" {
                let mut decoder = ZlibDecoder::new(payload);
                let mut out = Vec::new();
                let mut buf = [0u8; 16 * 1024];
                loop {
                    let n = decoder.read(&mut buf).map_err(|e| e.to_string())?;
                    if n == 0 {
                        break;
                    }
                    if out.len() + n > MAX_CHUNK_BYTES {
                        return Err("DjVu TXTz chunk exceeds the 16 MB limit.".to_owned());
                    }
                    out.extend_from_slice(&buf[..n]);
                }
                out
            } else {
                payload.to_vec()
            };
            let text = parse_text_chunk(&data);
            if !text.trim().is_empty() {
                if !page.is_empty() {
                    page.push_str("\n\n");
                }
                page.push_str(&text);
            }
        }
        pos = body + len + (len & 1);
    }
    if !page.trim().is_empty() {
        total += page.len();
        if total > MAX_TEXT_BYTES {
            return Err("DjVu OCR text exceeds the 40 MB limit.".to_owned());
        }
        texts.push(page);
    }
    Ok(total)
}

fn parse_text_chunk(data: &[u8]) -> String {
    const fn be3(d: &[u8]) -> usize {
        ((d[0] as usize) << 16) | ((d[1] as usize) << 8) | (d[2] as usize)
    }
    let clean = |s: &str| s.replace('\0', " ");
    if data.len() >= 3 {
        let size3 = be3(&data[..3]);
        if size3 >= 1 && 3 + size3 <= data.len() && data.len() - (3 + size3) <= 1 {
            let txt = String::from_utf8_lossy(&data[3..3 + size3]);
            return collapse_whitespace(&clean(&txt));
        }
    }
    if data.len() < 4 {
        return String::new();
    }
    let text_size = read_u32_be(data, 0).unwrap_or(0) as usize;
    if text_size < 1 || text_size > data.len() - 4 {
        return String::new();
    }
    let limit = 4 + text_size;
    let mut count = 0usize;
    let mut last_pos = 0usize;
    while 4 + 4 * (count + 1) <= limit {
        let pos = read_u32_le(data, 4 + 4 * count).unwrap_or(0) as usize;
        let text_len = text_size.saturating_sub(4 * (count + 1));
        if pos < last_pos || pos > text_len {
            break;
        }
        last_pos = pos;
        count += 1;
    }
    let text_start = 4 + 4 * count;
    if text_start >= limit.min(data.len()) {
        return String::new();
    }
    let txt = String::from_utf8_lossy(&data[text_start..limit.min(data.len())]);
    collapse_whitespace(&clean(&txt))
}

/// Parses RTF control words into paragraphs (Latin-1 + Unicode escapes).
pub fn parse_rtf(bytes: &[u8], fallback_title: &str) -> Result<ParsedDocument, String> {
    const SKIPPED: &[&str] = &[
        "fonttbl",
        "colortbl",
        "stylesheet",
        "info",
        "pict",
        "object",
        "header",
        "footer",
        "headerl",
        "headerr",
        "footerl",
        "footerr",
        "generator",
        "themedata",
        "colorschememapping",
        "latentstyles",
        "xmlnstbl",
    ];
    let rtf: Vec<char> = bytes
        .iter()
        .map(|&b| {
            if b >= 0x80 {
                decode_cp1252(&[b]).chars().next().unwrap_or(b as char)
            } else {
                b as char
            }
        })
        .collect();
    if rtf.len() < 6 || rtf.len() > 25 * 1024 * 1024 {
        return Err("RTF file is empty or exceeds the 25 MB limit.".to_owned());
    }
    let start: String = rtf[..rtf.len().min(16)].iter().collect();
    if !start.trim_start().starts_with("{\\rtf") {
        return Err("Invalid RTF header.".to_owned());
    }
    let mut out = String::new();
    let mut skip_depth = 0u32;
    let mut uc_skip = 1usize;
    let mut uc_stack: Vec<usize> = Vec::new();
    let mut skip_next_chars = 0usize;
    let mut i = 0;
    while i < rtf.len() {
        let c = rtf[i];
        if skip_next_chars > 0 && c != '\\' && c != '{' && c != '}' {
            skip_next_chars -= 1;
            i += 1;
            continue;
        }
        match c {
            '{' => {
                uc_stack.push(uc_skip);
                if skip_depth > 0 {
                    skip_depth += 1;
                }
                i += 1;
            }
            '}' => {
                skip_depth = skip_depth.saturating_sub(1);
                uc_skip = uc_stack.pop().unwrap_or(1);
                i += 1;
            }
            '\\' => {
                if i + 1 >= rtf.len() {
                    break;
                }
                let next = rtf[i + 1];
                match next {
                    '\\' | '{' | '}' => {
                        if skip_depth == 0 {
                            out.push(next);
                        }
                        i += 2;
                    }
                    '*' => {
                        if skip_depth == 0 {
                            skip_depth = 1;
                        }
                        i += 2;
                    }
                    '\'' => {
                        if i + 4 <= rtf.len() {
                            let hex: String = rtf[i + 2..i + 4].iter().collect();
                            if let Ok(val) = u8::from_str_radix(&hex, 16) {
                                if skip_depth == 0 {
                                    if let Some(ch) = decode_cp1252(&[val]).chars().next() {
                                        out.push(ch);
                                    }
                                }
                            }
                            i += 4;
                        } else {
                            i += 2;
                        }
                    }
                    '~' => {
                        if skip_depth == 0 {
                            out.push(' ');
                        }
                        i += 2;
                    }
                    '-' | '_' => i += 2,
                    '\n' | '\r' => {
                        if skip_depth == 0 {
                            out.push('\n');
                        }
                        i += 2;
                    }
                    ch if ch.is_alphabetic() => {
                        let mut j = i + 1;
                        let mut word = String::new();
                        while j < rtf.len() && rtf[j].is_alphabetic() {
                            word.push(rtf[j]);
                            j += 1;
                        }
                        let word_lower = word.to_ascii_lowercase();
                        let mut negative = false;
                        if j < rtf.len() && (rtf[j] == '-' || rtf[j] == '_') {
                            negative = rtf[j] == '-';
                            j += 1;
                        }
                        let mut num: i64 = 0;
                        let mut has_num = false;
                        while j < rtf.len() && rtf[j].is_ascii_digit() {
                            has_num = true;
                            num = num
                                .saturating_mul(10)
                                .saturating_add((rtf[j] as i64) - ('0' as i64));
                            j += 1;
                        }
                        let param = if negative { -num } else { num };
                        if j < rtf.len() && rtf[j] == ' ' {
                            j += 1;
                        }
                        if skip_depth == 0 {
                            if SKIPPED.contains(&word_lower.as_str()) {
                                skip_depth = 1;
                            } else {
                                match word_lower.as_str() {
                                    "par" | "line" => out.push_str("\n\n"),
                                    "tab" => out.push('\t'),
                                    "uc" if has_num => uc_skip = (param.clamp(0, 8)) as usize,
                                    "u" if has_num => {
                                        let code = if param < 0 { param + 65536 } else { param };
                                        if let Some(ch) = char::from_u32(code as u32) {
                                            out.push(ch);
                                        }
                                        skip_next_chars = uc_skip;
                                    }
                                    "emdash" => out.push('—'),
                                    "endash" => out.push('–'),
                                    "lquote" => out.push('‘'),
                                    "rquote" => out.push('’'),
                                    "ldblquote" => out.push('“'),
                                    "rdblquote" => out.push('”'),
                                    _ => {}
                                }
                            }
                        }
                        i = j;
                    }
                    _ => i += 2,
                }
            }
            '\r' | '\n' => i += 1,
            _ => {
                if skip_depth == 0 {
                    out.push(c);
                }
                i += 1;
            }
        }
    }
    let clean = out.trim().to_owned();
    if clean.is_empty() {
        return Err("RTF contains no readable text.".to_owned());
    }
    let mut plain = String::new();
    for p in clean.split("\n\n") {
        let p = p.trim();
        if p.is_empty() {
            continue;
        }
        if !plain.is_empty() {
            plain.push_str("\n\n");
        }
        plain.push_str(p);
    }
    let html = plain
        .split("\n\n")
        .map(|p| format!("<p>{}</p>", escape_html(p).replace('\n', "<br/>")))
        .collect::<Vec<_>>()
        .join("\n");
    Ok(ParsedDocument {
        title: fallback_title.to_owned(),
        author: String::new(),
        format: "RTF".to_owned(),
        chapters: vec![chapter_from_html(fallback_title.to_owned(), &html, &plain)],
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn decodes_palmdoc_overlapping_lz77() {
        // Literal 'A', then 14-bit pair 0x8009: distance 1, length 4 -> "AAAAA".
        let decoded = decode_palmdoc(&[1, b'A', 0x80, 0x09]).unwrap();
        assert_eq!(decoded, b"AAAAA");
    }

    #[test]
    fn decodes_cp1252_and_utf16() {
        assert_eq!(decode_cp1252(&[0x80, 0x93]), "€“");
        assert_eq!(decode_utf16(&[0x41, 0x00, 0x42, 0x00], false), "AB");
    }
}
