import SwiftUI
import XCTest
@testable import ZenTask
@preconcurrency import ZenTaskShared

/// The menu bar panel: what it lists, the day's line with its free hours, the words, the settings and its height.
final class MenuBarDayTests: XCTestCase {
    /// Minutes after midnight as millis of a made-up day.
    private func at(_ hour: Int, _ minute: Int = 0) -> Int64 { Int64(hour * 60 + minute) * 60_000 }
    private func task(_ id: String, _ start: Int64? = nil, minutes: Int = 30) -> MenuBarLine {
        MenuBarLine(id: id, title: id, start: start, end: start.map { $0 + Int64(minutes) * 60_000 })
    }
    private func event(_ id: String, _ start: Int64, _ end: Int64) -> MenuBarLine { MenuBarLine(id: id, title: id, start: start, end: end, isTask: false) }
    private func finished(_ id: String, _ start: Int64) -> MenuBarLine { MenuBarLine(id: id, title: id, start: start, end: start, done: true) }

    /// The approved board: 10:05, six left, two done.
    private var board: MenuBarDay {
        MenuBarDay(overdue: [task("internet")], timed: [task("washer", at(10, 30)), task("shirts", at(14)), task("cake", at(18, 30))],
                   anyTime: [task("cards"), task("desk")], finished: [finished("plants", at(8))], done: 2)
    }

    private func words(_ pieces: [MenuBarDay.Piece]) -> [String] {
        pieces.map {
            switch $0 {
            case .line(let l, let over): over ? l.id + "*" : l.id
            case .now: "|"
            case .free(let m, _): MenuBarWords.free(m)
            }
        }
    }

    func testCountsAndProgress() {
        XCTAssertEqual(board.left, 6)
        XCTAssertEqual(board.total, 8)
        XCTAssertEqual(board.share, 0.25)
        XCTAssertFalse(board.isClear)
        let clear = MenuBarDay(done: 8)
        XCTAssertTrue(clear.isClear)
        XCTAssertEqual(clear.share, 1)
        XCTAssertEqual(MenuBarDay().share, 0, "a day with nothing in it isn't done")
    }

    func testGroupsAreOverdueTodayAnyTime() {
        let list = board.list(max: 60)
        XCTAssertEqual(list.sections.map(\.group), [.overdue, .today, .anyTime])
        XCTAssertEqual(list.sections.map { $0.lines.map(\.id) }, [["internet"], ["washer", "shirts", "cake"], ["cards", "desk"]])
        XCTAssertEqual([list.folded, list.rest], [0, 0])
        XCTAssertEqual(MenuBarDay(anyTime: [task("a")]).list(max: 60).sections.map(\.group), [.anyTime], "no caption without rows")
    }

    func testTooManyRowsSayHowManyMore() {
        let list = board.list(max: 3)
        XCTAssertEqual(list.sections.map { $0.lines.map(\.id) }, [["internet"], ["washer", "shirts"]])
        XCTAssertEqual(list.rest, 3)
    }

    /// Twelve overdue tasks used to push today out of sight.
    func testManyOverdueTasksFoldSoTodayStaysInSight() {
        var day = board
        day.overdue = (1...12).map { task("late \($0)") }
        let list = day.list(max: 60)
        XCTAssertEqual(list.sections[0].lines.map(\.id), ["late 1", "late 2", "late 3"])
        XCTAssertEqual(list.sections[1].lines.first?.id, "washer")
        XCTAssertEqual([list.folded, list.rest], [9, 0])
        let all = day.list(max: 60, allOverdue: true)
        XCTAssertEqual(all.sections[0].lines.count, 12)
        XCTAssertEqual([all.folded, all.rest], [0, 0])
        // Everything fits, or the row would only stand for one task: nothing to fold.
        XCTAssertEqual(MenuBarDay(overdue: (1...6).map { task("\($0)") }).list(max: 60).folded, 0)
        XCTAssertEqual(MenuBarDay(overdue: (1...4).map { task("\($0)") }, anyTime: (5...12).map { task("\($0)") }).list(max: 60).folded, 0)
    }

    func testTheNextTask() {
        XCTAssertEqual(board.next(at: at(10, 5))?.id, "washer")
        XCTAssertEqual(board.next(at: at(10, 30))?.id, "shirts", "it has begun")
        XCTAssertNil(board.next(at: at(20)))
        var day = board
        day.events = [event("standup", at(10, 15), at(10, 25))]
        XCTAssertEqual(day.next(at: at(10, 5))?.id, "washer", "the list has only tasks")
        XCTAssertEqual(day.next(at: at(10, 5), events: true)?.id, "standup")
        XCTAssertTrue(board.isLate(task("x", at(9)), at: at(10, 5)))
        XCTAssertFalse(board.isLate(task("x", at(10)), at: at(10, 5)), "still going on")
        XCTAssertFalse(board.isLate(task("x"), at: at(10, 5)))
    }

