import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var store: LibraryStore
    @Environment(\.presentationMode) private var presentationMode

    var body: some View {
        NavigationView {
            Form {
                Section(header: Text("Appearance")) {
                    Picker("Theme", selection: Binding(get: { store.state.settings.theme }, set: { store.state.settings.theme = $0; store.save() })) {
                        ForEach(ReadingSettings.ThemeName.allCases) { t in
                            Text(t.title).tag(t)
                        }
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
                    Stepper("Reading speed: \(store.state.settings.wpm) WPM", value: Binding(get: { store.state.settings.wpm }, set: { store.state.settings.wpm = $0; store.save() }), in: 120...500, step: 10)
                    VStack(alignment: .leading) {
                        Text(String(format: "Speech rate: %.2f", store.state.settings.ttsRate))
                        Slider(value: Binding(get: { store.state.settings.ttsRate }, set: { store.state.settings.ttsRate = $0; store.save() }), in: 0.2...0.7)
                    }
                }

                Section(header: Text("About")) {
                    HStack { Text("Rust core"); Spacer(); Text(ReaderBridge.coreVersion).foregroundColor(.secondary) }
                    HStack { Text("Storage"); Spacer(); Text("On-device only").foregroundColor(.secondary) }
                }
            }
            .navigationBarTitle("Settings", displayMode: .inline)
            .toolbar { ToolbarItem(placement: .navigationBarTrailing) { Button("Done") { presentationMode.wrappedValue.dismiss() } } }
        }
    }
}
