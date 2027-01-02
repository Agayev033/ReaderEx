import SwiftUI
import UniformTypeIdentifiers
import UIKit

struct ToolsView: View {
    @EnvironmentObject private var store: LibraryStore
    @State private var tab = 0

    var body: some View {
        NavigationView {
            VStack(spacing: 0) {
                Picker("Tool", selection: $tab) {
                    Text("Translator").tag(0)
                    Text("AI Studio").tag(1)
                    Text("Vocabulary").tag(2)
                    Text("Stats").tag(3)
                    Text("OPDS").tag(4)
                    Text("Backup").tag(5)
                }
                .pickerStyle(SegmentedPickerStyle())
                .padding(.horizontal)
                .padding(.top, 8)

                toolView(selection: tab)
            }
            .background(ReaderPalette.ivory)
            .navigationBarTitle("ReaderEX Tools", displayMode: .inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Done") { UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil) }
                }
            }
        }
        .navigationViewStyle(StackNavigationViewStyle())
    }

    @ViewBuilder
    private func toolView(selection: Int) -> some View {
        switch selection {
        case 0: TranslatorView()
        case 1: AiStudioView()
        case 2: VocabularyView()
        case 3: StatsView()
        case 4: OpdsView()
        default: BackupView()
        }
    }
}

// MARK: - Translator

struct TranslatorView: View {
    @EnvironmentObject private var store: LibraryStore
    @State private var input = ""
    @State private var output = ""
    @State private var providerId = "deepl"
    @State private var sourceLang = "auto"
    @State private var targetLang = "en"
    @State private var busy = false

    private let languages = ["auto", "en", "ru", "az", "tr", "de", "fr", "es", "it", "pt", "zh", "ja", "ko", "ar"]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("TRANSLATOR").font(.caption.weight(.bold)).foregroundColor(ReaderPalette.terracotta)
                Text("Translate passages with explicit consent").font(.title3.weight(.bold)).foregroundColor(ReaderPalette.ink)

                GroupBox(label: Text("Settings")) {
                    VStack(alignment: .leading, spacing: 8) {
                        Picker("Provider", selection: $providerId) {
                            ForEach(store.state.providers) { p in Text(p.label).tag(p.id) }
                        }
                        HStack {
                            Text("From"); Spacer()
                            Picker("Source", selection: $sourceLang) {
                                ForEach(languages, id: \.self) { Text($0).tag($0) }
                            }
                            .pickerStyle(MenuPickerStyle())
                            Text("To"); Spacer()
                            Picker("Target", selection: $targetLang) {
                                ForEach(languages.filter { $0 != "auto" }, id: \.self) { Text($0).tag($0) }
                            }
                            .pickerStyle(MenuPickerStyle())
                        }
                    }
                }

                TextEditor(text: $input)
                    .frame(minHeight: 110)
                    .padding(6)
                    .background(Color(.secondarySystemBackground))
                    .cornerRadius(10)

                HStack {
                    Button(action: translateNow) {
                        if busy { ProgressView() } else { Text("Translate").font(.body.weight(.bold)) }
                    }
                    .buttonStyle(PlainButtonStyle())
                    .padding(.horizontal, 14).padding(.vertical, 8)
                    .background(ReaderPalette.forest)
                    .foregroundColor(.white)
                    .cornerRadius(10)
                    .disabled(busy || input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)

                    Button("Copy") { UIPasteboard.general.string = output }
                        .disabled(output.isEmpty)
                    Spacer()
                }

                TextEditor(text: $output)
                    .frame(minHeight: 110)
                    .padding(6)
                    .background(Color(.secondarySystemBackground))
                    .cornerRadius(10)