    func testTheDayAsALine() {
        XCTAssertEqual(words(board.pieces(at: at(10, 5))), ["plants*", "|", "washer", "3 h free", "shirts", "4 h free", "cake"])
        // Free time after now starts now, or when what is on ends.
        XCTAssertEqual(words(board.pieces(at: at(11, 30))), ["plants*", "washer*", "|", "2 h 30 min free", "shirts", "4 h free", "cake"])
        XCTAssertEqual(words(board.pieces(at: at(14, 10))).suffix(3), ["|", "4 h free", "cake"])
        XCTAssertEqual(words(board.pieces(at: at(20))), ["plants*", "washer*", "shirts*", "cake*", "|"], "open tasks stay, however late")
    }

    /// Ten late tasks used to stand above the now line, so the panel opened on the morning.
    @MainActor
    func testALongDayOpensAtNow() {
        XCTAssertNil(MenuBarTimeline.start(board.pieces(at: at(10, 5))), "one row before now: from the top")
        XCTAssertEqual(MenuBarTimeline.start(board.pieces(at: at(20))), "shirts")
        XCTAssertNil(MenuBarTimeline.start([]))
    }

    func testMeetingsArentFreeTime() {
        var day = board
        day.events = [event("review", at(11), at(13, 30)), event("breakfast", at(7), at(7, 30))]
        XCTAssertEqual(words(day.pieces(at: at(10, 5))), ["breakfast*", "plants*", "|", "washer", "review", "shirts", "4 h free", "cake"])
        // One long meeting over a short one: free only after the long one.
        day = MenuBarDay(timed: [task("late", at(18))], events: [event("long", at(11), at(16)), event("short", at(12), at(12, 30))])
        XCTAssertEqual(words(day.pieces(at: at(10, 30))), ["|", "long", "short", "2 h free", "late"])
    }

    func testOnlyTheLastTwoFinishedThingsAndNoneFromLater() {
        var day = board
        day.finished = [finished("a", at(6)), finished("b", at(7)), finished("c", at(8)), finished("early", at(16))]
        XCTAssertEqual(words(day.pieces(at: at(10, 5))), ["b*", "c*", "|", "washer", "3 h free", "shirts", "4 h free", "cake"])
    }

    func testNoLineWhenNothingOnItIsLeft() {
        XCTAssertEqual(MenuBarDay(anyTime: [task("desk")], finished: [finished("a", at(8))], done: 1).pieces(at: at(10)), [])
        XCTAssertEqual(MenuBarDay(events: [event("over", at(8), at(9))]).pieces(at: at(10)), [])
        XCTAssertEqual(words(MenuBarDay(events: [event("on", at(9), at(11))]).pieces(at: at(10))), ["on", "|"])
    }

    func testWords() {
        XCTAssertEqual(MenuBarWords.length(45), "45 min")
        XCTAssertEqual(MenuBarWords.length(180), "3 h")
        XCTAssertEqual(MenuBarWords.length(235), "3 h 55 min")
        XCTAssertEqual(MenuBarWords.until(at(10, 30), now: at(10, 5)), "in 25 min")
        XCTAssertEqual(MenuBarWords.until(at(10, 30), now: at(10, 5) + 40_000), "in 25 min", "counts from the minute the clock shows")
        XCTAssertEqual(MenuBarWords.until(at(10, 30), now: at(10, 29) + 59_000), "in 1 min")
        let time: (Int64) -> String = { "\($0 / 3_600_000):00" }
        XCTAssertEqual(MenuBarWords.pill(at(14), now: at(13, 1), time: time), "in 59 min")
        XCTAssertEqual(MenuBarWords.pill(at(14), now: at(13), time: time), "14:00")
    }
}

@MainActor
final class MenuBarPanelTests: XCTestCase {
    private func model(_ add: (ZenTaskCore, Int64) -> Void) async -> (TasksModel, Int64) {
        let core = ZenTaskCore.companion.open(dbPath: nil)
        let midnight = Int64(Calendar.current.startOfDay(for: .now).timeIntervalSince1970 * 1000)
        add(core, midnight)
        let tasks = TasksModel(core: core)
        await tasks.reload()
        return (tasks, midnight)
    }

    private func create(_ core: ZenTaskCore, _ title: String, _ due: Int64, allDay: Bool) -> ZTask {
        core.actions.create(title: title, filter: nil, projectId: nil, priority: 0, tags: [], due: KotlinLong(value: due), allDay: allDay)
    }

