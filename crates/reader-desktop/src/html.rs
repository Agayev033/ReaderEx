//! Safe HTML sanitization, entity decoding, and a lightweight block model for egui rendering.

use std::collections::HashMap;

/// Inline text emphasis and link target.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum InlineStyle {
    Bold,
    Italic,
    Underline,
    Code,
    Link(String),
}

/// A styled run of inline text.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Span {
    pub text: String,
    pub styles: Vec<InlineStyle>,
}

/// One renderable block of a chapter.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Block {
    Heading(u8, Vec<Span>),
    Paragraph(Vec<Span>),
    Quote(Vec<Span>),
    ListItem {
        ordered: bool,
        depth: u8,
        spans: Vec<Span>,
    },
    Image {
        src: String,
        alt: String,
    },
    Divider,
}

/// Parsed, sanitized HTML content.
#[derive(Debug, Clone, Default)]
pub struct HtmlDocument {
    pub blocks: Vec<Block>,
    pub image_sources: Vec<String>,
}

/// Active tags whose contents (and nested markup) must never reach the reader surface.
const DANGEROUS_TAGS: &[&str] = &[
    "script", "style", "iframe", "object", "embed", "svg", "math", "form", "noscript", "template",
];

fn tag_name_of(tag: &str) -> &str {
    let trimmed = tag
        .trim_start_matches('<')
        .trim_start_matches('/')
        .trim_end_matches('/');
    trimmed
        .split(|c: char| !c.is_ascii_alphanumeric())
        .next()
        .unwrap_or("")
}

/// Sanitizes active content before rendering (mirrors Android `ArchiveSanitizer`).
pub fn sanitize_html(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    let bytes = raw.as_bytes();
    let mut i = 0;
    let mut skip_depth = 0usize;

    while i < bytes.len() {
        if bytes[i] == b'<' {
            if let Some(end) = raw[i..].find('>') {
                let tag = &raw[i..i + end + 1];
                let name = tag_name_of(tag).to_ascii_lowercase();
                let is_closing = tag.starts_with("</");
                if DANGEROUS_TAGS.contains(&name.as_str()) {
                    if is_closing {
                        skip_depth = skip_depth.saturating_sub(1);
                    } else if !tag.trim_end().ends_with("/>") {
                        skip_depth += 1;
                    }
                } else if skip_depth == 0 {
                    out.push_str(&strip_unsafe_attributes(tag));
                }
                i += end + 1;
                continue;
            }
        }
        if skip_depth == 0 {
            let ch = raw[i..].chars().next().unwrap_or(' ');
            out.push(ch);
            i += ch.len_utf8();
        } else {
            i += 1;
        }
    }
    out
}

