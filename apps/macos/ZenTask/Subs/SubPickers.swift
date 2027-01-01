import SwiftUI
@preconcurrency import ZenTaskShared

/// A field of the add card and its dialogs: icon, label, value; tinted once it says something.
struct SubField: View {
    let symbol: String
    let label: String
    let value: String
    let filled: Bool

    var body: some View {
        SubFieldFrame(symbol: symbol, label: label, filled: filled) { Text(value).font(.body.weight(.semibold)).lineLimit(1) }
    }
}

struct SubFieldFrame<Value: View>: View {
    let symbol: String
    let label: String
    let filled: Bool
    /// Something is typed in it: VoiceOver reaches the field itself.
    var typed = false
    @ViewBuilder let value: Value

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Subs.groupRadius, style: .continuous)
        HStack(spacing: Theme.Subs.factGap) {
            Image(systemName: symbol)
                .font(.system(size: Theme.Subs.fieldIcon))
                .foregroundStyle(filled ? AnyShapeStyle(Palette.railSelectedInk) : AnyShapeStyle(Palette.secondaryText))
                .frame(width: Theme.Subs.fieldIcon + Theme.Space.xxs)
            VStack(alignment: .leading, spacing: 0) {
                Text(label).font(.subheadline).foregroundStyle(Palette.secondaryText)
                value
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, Theme.Subs.factGap)
        .frame(maxWidth: .infinity)
        .frame(height: Theme.Subs.fieldTile)
        .background(filled ? AnyShapeStyle(Palette.selectedRow) : AnyShapeStyle(.background), in: shape)
        .overlay(shape.strokeBorder(Palette.border, lineWidth: Theme.Card.border))
        .contentShape(shape)
        .accessibilityElement(children: typed ? .contain : .combine)
    }
}

/// An amount typed in place, with the currency's sign behind it.
struct SubAmountBox: View {
    @Environment(SubsModel.self) private var subs
    let label: String
    @Binding var text: String
    /// Puts the cursor in it as it opens.
    var starts = false
    @FocusState private var focused: Bool

    var body: some View {
        SubFieldFrame(symbol: "tag", label: label, filled: !text.isEmpty, typed: true) {
            HStack(spacing: 0) {
                TextField("None", text: $text).textFieldStyle(.plain).focused($focused).fixedSize().accessibilityLabel(label)
                if !text.isEmpty, let sign = subs.currency?.sign { Text(sign).accessibilityHidden(true) }
            }
            .font(.body.weight(.semibold))
        }
        .onTapGesture { focused = true }
        .onAppear { if starts { focused = true } }
    }
}

/// A field that opens its editor.
struct SubFieldButton<Editor: View>: View {
    let symbol: String
    let label: String
    let value: String
    let filled: Bool
    @Binding var open: Bool
    @ViewBuilder let editor: Editor

    var body: some View {
        Button { open = true } label: { SubField(symbol: symbol, label: label, value: value, filled: filled) }
            .buttonStyle(.plain)
            .popover(isPresented: $open, arrowEdge: .bottom) { editor }
    }
}

/// A month to pick a day (yyyyMMdd) from.
struct SubDayPicker: View {
    let day: Int32
    let pick: (Int32) -> Void

    var body: some View {
        MonthPicker(selection: Binding(get: { DayStamp.date(Int(day)) }, set: { pick(SubsModel.stamp($0)) }))
            .padding(Theme.Space.l)
            .frame(width: Theme.Composer.whenWidth)
    }
}

/// "Every 3 months".
struct SubEveryPicker: View {
    @Binding var every: Int32
    @Binding var unit: String

    private static let units = [SubTerm.companion.DAY, SubTerm.companion.WEEK, SubTerm.companion.MONTH, SubTerm.companion.YEAR]

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.m) {
            SegmentBar(items: Self.units.map { .init(value: $0, title: $0.capitalized) }, selection: $unit)
            Stepper(value: $every, in: 1...99) {
                Text(SubText.shared.every(every: every, unit: unit)).font(.body.weight(.semibold).monospacedDigit())
            }
        }
        .padding(Theme.Space.l)
    }
}

/// The cards by name, and a line to add one.
struct SubCardPicker: View {
    @Environment(SubsModel.self) private var subs
    @Environment(\.dismiss) private var dismiss
    let selected: String?
    /// The card that is being left.
    var without: String? = nil
    /// Offers "None".
    var none = true
    /// Offers the list of cards to rename or delete one (not from inside a sheet).
    var edits = false
    let pick: (PayCard?) -> Void
    @State private var name = ""
    @State private var error: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if none { choice(nil) }
            ForEach(subs.cards.filter { !$0.archived && $0.id != without }, id: \.id) { choice($0) }
            SubNameField(prompt: "Add a card", text: $name, error: $error) {
                do { pick(try subs.addCard(name, expires: nil)) } catch { self.error = SubsModel.reason(error) }
            }
            .padding(.top, Theme.Space.xs)
            if edits, !subs.cards.isEmpty {
                Button { dismiss(); subs.sheet = .cards } label: {
                    HStack(spacing: Theme.Subs.factGap) {
                        Image(systemName: "pencil").foregroundStyle(Palette.secondaryText).frame(width: Theme.Subs.fieldIcon + Theme.Space.xs)
                        Text("Edit cards…")
                        Spacer(minLength: 0)
                    }
                }
                .buttonStyle(SubChoiceStyle())
                .padding(.top, Theme.Space.xs)
            }
        }
        .padding(Theme.Space.s)
        .frame(width: Theme.Subs.peopleWidth)
    }

    private func choice(_ card: PayCard?) -> some View {
        Button { pick(card) } label: {
            HStack(spacing: Theme.Subs.factGap) {
                Image(systemName: card == nil ? "circle.dashed" : "creditcard")
                    .foregroundStyle(card.map { AnyShapeStyle(DrawnArt.tone(SubLook.shared.tone(tone: $0.tone, name: $0.name)).main) } ?? AnyShapeStyle(Palette.secondaryText))
                    .frame(width: Theme.Subs.fieldIcon + Theme.Space.xs)
                Text(card?.name ?? "None").lineLimit(1)
                Spacer(minLength: 0)
                if card?.id == selected { Image(systemName: "checkmark").fontWeight(.semibold).foregroundStyle(.tint) }
            }
        }
        .buttonStyle(SubChoiceStyle())
        .accessibilityAddTraits(card?.id == selected ? .isSelected : [])
    }
}

