import XCTest
@testable import ZenTask
@preconcurrency import ZenTaskShared

/// The desktop widgets: what they show at a moment, the presses they leave for the app, and their links.
final class WidgetDayTests: XCTestCase {
    private let sample = WidgetSample(stamp: 20_261_230)
    private var s: WidgetSnapshot { sample.snapshot }
    private func titles(_ rows: [WidgetRow]) -> [String] { rows.compactMap { if case .line(let l, _) = $0 { l.title } else { nil } } }
    private func press(_ l: WidgetLine, done: Bool = true, at: Date) -> WidgetPress {
        WidgetPress(kind: .task, items: [.init(id: l.id, was: l.was)], done: done, at: Int64(at.timeIntervalSince1970 * 1000))
    }

    func testTheDayInOneList() {
        let day = WidgetDay(s, at: sample.date)
        XCTAssertEqual(titles(day.tasks), ["Book the train to Đà Lạt", "Pick up the framed photos", "Repot the monstera", "Return the library books",
                                           "Fix the bike light", "Order film for the camera", "Renew the passport photos"])
        XCTAssertEqual(day.card, .on(s.days[0].timed[0]))
        XCTAssertEqual(day.next().first?.title, "Pick up the framed photos")
        XCTAssertEqual(day.habitsLeft, 4)
        XCTAssertFalse(day.nothingLeft)
    }

    func testMidnightWithTheAppClosed() {
        let day = WidgetDay(s, at: sample.at(1, 0, 5))
        XCTAssertEqual(day.stamp, 20_261_231)
        // Events of yesterday are over; its open tasks are overdue, with the day they were for.
        XCTAssertEqual(day.overdue.count, 7)
        XCTAssertEqual(day.overdue.last?.day, 20_261_230)
        XCTAssertFalse(day.overdue.contains { !$0.isTask })
        XCTAssertEqual(day.timed.map(\.title), ["Buy flowers for the table", "New Year's Eve dinner"])
        XCTAssertEqual(day.habitsLeft, 6, "nobody has checked in on the new day")
        XCTAssertEqual(day.habits.first?.share, 0)
        XCTAssertEqual(day.done, 0)
        XCTAssertEqual(day.tomorrow.first?.title, "Call Grandpa")
        XCTAssertEqual(day.week.first?.stamp, 20_261_231)
        // Two weeks later nothing is known any more, and nothing is made up.
        let later = WidgetDay(s, at: sample.at(14, 9))
        XCTAssertTrue(later.timed.isEmpty && later.tomorrow.isEmpty && later.habits.isEmpty)
        XCTAssertFalse(later.isKnown)
        XCTAssertTrue(WidgetDay(s, at: sample.at(7, 9)).isKnown)
    }

    func testATickStaysAMomentThenLeaves() {
        let line = s.days[0].anyTime[0], at = sample.date
        let p = press(line, at: at)
        let now = WidgetDay(s, at: at.addingTimeInterval(0.2), pending: [p])
        XCTAssertEqual(now.anyTime.first?.ticked, true)
        XCTAssertEqual(now.done, 0)
        let after = WidgetDay(s, at: at.addingTimeInterval(Double(WidgetPress.linger) / 1000 + 0.5), pending: [p])
        XCTAssertFalse(after.anyTime.contains { $0.id == line.id })
        XCTAssertEqual(after.done, 1)
        // Unticked in time: as if nothing happened.
        let back = press(line, done: false, at: at.addingTimeInterval(1))
        XCTAssertEqual(WidgetDay(s, at: at.addingTimeInterval(5), pending: [p, back]).anyTime, s.days[0].anyTime)
        // The task has another date by now: the press was about the one before.
        var moved = s
        moved.days[0].anyTime[0].was = 1
        XCTAssertEqual(WidgetDay(moved, at: at.addingTimeInterval(5), pending: [p]).anyTime.count, 3)
    }

    func testPressesOnHabitsAndOverdue() {
        let at = Int64(sample.date.timeIntervalSince1970 * 1000)
        let walk = WidgetPress(kind: .habit, items: [.init(id: "walk")], day: 20_261_230, at: at)
        XCTAssertEqual(WidgetDay(s, at: sample.date, pending: [walk]).habitsLeft, 3)
        let off = WidgetPress(kind: .habit, items: [.init(id: "stretch")], done: false, day: 20_261_230, at: at)
        XCTAssertEqual(WidgetDay(s, at: sample.date, pending: [walk, off]).habitsLeft, 4)

        var late = s
        late.overdue.append({ var l = sample.task("Pay the water bill", 5, day: -3, at: 9, until: 10); l.day = sample.stamp(-3); return l }())
        let move = WidgetPress(kind: .today, items: late.overdue.map { .init(id: $0.id, was: $0.was) }, day: 20_261_230, at: at)
        let day = WidgetDay(late, at: sample.date, pending: [move])
        XCTAssertTrue(day.overdue.isEmpty)
        XCTAssertEqual(day.timed.first?.title, "Pay the water bill", "keeps its hour")
        XCTAssertEqual(day.timed.first?.start, sample.ms(0, 9))
        XCTAssertEqual(day.timed.first?.end, sample.ms(0, 10))
        XCTAssertEqual(day.anyTime.last?.title, "Book the train to Đà Lạt")
        XCTAssertNil(day.anyTime.last?.day)
    }

