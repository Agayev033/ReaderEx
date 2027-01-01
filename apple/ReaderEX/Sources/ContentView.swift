import Foundation
import SwiftUI
import UniformTypeIdentifiers

struct ContentView: View {
    @State private var documents: [BookDocument] = []
    @State private var selected: BookDocument?
    @State private var query = ""
    @State private var fontSize: CGFloat = 18
    @State private var darkTheme = false
    @State private var importing = false

    private var filtered: [BookDocument] {
        query.isEmpty ? documents : documents.filter {
            $0.title.localizedCaseInsensitiveContains(query)
        }
    }

    var body: some View {
        NavigationSplitView {
            List(filtered, selection: $selected) { doc in
                VStack(alignment: .leading) {
                    Text(doc.title).font(.headline)
                    Text("\(doc.wordCount) words").font(.caption).foregroundStyle(.secondary)
                }
                .tag(doc)
            }
            .searchable(text: $query, prompt: "Search library")
            .navigationTitle("ReaderEX")
        } detail: {
            if let doc = selected {
                ReaderTextView(document: doc, fontSize: fontSize)
            } else {
                emptyState
            }
        }
        .preferredColorScheme(darkTheme ? .dark : .light)
        .fileImporter(isPresented: $importing, allowedContentTypes: [.plainText, .html, .data]) { result in
            if case .success(let url) = result, let doc = BookDocument(url: url) {
                documents.append(doc)
                selected = doc
            }
        }
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button { importing = true } label: { Label("Import", systemImage: "plus") }
            }
            ToolbarItem(placement: .topBarTrailing) {
                HStack {
                    Toggle("Night", isOn: $darkTheme)
                    Stepper("Font \(Int(fontSize))", value: $fontSize, in: 12...36)
                }
            }
        }
    }

    private var emptyState: some View {
        VStack(spacing: 12) {
            Image(systemName: "book.closed").font(.system(size: 48)).foregroundStyle(.secondary)
            Text("Import a book to start reading").foregroundStyle(.secondary)
            Text("Rust core \(ReaderBridge.coreVersion)")
                .font(.caption).foregroundStyle(.tertiary)
        }
    }
}

struct BookDocument: Identifiable, Hashable {
    let id = UUID()
    let title: String
    let text: String

    var wordCount: Int { text.split(whereSeparator: \.isWhitespace).count }

    init?(url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url),
              let raw = String(data: data, encoding: .utf8) ?? String(data: data, encoding: .isoLatin1) else {
            return nil
        }
        title = url.lastPathComponent
        let ext = url.pathExtension.lowercased()
        text = ["html", "htm", "fb2"].contains(ext) ? BookDocument.stripMarkup(raw) : raw
    }

    private static func stripMarkup(_ input: String) -> String {
        let withoutTags = input.replacingOccurrences(of: "<[^>]+>", with: " ", options: .regularExpression)
        let decoded = withoutTags
            .replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
            .replacingOccurrences(of: "&quot;", with: "\"")
            .replacingOccurrences(of: "&#39;", with: "'")
        return decoded
            .components(separatedBy: .newlines)
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty }
            .joined(separator: "\n")
    }
}

private struct ScrollMetrics: Equatable {
    var offset: CGFloat = 0
    var contentHeight: CGFloat = 1
}

private struct ScrollMetricsKey: PreferenceKey {
    static var defaultValue = ScrollMetrics()
    static func reduce(value: inout ScrollMetrics, nextValue: () -> ScrollMetrics) {
        let next = nextValue()
        if next.contentHeight > 1 || next.offset != 0 {
            value = next
        }
    }
}

struct ReaderTextView: View {
    let document: BookDocument
    let fontSize: CGFloat
    @State private var progress: Float = 0
    @State private var viewportHeight: CGFloat = 1

    private var statusText: String {
        let pct = progress * 100
        let eta = ReaderBridge.remainingMinutes(words: document.wordCount, progress: progress)
        return String(format: "Progress: %.0f%%  •  ETA: %d min", pct, eta)
    }

    var body: some View {
        GeometryReader { outer in
            ScrollView {
                VStack(alignment: .leading, spacing: 8) {
                    Text(document.text)
                        .font(.system(size: fontSize))
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Text(statusText)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .padding()
                .background(GeometryReader { inner in
                    Color.clear.preference(
                        key: ScrollMetricsKey.self,
                        value: ScrollMetrics(
                            offset: inner.frame(in: .named("readerex-scroll")).minY,
                            contentHeight: inner.size.height
                        )
                    )
                })
            }
            .coordinateSpace(name: "readerex-scroll")
            .onAppear { viewportHeight = outer.size.height }
            .onChange(of: outer.size) { viewportHeight = $0.height }
            .onPreferenceChange(ScrollMetricsKey.self) { metrics in
                let scrollable = max(1, metrics.contentHeight - viewportHeight)
                progress = ReaderBridge.progress(
                    current: 0,
                    total: 1,
                    fraction: Float(max(0, min(1, -metrics.offset / scrollable)))
                )
            }
        }
        .navigationTitle(document.title)
        .navigationBarTitleDisplayMode(.inline)
    }
}