                if let provider = selectedProvider, !provider.isLocal && !store.state.consentGranted.contains(provider.id) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("\(provider.label) sends text off this device. Grant consent to use it.")
                            .font(.footnote).foregroundColor(ReaderPalette.terracotta)
                        Button("Grant consent for \(provider.label)") {
                            store.state.consentGranted.append(provider.id)
                            store.save()
                            store.notify("Consent granted for \(provider.label)")
                        }
                        .font(.caption)
                    }
                }

                Divider()
                Text("RECENT TRANSLATIONS").font(.caption.weight(.bold)).foregroundColor(ReaderPalette.muted)
                ForEach(store.state.translations.prefix(15)) { item in
                    VStack(alignment: .leading, spacing: 4) {
                        Text("\(item.sourceLang) → \(item.targetLang) · \(item.provider)")
                            .font(.caption2).foregroundColor(ReaderPalette.muted)
                        Text(item.input).font(.subheadline).foregroundColor(ReaderPalette.ink)
                        Text(item.output).font(.subheadline).foregroundColor(ReaderPalette.forest)
                    }
                    .padding(10)
                    .background(Color(.secondarySystemBackground))
                    .cornerRadius(10)
                }
            }
            .padding()
        }
    }

    private var selectedProvider: ProviderConfig? {
        store.state.providers.first(where: { $0.id == providerId })
    }

    private func translateNow() {
        guard let provider = selectedProvider else { return }
        let text = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        if !provider.isLocal && !store.state.consentGranted.contains(provider.id) {
            store.notify("Grant consent for \(provider.label) first.", error: true)
            return
        }
        busy = true
        ReaderHTTP.translate(provider: provider, text: text, source: sourceLang, target: targetLang) { result in
            DispatchQueue.main.async {
                busy = false
                switch result {
                case .failure(let err): store.notify("Translate failed: \(err.localizedDescription)", error: true)
                case .success(let translated):
                    output = translated
                    store.saveTranslation(text, output: translated, source: sourceLang, target: targetLang, provider: provider.id)
                    store.recordOutbound(provider: provider.id, task: "translate", bytesSent: text.utf8.count)
                    store.notify("Translation saved")
                }
            }
        }
    }
}

// MARK: - AI Studio

struct AiStudioView: View {
    @EnvironmentObject private var store: LibraryStore
    @State private var bookId = ""
    @State private var providerId = "ollama-local"
    @State private var prompt = ""
    @State private var busy = false

    private var messages: [ChatMessage] {
        store.state.chats.filter { $0.bookId == bookId }.sorted { $0.createdAt < $1.createdAt }
    }

    var body: some View {
        VStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 8) {
                Text("AI STUDIO").font(.caption.weight(.bold)).foregroundColor(ReaderPalette.terracotta)
                Text("Ask about your reading").font(.title3.weight(.bold)).foregroundColor(ReaderPalette.ink)
                HStack {
                    Picker("Book", selection: $bookId) {
                        Text("Choose a book").tag("")
                        ForEach(store.state.books) { Text($0.title).tag($0.id) }
                    }
                    .pickerStyle(MenuPickerStyle())
                    Picker("Provider", selection: $providerId) {
                        ForEach(store.state.providers.filter { $0.kind == "openai-compatible" }) { Text($0.label).tag($0.id) }
                    }
                    .pickerStyle(MenuPickerStyle())
                }
            }
            .padding(.horizontal)

            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    if messages.isEmpty {
                        Text("Open a book and ask a question about its characters, themes, or plot so far.")
                            .font(.footnote).foregroundColor(ReaderPalette.muted).padding(.top, 20)
                    }
                    ForEach(messages) { m in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(m.role == "user" ? "You" : "ReaderEX")
                                .font(.caption2.weight(.bold)).foregroundColor(ReaderPalette.terracotta)
                            Text(m.content).font(.subheadline).foregroundColor(ReaderPalette.ink)
                        }
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(m.role == "user" ? ReaderPalette.ivory : Color(.secondarySystemBackground))
                        .cornerRadius(10)
                    }
                }
                .padding()
            }

            HStack {
                TextField("Ask about the book…", text: $prompt)
                    .textFieldStyle(RoundedBorderTextFieldStyle())
                Button(action: send) {
                    if busy { ProgressView() } else { Text("Ask").font(.body.weight(.bold)) }
                }
                .disabled(busy || prompt.trimmingCharacters(in: .whitespaces).isEmpty || bookId.isEmpty)
            }
            .padding()

            if let provider = store.state.providers.first(where: { $0.id == providerId }),
               !provider.isLocal && !store.state.consentGranted.contains(provider.id) {
                Button("Grant consent for \(provider.label)") {
                    store.state.consentGranted.append(provider.id)
                    store.save()
                }
                .font(.caption)
                .padding(.horizontal)
                .padding(.bottom, 8)
            }
        }
    }

    private func send() {
        guard !bookId.isEmpty, let provider = store.state.providers.first(where: { $0.id == providerId }) else { return }
        let question = prompt.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !question.isEmpty else { return }
        if !provider.isLocal && !store.state.consentGranted.contains(provider.id) {
            store.notify("Grant consent for \(provider.label) first.", error: true)
            return
        }
        busy = true
        let context = bookContext()
        ReaderHTTP.chat(provider: provider,
                        system: "You are ReaderEX's reading assistant. Use the provided book context. Be concise and never invent quotes.",
                        prompt: "\(context)\n\n\(question)") { result in
            DispatchQueue.main.async {
                busy = false
                switch result {
                case .failure(let err): store.notify("AI failed: \(err.localizedDescription)", error: true)
                case .success(let reply):
                    store.appendChat(bookId: bookId, role: "user", content: question)
                    store.appendChat(bookId: bookId, role: "assistant", content: reply)
                    store.recordOutbound(provider: provider.id, task: "ai_chat", bytesSent: question.utf8.count)
                    prompt = ""
                }
            }
        }
    }

    private func bookContext() -> String {
        guard let record = store.state.books.first(where: { $0.id == bookId }) else { return "" }
        let parsed = BookParser.parse(url: store.bookURL(record), fallbackTitle: record.title)
        let idx = min(record.chapterIndex, max(0, parsed.chapters.count - 1))
        let ch = parsed.chapters[idx]
        return "Book: \(parsed.title)\nChapter: \(ch.title)\nContent:\n\(String(ch.text.prefix(6000)))"
    }
}

