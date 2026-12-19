import SwiftUI

/// Settings → Look: light/dark, the light and the dark colour theme, and which tools sit in the rail.
struct AppearanceSettings: View {
    @AppStorage("appearance.mode") private var mode = AppearanceMode.system.rawValue
    @AppStorage(AppTheme.lightKey) private var lightId = AppTheme.defaultLight
    @AppStorage(AppTheme.darkKey) private var darkId = AppTheme.defaultDark

    var body: some View {
        Form {
            Section {
                Picker("Appearance", selection: $mode) {
                    ForEach(AppearanceMode.allCases) { Text($0.title).tag($0.rawValue) }
                }
                .pickerStyle(.segmented)
            } footer: {
                Text("System switches between your light and dark colours with macOS.").foregroundStyle(.secondary)
            }
            Section("Light colours") {
                ThemeGrid(themes: AppTheme.lightThemes, scheme: .light, selection: $lightId)
            }
            Section("Dark colours") {
                ThemeGrid(themes: AppTheme.darkThemes, scheme: .dark, selection: $darkId)
            }
            Section {
                ForEach(RailTab.allCases.filter { $0.canHide }, id: \.self) { tab in
                    FeatureToggle(tab: tab)
                }
            } header: {
                Text("Show in the rail")
            } footer: {
                Text("Today, Calendar, Habits and Lists are always there.").foregroundStyle(.secondary)
            }
        }
        .formStyle(.grouped)
    }
}

private struct ThemeGrid: View {
    let themes: [AppTheme]
    let scheme: ColorScheme
    @Binding var selection: String
    /// Form rows don't pass the theme's `.tint` on: use the accent itself.
    @Environment(\.themeColors) private var themeColors

    var body: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: Theme.Size.themeCard), spacing: Theme.Space.m)], spacing: Theme.Space.m) {
            ForEach(themes) { t in
                if let colors = scheme == .dark ? t.dark : t.light {
                    Button { selection = t.id } label: { ThemeCard(name: t.name, colors: colors, scheme: scheme, selected: t.id == selection, accent: themeColors.accent) }
                        .buttonStyle(.plain)
                }
            }
        }
        .padding(.vertical, Theme.Space.xs)
    }
}

private struct ThemeCard: View {
    let name: String
    let colors: ThemeColors
    let scheme: ColorScheme
    let selected: Bool
    let accent: Color

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.s) {
            swatch
            HStack {
                Text(name).font(.callout.weight(.medium))
                Spacer()
                if selected { Image(systemName: "checkmark.circle.fill").foregroundStyle(accent) }
            }
        }
        .padding(Theme.Space.s)
        .background(RoundedRectangle(cornerRadius: Theme.Radius.tile, style: .continuous).fill(.background.secondary))
        .overlay(RoundedRectangle(cornerRadius: Theme.Radius.tile, style: .continuous).strokeBorder(selected ? AnyShapeStyle(accent) : AnyShapeStyle(.quaternary), lineWidth: selected ? 2 : 1))
        .contentShape(RoundedRectangle(cornerRadius: Theme.Radius.tile, style: .continuous))
        .accessibilityLabel("\(name)\(selected ? ", selected" : "")")
    }

    /// A tiny window: rail strip, background, a card with the accent dot. A system colour is drawn in the card's own
    /// appearance, so a dark look's swatch stays dark while Settings is light.
    private var swatch: some View {
        let inset = Theme.Space.s
        return HStack(spacing: 0) {
            Rectangle().fill(colors.surface ?? Color(nsColor: .underPageBackgroundColor)).frame(width: Theme.Space.l)
            ZStack {
                Rectangle().fill(colors.background ?? Color(nsColor: .windowBackgroundColor))
                RoundedRectangle(cornerRadius: Theme.Space.xs, style: .continuous)
                    .fill(colors.card(scheme) ?? Color(nsColor: .controlBackgroundColor))
                    .overlay(alignment: .leading) {
                        Circle().fill(colors.accent).frame(width: Theme.Space.m, height: Theme.Space.m).padding(.leading, Theme.Space.s)
                    }
                    .padding(inset)
            }
        }
        .frame(height: Theme.Size.themeSwatch)
        .clipShape(RoundedRectangle(cornerRadius: Theme.Radius.tile - Theme.Space.xs, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: Theme.Radius.tile - Theme.Space.xs, style: .continuous).strokeBorder(.quaternary))
        .environment(\.colorScheme, scheme)
    }
}
