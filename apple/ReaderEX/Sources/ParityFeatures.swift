import Foundation
import SwiftUI
import UIKit
import CryptoKit
import CommonCrypto
import Security

// MARK: - Warm Editorial Sanctuary palette (shared with Android)

enum ReaderPalette {
    static let forest = Color(red: 0.106, green: 0.302, blue: 0.263)
    static let terracotta = Color(red: 0.722, green: 0.353, blue: 0.208)
    static let gold = Color(red: 0.784, green: 0.541, blue: 0.196)
    static let ivory = Color(red: 0.980, green: 0.965, blue: 0.933)
    static let linen = Color(red: 0.953, green: 0.925, blue: 0.878)
    static let ink = Color(red: 0.110, green: 0.106, blue: 0.090)
    static let muted = Color(red: 0.365, green: 0.349, blue: 0.310)
    static let hairline = Color(red: 0.890, green: 0.855, blue: 0.788)

    static let forestUIColor = UIColor(red: 0.106, green: 0.302, blue: 0.263, alpha: 1.0)
    static let terracottaUIColor = UIColor(red: 0.722, green: 0.353, blue: 0.208, alpha: 1.0)
}

// MARK: - Parity models

struct VocabCard: Codable, Identifiable, Hashable {
    var id: String = UUID().uuidString
    var word: String
    var meaning: String
    var bookTitle: String = ""
    var repetitions: Int = 0
    var intervalDays: Int = 0
    var easeFactor: Double = 2.5
    var dueAt: Date = Date()

    var isMastered: Bool { repetitions >= 3 && intervalDays >= 6 }

    mutating func review(quality: Int, now: Date = Date()) {
        let q = max(0, min(5, quality))
        let delta = 0.1 - Double(5 - q) * (0.08 + Double(5 - q) * 0.02)
        easeFactor = max(1.3, easeFactor + delta)
        if q < 3 {
            repetitions = 0
            intervalDays = 1
        } else {
            switch repetitions {
            case 0: intervalDays = 1
            case 1: intervalDays = 6
            default: intervalDays = max(1, Int((Double(intervalDays) * easeFactor).rounded()))
            }
            repetitions += 1
        }
        dueAt = Calendar.current.date(byAdding: .day, value: intervalDays, to: now) ?? now
    }
}

struct ProviderConfig: Codable, Identifiable, Hashable {
    var id: String
    var label: String
    var kind: String // "openai-compatible" or "deepl"
    var endpoint: String
    var model: String = ""
    var apiKey: String = ""
    var enabled: Bool = true

    var isLocal: Bool {
        let host = endpoint.components(separatedBy: "://").dropFirst().first?
            .components(separatedBy: "/").first?.components(separatedBy: ":").first ?? ""
        return host == "localhost" || host == "127.0.0.1" || host == "::1" || host.hasPrefix("192.168.") || host.hasPrefix("10.")
    }
}

struct TranslationRecord: Codable, Identifiable, Hashable {
    var id: String = UUID().uuidString
    var createdAt: Date = Date()
    var sourceLang: String
    var targetLang: String
    var provider: String
    var input: String
    var output: String
}

struct ChatMessage: Codable, Identifiable, Hashable {
    var id: String = UUID().uuidString
    var createdAt: Date = Date()
    var bookId: String
    var role: String
    var content: String
}

struct ReadingSession: Codable, Identifiable, Hashable {
    var id: String = UUID().uuidString
    var dateKey: String
    var minutes: Int
    var words: Int
}

struct PrivacyEvent: Codable, Identifiable, Hashable {
    var id: String = UUID().uuidString
    var createdAt: Date = Date()
    var provider: String
    var task: String
    var bytesSent: Int
}

struct OpdsEntry: Identifiable, Hashable {
    var id: String { title + (downloadURL ?? feedURL ?? "") }
    var title: String
    var author: String = ""
    var summary: String = ""
    var downloadURL: String?
    var feedURL: String?
    var format: String = ""
}