/// Rebuilds an opening tag with only safe attributes, dropping event handlers and unsafe URLs.
fn strip_unsafe_attributes(tag: &str) -> String {
    let trimmed = tag.trim_end_matches('>');
    let trailing = &tag[trimmed.len()..];
    if trimmed.starts_with("</") {
        return format!("{trimmed}{trailing}");
    }
    let name_end = trimmed
        .find(|c: char| c.is_whitespace() || c == '/')
        .unwrap_or(trimmed.len());
    let (name, rest) = trimmed.split_at(name_end);
    if rest.trim().is_empty() {
        return format!("{name}{trailing}");
    }

    let mut result = String::with_capacity(tag.len());
    result.push_str(name);
    let mut i = 0;
    while i < rest.len() {
        // Skip whitespace between attributes.
        let ch = rest[i..].chars().next().unwrap_or(' ');
        if rest.as_bytes()[i] == b'/' {
            result.push('/');
            break;
        }
        if ch.is_whitespace() {
            result.push(ch);
            i += ch.len_utf8();
            continue;
        }
        let key_start = i;
        while i < rest.len() {
            let c = rest[i..].chars().next().unwrap_or(' ');
            if c.is_whitespace() || c == '=' || c == '/' {
                break;
            }
            i += c.len_utf8();
        }
        let key = rest[key_start..i].to_ascii_lowercase();
        while i < rest.len() && rest[i..].chars().next().is_some_and(char::is_whitespace) {
            i += rest[i..].chars().next().unwrap().len_utf8();
        }
        let mut value = String::new();
        let mut unsafe_value = false;
        let mut has_value = false;
        if i < rest.len() && rest.as_bytes()[i] == b'=' {
            has_value = true;
            i += 1;
            while i < rest.len() && rest[i..].chars().next().is_some_and(char::is_whitespace) {
                i += rest[i..].chars().next().unwrap().len_utf8();
            }
            if i < rest.len() && matches!(rest.as_bytes()[i], b'"' | b'\'') {
                let quote = rest.as_bytes()[i] as char;
                i += 1;
                let start = i;
                while i < rest.len() && rest.as_bytes()[i] != quote as u8 {
                    i += 1;
                }
                value = rest[start..i].to_owned();
                if i < rest.len() {
                    i += 1;
                }
            } else {
                let start = i;
                while i < rest.len()
                    && !rest[i..]
                        .chars()
                        .next()
                        .is_some_and(|c| c.is_whitespace() || c == '/')
                {
                    i += rest[i..].chars().next().unwrap().len_utf8();
                }
                value = rest[start..i].to_owned();
            }
            let lower = value.to_ascii_lowercase();
            let compact: String = lower.chars().filter(|c| !c.is_whitespace()).collect();
            unsafe_value = compact.starts_with("javascript:")
                || compact.starts_with("vbscript:")
                || compact.starts_with("data:text/html");
        }
        if key.is_empty()
            || key.starts_with("on")
            || matches!(
                key.as_str(),
                "srcdoc" | "formaction" | "xlink:href" | "href" | "src"
            ) && unsafe_value
        {
            continue;
        }
        result.push(' ');
        result.push_str(&rest[key_start..key_start + key.len()]);
        if has_value {
            result.push_str("=\"");
            result.push_str(&value.replace('"', "&quot;"));
            result.push('"');
        }
    }
    result.push_str(trailing);
    result
}

/// Decodes common HTML named and numeric character references.
pub fn decode_entities(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    let mut chars = input.char_indices().peekable();
    while let Some((idx, ch)) = chars.next() {
        if ch != '&' {
            out.push(ch);
            continue;
        }
        let rest = &input[idx + 1..];
        if let Some(semi) = rest.find(';') {
            let entity = &rest[..semi];
            if let Some(decoded) = decode_named_entity(entity) {
                out.push_str(&decoded);
                for _ in 0..=semi {
                    chars.next();
                }
                continue;
            }
            if let Some(code) = entity.strip_prefix('#') {
                let parsed =
                    if let Some(hex) = code.strip_prefix('x').or_else(|| code.strip_prefix('X')) {
                        u32::from_str_radix(hex, 16).ok()
                    } else {
                        code.parse::<u32>().ok()
                    };
                if let Some(c) = parsed.and_then(char::from_u32) {
                    out.push(c);
                    for _ in 0..=semi {
                        chars.next();
                    }
                    continue;
                }
            }
        }
        out.push('&');
    }
    out
}

fn decode_named_entity(entity: &str) -> Option<String> {
    Some(
        match entity {
            "amp" => "&",
            "lt" => "<",
            "gt" => ">",
            "quot" => "\"",
            "apos" => "'",
            "nbsp" => "\u{00A0}",
            "mdash" => "\u{2014}",
            "ndash" => "\u{2013}",
            "hellip" => "\u{2026}",
            "lsquo" => "\u{2018}",
            "rsquo" => "\u{2019}",
            "ldquo" => "\u{201C}",
            "rdquo" => "\u{201D}",
            "copy" => "\u{00A9}",
            "reg" => "\u{00AE}",
            "trade" => "\u{2122}",
            "eacute" => "é",
            "egrave" => "è",
            "uuml" => "ü",
            "ouml" => "ö",
            "auml" => "ä",
            "ccedil" => "ç",
            "scaron" => "š",
            "ndot" => "ń",
            "imath" => "ı",
            "gbreve" => "ğ",
            "bullet" => "•",
            "laquo" => "«",
            "raquo" => "»",
            _ => return None,
        }
        .to_owned(),
    )
}