// MARK: - Vocabulary

struct VocabularyView: View {
    @EnvironmentObject private var store: LibraryStore
    @State private var mode = 0
    @State private var word = ""
    @State private var meaning = ""
    @State private var lookupText = ""
    @State private var showAnswer = false
    @State private var shareItems: [Any] = []
    @State private var showShare = false

    private var dueCards: [VocabCard] {
        let now = Date()
        return store.state.vocab.filter { $0.dueAt <= now }.sorted { $0.word < $1.word }
    }

    var body: some View {
        VStack(spacing: 0) {
            Picker("Mode", selection: $mode) {
                Text("Review").tag(0)
                Text("All words").tag(1)
                Text("Add word").tag(2)
            }
            .pickerStyle(SegmentedPickerStyle())
            .padding()

            if mode == 0 {
                reviewBody
            } else if mode == 1 {
                listBody
            } else {
                addBody
            }
        }
    }

    private var reviewBody: some View {
        VStack(spacing: 12) {
            Text("\(dueCards.count) cards due").font(.headline).foregroundColor(ReaderPalette.forest)
            if let card = dueCards.first {
                VStack(spacing: 14) {
                    Text(card.word).font(.largeTitle.weight(.bold)).foregroundColor(ReaderPalette.ink)
                    Text(card.bookTitle).font(.caption).foregroundColor(ReaderPalette.muted)
                    if showAnswer {
                        Text(card.meaning).font(.body).foregroundColor(ReaderPalette.ink)
                        HStack(spacing: 8) {
                            reviewButton("Again", quality: 1)
                            reviewButton("Hard", quality: 3)
                            reviewButton("Good", quality: 4)
                            reviewButton("Easy", quality: 5)
                        }
                    } else {
                        Button("Show answer") { showAnswer = true }
                            .padding(.horizontal, 20).padding(.vertical, 8)
                            .background(ReaderPalette.forest).foregroundColor(.white).cornerRadius(10)
                    }
                }
                .padding(24)
                .frame(maxWidth: .infinity)
                .background(Color(.secondarySystemBackground))
                .cornerRadius(16)
                .padding(.horizontal)
            } else {
                Text("All caught up — no cards due now.").foregroundColor(ReaderPalette.muted).padding(.top, 40)
            }
            Spacer()
        }
    }

    private func reviewButton(_ label: String, quality: Int) -> some View {
        Button(label) {
            if let card = dueCards.first {
                store.reviewVocab(card, quality: quality)
                showAnswer = false
            }
        }
        .font(.caption).padding(.horizontal, 10).padding(.vertical, 6)
        .background(ReaderPalette.ivory).foregroundColor(ReaderPalette.forest).cornerRadius(8)
    }