// MARK: - Store helpers

extension LibraryStore {
    static func defaultProviders() -> [ProviderConfig] {
        [
            ProviderConfig(id: "ollama-local", label: "Ollama (local)", kind: "openai-compatible",
                           endpoint: "http://127.0.0.1:11434/v1/chat/completions", model: "qwen2.5:3b", apiKey: "", enabled: true),
            ProviderConfig(id: "openai", label: "OpenAI / Compatible", kind: "openai-compatible",
                           endpoint: "https://api.openai.com/v1/chat/completions", model: "gpt-4o-mini", apiKey: "", enabled: false),
            ProviderConfig(id: "deepl", label: "DeepL Translate", kind: "deepl",
                           endpoint: "https://api-free.deepl.com/v2/translate", model: "", apiKey: "", enabled: false)
        ]
    }

    func hasConsent(_ id: String) -> Bool {
        state.consentGranted.contains(id)
    }

    func grantConsent(_ id: String) {
        if !state.consentGranted.contains(id) {
            state.consentGranted.append(id)
            save()
        }
    }

    func revokeConsent(_ id: String) {
        state.consentGranted.removeAll { $0 == id }
        save()
    }

    func recordOutbound(provider: String, task: String, bytesSent: Int) {
        state.privacyEvents.insert(PrivacyEvent(provider: provider, task: task, bytesSent: bytesSent), at: 0)
        if state.privacyEvents.count > 300 { state.privacyEvents.removeSubrange(300...) }
        save()
    }

    func saveTranslation(_ input: String, output: String, source: String, target: String, provider: String) {
        let trimmed = input.trimmingCharacters(in: .whitespacesAndNewlines)
        state.translations.insert(TranslationRecord(sourceLang: source, targetLang: target, provider: provider, input: input, output: output), at: 0)
        if state.translations.count > 200 { state.translations.removeSubrange(200...) }
        if !trimmed.isEmpty && !trimmed.contains("\n") && trimmed.count <= 80 && !state.vocab.contains(where: { $0.word.caseInsensitiveCompare(trimmed) == .orderedSame }) {
            addVocab(word: trimmed, meaning: output, bookTitle: "Translator")
        }
        save()
    }

    func addVocab(word: String, meaning: String, bookTitle: String = "") {
        let trimmed = word.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        if let idx = state.vocab.firstIndex(where: { $0.word.caseInsensitiveCompare(trimmed) == .orderedSame }) {
            state.vocab[idx].meaning = meaning
        } else {
            state.vocab.insert(VocabCard(word: trimmed, meaning: meaning, bookTitle: bookTitle), at: 0)
        }
        save()
    }

    func deleteVocab(_ card: VocabCard) {
        state.vocab.removeAll { $0.id == card.id }
        save()
    }

    func reviewVocab(_ card: VocabCard, quality: Int) {
        guard let idx = state.vocab.firstIndex(where: { $0.id == card.id }) else { return }
        state.vocab[idx].review(quality: quality)
        save()
    }

    func exportVocabTSV() -> String {
        var out = "Word\tMeaning\tBook\tInterval(days)\n"
        for c in state.vocab {
            let w = c.word.replacingOccurrences(of: "\t", with: " ")
            let m = c.meaning.replacingOccurrences(of: "\t", with: " ").replacingOccurrences(of: "\n", with: " ")
            let b = c.bookTitle.replacingOccurrences(of: "\t", with: " ")
            out += "\(w)\t\(m)\t\(b)\t\(c.intervalDays)\n"
        }
        return out
    }

    func recordReadingSession(minutes: Int, words: Int) {
        let key = dateKey(Date())
        if let idx = state.sessions.firstIndex(where: { $0.dateKey == key }) {
            state.sessions[idx].minutes += minutes
            state.sessions[idx].words += words
        } else {
            state.sessions.insert(ReadingSession(dateKey: key, minutes: minutes, words: words), at: 0)
        }
        if state.sessions.count > 400 { state.sessions.removeSubrange(400...) }
        save()
    }

