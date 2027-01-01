import SwiftUI
import UniformTypeIdentifiers
import UIKit

struct ContentView: View {
    @EnvironmentObject private var store: LibraryStore
    @State private var selectedBookId: String?
    @State private var query = ""
    @State private var shelf: Shelf = .all
    @State private var sort: SortOrder = .recent
    @State private var importing = false
    @State private var showSettings = false

    enum Shelf: String, CaseIterable, Identifiable {
        case all = "All"
        case favorites = "Favorites"
        case reading = "Reading"
        var id: String { rawValue }
    }
    enum SortOrder: String, CaseIterable, Identifiable {
        case recent = "Recent"
        case title = "Title"
        case author = "Author"
        case progress = "Progress"
        var id: String { rawValue }
    }

    private var filtered: [BookRecord] {
        var books = store.state.books
        switch shelf {
        case .all: break
        case .favorites: books = books.filter { $0.bookmarked }
        case .reading: books = books.filter { $0.progress > 0 && $0.progress < 0.999 }
        }
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if !q.isEmpty {
            books = books.filter { $0.title.lowercased().contains(q) || $0.author.lowercased().contains(q) || $0.format.lowercased().contains(q) }
        }
        switch sort {
        case .recent: books.sort { $0.lastOpenedAt > $1.lastOpenedAt }
        case .title: books.sort { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending }
        case .author: books.sort { $0.author.localizedCaseInsensitiveCompare($1.author) == .orderedAscending }
        case .progress: books.sort { $0.progress > $1.progress }
        }
        return books
    }

    var body: some View {
        NavigationView {
            libraryView
            welcomeView
        }
        .navigationViewStyle(StackNavigationViewStyle())
        .sheet(isPresented: $showSettings) {
            SettingsView().environmentObject(store)
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: allowedTypes, allowsMultipleSelection: true) { result in
            handleImport(result)
        }
    }

    private var libraryView: some View {
        VStack(spacing: 0) {
            if let notice = store.notice {
                HStack {
                    Text(notice).font(.footnote).foregroundColor(store.noticeIsError ? .red : .secondary)
                    Spacer()
                    Button("Dismiss") { store.notice = nil }.font(.footnote)
                }
                .padding(.horizontal)
                .padding(.vertical, 8)
                .background(Color(.secondarySystemBackground))
            }

            Picker("Shelf", selection: $shelf) {
                ForEach(Shelf.allCases) { s in Text(s.rawValue).tag(s) }
            }
            .pickerStyle(SegmentedPickerStyle())
            .padding(.horizontal)
            .padding(.top, 8)

            HStack {
                Image(systemName: "magnifyingglass").foregroundColor(.secondary)
                TextField("Search title, author, format", text: $query)
                    .textFieldStyle(PlainTextFieldStyle())
                if !query.isEmpty {
                    Button(action: { query = "" }) { Image(systemName: "xmark.circle.fill").foregroundColor(.secondary) }
                }
            }
            .padding(10)
            .background(Color(.secondarySystemBackground))
            .cornerRadius(10)
            .padding(.horizontal)
            .padding(.top, 8)

            if filtered.isEmpty {
                Spacer()
                VStack(spacing: 12) {
                    Image(systemName: "books.vertical").font(.system(size: 44)).foregroundColor(.secondary)
                    Text("Your library is empty").font(.headline)
                    Text("Import EPUB, PDF, FB2, MOBI, DOCX, TXT, MD, HTML, CBZ, RTF or ODT files. Everything stays on this device.")
                        .font(.subheadline)
                        .foregroundColor(.secondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal)
                    Button(action: { importing = true }) {
                        Label("Import a book", systemImage: "plus")
                    }
                    .padding(.top, 4)
                }
                Spacer()
            } else {
                List {
                    ForEach(filtered) { book in
                        NavigationLink(destination: ReaderScreen(bookId: book.id).environmentObject(store)) {
                            BookRow(book: book)
                        }
                        .contextMenu {
                            Button(action: { store.toggleBookmark(book) }) {
                                Label(book.bookmarked ? "Remove favorite" : "Favorite", systemImage: book.bookmarked ? "star.slash" : "star")
                            }
                            Button(role: .destructive, action: { store.delete(book) }) {
                                Label("Delete", systemImage: "trash")
                            }
                        }
                    }
                    .onDelete { offsets in
                        let items = offsets.map { filtered[$0] }
                        items.forEach { store.delete($0) }
                    }
                }
                .listStyle(InsetGroupedListStyle())
            }
        }
        .navigationTitle("ReaderEX")
        .toolbar {
            ToolbarItem(placement: .navigationBarLeading) {
                Button(action: { showSettings = true }) { Image(systemName: "gearshape") }
            }
            ToolbarItem(placement: .navigationBarTrailing) {
                HStack {
                    Menu {
                        Picker("Sort", selection: $sort) {
                            ForEach(SortOrder.allCases) { s in Text(s.rawValue).tag(s) }
                        }
                    } label: {
                        Image(systemName: "arrow.up.arrow.down")
                    }
                    Button(action: { importing = true }) { Image(systemName: "plus") }
                }
            }
        }
    }

