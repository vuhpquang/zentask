import SwiftUI
@preconcurrency import ZenTaskShared

/// The icon next to a habit's name; opens the picker.
struct IconPickerButton: View {
    @Binding var iconId: String
    @Binding var tone: String
    var emoji: String?
    @State private var picking = false

    var body: some View {
        Button { picking = true } label: {
            IconTile(iconId: iconId, emoji: emoji, tone: tone, size: Theme.Habits.editorIcon)
                .overlay(alignment: .bottomTrailing) {
                    Image(systemName: "pencil")
                        .font(.caption2.weight(.semibold))
                        .frame(width: Theme.Habits.badge, height: Theme.Habits.badge)
                        .background(.background, in: Circle())
                        .overlay(Circle().strokeBorder(Palette.border, lineWidth: Theme.Card.border))
                        .offset(x: Theme.Space.xs, y: Theme.Space.xs)
                }
        }
        .buttonStyle(.plain)
        .help("Icon and colour")
        .accessibilityLabel("Icon and colour")
        .popover(isPresented: $picking, arrowEdge: .bottom) { HabitIconPicker(iconId: $iconId, tone: $tone) }
    }
}

/// Seven tones and a hundred drawings, by group or by search. [letter]: the first letter of the name can stand there too.
struct HabitIconPicker: View {
    @Binding var iconId: String
    @Binding var tone: String
    var letter: String? = nil
    @State private var search = ""

    private let columns = [GridItem(.adaptive(minimum: Theme.Habits.pickerCell), spacing: Theme.Space.xs)]

    var body: some View {
        VStack(spacing: Theme.Space.m) {
            TonePicker(tone: $tone)
            TextField("Search", text: $search).textFieldStyle(.roundedBorder)
            ScrollView {
                LazyVStack(alignment: .leading, spacing: Theme.Space.m) {
                    if search.trimmingCharacters(in: .whitespaces).isEmpty {
                        if let letter { letterCell(letter) }
                        ForEach(HabitIcons.shared.GROUPS, id: \.self) { group in
                            VStack(alignment: .leading, spacing: Theme.Space.s) {
                                Text(group).font(.callout.weight(.semibold)).foregroundStyle(Palette.secondaryText)
                                grid(HabitIcons.shared.ALL.filter { $0.group == group })
                            }
                        }
                    } else {
                        let found = HabitIcons.shared.search(text: search)
                        if found.isEmpty {
                            Text("No icons found").foregroundStyle(Palette.secondaryText).frame(maxWidth: .infinity).padding(.vertical, Theme.Space.xl)
                        } else { grid(found) }
                    }
                }
                .padding(Theme.Space.xxs)
            }
        }
        .padding(Theme.Space.l)
        .frame(width: Theme.Habits.pickerWidth, height: Theme.Habits.pickerHeight)
    }

    private func letterCell(_ letter: String) -> some View {
        let on = iconId == SubLook.shared.LETTER
        return Button { iconId = SubLook.shared.LETTER } label: {
            SubTile(iconId: nil, letter: letter, tone: tone, size: Theme.Habits.pickerIcon)
                .padding((Theme.Habits.pickerCell - Theme.Habits.pickerIcon) / 2)
                .overlay { if on { RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(.tint, lineWidth: Theme.Habits.ringStrong) } }
        }
        .buttonStyle(.plain)
        .help("Letter")
        .accessibilityLabel("Letter")
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    private func grid(_ icons: [ZenTaskShared.HabitIcon]) -> some View {
        LazyVGrid(columns: columns, spacing: Theme.Space.xs) {
            ForEach(icons, id: \.id) { icon in
                Button { iconId = icon.id } label: {
                    IconTile(iconId: icon.id, tone: tone, size: Theme.Habits.pickerIcon)
                        .padding((Theme.Habits.pickerCell - Theme.Habits.pickerIcon) / 2)
                        .overlay {
                            if icon.id == iconId {
                                RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(.tint, lineWidth: Theme.Habits.ringStrong)
                            }
                        }
                }
                .buttonStyle(.plain)
                .help(icon.name)
                .accessibilityLabel(icon.name)
                .accessibilityAddTraits(icon.id == iconId ? .isSelected : [])
            }
        }
    }
}

struct TonePicker: View {
    @Binding var tone: String

    var body: some View {
        HStack {
            ForEach(HabitIcons.shared.TONES, id: \.self) { name in
                Button { tone = name } label: {
                    Circle().fill(DrawnArt.tone(name).main)
                        .frame(width: Theme.Habits.swatch, height: Theme.Habits.swatch)
                        .padding(Theme.Space.xs)
                        .overlay { if name == tone { Circle().strokeBorder(.tint, lineWidth: Theme.Habits.ringStrong) } }
                        .contentShape(Circle())
                }
                .buttonStyle(.plain)
                .help(name.capitalized)
                .accessibilityLabel(name.capitalized)
                .accessibilityAddTraits(name == tone ? .isSelected : [])
                .frame(maxWidth: .infinity)
            }
        }
    }
}