    func readingStreak() -> Int {
        let cal = Calendar.current
        var day = cal.startOfDay(for: Date())
        let keys = Set(state.sessions.map { $0.dateKey })
        var streak = 0
        if !keys.contains(dateKey(day)) {
            day = cal.date(byAdding: .day, value: -1, to: day) ?? day
        }
        while keys.contains(dateKey(day)) {
            streak += 1
            day = cal.date(byAdding: .day, value: -1, to: day) ?? day
        }
        return streak
    }

    func appendChat(bookId: String, role: String, content: String) {
        state.chats.insert(ChatMessage(bookId: bookId, role: role, content: content), at: 0)
        if state.chats.count > 300 { state.chats.removeSubrange(300...) }
        save()
    }

    private func dateKey(_ date: Date) -> String {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        return f.string(from: date)
    }
}

// MARK: - Encrypted backup (PBKDF2 + AES-256-GCM)

struct BackupEnvelope: Codable {
    var version: Int = 1
    var salt: String
    var nonce: String
    var ciphertext: String
}

enum BackupCrypto {
    static func encrypt(json: String, passphrase: String) throws -> String {
        guard !passphrase.isEmpty else { throw NSError(domain: "ReaderEX", code: 1, userInfo: [NSLocalizedDescriptionKey: "Enter a backup passphrase."]) }
        var salt = [UInt8](repeating: 0, count: 16)
        var nonce = [UInt8](repeating: 0, count: 12)
        _ = salt.withUnsafeMutableBytes { SecRandomCopyBytes(kSecRandomDefault, $0.count, $0.baseAddress!) }
        _ = nonce.withUnsafeMutableBytes { SecRandomCopyBytes(kSecRandomDefault, $0.count, $0.baseAddress!) }
        let key = deriveKey(passphrase: passphrase, salt: Data(salt))
        let sealingNonce = try AES.GCM.Nonce(data: Data(nonce))
        let sealed = try AES.GCM.seal(Data(json.utf8), using: key, nonce: sealingNonce)
        let combined = sealed.ciphertext + sealed.tag
        let env = BackupEnvelope(salt: Data(salt).base64EncodedString(), nonce: Data(nonce).base64EncodedString(), ciphertext: combined.base64EncodedString())
        let data = try JSONEncoder().encode(env)
        return String(data: data, encoding: .utf8) ?? ""
    }

    static func decrypt(envelope: String, passphrase: String) throws -> String {
        guard let envData = envelope.data(using: .utf8),
              let env = try? JSONDecoder().decode(BackupEnvelope.self, from: envData),
              env.version == 1,
              let salt = Data(base64Encoded: env.salt),
              let nonceData = Data(base64Encoded: env.nonce),
              let combined = Data(base64Encoded: env.ciphertext) else {
            throw NSError(domain: "ReaderEX", code: 3, userInfo: [NSLocalizedDescriptionKey: "Invalid backup format."])
        }
        let key = deriveKey(passphrase: passphrase, salt: salt)
        let box = try AES.GCM.SealedBox(nonce: AES.GCM.Nonce(data: nonceData), ciphertext: Data(combined.prefix(combined.count - 16)), tag: Data(combined.suffix(16)))
        let plain = try AES.GCM.open(box, using: key)
        guard let str = String(data: plain, encoding: .utf8) else {
            throw NSError(domain: "ReaderEX", code: 4, userInfo: [NSLocalizedDescriptionKey: "Backup is not valid text."])
        }
        return str
    }

