import SwiftUI
@preconcurrency import ZenTaskShared

/// A chore's script: the command (with a try-out), when it runs, and what it does afterwards.
struct ScriptEditor: View {
    @Environment(\.dismiss) private var dismiss
    @Binding var draft: HabitDraft
    let names: [String: String]
    let habitId: String?
    let core: ZenTaskCore
    @State private var cmd = ""
    @State private var mode = HabitScript.companion.ASK
    @State private var checkIn = true
    @State private var tellFail = true
    @State private var stopAfter: Int32 = 10
    @State private var rule = ReminderRule(cards: [], then: ReminderRule.companion.ONCE)
    @State private var testing = false
    @State private var result: ScriptRunner.Last?
    @State private var pickingRule = false

    static func title(_ mode: String) -> String {
        switch mode {
        case HabitScript.companion.CLICK: "On click"
        case HabitScript.companion.AUTO: "Automatic"
        default: "Ask first"
        }
    }

    private static func symbol(_ mode: String) -> String {
        switch mode {
        case HabitScript.companion.CLICK: "cursorarrow.click.2"
        case HabitScript.companion.AUTO: "arrow.triangle.2.circlepath"
        default: "questionmark.bubble"
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.l) {
            HStack(spacing: Theme.Space.s) {
                Text("Script").font(.title2.weight(.bold))
                InfoButton(text: "Runs in your login shell on this Mac. A script that comes from another device asks once before it runs here.")
                Spacer()
                IconTile(iconId: draft.iconId, tone: draft.tone, size: Theme.Habits.chipIcon)
                Text(draft.name).foregroundStyle(Palette.secondaryText).lineLimit(1)
            }
            command
            HStack(spacing: Theme.Space.s) {
                ForEach([HabitScript.companion.CLICK, HabitScript.companion.ASK, HabitScript.companion.AUTO], id: \.self) { m in
                    ChoiceTile(selected: m == mode, height: Theme.Habits.modeHeight) {
                        VStack(spacing: Theme.Space.s) {
                            Image(systemName: Self.symbol(m)).font(.system(size: Theme.Habits.kindIcon))
                            Text(Self.title(m)).font(.body.weight(.semibold))
                        }
                    } action: { mode = m }
                }
            }
            VStack(spacing: 0) {
                if mode != HabitScript.companion.CLICK {
                    SettingRow(glyph: .symbol("clock"), title: "When") {
                        TokenButton(text: rule.isEmpty ? "Never" : RuleText.shared.short(rule: rule, names: names)) { pickingRule = true }
                    }
                }
                SettingRow(glyph: .symbol("checkmark.circle"), title: "Check in when it works", info: "It worked when the command ends with exit code 0.") {
                    Toggle("Check in when it works", isOn: $checkIn).labelsHidden().toggleStyle(.switch)
                }
                SettingRow(glyph: .symbol("bell"), title: "Tell me if it fails") {
                    Toggle("Tell me if it fails", isOn: $tellFail).labelsHidden().toggleStyle(.switch)
                }
                SettingRow(glyph: .symbol("timer"), title: "Stop after") {
                    TokenMenu(text: minutes(stopAfter)) {
                        ForEach(HabitScript.companion.STOPS, id: \.self) { m in Button(minutes(m.int32Value)) { stopAfter = m.int32Value } }
                    }
                }
            }
            .padding(.horizontal, Theme.Card.rowPadding)
            .padding(.vertical, Theme.Space.s)
            .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
            HStack {
                Button("Cancel", role: .cancel) { dismiss() }.keyboardShortcut(.cancelAction)
                Spacer()
                Button("Save", action: save).keyboardShortcut(.defaultAction).buttonStyle(.borderedProminent).disabled(trimmed.isEmpty)
            }
            .controlSize(.large)
        }
        .padding(Theme.Space.xl)
        .frame(width: Theme.Habits.scriptWidth)
        .onAppear(perform: load)
        .sheet(isPresented: $pickingRule) {
            RemindRuleEditor(rule: rule, subtitle: draft.name, subject: .habit(id: habitId), core: core) { rule = $0 }
        }
    }

    private var trimmed: String { cmd.trimmingCharacters(in: .whitespacesAndNewlines) }

    private var command: some View {
        VStack(alignment: .leading, spacing: Theme.Space.s) {
            HStack(alignment: .bottom, spacing: Theme.Space.s) {
                TextField("Command", text: $cmd, prompt: Text("npm run backup"), axis: .vertical)
                    .textFieldStyle(.plain)
                    .font(.body.monospaced())
                    .autocorrectionDisabled()
                    .lineLimit(2...5)
                    .frame(maxWidth: .infinity, minHeight: Theme.Habits.commandHeight, alignment: .topLeading)
                    .onChange(of: cmd) { _, _ in result = nil }
                Button(action: test) {
                    HStack(spacing: Theme.Habits.coinGap) {
                        if testing { ProgressView().controlSize(.small) } else { Image(systemName: result == nil ? "play.fill" : result!.worked ? "checkmark" : "xmark").font(.caption) }
                        Text(testing ? "Running" : result == nil ? "Test" : result!.worked ? "Works" : "Failed")
                    }
                }
                .buttonStyle(HabitButtonStyle())
                .disabled(testing || trimmed.isEmpty)
            }
            if let result, !result.worked, !result.tail.isEmpty {
                Text(result.tail).font(.caption.monospaced()).foregroundStyle(Palette.high).textSelection(.enabled).lineLimit(Theme.Habits.logLines)
            }
        }
        .padding(Theme.Space.m)
        .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
    }

    private func minutes(_ m: Int32) -> String { m == 60 ? "1 hour" : "\(m) min" }

    private func load() {
        rule = draft.rule
        guard let s = draft.script else { return }
        cmd = s.cmd
        mode = s.mode
        checkIn = s.checkIn
        tellFail = s.tellFail
        stopAfter = s.stopAfter
    }

    private func save() {
        draft.script = HabitScript(cmd: trimmed, mode: mode, checkIn: checkIn, tellFail: tellFail, stopAfter: stopAfter)
        if rule != draft.rule { draft.rule = rule }
        dismiss()
    }

    private func test() {
        testing = true
        _Concurrency.Task {
            result = await ScriptRunner.shared.test(trimmed, minutes: stopAfter)
            testing = false
        }
    }
}