/// Extracts clean plain text from HTML for search, word counts, and TTS.
pub fn html_to_plain_text(raw: &str) -> String {
    let doc = parse_html(raw);
    let mut lines = Vec::new();
    for block in &doc.blocks {
        match block {
            Block::Divider => lines.push("---".to_owned()),
            Block::Image { alt, .. } if !alt.trim().is_empty() => lines.push(alt.trim().to_owned()),
            _ => lines.push(span_text(spans_of(block))),
        }
    }
    lines
        .iter()
        .map(|l| l.split_whitespace().collect::<Vec<_>>().join(" "))
        .filter(|l| !l.is_empty())
        .collect::<Vec<_>>()
        .join("\n")
}

fn spans_of(block: &Block) -> &[Span] {
    match block {
        Block::Heading(_, s)
        | Block::Paragraph(s)
        | Block::Quote(s)
        | Block::ListItem { spans: s, .. } => s,
        Block::Image { .. } | Block::Divider => &[],
    }
}

/// Concatenates the text of a span slice.
pub fn span_text(spans: &[Span]) -> String {
    spans.iter().map(|s| s.text.as_str()).collect()
}

/// Parses sanitized HTML into blocks and collects image sources.
pub fn parse_html(raw: &str) -> HtmlDocument {
    let clean = sanitize_html(raw);
    let mut blocks = Vec::new();
    let mut images = Vec::new();
    let mut current: Vec<Span> = Vec::new();
    let mut styles: Vec<InlineStyle> = Vec::new();
    let mut block_kind: Option<String> = None;
    let mut heading_level: u8 = 0;
    let mut quote_depth = 0u8;
    let mut list_stack: Vec<bool> = Vec::new();
    let mut skip_text = 0usize;

    fn flush(
        blocks: &mut Vec<Block>,
        current: &mut Vec<Span>,
        kind: &mut Option<String>,
        heading_level: u8,
        quote_depth: u8,
        list_depth: u8,
        ordered_list: bool,
    ) {
        let text = span_text(current);
        if !text.trim().is_empty() {
            let spans = std::mem::take(current);
            match kind.take() {
                Some(k) if k.starts_with("h") => blocks.push(Block::Heading(heading_level, spans)),
                Some(k) if k == "blockquote" => blocks.push(Block::Quote(spans)),
                Some(k) if k == "li" => blocks.push(Block::ListItem {
                    ordered: ordered_list,
                    depth: list_depth,
                    spans,
                }),
                _ if quote_depth > 0 => blocks.push(Block::Quote(spans)),
                _ => blocks.push(Block::Paragraph(spans)),
            }
        } else {
            current.clear();
            *kind = None;
        }
    }

    macro_rules! flush_block {
        () => {
            flush(
                &mut blocks,
                &mut current,
                &mut block_kind,
                heading_level,
                quote_depth,
                list_stack.len() as u8,
                *list_stack.last().unwrap_or(&false),
            )
        };
    }

    let mut i = 0;
    let bytes = clean.as_bytes();
    while i < bytes.len() {
        if bytes[i] == b'<' {
            if let Some(end) = clean[i..].find('>') {
                let tag_raw = &clean[i + 1..i + end];
                let tag_lower = tag_raw.to_ascii_lowercase();
                let trimmed = tag_lower.trim();
                let closing = trimmed.starts_with('/');
                let name = trimmed
                    .trim_start_matches('/')
                    .trim_end_matches('/')
                    .split(|c: char| !c.is_ascii_alphanumeric())
                    .next()
                    .unwrap_or("");
                let self_closing = trimmed.ends_with('/');
                let attrs = parse_attributes(tag_raw);

                match name {
                    "head" | "title" => {
                        skip_text = if closing {
                            skip_text.saturating_sub(1)
                        } else {
                            skip_text + 1
                        };
                    }
                    "body" => {}
                    "h1" | "h2" | "h3" | "h4" | "h5" | "h6" => {
                        flush_block!();
                        if !closing {
                            heading_level = name.as_bytes()[1] - b'0';
                            block_kind = Some("h".to_owned());
                        }
                    }
                    "p" | "div" | "section" | "article" | "tr" | "td" | "th" | "pre" => {
                        if !closing || !self_closing {
                            flush_block!();
                        }
                    }
                    "br" => {
                        if !current.is_empty() {
                            current.push(Span {
                                text: "\n".to_owned(),
                                styles: Vec::new(),
                            });
                        }
                    }
                    "hr" => {
                        flush_block!();
                        blocks.push(Block::Divider);
                    }
                    "blockquote" => {
                        if closing {
                            quote_depth = quote_depth.saturating_sub(1);
                        } else {
                            flush_block!();
                            quote_depth = quote_depth.saturating_add(1);
                        }
                    }
                    "ul" | "ol" => {
                        if closing {
                            list_stack.pop();
                        } else if !self_closing {
                            flush_block!();
                            list_stack.push(name == "ol");
                        }
                    }
                    "li" => {
                        flush_block!();
                        if !closing {
                            block_kind = Some("li".to_owned());
                        }
                    }
                    "img" => {
                        flush_block!();
                        let src = attrs.get("src").cloned().unwrap_or_default();
                        if !src.is_empty() && !src.to_ascii_lowercase().starts_with("javascript:") {
                            images.push(src.clone());
                            blocks.push(Block::Image {
                                src,
                                alt: attrs.get("alt").cloned().unwrap_or_default(),
                            });
                        }
                    }
                    "b" | "strong" => toggle_style(&mut styles, InlineStyle::Bold, closing),
                    "i" | "em" => toggle_style(&mut styles, InlineStyle::Italic, closing),
                    "u" => toggle_style(&mut styles, InlineStyle::Underline, closing),
                    "code" => toggle_style(&mut styles, InlineStyle::Code, closing),
                    "a" => {
                        if closing {
                            if let Some(pos) = styles
                                .iter()
                                .rposition(|s| matches!(s, InlineStyle::Link(_)))
                            {
                                styles.remove(pos);
                            }
                        } else {
                            let href = attrs.get("href").cloned().unwrap_or_default();
                            if !href.to_ascii_lowercase().starts_with("javascript:") {
                                styles.push(InlineStyle::Link(href));
                            }
                        }
                    }
                    _ => {}
                }
                i += end + 1;
                continue;
            }
        }
        if skip_text == 0 {
            let ch = clean[i..].chars().next().unwrap_or(' ');
            if ch == '&' {
                if let Some(semi) = clean[i..].find(';') {
                    if semi <= 12 {
                        let entity = &clean[i..i + semi + 1];
                        let decoded = decode_entities(entity);
                        if decoded != entity {
                            push_text(&mut current, &decoded, &styles);
                            i += semi + 1;
                            continue;
                        }
                    }
                }
            }
            push_text(&mut current, &ch.to_string(), &styles);
            i += ch.len_utf8();
        } else {
            i += 1;
        }
    }
    flush_block!();
    HtmlDocument {
        blocks,
        image_sources: images,
    }
}

