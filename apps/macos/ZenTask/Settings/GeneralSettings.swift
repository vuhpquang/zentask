import ServiceManagement
import SwiftUI

/// Settings → General: starting up, sounds, dates and weeks, Plan my day, CalSlide.
struct GeneralSettings: View {
    @Environment(CalendarModel.self) private var cal
    @AppStorage("sound.complete") private var sound = "Pop"
    @AppStorage(TasksModel.planDayAutoKey) private var planDayAuto = true
    @AppStorage(Theme.MenuBar.showKey) private var showMenuBar = true
    @AppStorage(Theme.MenuBar.layoutKey) private var menuBarLayout = MenuBarLayout.list.rawValue
    @AppStorage(Theme.MenuBar.iconKey) private var menuBarIcon = MenuBarIcon.colour.rawValue
    @AppStorage(Theme.MenuBar.countKey) private var menuBarCount = true
    @AppStorage(Theme.MenuBar.habitsKey) private var menuBarHabits = true
    @AppStorage(CalSlideFeed.settingKey) private var shareWithCalSlide = true
    @AppStorage("calendar.weekStart") private var weekStart = 2
    @AppStorage("calendar.weekNumbers") private var weekNumbers = false
    @State private var launchAtLogin = SMAppService.mainApp.status == .enabled
    @State private var loginError: String?

    static let sounds = ["", "Pop", "Glass", "Tink", "Purr", "Hero", "Submarine"]

    var body: some View {
        Form {
            Section {
                Toggle("Open ZenTask when you log in", isOn: Binding(get: { launchAtLogin }, set: setLaunchAtLogin))
                if let loginError { Text(loginError).font(.caption).foregroundStyle(Palette.overdue) }
                Picker("Sound when you complete a task", selection: $sound) {
                    ForEach(Self.sounds, id: \.self) { Text($0.isEmpty ? "None" : $0).tag($0) }
                }
                .onChange(of: sound) { _, s in if !s.isEmpty { NSSound(named: NSSound.Name(s))?.play() } }
            }
            Section("Menu bar") {
                Toggle("Show Today in the menu bar", isOn: $showMenuBar)
                Group {
                    Picker("Layout", selection: $menuBarLayout) {
                        ForEach(MenuBarLayout.allCases) { Text($0.title).tag($0.rawValue) }
                    }
                    Picker("Icon", selection: $menuBarIcon) {
                        ForEach(MenuBarIcon.allCases) { icon in
                            Label { Text(icon.title) } icon: { Image(nsImage: icon.image) }.tag(icon.rawValue)
                        }
                    }
                    Toggle("Number of tasks left", isOn: $menuBarCount)
                    // The timeline has no habits.
                    Toggle("Habits", isOn: $menuBarHabits).disabled(menuBarLayout == MenuBarLayout.timeline.rawValue)
                }
                .disabled(!showMenuBar)
            }
            Section("Dates and weeks") {
                Picker("Start the week on", selection: $weekStart) {
                    Text("Monday").tag(2)
                    Text("Sunday").tag(1)
                    Text("Saturday").tag(7)
                }
                .onChange(of: weekStart) { _, _ in cal.calendar = CalendarModel.mondayFirst(); _Concurrency.Task { await cal.reload() } }
                Toggle("Show week numbers", isOn: $weekNumbers)
                Toggle("Show Vietnamese lunar dates", isOn: Binding(get: { cal.viewOptions.showLunar }, set: { cal.setViewOptions(cal.viewOptions.with(showLunar: $0)) }))
            }
            Section {
                Toggle("Offer \"Plan my day\"", isOn: $planDayAuto)
            } header: {
                Text("Each morning")
            } footer: {
                Text("The first time you open Today each day, pick overdue and upcoming tasks to do today.")
                    .foregroundStyle(.secondary)
            }
            Section {
                Toggle("Share tasks with CalSlide", isOn: $shareWithCalSlide)
                    .onChange(of: shareWithCalSlide) { _, _ in CalSlideFeed.settingChanged() }
            } header: {
                Text("Other apps on this Mac")
            } footer: {
                Text("The file stays on this Mac.")
                    .foregroundStyle(.secondary)
            }
        }
        .formStyle(.grouped)
    }

    private func setLaunchAtLogin(_ on: Bool) {
        do {
            if on { try SMAppService.mainApp.register() } else { try SMAppService.mainApp.unregister() }
            loginError = nil
        } catch {
            loginError = "macOS didn't allow it: \(error.localizedDescription). Check System Settings → General → Login Items."
        }
        launchAtLogin = SMAppService.mainApp.status == .enabled
    }
}

struct FeatureToggle: View {
    let tab: RailTab
    @AppStorage private var shown: Bool

    init(tab: RailTab) {
        self.tab = tab
        _shown = AppStorage(wrappedValue: true, tab.featureKey)
    }

    var body: some View {
        Toggle(isOn: $shown) { Label(tab.title, systemImage: tab.symbol) }
    }
}

/// Settings → Habits: where habits show and the reminder time a new habit starts with.
struct HabitSettings: View {
    @Environment(CalendarModel.self) private var cal
    @AppStorage(Theme.Today.showHabitsKey) private var showOnToday = true
    @AppStorage(HabitDraft.defaultReminderKey) private var defaultReminder = ""

    var body: some View {
        Form {
            Section {
                Toggle("Show habits at the top of Today", isOn: $showOnToday)
                Toggle("Show habits on the calendar", isOn: Binding(get: { cal.viewOptions.showHabits }, set: { cal.setViewOptions(cal.viewOptions.with(showHabits: $0)) }))
            }
            Section {
                Picker("Reminder time for new habits", selection: $defaultReminder) {
                    Text("None").tag("")
                    ForEach(Array(stride(from: 6, through: 23, by: 1)), id: \.self) { h in
                        Text(String(format: "%02d:00", h)).tag(String(format: "%02d:00", h))
                    }
                }
            }
        }
        .formStyle(.grouped)
    }
}
