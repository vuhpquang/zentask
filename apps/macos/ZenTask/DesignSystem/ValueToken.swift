import SwiftUI

/// A value inside a sentence or a settings row: the words that can be changed, on the accent's pale tint.
private struct TokenLabel: View {
    let text: String
    var symbol = "chevron.down"
    var leading: AnyView?

    var body: some View {
        HStack(spacing: Theme.Habits.coinGap) {
            leading
            Text(text).font(.body.weight(.semibold)).lineLimit(1).truncationMode(.tail)
            Image(systemName: symbol).font(.caption2.weight(.bold)).opacity(Theme.Opacity.field)
        }
        .foregroundStyle(Palette.railSelectedInk)
        .padding(.horizontal, Theme.Space.s + Theme.Space.xxs)
        .frame(height: Theme.Habits.buttonHeight)
        .background(Palette.railSelected, in: RoundedRectangle(cornerRadius: Theme.Habits.buttonRadius, style: .continuous))
        .contentShape(RoundedRectangle(cornerRadius: Theme.Habits.buttonRadius, style: .continuous))
    }
}

/// Picks from a native menu.
struct TokenMenu<Items: View>: View {
    let text: String
    @ViewBuilder let items: Items

    var body: some View {
        Menu { items } label: { TokenLabel(text: text) }
            .menuStyle(.button).buttonStyle(.plain).menuIndicator(.hidden)
            .fixedSize()
    }
}

/// Opens a small editor.
struct TokenPopover<Editor: View>: View {
    let text: String
    var leading: AnyView? = nil
    var opensAtStart = false
    @ViewBuilder let editor: Editor
    @State private var open = false

    var body: some View {
        Button { open = true } label: { TokenLabel(text: text, leading: leading) }
            .buttonStyle(.plain)
            .popover(isPresented: $open, arrowEdge: .bottom) { editor }
            .onAppear { if opensAtStart { open = true } }
    }
}

/// Goes somewhere else to change it (a sheet of its own).
struct TokenButton: View {
    let text: String
    let action: () -> Void

    var body: some View {
        Button(action: action) { TokenLabel(text: text, symbol: "chevron.right") }.buttonStyle(.plain)
    }
}

/// "HH:mm" as a token with the system's time field in a popover.
struct TimeToken: View {
    @Binding var time: String
    var prefix = ""

    var body: some View {
        TokenPopover(text: prefix + time) { TimeField(time: $time).padding(Theme.Space.l) }
    }
}

struct TimeField: View {
    @Binding var time: String

    var body: some View {
        DatePicker("Time", selection: Binding(get: { ClockTime.date(time) }, set: { time = ClockTime.text($0) }), displayedComponents: .hourAndMinute)
            .datePickerStyle(.stepperField)
            .labelsHidden()
            .fixedSize()
    }
}

/// "HH:mm" ↔ a date of today.
enum ClockTime {
    static func date(_ text: String) -> Date {
        let parts = text.split(separator: ":").compactMap { Int($0) }
        return Calendar.current.date(bySettingHour: parts.first ?? 9, minute: parts.count > 1 ? parts[1] : 0, second: 0, of: .now) ?? .now
    }

    static func text(_ date: Date) -> String {
        let c = Calendar.current.dateComponents([.hour, .minute], from: date)
        return String(format: "%02d:%02d", c.hour ?? 0, c.minute ?? 0)
    }
}

/// Seven round day buttons, Monday first. [days] are ISO weekdays (1 = Monday).
struct WeekdayChips: View {
    @Binding var days: Set<Int>
    private static let names = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]

    var body: some View {
        HStack(spacing: Theme.Space.xs) {
            ForEach(1...7, id: \.self) { day in
                let on = days.contains(day)
                Button { if on { days.remove(day) } else { days.insert(day) } } label: {
                    Text(Self.names[day - 1].prefix(2))
                        .font(.callout.weight(.semibold))
                        .foregroundStyle(on ? AnyShapeStyle(Palette.onAccent) : AnyShapeStyle(.primary))
                        .frame(width: Theme.Habits.weekdayChip, height: Theme.Habits.weekdayChip)
                        .background(on ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.track), in: Circle())
                        .contentShape(Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Self.names[day - 1])
                .accessibilityAddTraits(on ? .isSelected : [])
            }
        }
    }
}