fn push_text(current: &mut Vec<Span>, text: &str, styles: &[InlineStyle]) {
    if text.is_empty() {
        return;
    }
    if let Some(last) = current.last_mut() {
        if last.styles == styles {
            last.text.push_str(text);
            return;
        }
    }
    current.push(Span {
        text: text.to_owned(),
        styles: styles.to_vec(),
    });
}

fn toggle_style(styles: &mut Vec<InlineStyle>, style: InlineStyle, closing: bool) {
    if closing {
        if let Some(pos) = styles.iter().rposition(|s| *s == style) {
            styles.remove(pos);
        }
    } else if !styles.contains(&style) {
        styles.push(style);
    }
}

fn parse_attributes(tag: &str) -> HashMap<String, String> {
    let mut attrs = HashMap::new();
    let lower = tag.to_ascii_lowercase();
    let mut pos = 0;
    while let Some(rel) = lower[pos..].find('=') {
        let at = pos + rel;
        let key = lower[pos..at]
            .trim()
            .trim_start_matches(|c: char| c.is_whitespace() || c == '<')
            .split_whitespace()
            .next_back()
            .unwrap_or("");
        if key.is_empty() {
            pos = at + 1;
            continue;
        }
        let after = at + 1;
        let quote = tag[after..].chars().next();
        let value = if let Some(q @ ('"' | '\'')) = quote {
            let start = after + 1;
            if let Some(end) = tag[start..].find(q) {
                pos = start + end + 1;
                decode_entities(&tag[start..start + end])
            } else {
                break;
            }
        } else {
            let end = tag[after..]
                .find(|c: char| c.is_whitespace() || c == '>')
                .unwrap_or(tag.len() - after);
            pos = after + end;
            decode_entities(&tag[after..after + end])
        };
        attrs.insert(key.to_owned(), value);
    }
    attrs
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sanitizes_scripts_and_event_handlers() {
        let clean = sanitize_html("<p onclick=\"evil()\">Hi<script>alert(1)</script></p>");
        assert!(!clean.contains("alert"));
        assert!(!clean.contains("onclick"));
        assert!(clean.contains("Hi"));
    }

    #[test]
    fn parses_blocks_and_decodes_entities() {
        let doc =
            parse_html("<h1>Title</h1><p>Hello <b>world</b> &amp; friends</p><img src=\"a.png\"/>");
        assert_eq!(doc.blocks.len(), 3);
        assert_eq!(span_text(spans_of(&doc.blocks[1])), "Hello world & friends");
        assert_eq!(doc.image_sources, vec!["a.png"]);
    }

    #[test]
    fn preserves_multibyte_utf8_text() {
        let raw = "<p>Привет, мир! Café — 日本語 🌿</p>";
        assert_eq!(sanitize_html(raw), raw);
        let doc = parse_html(raw);
        assert_eq!(
            span_text(spans_of(&doc.blocks[0])),
            "Привет, мир! Café — 日本語 🌿"
        );
    }

    #[test]
    fn sanitizes_nested_active_tags_and_unsafe_urls() {
        let clean = sanitize_html(
            "<svg><g><script>alert(1)</script>hello</g></svg>\
             <p onclick=\"evil()\" style=\"color:red\">Safe <a href=\"javascript:alert(1)\">link</a></p>\
             <img src=\"x.png\" onload=\"evil()\"/>",
        );
        assert!(!clean.contains("alert"));
        assert!(!clean.contains("onclick"));
        assert!(!clean.contains("onload"));
        assert!(!clean.contains("javascript:"));
        assert!(clean.contains("Safe"));
        assert!(clean.contains("src=\"x.png\""));
    }

    #[test]
    fn tracks_nested_list_order() {
        let doc = parse_html("<ol><li>First<ul><li>Bullet</li></ul></li><li>Second</li></ol>");
        let items: Vec<_> = doc
            .blocks
            .iter()
            .filter_map(|b| match b {
                Block::ListItem {
                    ordered,
                    depth,
                    spans,
                } => Some((*ordered, *depth, span_text(spans))),
                _ => None,
            })
            .collect();
        assert_eq!(
            items,
            vec![
                (true, 1, "First".to_owned()),
                (false, 2, "Bullet".to_owned()),
                (true, 1, "Second".to_owned()),
            ]
        );
    }
}