    private var welcomeView: some View {
        VStack(spacing: 14) {
            Image(systemName: "book.closed").font(.system(size: 52)).foregroundColor(.secondary)
            Text("ReaderEX").font(.title2).bold()
            Text("Rust core v\(ReaderBridge.coreVersion)")
                .font(.footnote)
                .foregroundColor(.secondary)
            Text("Import a book to start reading.")
                .foregroundColor(.secondary)
        }
        .padding()
    }

    private var allowedTypes: [UTType] {
        var types: [UTType] = [.plainText, .html, .xml, .pdf, .rtf]
        if let epub = UTType(filenameExtension: "epub") { types.append(epub) } else { types.append(.data) }
        if let md = UTType(filenameExtension: "md") { types.append(md) }
        if let fb2 = UTType(filenameExtension: "fb2") { types.append(fb2) }
        if let mobi = UTType(filenameExtension: "mobi") { types.append(mobi) }
        if let azw3 = UTType(filenameExtension: "azw3") { types.append(azw3) }
        if let azw = UTType(filenameExtension: "azw") { types.append(azw) }
        if let cbz = UTType(filenameExtension: "cbz") { types.append(cbz) }
        if let docx = UTType(filenameExtension: "docx") { types.append(docx) }
        if let odt = UTType(filenameExtension: "odt") { types.append(odt) }
        types.append(.data)
        return types
    }

    private func handleImport(_ result: Result<[URL], Error>) {
        switch result {
        case .failure(let err):
            store.notify("Import failed: \(err.localizedDescription)", error: true)
        case .success(let urls):
            for url in urls { store.importBook(from: url) }
        }
    }
}

struct BookRow: View {
    let book: BookRecord
    var body: some View {
        HStack(spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 8)
                    .fill(Color(.secondarySystemBackground))
                    .frame(width: 44, height: 58)
                Text(book.format.prefix(4))
                    .font(.caption2).bold().foregroundColor(.secondary)
            }
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text(book.title).font(.headline).lineLimit(2)
                    if book.bookmarked {
                        Image(systemName: "star.fill").foregroundColor(.orange).font(.caption)
                    }
                }
                if !book.author.isEmpty {
                    Text(book.author).font(.subheadline).foregroundColor(.secondary).lineLimit(1)
                }
                HStack(spacing: 8) {
                    Text(book.format).font(.caption).foregroundColor(.secondary)
                    if book.wordCount > 0 {
                        Text("\(book.wordCount) words").font(.caption).foregroundColor(.secondary)
                    }
                    Spacer()
                    Text("\(book.progressPercent)%").font(.caption).foregroundColor(.secondary)
                }
                ProgressView(value: max(0, min(1, book.progress)))
                    .accentColor(.orange)
            }
        }
        .padding(.vertical, 4)
    }
}