    func testSubscriptionsOnTheDayAfter() {
        let today = s.subs?.first, later = s.subs?.first { $0.stamp == 20_270_103 }
        XCTAssertEqual(today?.rows.map(\.name).prefix(3), ["Internet", "iCloud+ 2 TB", "Mobile plan"])
        XCTAssertEqual(today?.next?.away, "in 4 days")
        XCTAssertEqual(later?.next?.away, "today", "while ZenTask is closed")
        // A file from before subscriptions.
        var old = s
        old.subs = nil
        let data = try! JSONEncoder().encode(old)
        XCTAssertFalse(String(decoding: data, as: UTF8.self).contains("subs"))
        XCTAssertEqual(WidgetSnapshot.decode(data), old)
        XCTAssertEqual(WidgetSnapshot.decode(try! JSONEncoder().encode(s)), s)
    }

    func testPayingOnTheWidget() {
        let at = sample.date, late = s.subs![0].rows[0]
        func paid(_ l: WidgetSnapshot.Sub, _ on: Bool = true, _ seconds: Double = 0) -> WidgetPress {
            WidgetPress(kind: .subscription, items: [.init(id: l.id)], done: on, day: l.due, at: Int64(at.addingTimeInterval(seconds).timeIntervalSince1970 * 1000))
        }
        let now = s.applying([paid(late)], at: at.addingTimeInterval(1)).subs![0]
        XCTAssertEqual(now.rows.first?.paid, true)
        XCTAssertEqual(now.needs, 5)
        let after = s.applying([paid(late)], at: at.addingTimeInterval(4)).subs![0]
        XCTAssertEqual(after.rows.first?.name, "iCloud+ 2 TB")
        XCTAssertEqual(after.needs, 4)
        XCTAssertEqual(s.applying([paid(late), paid(late, false, 1)], at: at.addingTimeInterval(5)), s, "taken back in time")
        // The next one of all, which wasn't late.
        var hand = s
        hand.subs![0].next = s.subs![0].rows[2]
        XCTAssertEqual(hand.applying([paid(hand.subs![0].next!)], at: at.addingTimeInterval(4)).subs![0].next?.name, "iCloud+ 2 TB")
        XCTAssertEqual(hand.applying([paid(hand.subs![0].next!)], at: at.addingTimeInterval(4)).subs![0].needs, 5)
        XCTAssertNotEqual(paid(s.subs![0].rows[0]).subject, paid(s.subs![0].rows[2]).subject)
    }

    func testTheCard() {
        var free = s
        free.days[0].timed.removeAll { $0.title == "Pick up the framed photos" }
        XCTAssertEqual(WidgetDay(free, at: sample.at(0, 12)).card, .free(until: sample.ms(0, 13), left: 4))
        // Evening: film night is over, tasks are not.
        XCTAssertEqual(WidgetDay(s, at: sample.at(0, 22)).card, .free(until: nil, left: 7))
        var clear = s
        clear.overdue = []; clear.days[0].anyTime = []; clear.days[0].timed.removeAll(where: \.isTask); clear.doneToday = 7
        XCTAssertEqual(WidgetDay(clear, at: sample.at(0, 22)).card, .clear(done: 7))
        XCTAssertEqual(WidgetDay(clear, at: sample.at(0, 22)).free(height: 200, fit: WidgetFit(row: 28)).first, .clear)
    }