    private static func deriveKey(passphrase: String, salt: Data) -> SymmetricKey {
        var key = [UInt8](repeating: 0, count: 32)
        salt.withUnsafeBytes { saltPtr in
            passphrase.withCString { passPtr in
                CCKeyDerivationPBKDF(CCPBKDFAlgorithm(kCCPBKDF2), passPtr, passphrase.lengthOfBytes(using: .utf8),
                                     saltPtr.baseAddress!.assumingMemoryBound(to: UInt8.self), salt.count,
                                     CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), UInt32(120_000), &key, key.count)
            }
        }
        return SymmetricKey(data: Data(key))
    }
}

// MARK: - HTTP client

enum ReaderHTTP {
    static func get(_ urlString: String, completion: @escaping (Result<Data, Error>) -> Void) {
        guard let url = URL(string: urlString) else {
            completion(.failure(NSError(domain: "ReaderEX", code: 10, userInfo: [NSLocalizedDescriptionKey: "Invalid URL."])))
            return
        }
        URLSession.shared.dataTask(with: url) { data, _, error in
            if let error = error { completion(.failure(error)); return }
            guard let data = data else { completion(.failure(NSError(domain: "ReaderEX", code: 11, userInfo: [NSLocalizedDescriptionKey: "Empty response."]))); return }
            completion(.success(data))
        }.resume()
    }

    static func postJSON(_ urlString: String, headers: [String: String], body: Data, completion: @escaping (Result<Data, Error>) -> Void) {
        guard let url = URL(string: urlString) else {
            completion(.failure(NSError(domain: "ReaderEX", code: 10, userInfo: [NSLocalizedDescriptionKey: "Invalid URL."])))
            return
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        for (k, v) in headers { req.setValue(v, forHTTPHeaderField: k) }
        req.httpBody = body
        URLSession.shared.dataTask(with: req) { data, _, error in
            if let error = error { completion(.failure(error)); return }
            guard let data = data else { completion(.failure(NSError(domain: "ReaderEX", code: 11, userInfo: [NSLocalizedDescriptionKey: "Empty response."]))); return }
            completion(.success(data))
        }.resume()
    }

    static func chat(provider: ProviderConfig, system: String, prompt: String, completion: @escaping (Result<String, Error>) -> Void) {
        let payload: [String: Any] = [
            "model": provider.model,
            "messages": [["role": "system", "content": system], ["role": "user", "content": prompt]],
            "temperature": 0.4,
            "max_tokens": 900
        ]
        guard let body = try? JSONSerialization.data(withJSONObject: payload) else {
            completion(.failure(NSError(domain: "ReaderEX", code: 12, userInfo: [NSLocalizedDescriptionKey: "Cannot encode request."])))
            return
        }
        var headers: [String: String] = [:]
        if !provider.apiKey.isEmpty { headers["Authorization"] = "Bearer \(provider.apiKey)" }
        postJSON(provider.endpoint, headers: headers, body: body) { result in
            switch result {
            case .failure(let err): completion(.failure(err))
            case .success(let data):
                guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                      let choices = obj["choices"] as? [[String: Any]],
                      let message = choices.first?["message"] as? [String: Any],
                      let text = message["content"] as? String else {
                    completion(.failure(NSError(domain: "ReaderEX", code: 13, userInfo: [NSLocalizedDescriptionKey: "Provider returned no message."])))
                    return
                }
                completion(.success(text))
            }
        }
    }

    static func translate(provider: ProviderConfig, text: String, source: String, target: String, completion: @escaping (Result<String, Error>) -> Void) {
        if provider.kind == "deepl" {
            var form = "text=\(encode(text))&target_lang=\(encode(target.uppercased()))"
            if source != "auto" { form += "&source_lang=\(encode(source.uppercased()))" }
            guard let url = URL(string: provider.endpoint) else {
                completion(.failure(NSError(domain: "ReaderEX", code: 10, userInfo: [NSLocalizedDescriptionKey: "Invalid endpoint."])))
                return
            }
            var req = URLRequest(url: url)
            req.httpMethod = "POST"
            req.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
            req.setValue("DeepL-Auth-Key \(provider.apiKey)", forHTTPHeaderField: "Authorization")
            req.httpBody = form.data(using: .utf8)
            URLSession.shared.dataTask(with: req) { data, _, error in
                if let error = error { completion(.failure(error)); return }
                guard let data = data,
                      let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                      let items = obj["translations"] as? [[String: Any]],
                      let out = items.first?["text"] as? String else {
                    completion(.failure(NSError(domain: "ReaderEX", code: 14, userInfo: [NSLocalizedDescriptionKey: "DeepL returned no translation."])))
                    return
                }
                completion(.success(out))
            }.resume()
            return
        }
        let prompt = "Translate the following text from \(source) to \(target). Return only the translation, with no commentary.\n\n\(text)"
        chat(provider: provider, system: "You are a precise literary translator. Preserve tone and formatting.", prompt: prompt, completion: completion)
    }

    static func wiktionary(word: String, language: String, completion: @escaping (Result<String, Error>) -> Void) {
        let url = "https://\(language).wiktionary.org/w/api.php?action=query&prop=extracts&explaintext=1&format=json&redirects=1&titles=\(encode(word))"
        get(url) { result in
            switch result {
            case .failure(let err): completion(.failure(err))
            case .success(let data):
                guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                      let query = obj["query"] as? [String: Any],
                      let pages = query["pages"] as? [String: Any],
                      let page = pages.values.first as? [String: Any],
                      let extract = page["extract"] as? String else {
                    completion(.failure(NSError(domain: "ReaderEX", code: 15, userInfo: [NSLocalizedDescriptionKey: "No Wiktionary entry found."])))
                    return
                }
                completion(.success(String(extract.prefix(1800))))
            }
        }
    }

    private static func encode(_ s: String) -> String {
        s.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? s
    }
}

// MARK: - OPDS parser

final class OpdsXMLParser: NSObject, XMLParserDelegate {
    private(set) var entries: [OpdsEntry] = []
    private var inEntry = false
    private var currentTag = ""
    private var text = ""
    private var title = ""
    private var author = ""
    private var summary = ""
    private var downloadURL: String?
    private var feedURL: String?
    private var format = ""

