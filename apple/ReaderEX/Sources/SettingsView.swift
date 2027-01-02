import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var store: LibraryStore
    @Environment(\.presentationMode) private var presentationMode

    @State private var newProviderLabel = ""
    @State private var newProviderEndpoint = ""
    @State private var newProviderModel = ""
    @State private var newProviderKind = "openai-compatible"
    @State private var newProviderKey = ""
    @State private var showingAddProvider = false

    private let fontFamilies = [
        ("serif", "Literary Serif"), ("sans", "Clean Sans"),
        ("rounded", "Rounded"), ("mono", "Monospace")
    ]
    private let directions = [("ltr", "Left → Right"), ("rtl", "Right → Left"), ("ttb", "Vertical / TTB")]
    private let alignments = [("left", "Left"), ("justify", "Justified"), ("center", "Centered")]

    var body: some View {
        Form {
            Section(header: Text("Appearance · Warm Editorial Sanctuary")) {
                Picker("Theme", selection: Binding(get: { store.state.settings.theme }, set: { store.state.settings.theme = $0; store.save() })) {
                    ForEach(ReadingSettings.ThemeName.allCases) { t in
                        Text(t.title).tag(t)
                    }
                }
                Picker("Typeface", selection: Binding(get: { store.state.settings.fontFamily }, set: { store.state.settings.fontFamily = $0; store.save() })) {
                    ForEach(fontFamilies, id: \.0) { f in Text(f.1).tag(f.0) }
                }
                VStack(alignment: .leading) {
                    Text("Font size: \(Int(store.state.settings.fontSize))")
                    Slider(value: Binding(get: { store.state.settings.fontSize }, set: { store.state.settings.fontSize = $0; store.save() }), in: 12...34, step: 1)
                }
                VStack(alignment: .leading) {
                    Text(String(format: "Line spacing: %.2f", store.state.settings.lineSpacing))
                    Slider(value: Binding(get: { store.state.settings.lineSpacing }, set: { store.state.settings.lineSpacing = $0; store.save() }), in: 1.1...2.0)
                }
                VStack(alignment: .leading) {
                    Text("Margin: \(Int(store.state.settings.margin))")
                    Slider(value: Binding(get: { store.state.settings.margin }, set: { store.state.settings.margin = $0; store.save() }), in: 8...40, step: 1)
                }
            }

            Section(header: Text("Reading")) {
                Toggle("Bionic reading", isOn: Binding(get: { store.state.settings.bionicReading }, set: { store.state.settings.bionicReading = $0; store.save() }))
                Picker("Writing direction", selection: Binding(get: { store.state.settings.writingDirection }, set: { store.state.settings.writingDirection = $0; store.save() })) {
                    ForEach(directions, id: \.0) { d in Text(d.1).tag(d.0) }
                }
                Picker("Text alignment", selection: Binding(get: { store.state.settings.textAlign }, set: { store.state.settings.textAlign = $0; store.save() })) {
                    ForEach(alignments, id: \.0) { a in Text(a.1).tag(a.0) }
                }
                Stepper("Reading speed: \(store.state.settings.wpm) WPM", value: Binding(get: { store.state.settings.wpm }, set: { store.state.settings.wpm = $0; store.save() }), in: 120...500, step: 10)
                Stepper("Daily goal: \(store.state.dailyGoalMinutes) min", value: Binding(get: { store.state.dailyGoalMinutes }, set: { store.state.dailyGoalMinutes = $0; store.save() }), in: 5...240, step: 5)
                VStack(alignment: .leading) {
                    Text(String(format: "Speech rate: %.2f", store.state.settings.ttsRate))
                    Slider(value: Binding(get: { store.state.settings.ttsRate }, set: { store.state.settings.ttsRate = $0; store.save() }), in: 0.2...0.7)
                }
            }

            Section(header: Text("Providers · Explicit Consent"), footer: Text("Local endpoints never need consent. Remote providers only send text after you grant consent.")) {
                ForEach(store.state.providers) { provider in
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Toggle(provider.label, isOn: Binding(
                                get: { provider.enabled },
                                set: { enabled in toggleProvider(provider, enabled: enabled) }
                            ))
                            Spacer()
                            Text(provider.isLocal ? "LOCAL" : "REMOTE")
                                .font(.caption2).weight(.bold)
                                .foregroundColor(provider.isLocal ? ReaderPalette.forest : ReaderPalette.terracotta)
                        }
                        Text(provider.endpoint).font(.caption2).foregroundColor(ReaderPalette.muted)
                        if provider.kind == "openai-compatible" {
                            HStack {
                                Text("Model").font(.caption2).foregroundColor(ReaderPalette.muted)
                                TextField("Model", text: modelBinding(for: provider.id))
                                    .textFieldStyle(RoundedBorderTextFieldStyle())
                                    .font(.caption)
                            }
                        }
                        SecureField("API key", text: keyBinding(for: provider.id))
                            .textFieldStyle(RoundedBorderTextFieldStyle())
                            .font(.caption)
                        if !provider.isLocal {
                            Toggle("Consent to send text to \(provider.label)", isOn: consentBinding(for: provider.id))
                                .font(.caption)
                        }
                    }
                    .padding(.vertical, 4)
                }
                Button("Add provider") { showingAddProvider = true }
                    .foregroundColor(ReaderPalette.forest)
            }

            Section(header: Text("External Data · Explicit Consent"), footer: Text("Blocked features make no network requests.")) {
                Toggle("Wiktionary dictionary", isOn: Binding(
                    get: { store.hasConsent("wiktionary") },
                    set: { $0 ? store.grantConsent("wiktionary") : store.revokeConsent("wiktionary") }
                ))
                Toggle("OPDS catalogs", isOn: Binding(
                    get: { store.hasConsent("opds") },
                    set: { $0 ? store.grantConsent("opds") : store.revokeConsent("opds") }
                ))
            }

            Section(header: Text("Privacy Audit"), footer: Text("Every outbound network request is recorded locally.")) {
                if store.state.privacyEvents.isEmpty {
                    Text("No outbound requests yet.").font(.footnote).foregroundColor(ReaderPalette.muted)
                } else {
                    ForEach(store.state.privacyEvents.prefix(20)) { event in
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(event.provider) · \(event.task)")
                                .font(.caption).foregroundColor(ReaderPalette.ink)
                            Text("\(event.bytesSent) bytes sent · \(event.createdAt, style: .relative)")
                                .font(.caption2).foregroundColor(ReaderPalette.muted)
                        }
                    }
                    Button("Clear privacy log") {
                        store.state.privacyEvents.removeAll()
                        store.save()
                    }
                    .font(.caption).foregroundColor(ReaderPalette.terracotta)
                }
            }

            Section(header: Text("About")) {
                HStack { Text("Rust core"); Spacer(); Text(ReaderBridge.coreVersion).foregroundColor(.secondary) }
                HStack { Text("Storage"); Spacer(); Text("On-device only").foregroundColor(.secondary) }
                HStack { Text("Deployment target"); Spacer(); Text("iOS 15.0+").foregroundColor(.secondary) }
            }
        }
        .accentColor(ReaderPalette.forest)
        .navigationBarTitle("Settings", displayMode: .inline)
        .toolbar { ToolbarItem(placement: .navigationBarTrailing) { Button("Done") { presentationMode.wrappedValue.dismiss() } } }
        .sheet(isPresented: $showingAddProvider) { addProviderSheet }
    }

    private var addProviderSheet: some View {
        NavigationView {
            Form {
                Section(header: Text("New Provider")) {
                    TextField("Label", text: $newProviderLabel)
                    Picker("Kind", selection: $newProviderKind) {
                        Text("OpenAI-compatible").tag("openai-compatible")
                        Text("DeepL").tag("deepl")
                    }
                    TextField("Endpoint URL", text: $newProviderEndpoint)
                        .keyboardType(.URL)
                        .autocapitalization(.none)
                    if newProviderKind == "openai-compatible" {
                        TextField("Model", text: $newProviderModel)
                    }
                    SecureField("API key", text: $newProviderKey)
                }
                Section {
                    Button("Save provider") { saveProvider() }
                        .disabled(newProviderLabel.trimmingCharacters(in: .whitespaces).isEmpty || newProviderEndpoint.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
            .navigationBarTitle("Add Provider", displayMode: .inline)
            .toolbar { ToolbarItem(placement: .navigationBarTrailing) { Button("Cancel") { showingAddProvider = false } } }
        }
    }

    private func saveProvider() {
        let id = "custom-" + UUID().uuidString.prefix(8)
        let config = ProviderConfig(id: id, label: newProviderLabel.trimmingCharacters(in: .whitespaces),
                                    kind: newProviderKind, endpoint: newProviderEndpoint.trimmingCharacters(in: .whitespaces),
                                    model: newProviderModel.trimmingCharacters(in: .whitespaces), apiKey: newProviderKey, enabled: true)
        store.state.providers.append(config)
        store.save()
        newProviderLabel = ""; newProviderEndpoint = ""; newProviderModel = ""; newProviderKey = ""
        showingAddProvider = false
        store.notify("Provider saved")
    }

    private func toggleProvider(_ provider: ProviderConfig, enabled: Bool) {
        guard let idx = store.state.providers.firstIndex(where: { $0.id == provider.id }) else { return }
        store.state.providers[idx].enabled = enabled
        store.save()
    }

    private func modelBinding(for id: String) -> Binding<String> {
        Binding(
            get: { store.state.providers.first(where: { $0.id == id })?.model ?? "" },
            set: { value in
                guard let idx = store.state.providers.firstIndex(where: { $0.id == id }) else { return }
                store.state.providers[idx].model = value
                store.save()
            }
        )
    }

    private func keyBinding(for id: String) -> Binding<String> {
        Binding(
            get: { store.state.providers.first(where: { $0.id == id })?.apiKey ?? "" },
            set: { value in
                guard let idx = store.state.providers.firstIndex(where: { $0.id == id }) else { return }
                store.state.providers[idx].apiKey = value
                store.save()
            }
        )
    }

    private func consentBinding(for id: String) -> Binding<Bool> {
        Binding(
            get: { store.state.consentGranted.contains(id) },
            set: { granted in
                if granted {
                    if !store.state.consentGranted.contains(id) { store.state.consentGranted.append(id) }
                } else {
                    store.state.consentGranted.removeAll { $0 == id }
                }
                store.save()
            }
        )
    }
}