/// A line of a popover's list, washed under the pointer.
struct SubChoiceStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View { Line(configuration: configuration) }

    private struct Line: View {
        let configuration: Configuration
        @State private var hover = false

        var body: some View {
            configuration.label
                .padding(.horizontal, Theme.Space.s)
                .frame(height: Theme.Card.rowHeight)
                .background(hover ? Palette.selectedRow : .clear, in: RoundedRectangle(cornerRadius: Theme.Habits.segmentRadius, style: .continuous))
                .contentShape(Rectangle())
                .onHover { hover = $0 }
        }
    }
}

/// One line to type a name on; Return adds it.
struct SubNameField: View {
    let prompt: String
    @Binding var text: String
    @Binding var error: String?
    let add: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.xs) {
            HStack(spacing: Theme.Subs.factGap) {
                Image(systemName: "plus").foregroundStyle(.tint).frame(width: Theme.Subs.fieldIcon + Theme.Space.xs)
                TextField(prompt, text: $text)
                    .textFieldStyle(.plain)
                    .onSubmit { if !text.trimmingCharacters(in: .whitespaces).isEmpty { add() } }
                    .onChange(of: text) { error = nil }
            }
            .padding(.horizontal, Theme.Space.s)
            .frame(height: Theme.Card.rowHeight)
            .background(Palette.track, in: RoundedRectangle(cornerRadius: Theme.Habits.segmentRadius, style: .continuous))
            if let error { SubError(text: error).padding(.horizontal, Theme.Space.s) }
        }
    }
}

struct SubError: View {
    let text: String
    var body: some View { Text(text).font(.callout).foregroundStyle(Palette.overdue).fixedSize(horizontal: false, vertical: true) }
}

/// Type an amount; empty says there is none.
struct SubAmountField: View {
    @Environment(SubsModel.self) private var subs
    let title: String
    @State var text: String
    /// False when it isn't an amount.
    let save: (String) -> Bool
    @State private var invalid = false
    @FocusState private var focused: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.s) {
            Text(title).font(.body.weight(.semibold))
            HStack(spacing: Theme.Space.s) {
                TextField("None", text: $text)
                    .textFieldStyle(.roundedBorder)
                    .frame(width: Theme.Subs.amountField)
                    .focused($focused)
                    .onSubmit(submit)
                    .onChange(of: text) { invalid = false }
                Button("Save", action: submit).keyboardShortcut(.defaultAction)
            }
            if invalid { SubError(text: "An amount like \(subs.sampleAmount)") }
        }
        .padding(Theme.Space.l)
        .onAppear { focused = true }
    }

    private func submit() { if !save(text) { invalid = true } }
}

/// Who shares it, by name.
struct SubNamesPicker: View {
    @Binding var names: [String]
    @State private var text = ""
    @State private var error: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(names.enumerated()), id: \.offset) { i, name in
                HStack(spacing: Theme.Subs.factGap) {
                    SubTile(iconId: nil, letter: SubLook.shared.letter(name: name), tone: SubLook.shared.tone(tone: nil, name: name), size: Theme.Subs.personIcon, round: true)
                    Text(name).lineLimit(1)
                    Spacer(minLength: 0)
                    IconButton(symbol: "xmark", help: "Remove \(name)") { names.remove(at: i) }
                }
                .padding(.leading, Theme.Space.s)
                .frame(height: Theme.Card.rowHeight)
            }
            SubNameField(prompt: "Add a name", text: $text, error: $error) {
                names.append(text.trimmingCharacters(in: .whitespaces))
                text = ""
            }
            .padding(.top, names.isEmpty ? 0 : Theme.Space.xs)
        }
        .padding(Theme.Space.s)
        .frame(width: Theme.Subs.peopleWidth)
    }
}

/// Cancel at the left, what it does at the right.
struct SubSheetButtons: View {
    @Environment(\.dismiss) private var dismiss
    var cancel = "Cancel"
    let done: String
    var enabled = true
    var onCancel: () -> Void = {}
    let save: () -> Void

    var body: some View {
        HStack {
            Button(cancel) { onCancel(); dismiss() }
                .buttonStyle(HabitButtonStyle(height: Theme.Subs.mainButton))
                .keyboardShortcut(.cancelAction)
            Spacer()
            Button(done, action: save)
                .buttonStyle(HabitButtonStyle(role: .primary, height: Theme.Subs.mainButton))
                .keyboardShortcut(.defaultAction)
                .disabled(!enabled)
        }
    }
}