    static func parse(_ data: Data) -> [OpdsEntry] {
        let parser = OpdsXMLParser()
        let xml = XMLParser(data: data)
        xml.delegate = parser
        xml.parse()
        return parser.entries
    }

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?, qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]) {
        text = ""
        if elementName == "entry" {
            inEntry = true
            title = ""; author = ""; summary = ""
            downloadURL = nil; feedURL = nil; format = ""
        } else if inEntry {
            currentTag = elementName
            if elementName == "link" {
                let href = attributeDict["href"] ?? ""
                let rel = attributeDict["rel"] ?? ""
                let type = attributeDict["type"] ?? ""
                if !href.isEmpty {
                    if rel.contains("acquisition") || type.contains("epub") || type.contains("pdf") || type.contains("text/") {
                        downloadURL = href
                        if type.contains("epub") { format = "EPUB" }
                        else if type.contains("pdf") { format = "PDF" }
                        else if type.contains("html") { format = "HTML" }
                        else if type.contains("plain") { format = "TXT" }
                    } else if feedURL == nil && (rel.isEmpty || rel.contains("subsection") || rel.contains("collection")) {
                        feedURL = href
                    }
                }
            }
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) {
        if inEntry { text += string }
    }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?) {
        guard inEntry else { return }
        switch elementName {
        case "title": title = text.trimmingCharacters(in: .whitespacesAndNewlines)
        case "name": author = text.trimmingCharacters(in: .whitespacesAndNewlines)
        case "summary", "content": summary = text.trimmingCharacters(in: .whitespacesAndNewlines)
        case "entry":
            if !title.isEmpty && (downloadURL != nil || feedURL != nil) {
                entries.append(OpdsEntry(title: title, author: author, summary: summary, downloadURL: downloadURL, feedURL: feedURL, format: format))
            }
            inEntry = false
        default: break
        }
        text = ""
    }
}