    private var listBody: some View {
        VStack(spacing: 0) {
            HStack {
                Text("\(store.state.vocab.count) words · \(store.state.vocab.filter { $0.isMastered }.count) mastered")
                    .font(.caption).foregroundColor(ReaderPalette.muted)
                Spacer()
                Button("Export TSV") {
                    shareItems = [store.exportVocabTSV()]
                    showShare = true
                }
                .font(.caption)
            }
            .padding(.horizontal)
            List {
                ForEach(store.state.vocab) { card in
                    VStack(alignment: .leading, spacing: 3) {
                        HStack {
                            Text(card.word).font(.headline).foregroundColor(ReaderPalette.ink)
                            Spacer()
                            Text("\(card.intervalDays)d · rep \(card.repetitions)")
                                .font(.caption2).foregroundColor(ReaderPalette.muted)
                        }
                        Text(card.meaning).font(.caption).foregroundColor(ReaderPalette.muted)
                    }
                }
                .onDelete { offsets in
                    offsets.map { store.state.vocab[$0] }.forEach { store.deleteVocab($0) }
                }
            }
            .listStyle(InsetGroupedListStyle())
        }
        .sheet(isPresented: $showShare) { ShareSheet(items: shareItems) }
    }

    private var addBody: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("ADD A WORD").font(.caption.weight(.bold)).foregroundColor(ReaderPalette.terracotta)
                TextField("Word", text: $word).textFieldStyle(RoundedBorderTextFieldStyle())
                TextField("Meaning", text: $meaning).textFieldStyle(RoundedBorderTextFieldStyle())
                HStack {
                    Button("Save card") {
                        store.addVocab(word: word, meaning: meaning, bookTitle: "Manual")
                        word = ""; meaning = ""
                        store.notify("Vocabulary card saved")
                    }
                    .disabled(word.trimmingCharacters(in: .whitespaces).isEmpty)
                    Spacer()
                    Button("Look up Wiktionary") {
                        let term = word.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !term.isEmpty else { return }
                        guard store.hasConsent("wiktionary") else {
                            store.notify("Grant Wiktionary consent in Settings first.", error: true)
                            return
                        }
                        store.recordOutbound(provider: "wiktionary", task: "dictionary", bytesSent: term.utf8.count)
                        ReaderHTTP.wiktionary(word: term, language: "en") { result in
                            DispatchQueue.main.async {
                                switch result {
                                case .failure(let err): store.notify("Lookup failed: \(err.localizedDescription)", error: true)
                                case .success(let text): meaning = text; lookupText = text
                                }
                            }
                        }
                    }
                    .disabled(word.trimmingCharacters(in: .whitespaces).isEmpty)
                }
                if !lookupText.isEmpty {
                    Text(lookupText).font(.footnote).foregroundColor(ReaderPalette.muted)
                }
            }
            .padding()
        }
    }
}

// MARK: - Stats

struct StatsView: View {
    @EnvironmentObject private var store: LibraryStore

    private var totalMinutes: Int { store.state.sessions.reduce(0) { $0 + $1.minutes } }
    private var todayMinutes: Int {
        let f = DateFormatter(); f.dateFormat = "yyyy-MM-dd"
        let key = f.string(from: Date())
        return store.state.sessions.filter { $0.dateKey == key }.reduce(0) { $0 + $1.minutes }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("READING STATS").font(.caption.weight(.bold)).foregroundColor(ReaderPalette.terracotta)
                Text("Your reading rhythm").font(.title3.weight(.bold)).foregroundColor(ReaderPalette.ink)
                HStack(spacing: 10) {
                    metric("Streak", "\(store.readingStreak())d")
                    metric("Today", "\(todayMinutes)m")
                    metric("Total", "\(totalMinutes / 60)h")
                    metric("Books", "\(store.state.books.count)")
                }
                Divider()
                Text("LAST 7 DAYS").font(.caption.weight(.bold)).foregroundColor(ReaderPalette.muted)
                let days = lastSevenDays()
                HStack(alignment: .bottom, spacing: 8) {
                    ForEach(days, id: \.key) { d in
                        VStack {
                            Rectangle()
                                .fill(ReaderPalette.forest)
                                .frame(width: 28, height: max(8, CGFloat(d.minutes) * 1.4))
                                .cornerRadius(5)
                            Text("\(d.minutes)m").font(.caption2).foregroundColor(ReaderPalette.muted)
                            Text(d.key.suffix(2)).font(.caption2).foregroundColor(ReaderPalette.muted)
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .center)
                .padding(.top, 12)

                Button("Log 15 minutes of reading") {
                    store.recordReadingSession(minutes: 15, words: 15 * store.state.settings.wpm)
                    store.notify("Reading session recorded")
                }
                .padding(.horizontal, 14).padding(.vertical, 8)
                .background(ReaderPalette.forest).foregroundColor(.white).cornerRadius(10)
            }
            .padding()
        }
    }