    func testNothingIsCutOff() {
        let fit = WidgetFit(row: 28)
        for (late, today) in [(0, 3), (1, 3), (9, 3), (9, 40), (1, 40), (40, 0), (3, 1)] {
            let a = (0..<late).map { sample.late("late \($0)", 5, days: $0 + 1) }, b = (0..<today).map { sample.task("task \($0)") }
            for height in stride(from: CGFloat(80), through: 290, by: 7) {
                let rows = fit.rows([(.overdue, a, .late), (.anyTime, b, .plain)], height: height)
                var used: CGFloat = 0, seen = 0
                for (i, r) in rows.enumerated() {
                    switch r {
                    case .caption: used += fit.caption + (i == 0 ? 0 : fit.gap)
                    case .more(let n, _): used += fit.row; seen += n
                    default: used += fit.row; seen += 1
                    }
                }
                XCTAssertLessThanOrEqual(used, height, "\(late) late, \(today) today in \(height)")
                if height >= 140 { XCTAssertEqual(seen, late + today, "every task is shown or counted: \(late), \(today) in \(height)") }
            }
        }
        XCTAssertEqual(WeekView.fit([8, 2, 1, 2, 1], rows: 9), [3, 2, 1, 2, 1])
        XCTAssertEqual(WeekView.fit([8, 8, 8, 8, 8, 8, 8], rows: 9), [2, 2, 1, 1, 1, 1, 1])
    }

    func testBlocksAndHours() {
        XCTAssertEqual(WidgetHours.first(minute: 620, shown: 7.5), 9)
        XCTAssertEqual(WidgetHours.first(minute: 0, shown: 7.5), 0)
        XCTAssertEqual(WidgetHours.first(minute: 1439, shown: 7.5), 16)
        var busy = s
        busy.days[0].timed.append(sample.event("Dentist", "#5F8FE0", 10, until: 11, 30))
        busy.days[0].timed.append(sample.task("Post the letter", at: 10, 30))
        let blocks = WidgetHours.blocks(WidgetDay(busy, at: sample.date), firstHour: 9, hour: 44, least: 26, maxColumns: 2)
        let first = blocks.filter { $0.columns == 2 }
        XCTAssertEqual(first.count, 2)
        XCTAssertEqual(first.last?.more, 2)
        // The last minutes of the day still get a whole block.
        var night = s
        night.days[0].timed = [sample.task("Lock the door", at: 23, 55)]
        let late = WidgetHours.blocks(WidgetDay(night, at: sample.date), firstHour: 16, hour: 44, least: 26, maxColumns: 2)
        XCTAssertLessThanOrEqual((late.first?.top ?? 0) + (late.first?.height ?? 0), 8 * 44)
    }

    func testWhenToDrawAgain() {
        let day = WidgetClock(s, pending: [], from: sample.date, hours: true)
        XCTAssertEqual(day.moments.first, sample.date)
        // More than this and macOS refuses the timeline: the widget stays a placeholder.
        XCTAssertLessThanOrEqual(day.moments.count, 16)
        XCTAssertEqual(day.moments, day.moments.sorted())
        for m in stride(from: 25, through: 55, by: 5) { XCTAssertTrue(day.moments.contains(sample.at(0, 10, m)), "10:\(m)") }
        XCTAssertEqual(day.next, min(sample.date.addingTimeInterval(3600), day.moments.last!))
        let list = WidgetClock(s, pending: [], from: sample.date, hours: false)
        XCTAssertLessThanOrEqual(list.moments.count, 16)
        for l in s.days[0].timed.map({ Date(timeIntervalSince1970: Double($0.over) / 1000) }) where l > sample.date && l < sample.at(0, 22) {
            XCTAssertTrue(list.moments.contains(l), "\(l)")
        }
        XCTAssertEqual(list.next, sample.date.addingTimeInterval(12 * 3600))
        XCTAssertTrue(WidgetClock(s, pending: [], from: sample.at(0, 23, 50), hours: false).moments.contains(sample.at(1, 0)))
        // After a press: short, with the moment the ticked task leaves, and the rest is asked for soon.
        let p = press(s.overdue[0], at: sample.date)
        let pressed = WidgetClock(s, pending: [p], from: sample.date, hours: true)
        XCTAssertEqual(pressed.moments.count, 3)
        XCTAssertTrue(pressed.moments.contains { abs($0.timeIntervalSince(sample.date) - Double(WidgetPress.linger) / 1000 - 0.05) < 0.01 })
        XCTAssertLessThan(pressed.next, sample.date.addingTimeInterval(16 * 60))
        // ZenTask closed: the press still waits, its moment is over.
        XCTAssertGreaterThan(WidgetClock(s, pending: [p], from: sample.date.addingTimeInterval(60), hours: true).moments.count, 3)
    }

