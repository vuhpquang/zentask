import SwiftUI
@preconcurrency import ZenTaskShared

/// Settings → Timeline: how long blocks are, and the days and hours times are suggested in, for all lists or per list.
/// Stored in the synced `TimelinePrefs` preference, so the Mac and the phone suggest alike.
struct TimelineSettings: View {
    @Environment(TasksModel.self) private var tasks
    @State private var prefs = TimelinePrefs.companion.parse(json: "{}")

    var body: some View {
        Form {
            Section {
                length("Suggested times", Binding(get: { prefs.suggestMinutes }, set: { save(prefs.withSuggestMinutes(minutes: $0)) }))
                length("Tasks you drag to the timeline", Binding(get: { prefs.dropMinutes }, set: { save(prefs.withDropMinutes(minutes: $0)) }))
            } header: {
                Text("Task length")
            } footer: {
                Text("A task that already has a length keeps it").foregroundStyle(.secondary)
            }
            Section {
                HoursRow(name: "All lists", color: .themeAccent, own: prefs.hours, shared: prefs.hours, isAll: true) { h in
                    save(prefs.withHours(projectId: nil, value: h))
                }
                ForEach(lists, id: \.id) { list in
                    HoursRow(name: list.name, color: Color(hex: list.color) ?? .themeAccent, own: prefs.ownHours(projectId: list.id), shared: prefs.hours, isAll: false) { h in
                        save(prefs.withHours(projectId: list.id, value: h))
                    }
                }
            } header: {
                Text("Suggest times between")
            } footer: {
                Text("Only for suggestions. You can still drag a task to any time").foregroundStyle(.secondary)
            }
            Section {
                SuggestionListToggles()
            } header: {
                Text("Show in Suggestions")
            } footer: {
                Text("Lists turned off never appear under Suggestions in Today").foregroundStyle(.secondary)
            }
            Section {
                Toggle(isOn: Binding(get: { prefs.keepLunch }, set: { save(prefs.withLunch(on: $0)) })) {
                    LabeledContent("Keep lunch free", value: "\(Durations.shared.clock(minute: prefs.lunchFrom)) – \(Durations.shared.clock(minute: prefs.lunchTo))")
                }
            }
        }
        .formStyle(.grouped)
        .onAppear { prefs = tasks.core.timelinePrefs() }
        .onChange(of: tasks.index) { _, _ in prefs = tasks.core.timelinePrefs() } // changed on another device
    }

    private var lists: [(id: String, name: String, color: String?)] { tasks.timelineLists }

    private func length(_ title: String, _ value: Binding<Int32>) -> some View {
        Picker(title, selection: value) {
            ForEach(TimelinePrefs.companion.LENGTHS.map(\.int32Value), id: \.self) { Text(Durations.shared.label(minutes: $0)).tag($0) }
        }
        .pickerStyle(.segmented)
    }

    private func save(_ p: TimelinePrefs) {
        prefs = p
        tasks.core.setTimelinePrefs(prefs: p)
    }
}

extension TasksModel {
    /// Every list with timeline settings, Inbox last.
    var timelineLists: [(id: String, name: String, color: String?)] {
        listProjects.map { ($0.id, $0.name, $0.color) } + [("inbox", "Inbox", projects.first { $0.id == "inbox" }?.color)]
    }
}

/// One switch per list: does Today suggest its undated tasks. In Settings → Timeline and on the Suggestions card.
struct SuggestionListToggles: View {
    @Environment(TasksModel.self) private var tasks
    @State private var prefs = TimelinePrefs.companion.parse(json: "{}")

