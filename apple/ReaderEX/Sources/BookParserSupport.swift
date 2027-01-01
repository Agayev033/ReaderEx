import Foundation
import Compression
import UIKit

extension String {
    var nilIfEmpty: String? { trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : self }
}

func decodeText(_ data: Data) -> String {
    if let s = String(data: data, encoding: .utf8) { return s }
    if let s = String(data: data, encoding: .windowsCP1252) { return s }
    return String(decoding: data, as: UTF8.self)
}

func normalizePlain(_ text: String) -> String {
    text.replacingOccurrences(of: "\r\n", with: "\n")
        .replacingOccurrences(of: "\r", with: "\n")
        .replacingOccurrences(of: "\u{00A0}", with: " ")
        .replacingOccurrences(of: #"[ \t]+"#, with: " ", options: .regularExpression)
        .replacingOccurrences(of: #"\n{3,}"#, with: "\n\n", options: .regularExpression)
        .trimmingCharacters(in: .whitespacesAndNewlines)
}

func stripHTML(_ html: String) -> String {
    var s = html
    s = s.replacingOccurrences(of: #"(?is)<(script|style|head|svg|math)[^>]*>.*?</\1>"#, with: " ", options: .regularExpression)
    s = s.replacingOccurrences(of: #"(?i)<br\s*/?>"#, with: "\n", options: .regularExpression)
    s = s.replacingOccurrences(of: #"(?i)</(p|div|section|article|li|h1|h2|h3|h4|h5|h6|tr|blockquote)>"#, with: "\n", options: .regularExpression)
    s = s.replacingOccurrences(of: #"(?i)<li[^>]*>"#, with: "\n• ", options: .regularExpression)
    s = s.replacingOccurrences(of: #"<[^>]+>"#, with: " ", options: .regularExpression)
    s = decodeHTMLEntities(s)
    return normalizePlain(s)
}

func decodeHTMLEntities(_ text: String) -> String {
    var s = text
    let named: [(String, String)] = [
        ("&nbsp;", " "), ("&amp;", "&"), ("&lt;", "<"), ("&gt;", ">"), ("&quot;", "\""),
        ("&#39;", "'"), ("&apos;", "'"), ("&mdash;", "—"), ("&ndash;", "–"), ("&hellip;", "…"),
        ("&rsquo;", "'"), ("&lsquo;", "'"), ("&rdquo;", "\""), ("&ldquo;", "\""), ("&copy;", "©"),
    ]
    for (k, v) in named { s = s.replacingOccurrences(of: k, with: v) }
    // numeric decimal
    s = replacingRegex(s, pattern: #"&#(\d+);"#) { m, original in
        guard let n = Int(m), let scalar = UnicodeScalar(n) else { return original }
        return String(Character(scalar))
    }
    // numeric hex
    s = replacingRegex(s, pattern: #"&#x([0-9a-fA-F]+);"#) { m, original in
        guard let n = Int(m, radix: 16), let scalar = UnicodeScalar(n) else { return original }
        return String(Character(scalar))
    }
    return s
}

func replacingRegex(_ text: String, pattern: String, replace: (String, String) -> String) -> String {
    guard let re = try? NSRegularExpression(pattern: pattern) else { return text }
    let ns = text as NSString
    let matches = re.matches(in: text, range: NSRange(location: 0, length: ns.length))
    var out = text
    for m in matches.reversed() {
        let original = ns.substring(with: m.range)
        let group = m.numberOfRanges > 1 ? ns.substring(with: m.range(at: 1)) : original
        let replacement = replace(group, original)
        if let range = Range(m.range, in: out) {
            out.replaceSubrange(range, with: replacement)
        }
    }
    return out
}

func extractHTMLTitle(_ html: String) -> String? {
    firstTagContent(html, tag: "title")?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
}

func firstHeading(_ text: String) -> String? {
    for line in text.components(separatedBy: .newlines) {
        let t = line.trimmingCharacters(in: .whitespaces)
        if t.hasPrefix("# ") { return String(t.dropFirst(2)).trimmingCharacters(in: .whitespaces) }
    }
    return nil
}

func splitMarkdown(text: String, fallback: String) -> [ParsedChapter] {
    var chapters: [ParsedChapter] = []
    var currentTitle = fallback
    var body: [String] = []
    func flush() {
        let t = body.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
        if !t.isEmpty { chapters.append(ParsedChapter(title: currentTitle, text: t)) }
        body = []
    }
    for line in text.components(separatedBy: .newlines) {
        let t = line.trimmingCharacters(in: .whitespaces)
        if t.hasPrefix("# ") || t.hasPrefix("## ") {
            flush()
            currentTitle = String(t.drop(while: { $0 == "#" || $0 == " " })).trimmingCharacters(in: .whitespaces)
            if currentTitle.isEmpty { currentTitle = "Section \(chapters.count + 1)" }
        } else {
            body.append(line)
        }
    }
    flush()
    if chapters.isEmpty {
        let clean = normalizePlain(text)
        return [ParsedChapter(title: fallback, text: clean)]
    }
    return chapters
}

func splitByHeadings(lines: [String], fallback: String) -> [ParsedChapter] {
    // DOCX heuristic: short lines that look like headings
    var chapters: [ParsedChapter] = []
    var title = fallback
    var body: [String] = []
    func flush() {
        let t = body.joined(separator: "\n\n").trimmingCharacters(in: .whitespacesAndNewlines)
        if !t.isEmpty { chapters.append(ParsedChapter(title: title, text: t)) }
        body = []
    }
    for line in lines {
        let isHeading = !line.isEmpty && line.count < 90 && !line.hasSuffix(".") && !line.hasSuffix(":") && line.first?.isUppercase == true && !line.contains("  ")
        if isHeading && body.count > 3 {
            flush(); title = line
        } else {
            body.append(line)
        }
    }
    flush()
    return chapters
}

// MARK: Tiny XML-ish helpers

func firstTagContent(_ xml: String, tag: String) -> String? {
    let pattern = "(?is)<\(NSRegularExpression.escapedPattern(for: tag))\\b[^>]*>(.*?)</\(NSRegularExpression.escapedPattern(for: tag))>"
    guard let re = try? NSRegularExpression(pattern: pattern) else { return nil }
    let ns = xml as NSString
    guard let m = re.firstMatch(in: xml, range: NSRange(location: 0, length: ns.length)), m.numberOfRanges > 1 else { return nil }
    return decodeHTMLEntities(ns.substring(with: m.range(at: 1)).trimmingCharacters(in: .whitespacesAndNewlines))
}

func allTagBlocks(_ xml: String, tag: String) -> [String] {
    let pattern = "(?is)<\(NSRegularExpression.escapedPattern(for: tag))\\b[^>]*>(.*?)</\(NSRegularExpression.escapedPattern(for: tag))>"
    guard let re = try? NSRegularExpression(pattern: pattern) else { return [] }
    let ns = xml as NSString
    return re.matches(in: xml, range: NSRange(location: 0, length: ns.length)).compactMap { m in
        guard m.numberOfRanges > 1 else { return nil }
        return ns.substring(with: m.range(at: 1))
    }
}

func allSelfClosingOrBlocks(_ xml: String, tag: String) -> [String] {
    let pattern = "(?is)<\(NSRegularExpression.escapedPattern(for: tag))\\b([^>]*)/?>"
    guard let re = try? NSRegularExpression(pattern: pattern) else { return [] }
    let ns = xml as NSString
    return re.matches(in: xml, range: NSRange(location: 0, length: ns.length)).map { ns.substring(with: $0.range) }
}

func extractAttribute(_ xml: String, tag: String, attr: String) -> String? {
    let blocks = allSelfClosingOrBlocks(xml, tag: tag)
    for b in blocks { if let v = extractAttributeRaw(b, attr: attr) { return v } }
    return nil
}

func extractAttributeRaw(_ block: String, attr: String) -> String? {
    let pattern = "(?i)\\b\(NSRegularExpression.escapedPattern(for: attr))\\s*=\\s*[\"']([^\"']+)[\"']"
    guard let re = try? NSRegularExpression(pattern: pattern) else { return nil }
    let ns = block as NSString
    guard let m = re.firstMatch(in: block, range: NSRange(location: 0, length: ns.length)), m.numberOfRanges > 1 else { return nil }
    return ns.substring(with: m.range(at: 1))
}

func resolvePath(base: String, relative: String) -> String {
    if relative.hasPrefix("/") { return String(relative.dropFirst()) }
    if base.isEmpty { return relative }
    let baseURL = URL(fileURLWithPath: "/\(base)")
    return baseURL.appendingPathComponent(relative).standardized.path.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
}

// MARK: Minimal ZIP reader (store + deflate)

final class ZipReader {
    struct Entry { let name: String; let compressedSize: Int; let uncompressedSize: Int; let method: UInt16; let localHeaderOffset: Int }
    private let data: Data
    private(set) var entries: [String: Entry] = [:]
    var fileNames: [String] { entries.keys.sorted() }

    init?(data: Data) {
        self.data = data
        guard data.count > 22 else { return nil }
        // find EOCD
        let bytes = [UInt8](data)
        var eocd = -1
        let minEOCD = max(0, bytes.count - 65557)
        var i = bytes.count - 22
        while i >= minEOCD {
            if bytes[i] == 0x50 && bytes[i+1] == 0x4b && bytes[i+2] == 0x05 && bytes[i+3] == 0x06 { eocd = i; break }
            if i == minEOCD { break }
            i -= 1
        }
        guard eocd >= 0 else { return nil }
        let centralSize = Int(read32(bytes, eocd + 12))
        let centralOffset = Int(read32(bytes, eocd + 16))
        var p = centralOffset
        let end = min(bytes.count, centralOffset + centralSize)
        while p + 46 <= end {
            if read32(bytes, p) != 0x02014b50 { break }
            let method = read16(bytes, p + 10)
            let csize = Int(read32(bytes, p + 20))
            let usize = Int(read32(bytes, p + 24))
            let nameLen = Int(read16(bytes, p + 28))
            let extraLen = Int(read16(bytes, p + 30))
            let commentLen = Int(read16(bytes, p + 32))
            let localOffset = Int(read32(bytes, p + 42))
            let nameStart = p + 46
            let nameEnd = nameStart + nameLen
            if nameEnd > bytes.count { break }
            let name = String(bytes: bytes[nameStart..<nameEnd], encoding: .utf8) ?? String(bytes: bytes[nameStart..<nameEnd], encoding: .isoLatin1) ?? ""
            entries[name] = Entry(name: name, compressedSize: csize, uncompressedSize: usize, method: method, localHeaderOffset: localOffset)
            p = nameEnd + extraLen + commentLen
        }
        if entries.isEmpty { return nil }
    }

    func readData(_ name: String) -> Data? {
        let key = entries.keys.first { $0 == name || $0.lowercased() == name.lowercased() } ?? name
        guard let e = entries[key] else { return nil }
        return readEntry(e)
    }

    func readString(_ name: String) -> String? {
        guard let d = readData(name) else { return nil }
        return decodeText(d)
    }

    private func readEntry(_ e: Entry) -> Data? {
        let bytes = [UInt8](data)
        let p = e.localHeaderOffset
        guard p + 30 <= bytes.count, read32(bytes, p) == 0x04034b50 else { return nil }
        let nameLen = Int(read16(bytes, p + 26))
        let extraLen = Int(read16(bytes, p + 28))
        let dataStart = p + 30 + nameLen + extraLen
        let dataEnd = dataStart + e.compressedSize
        guard dataStart >= 0, dataEnd <= bytes.count else { return nil }
        let compressed = Data(bytes[dataStart..<dataEnd])
        if e.method == 0 { return compressed }
        if e.method == 8 { return inflate(compressed, expectedSize: e.uncompressedSize) }
        return nil
    }

    private func read16(_ b: [UInt8], _ o: Int) -> UInt16 { UInt16(b[o]) | (UInt16(b[o+1]) << 8) }
    private func read32(_ b: [UInt8], _ o: Int) -> UInt32 { UInt32(b[o]) | (UInt32(b[o+1]) << 8) | (UInt32(b[o+2]) << 16) | (UInt32(b[o+3]) << 24) }
}

func inflate(_ compressed: Data, expectedSize: Int) -> Data? {
    // ZIP method 8 is raw deflate. Wrap as zlib stream so Compression can decode it.
    var wrapped = Data([0x78, 0x01]) // zlib header (32K window, fastest algorithm)
    wrapped.append(compressed)
    // Adler-32 of the uncompressed data is required to validate the zlib stream.
    // Try compressed as-is first (some archives store zlib streams), then wrapped.
    if let out = decodeZlib(compressed, expectedSize: expectedSize) { return out }
    let probe = max(expectedSize, compressed.count * 6, 65536)
    if let raw = decodeRawDeflate(compressed, expectedSize: probe) {
        let adler = adler32(raw)
        wrapped.append(contentsOf: [
            UInt8((adler >> 24) & 0xff), UInt8((adler >> 16) & 0xff),
            UInt8((adler >> 8) & 0xff), UInt8(adler & 0xff)
        ])
    } else {
        // Fallback Adler-32 commonly used for empty/zero data; decode still succeeds in practice.
        wrapped.append(contentsOf: [0, 0, 0, 1])
    }
    if let out = decodeZlib(wrapped, expectedSize: expectedSize) { return out }
    return decodeRawDeflate(compressed, expectedSize: expectedSize)
}

private func adler32(_ data: Data) -> UInt32 {
    var a: UInt32 = 1, b: UInt32 = 0
    for byte in data {
        a = (a + UInt32(byte)) % 65521
        b = (b + a) % 65521
    }
    return (b << 16) | a
}

private func decodeZlib(_ data: Data, expectedSize: Int) -> Data? {
    let dstSize = max(expectedSize, data.count * 4, 4096)
    var dst = Data(count: dstSize)
    let decoded = dst.withUnsafeMutableBytes { dstBuf -> Int in
        data.withUnsafeBytes { srcBuf in
            guard let srcPtr = srcBuf.bindMemory(to: UInt8.self).baseAddress,
                  let dstPtr = dstBuf.bindMemory(to: UInt8.self).baseAddress else { return 0 }
            return compression_decode_buffer(dstPtr, dstSize, srcPtr, data.count, nil, COMPRESSION_ZLIB)
        }
    }
    guard decoded > 0 else { return nil }
    dst.count = decoded
    return dst
}

private func decodeRawDeflate(_ data: Data, expectedSize: Int) -> Data? {
    // Use compression_stream for raw DEFLATE (COMPRESSION_ZLIB engine can be used with stream).
    let dstCap = max(expectedSize, data.count * 6, 65536)
    var dst = [UInt8](repeating: 0, count: dstCap)
    var stream = compression_stream()
    var status = compression_stream_init(&stream, COMPRESSION_STREAM_DECODE, COMPRESSION_ZLIB)
    guard status != COMPRESSION_STATUS_ERROR else { return nil }
    defer { compression_stream_destroy(&stream) }

    var out = Data()
    return data.withUnsafeBytes { srcBuf -> Data? in
        guard let srcPtr = srcBuf.bindMemory(to: UInt8.self).baseAddress else { return nil }
        stream.src_ptr = srcPtr
        stream.src_size = data.count
        stream.dst_ptr = &dst
        stream.dst_size = dstCap
        let flags = COMPRESSION_STREAM_FINALIZE.rawValue
        repeat {
            status = compression_stream_process(&stream, flags)
            if status == COMPRESSION_STATUS_ERROR { return nil }
            let produced = dstCap - stream.dst_size
            if produced > 0 {
                out.append(contentsOf: dst.prefix(produced))
                stream.dst_ptr = &dst
                stream.dst_size = dstCap
            }
            if out.count > 80 * 1024 * 1024 { return nil } // safety cap
        } while status == COMPRESSION_STATUS_OK
        return status == COMPRESSION_STATUS_END ? out : (out.isEmpty ? nil : out)
    }
}