    func testTheEditPanel() {
        let list = s.lists[0], quit = s.quits[0], countdown = s.countdowns[1]
        XCTAssertEqual(Array(WidgetChoice.lists(s).prefix(3)), ["Today", "Next 7 days", list.name])
        XCTAssertNil(WidgetChoice.list("Today", s))
        XCTAssertNil(WidgetChoice.list(nil, s))
        XCTAssertEqual(WidgetChoice.list("Next 7 days", s), "week")
        XCTAssertEqual(WidgetChoice.list(list.name, s), list.id)
        XCTAssertNil(WidgetChoice.list("Renamed", s))
        XCTAssertEqual(WidgetChoice.quit(quit.name, s), quit.id)
        XCTAssertEqual(WidgetChoice.countdowns(s).first, "Next one")
        XCTAssertNil(WidgetChoice.countdown("Next one", s))
        XCTAssertEqual(WidgetChoice.countdown(countdown.name, s), countdown.id)
    }

    func testLinks() throws {
        let all: [WidgetLink] = [.task("a1"), .area("today"), .week, .habit("h"), .newHabit, .wait("h"), .subscription("s"), .subscription("s", cancel: true), .add(day: nil, minute: nil), .add(day: 20_261_230, minute: 840)]
        for link in all {
            XCTAssertEqual(WidgetLink(url: link.url), link)
            XCTAssertTrue(WidgetLink.isFromWidget(link.url))
        }
        // "Copy link" of a task, as before.
        let old = try XCTUnwrap(URL(string: "zentask://task/a1"))
        XCTAssertEqual(WidgetLink(url: old), .task("a1"))
        XCTAssertFalse(WidgetLink.isFromWidget(old))
        XCTAssertNil(WidgetLink(url: try XCTUnwrap(URL(string: "zentask://delete/a1"))))
        XCTAssertNil(WidgetLink(url: try XCTUnwrap(URL(string: "https://task/a1"))))
        XCTAssertEqual(WidgetLink(url: try XCTUnwrap(URL(string: "zentask://add?day=99999999&at=9999"))), .add(day: nil, minute: nil))
    }

    @MainActor
    func testTheCardIsFilledIn() throws {
        XCTAssertNil(LinkRouter.composerStart(day: nil, minute: nil))
        XCTAssertEqual(LinkRouter.composerStart(day: 20_261_230, minute: nil), .allDay(DayStamp.date(20_261_230)))
        XCTAssertEqual(LinkRouter.composerStart(day: 20_261_230, minute: 840), .span(sample.at(0, 14), sample.at(0, 15)))
    }
}

final class WidgetInboxTests: XCTestCase {
    private var folder: URL!
    private var inbox: WidgetInbox { WidgetInbox(folder: folder) }