    private func metric(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(value).font(.title3.weight(.bold)).foregroundColor(ReaderPalette.forest)
            Text(label).font(.caption2).foregroundColor(ReaderPalette.muted)
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(.secondarySystemBackground))
        .cornerRadius(10)
    }

    private func lastSevenDays() -> [(key: String, minutes: Int)] {
        let f = DateFormatter(); f.dateFormat = "yyyy-MM-dd"
        let cal = Calendar.current
        let today = cal.startOfDay(for: Date())
        return (0..<7).reversed().map { offset in
            let date = cal.date(byAdding: .day, value: -offset, to: today) ?? today
            let key = f.string(from: date)
            let mins = store.state.sessions.filter { $0.dateKey == key }.reduce(0) { $0 + $1.minutes }
            return (key: key, minutes: mins)
        }
    }
}

// MARK: - OPDS

struct OpdsView: View {
    @EnvironmentObject private var store: LibraryStore
    @State private var url = "https://www.gutenberg.org/ebooks/search.opds/?query=*"
    @State private var entries: [OpdsEntry] = []
    @State private var busy = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("OPDS CATALOGS").font(.caption.weight(.bold)).foregroundColor(ReaderPalette.terracotta)
                Text("Discover and download books").font(.title3.weight(.bold)).foregroundColor(ReaderPalette.ink)
                if !store.hasConsent("opds") {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Explicit consent required").font(.subheadline.weight(.bold)).foregroundColor(ReaderPalette.terracotta)
                        Text("Browsing OPDS catalogs and downloading books sends requests to external catalog servers.")
                            .font(.caption).foregroundColor(ReaderPalette.muted)
                        Button("I consent to external OPDS catalogs") { store.grantConsent("opds") }
                            .font(.caption).foregroundColor(ReaderPalette.forest)
                            .buttonStyle(PlainButtonStyle())
                    }
                    .padding(10)
                    .background(ReaderPalette.ivory)
                    .cornerRadius(10)
                }
                HStack {
                    TextField("https://.../opds", text: $url)
                        .textFieldStyle(RoundedBorderTextFieldStyle())
                    Button(action: loadFeed) {
                        if busy { ProgressView() } else { Text("Load") }
                    }
                    .disabled(busy)
                }
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack {
                        catalogChip("Gutenberg", "https://www.gutenberg.org/ebooks/search.opds/?query=*")
                        catalogChip("Standard Ebooks", "https://standardebooks.org/feeds/opds")
                        catalogChip("Feedbooks", "https://catalog.feedbooks.com/catalog/public_domain.atom")
                    }
                }
                ForEach(entries) { entry in
                    VStack(alignment: .leading, spacing: 6) {
                        Text(entry.title).font(.headline).foregroundColor(ReaderPalette.ink)
                        if !entry.author.isEmpty { Text(entry.author).font(.caption).foregroundColor(ReaderPalette.muted) }
                        if !entry.summary.isEmpty { Text(entry.summary).font(.caption2).foregroundColor(ReaderPalette.muted).lineLimit(3) }
                        if let download = entry.downloadURL {
                            Button("Download \(entry.format.isEmpty ? "book" : entry.format)") {
                                downloadBook(download, title: entry.title, format: entry.format)
                            }
                            .font(.caption)
                        } else if let feed = entry.feedURL {
                            Button("Open feed") {
                                url = feed
                                loadFeed()
                            }
                            .font(.caption)
                        }
                    }
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color(.secondarySystemBackground))
                    .cornerRadius(10)
                }
            }
            .padding()
        }
    }

    private func catalogChip(_ name: String, _ link: String) -> some View {
        Button(name) {
            guard store.hasConsent("opds") else {
                store.notify("Grant OPDS consent first.", error: true)
                return
            }
            url = link
            loadFeed()
        }
            .font(.caption).padding(.horizontal, 10).padding(.vertical, 6)
            .background(ReaderPalette.ivory).foregroundColor(ReaderPalette.forest).cornerRadius(8)
    }

    private func loadFeed() {
        let clean = url.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return }
        guard store.hasConsent("opds") else {
            store.notify("Grant OPDS consent first.", error: true)
            return
        }
        store.recordOutbound(provider: "opds", task: "catalog", bytesSent: clean.utf8.count)
        busy = true
        ReaderHTTP.get(clean) { result in
            DispatchQueue.main.async {
                busy = false
                switch result {
                case .failure(let err): store.notify("OPDS failed: \(err.localizedDescription)", error: true)
                case .success(let data):
                    entries = OpdsXMLParser.parse(data)
                    store.notify("Loaded \(entries.count) OPDS entries")
                }
            }
        }
    }

    private func downloadBook(_ link: String, title: String, format: String) {
        guard store.hasConsent("opds") else {
            store.notify("Grant OPDS consent first.", error: true)
            return
        }
        store.recordOutbound(provider: "opds", task: "download", bytesSent: link.utf8.count)
        ReaderHTTP.get(link) { result in
            DispatchQueue.main.async {
                switch result {
                case .failure(let err): store.notify("Download failed: \(err.localizedDescription)", error: true)
                case .success(let data):
                    let ext = format.lowercased().isEmpty ? (data.starts(with: [0x50, 0x4B]) ? "epub" : "txt") : format.lowercased()
                    let safe = title.replacingOccurrences(of: "[^A-Za-z0-9 _-]", with: "", options: .regularExpression)
                    let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("\(safe).\(ext)")
                    do {
                        try data.write(to: tmp, options: .atomic)
                        store.importBook(from: tmp)
                        try? FileManager.default.removeItem(at: tmp)
                    } catch {
                        store.notify("Save failed: \(error.localizedDescription)", error: true)
                    }
                }
            }
        }
    }
}