    func testTheDayComesFromTodaysBoard() async throws {
        let hour: Int64 = 3_600_000
        let (tasks, midnight) = await model { core, midnight in
            _ = self.create(core, "overdue", midnight - 48 * hour, allDay: true)
            _ = self.create(core, "timed", midnight + 14 * hour, allDay: false)
            _ = self.create(core, "any time", midnight, allDay: true)
            _ = self.create(core, "tomorrow", midnight + 24 * hour, allDay: true)
            core.actions.complete(id: self.create(core, "done at eight", midnight + 8 * hour, allDay: false).id)
            core.actions.complete(id: self.create(core, "done", midnight, allDay: true).id)
        }
        let day = MenuBarDay(try XCTUnwrap(tasks.today), length: 30)
        XCTAssertEqual(day.overdue.map(\.title), ["overdue"])
        XCTAssertEqual(day.timed.map(\.title), ["timed"])
        XCTAssertEqual(day.timed.first?.end, midnight + 14 * hour + 1_800_000, "a task without a length gets the usual one")
        XCTAssertEqual(day.anyTime.map(\.title), ["any time"])
        XCTAssertEqual(day.finished.map(\.title), ["done at eight"])
        XCTAssertEqual([day.left, day.done, day.total], [3, 2, 5])
    }

    func testAddsToTodayWithTheQuickAddWords() async {
        let (tasks, _) = await model { _, _ in }
        XCTAssertFalse(tasks.addToday("   "))
        XCTAssertTrue(tasks.addToday("Call the plumber !high"))
        await tasks.reload()
        let task = tasks.today?.anyTime.first?.task
        XCTAssertEqual(task?.title, "Call the plumber")
        XCTAssertEqual(task?.priority, 5)
        XCTAssertNil(tasks.selection, "the main window's selection is left alone")
    }

    /// The old panel always took its full height, so two tasks left half of it empty.
    func testThePanelIsAsHighAsWhatIsInItUpToALimit() async {
        func height(_ count: Int, _ layout: MenuBarLayout) async -> CGFloat {
            let (tasks, _) = await model { core, midnight in
                for i in 0..<count { _ = self.create(core, "task \(i)", midnight + Int64(i % 24) * 3_600_000, allDay: false) }
            }
            UserDefaults.standard.set(layout.rawValue, forKey: Theme.MenuBar.layoutKey)
            let view = MenuBarPanel().environment(tasks).environment(HabitsModel(core: tasks.core)).environment(MenuBarClock()).modifier(Themed())
            return NSHostingView(rootView: view).fittingSize.height
        }
        let kept = UserDefaults.standard.object(forKey: Theme.MenuBar.layoutKey)
        defer { UserDefaults.standard.set(kept, forKey: Theme.MenuBar.layoutKey) }
        for layout in MenuBarLayout.allCases {
            let one = await height(1, layout), two = await height(2, layout), thirty = await height(30, layout), sixty = await height(60, layout)
            XCTAssertGreaterThan(two, one, "\(layout)")
            XCTAssertLessThan(two - one, 120, "\(layout)")
            XCTAssertLessThan(two, 340, "\(layout)")
            XCTAssertEqual(thirty, sixty, "\(layout)")
            XCTAssertLessThan(thirty, 560, "\(layout)")
        }
    }

    func testIconsAndStoredChoices() {
        XCTAssertEqual(MenuBarIcon.allCases.map(\.rawValue), ["colour", "filled", "outline"], "stored: add, never rename")
        XCTAssertEqual(MenuBarLayout.allCases.map(\.rawValue), ["list", "timeline"])
        let defaults = UserDefaults(suiteName: "zt.menubar.test")!
        defer { defaults.removePersistentDomain(forName: "zt.menubar.test") }
        XCTAssertEqual(MenuBarIcon.stored(defaults), .colour)
        defaults.set("filled", forKey: Theme.MenuBar.iconKey)
        XCTAssertEqual(MenuBarIcon.stored(defaults), .filled)
        defaults.set("something newer", forKey: Theme.MenuBar.iconKey)
        XCTAssertEqual(MenuBarIcon.stored(defaults), .colour)
        XCTAssertFalse(MenuBarIcon.colour.image.isTemplate, "keeps its own colours on every menu bar")
        XCTAssertTrue(MenuBarIcon.filled.image.isTemplate)
        XCTAssertTrue(MenuBarIcon.outline.image.isTemplate)
        XCTAssertEqual(MenuBarIcon.colour.image.size, NSSize(width: 18, height: 18))
    }
}