    override func setUpWithError() throws {
        folder = FileManager.default.temporaryDirectory.appendingPathComponent("zt-inbox-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
    }

    override func tearDown() { try? FileManager.default.removeItem(at: folder) }

    private var now: Int64 { Int64(Date.now.timeIntervalSince1970 * 1000) }

    func testOnlyTheLastPressCounts() throws {
        try inbox.write(WidgetPress(kind: .task, items: [.init(id: "a", was: 5)], done: true, at: 10))
        try inbox.write(WidgetPress(kind: .task, items: [.init(id: "a", was: 5)], done: false, at: 20))
        try inbox.write(WidgetPress(kind: .habit, items: [.init(id: "a")], done: true, day: 20_261_230, at: 15))
        try inbox.write(WidgetPress(kind: .habit, items: [.init(id: "a")], done: true, day: 20_261_231, at: 16))
        try Data("{ not json".utf8).write(to: folder.appendingPathComponent("broken.json"))
        try Data("x".utf8).write(to: folder.appendingPathComponent("notes.txt"))
        XCTAssertEqual(inbox.files().count, 5)
        XCTAssertEqual(inbox.files().filter { $0.press == nil }.count, 1)
        XCTAssertEqual(inbox.pending().map(\.at), [15, 16, 20])
        XCTAssertEqual(inbox.pending().last?.done, false)
        XCTAssertTrue(WidgetInbox(folder: folder.appendingPathComponent("none")).files().isEmpty)
    }

    @MainActor
    func testTheCoreReadsWhatTheWidgetWrites() throws {
        let core = ZenTaskCore.companion.open(dbPath: nil)
        let task = core.actions.create(title: "Fix the bike light", filter: nil, projectId: nil, priority: nil, tags: [], due: KotlinLong(value: core.millisOf(stamp: core.todayStamp())), allDay: true)
        try inbox.write(WidgetPress(kind: .task, items: [.init(id: task.id, was: (task.startDate ?? task.dueDate)?.int64Value)], at: now))
        XCTAssertTrue(WidgetRequestRunner.apply(inbox.files(), core: core))
        XCTAssertEqual(core.task(id: task.id)?.status, TaskStatus.shared.COMPLETED)
        XCTAssertTrue(WidgetRequestRunner.apply(inbox.files(), core: core), "again: it is done already")
        XCTAssertEqual(core.task(id: task.id)?.status, TaskStatus.shared.COMPLETED)
        XCTAssertFalse(WidgetRequestRunner.apply([(folder, WidgetPress(kind: .task, items: [.init(id: "gone")], at: now))], core: core))
        XCTAssertTrue(WidgetRequestRunner.apply([(folder, nil)], core: core), "a broken file asks for nothing")
    }

    @MainActor
    func testAHabitFromTheWidget() throws {
        let core = ZenTaskCore.companion.open(dbPath: nil)
        let habit = core.habitActions.create(name: "Stretch", icon: nil, color: nil, type: Habit.companion.TYPE_BOOLEAN, goal: 1, step: 1, unit: "times", repeatRule: "RRULE:FREQ=DAILY")
        let press = WidgetPress(kind: .habit, items: [.init(id: habit.id)], day: Int(core.todayStamp()), at: now)
        XCTAssertTrue(WidgetRequestRunner.apply([(folder, press)], core: core))
        XCTAssertTrue(WidgetRequestRunner.apply([(folder, press)], core: core))
        XCTAssertEqual(core.habitRows().first?.doneToday, true, "twice is not a flip")
    }
}

final class WidgetFeedTests: XCTestCase {
    @MainActor
    func testWhatTheAppWrites() async throws {
        let core = ZenTaskCore.companion.open(dbPath: nil)
        let list = core.listActions.createList(name: "Home", color: "#5F8FE0", groupId: nil)
        let day = { (offset: Int, hour: Int) -> KotlinLong in
            let d = Calendar.current.date(byAdding: .day, value: offset, to: Calendar.current.startOfDay(for: .now))!
            return KotlinLong(value: Int64(Calendar.current.date(bySettingHour: hour, minute: 0, second: 0, of: d)!.timeIntervalSince1970 * 1000))
        }
        _ = core.actions.create(title: "Fix the bike light", filter: nil, projectId: list.id, priority: 5, tags: [], due: day(0, 0), allDay: true)
        _ = core.actions.create(title: "Call Grandpa", filter: nil, projectId: list.id, priority: nil, tags: [], due: day(1, 10), allDay: false)
        _ = core.actions.create(title: "Sort the photos", filter: nil, projectId: list.id, priority: nil, tags: [], due: nil, allDay: true)
        _ = core.actions.create(title: "Book the train", filter: nil, projectId: nil, priority: nil, tags: [], due: day(-2, 0), allDay: true)
        _ = core.habitActions.create(name: "Read", icon: nil, color: nil, type: Habit.companion.TYPE_REAL, goal: 20, step: 5, unit: "pages", repeatRule: "RRULE:FREQ=DAILY")
        let index = try await core.loadIndex()
        let s = WidgetFeed.make(core: core, index: index)

        XCTAssertEqual(s.day, Int(core.todayStamp()))
        XCTAssertEqual(s.days.count, 8)
        XCTAssertEqual(s.days.first?.stamp, s.day)
        XCTAssertEqual(s.overdue.map(\.title), ["Book the train"])
        XCTAssertEqual(s.overdue.first?.day, DayStamp.of(Calendar.current.date(byAdding: .day, value: -2, to: .now)!))
        XCTAssertEqual(s.days[0].anyTime.map(\.title), ["Fix the bike light"])
        XCTAssertEqual(s.days[0].anyTime.first?.priority, 5)
        XCTAssertNotNil(s.days[0].anyTime.first?.was)
        XCTAssertEqual(s.days[1].timed.first?.title, "Call Grandpa")
        XCTAssertEqual(s.days[1].timed.first?.color, "#5F8FE0")
        XCTAssertEqual(s.habits.first?.share, 0, "an amount opens the app")
        XCTAssertEqual(s.habits.first?.days.count, 8)
        XCTAssertEqual(s.lists.first { $0.name == "Home" }?.lines.map(\.title), ["Fix the bike light", "Call Grandpa", "Sort the photos"])
        // The colours a widget has before the app writes any are the default looks'.
        if [AppTheme.lightKey, AppTheme.darkKey].allSatisfy({ UserDefaults.standard.string(forKey: $0) == nil }) {
            XCTAssertEqual(s.light, .light)
            XCTAssertEqual(s.dark, .dark)
        }

        // The file as the widget reads it.
        XCTAssertEqual(WidgetSnapshot.decode(try JSONEncoder().encode(s)), s)
        XCTAssertNil(WidgetSnapshot.decode(Data(#"{"today":[],"countdowns":[]}"#.utf8)), "written by the version before")
    }
}