// MARK: - Encrypted Backup

struct BackupView: View {
    @EnvironmentObject private var store: LibraryStore
    @State private var passphrase = ""
    @State private var importingBackup = false
    @State private var shareItems: [Any] = []
    @State private var showShare = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("BACKUP & EXPORT").font(.caption.weight(.bold)).foregroundColor(ReaderPalette.terracotta)
                Text("Your library, encrypted").font(.title3.weight(.bold)).foregroundColor(ReaderPalette.ink)
                TextField("Passphrase", text: $passphrase)
                    .textFieldStyle(RoundedBorderTextFieldStyle())
                    .textInputAutocapitalization(.never)
                    .disableAutocorrection(true)
                Button("Export encrypted backup") { exportBackup() }
                    .padding(.horizontal, 14).padding(.vertical, 8)
                    .background(ReaderPalette.forest).foregroundColor(.white).cornerRadius(10)
                Button("Restore encrypted backup") { importingBackup = true }
                    .foregroundColor(ReaderPalette.forest)
                Text("Backup uses PBKDF2-SHA256 (120,000 iterations) and AES-256-GCM. Without your passphrase the file cannot be read.")
                    .font(.footnote).foregroundColor(ReaderPalette.muted)
            }
            .padding()
        }
        .sheet(isPresented: $showShare) { ShareSheet(items: shareItems) }
        .fileImporter(isPresented: $importingBackup, allowedContentTypes: [.json]) { result in
            switch result {
            case .failure(let err): store.notify("Restore failed: \(err.localizedDescription)", error: true)
            case .success(let url): restoreBackup(from: url)
            }
        }
    }

    private func exportBackup() {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        encoder.outputFormatting = [.prettyPrinted]
        guard let jsonData = try? encoder.encode(store.state),
              let json = String(data: jsonData, encoding: .utf8) else {
            store.notify("Could not encode library.", error: true)
            return
        }
        do {
            let envelope = try BackupCrypto.encrypt(json: json, passphrase: passphrase)
            let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("readerex-backup.json")
            try Data(envelope.utf8).write(to: tmp, options: .atomic)
            shareItems = [tmp]
            showShare = true
        } catch {
            store.notify("Export failed: \(error.localizedDescription)", error: true)
        }
    }

    private func restoreBackup(from url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        do {
            let raw = try String(contentsOf: url, encoding: .utf8)
            let json = try BackupCrypto.decrypt(envelope: raw, passphrase: passphrase)
            guard let data = json.data(using: .utf8) else { return }
            let decoder = JSONDecoder()
            decoder.dateDecodingStrategy = .iso8601
            let restored = try decoder.decode(LibraryState.self, from: data)
            store.state = restored
            store.migrateProvidersIfNeeded()
            store.save()
            store.notify("Library restored")
        } catch {
            store.notify("Restore failed: \(error.localizedDescription)", error: true)
        }
    }
}

// MARK: - Share sheet

struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