    var body: some View {
        ForEach(tasks.timelineLists, id: \.id) { list in
            Toggle(isOn: Binding(get: { prefs.suggestsFrom(projectId: list.id) }, set: { on in
                tasks.setSuggests(list.id, on)
                prefs = tasks.core.timelinePrefs()
            })) {
                HStack(spacing: Theme.Space.s) {
                    RoundedRectangle(cornerRadius: Theme.Detail.swatchRadius).fill(Color(hex: list.color) ?? .themeAccent)
                        .frame(width: Theme.Detail.swatch, height: Theme.Detail.swatch)
                    Text(list.name).lineLimit(1)
                }
            }
        }
        .onAppear { prefs = tasks.core.timelinePrefs() }
        .onChange(of: tasks.index) { _, _ in prefs = tasks.core.timelinePrefs() }
    }
}

/// One list's days and hours: a summary line that unfolds to day buttons and from / to.
private struct HoursRow: View {
    let name: String
    let color: Color
    /// The list's own hours; nil = same as All lists.
    let own: SuggestHours?
    let shared: SuggestHours
    let isAll: Bool
    let save: (SuggestHours?) -> Void
    @State private var open = false

    private static let days: [(Int32, String, String)] = [(1, "M", "Monday"), (2, "T", "Tuesday"), (3, "W", "Wednesday"), (4, "T", "Thursday"),
                                                           (5, "F", "Friday"), (6, "S", "Saturday"), (7, "S", "Sunday")]

    var body: some View {
        let hours = own ?? shared
        DisclosureGroup(isExpanded: $open) {
            HStack(spacing: Theme.Space.s) {
                ForEach(Self.days, id: \.0) { day, letter, full in
                    let on = hours.days.contains { $0.int32Value == day }
                    Button { save(hours.withDay(day: day, on: !on)) } label: {
                        Text(letter).font(.callout.weight(.semibold))
                            .foregroundStyle(on ? Palette.onAccent : Palette.secondaryText)
                            .frame(width: Theme.Timeline.dayButton, height: Theme.Timeline.dayButton)
                            .background(on ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.track), in: Circle())
                    }
                    .buttonStyle(.plain)
                    .help(full)
                    .accessibilityLabel(full)
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
                Spacer()
                if !isAll, own != nil {
                    Button("Use All lists hours") { save(nil) }.buttonStyle(.borderless)
                }
            }
            Picker("From", selection: Binding(get: { hours.from }, set: { save(hours.withFrom(minute: $0)) })) { times(0...23 * 60, hours.from) }
            Picker("To", selection: Binding(get: { hours.to }, set: { save(hours.withTo(minute: $0)) })) { times(60...24 * 60, hours.to) }
        } label: {
            HStack(spacing: Theme.Space.s) {
                RoundedRectangle(cornerRadius: Theme.Detail.swatchRadius).fill(color).frame(width: Theme.Detail.swatch, height: Theme.Detail.swatch)
                Text(name).lineLimit(1)
                Spacer(minLength: Theme.Space.s)
                Text(own == nil ? "Same as All lists" : hours.label()).foregroundStyle(.secondary).lineLimit(1)
                HoursBar(hours: hours, color: color.opacity(own == nil ? Theme.Opacity.card : 1))
            }
            .contentShape(Rectangle())
            .onTapGesture { withMotion { open.toggle() } }
        }
    }

    /// Every half hour, plus the stored value when it is between two.
    private func times(_ range: ClosedRange<Int32>, _ own: Int32) -> some View {
        let all = Array(Set(stride(from: range.lowerBound, through: range.upperBound, by: 30) + [own])).sorted()
        return ForEach(all, id: \.self) { Text(Durations.shared.clock(minute: $0)).tag($0) }
    }
}

/// The hours as a part of the day.
private struct HoursBar: View {
    let hours: SuggestHours
    let color: Color

    var body: some View {
        let w = Theme.Timeline.hoursBar
        Capsule().fill(Palette.track)
            .overlay(alignment: .leading) {
                if !hours.days.isEmpty {
                    Capsule().fill(color)
                        .frame(width: w * CGFloat(hours.to - hours.from) / 1440)
                        .offset(x: w * CGFloat(hours.from) / 1440)
                }
            }
            .frame(width: w, height: Theme.Timeline.hoursBarHeight)
            .accessibilityHidden(true)
    }
}
