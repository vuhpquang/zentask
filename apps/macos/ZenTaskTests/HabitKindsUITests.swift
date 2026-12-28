import XCTest
@testable import ZenTask
@preconcurrency import ZenTaskShared

/// Kinds, stacks, reminder rules and scripts as the Mac uses them (the rules themselves are tested in shared).
@MainActor
final class HabitKindsUITests: XCTestCase {
    private func model() -> HabitsModel { HabitsModel(core: ZenTaskCore.companion.open(dbPath: nil)) }

    private func saved(_ m: HabitsModel, _ name: String) async throws -> HabitRow {
        await m.reload()
        return try XCTUnwrap(m.rows.first { $0.habit.name == name })
    }

    // MARK: Editor

    func testEveryPresetMakesAValidHabitOfItsKind() async throws {
        for kind in HabitKind.allCases {
            let presets = HabitPreset.all(kind)
            XCTAssertEqual(presets.count, 6, kind.title)
            for preset in presets {
                XCTAssertNotNil(DrawnArt.habit(preset.iconId), preset.iconId)
                let m = model()
                let draft = preset.draft(kind, home: nil, part: nil)
                XCTAssertTrue(draft.isValid, preset.name)
                m.save(draft, original: nil)
                let row = try await saved(m, preset.name)
                XCTAssertEqual(row.kind, kind)
                XCTAssertEqual(row.habit.iconId, preset.iconId)
                let back = HabitDraft(habit: row.habit)
                XCTAssertEqual(back.frequency, draft.frequency, preset.name)
                XCTAssertEqual(back.goal, draft.goal)
                XCTAssertEqual(back.rule, draft.rule, preset.name)
                XCTAssertEqual(back.after, draft.after)
            }
        }
    }

    func testChangingTheKindKeepsNameAndMakesTheRestFit() {
        var d = HabitDraft()
        d.name = "Phone"
        d.after = "moment:coffee"
        d.treat = true
        d.rule = .at("08:00")
        d.change(to: .quit)
        XCTAssertEqual(d.name, "Phone")
        XCTAssertEqual(d.askAt, "22:00", "a morning reminder isn't the evening question")
        XCTAssertNil(d.after)
        XCTAssertFalse(d.treat)
        d.askAt = "21:00"
        d.change(to: .limit)
        XCTAssertEqual(d.askAt, "21:00", "the time picked for the question stays")
        XCTAssertTrue(d.isNumber)
        d.askAt = nil
        XCTAssertTrue(d.rule.isEmpty)
    }

    func testAWeeklyHabitsFirstDayIsShownAsDays() {
        let m = model()
        let h = m.core.habitActions.create(name: "PMP", icon: nil, color: nil, type: "BOOLEAN", goal: 1, step: 1, unit: "", repeatRule: "RRULE:FREQ=WEEKLY;TT_TIMES=1")
        m.core.habitActions.setReminders(id: h.id, times: ["20:00"])
        m.core.habitActions.setRemindFrom(id: h.id, day: KotlinInt(value: 5))
        let habit = m.core.habits.habit(id: h.id)!
        let days = ReminderRule.editable(habit).cards.first?.first { $0.k == RuleKind.shared.DAYS }
        XCTAssertEqual(days?.v, ["5", "6", "7"])
        XCTAssertFalse(HabitDraft(habit: habit).ruleChanged, "opening the editor changes nothing")
    }

    func testAScriptNeedsACommandAndOnlyTypedOnesAreApproved() async throws {
        let approved = UserDefaults.standard.stringArray(forKey: "script.approved")
        defer { UserDefaults.standard.set(approved, forKey: "script.approved") }
        let m = model()
        var d = HabitDraft()
        d.name = "Bins"
        d.kind = .chore
        d.script = HabitScript(cmd: "", mode: "ask", checkIn: true, tellFail: true, stopAfter: 10)
        m.save(d, original: nil)
        var row = try await saved(m, "Bins")
        XCTAssertNil(row.habit.script, "no command, no script")

        d = HabitDraft(habit: row.habit)
        let cmd = "true # \(UUID().uuidString)"
        d.script = HabitScript(cmd: cmd, mode: "auto", checkIn: true, tellFail: true, stopAfter: 10)
        m.save(d, original: row.habit)
        XCTAssertTrue(ScriptRunner.shared.isApproved(row.habit.id, d.script!, automatic: true))
        XCTAssertFalse(ScriptRunner.shared.isApproved("another", d.script!), "approved for this habit only")

        // Another device changed the command: renaming the habit here doesn't approve it.
        row = try await saved(m, "Bins")
        let other = "true # \(UUID().uuidString)"
        var synced = HabitDraft(habit: row.habit)
        synced.script = HabitScript(cmd: other, mode: "auto", checkIn: true, tellFail: true, stopAfter: 10)
        m.core.habitActions.edit(original: row.habit, edited: synced.apply(to: row.habit))
        row = try await saved(m, "Bins")
        var renamed = HabitDraft(habit: row.habit)
        renamed.name = "Take the bins out"
        m.save(renamed, original: row.habit)
        XCTAssertFalse(ScriptRunner.shared.isApproved(row.habit.id, synced.script!))
        XCTAssertFalse(ScriptRunner.shared.runsHere(row.habit))
    }

    func testAScriptChangedElsewhereStillAsks() {
        let approved = UserDefaults.standard.stringArray(forKey: "script.approved")
        defer { UserDefaults.standard.set(approved, forKey: "script.approved") }
        let runner = ScriptRunner.shared, id = UUID().uuidString
        func script(_ cmd: String, _ mode: String) -> HabitScript { HabitScript(cmd: cmd, mode: mode, checkIn: true, tellFail: true, stopAfter: 10) }

        // Saved here without touching it: the editor only trimmed it.
        runner.approveEdited(id, script("true", "auto"), was: script("true \n", "auto"))
        XCTAssertFalse(runner.isApproved(id, script("true", "auto")))

        // Typed here to run on a click; another device makes it automatic.
        runner.approveEdited(id, script("true", "click"), was: nil)
        XCTAssertTrue(runner.isApproved(id, script("true", "click")))
        XCTAssertFalse(runner.isApproved(id, script("true", "auto"), automatic: true))
        runner.approveEdited(id, script("true", "auto"), was: script("true", "auto"))
        XCTAssertFalse(runner.isApproved(id, script("true", "auto"), automatic: true), "saving something else doesn't approve it")

        // Switched to automatic in this Mac's editor.
        runner.approveEdited(id, script("true", "auto"), was: script("true", "click"))
        XCTAssertTrue(runner.isApproved(id, script("true", "auto"), automatic: true))
    }

    func testWhatASyncedHabitCanShowAndWrite() {
        XCTAssertEqual(ScriptRunner.visible("echo a\u{202E}b\u{200B}\r\n\tc\u{A0}d é 🎮"), "echo a\\u{202E}b\\u{200B}\\u{D}\n\tc\\u{A0}d é 🎮")
        XCTAssertEqual(ScriptRunner.shortName("Epic\n\n\nnpm run safe"), "Epic npm run safe")
        XCTAssertEqual(ScriptRunner.shortName(String(repeating: "a", count: 200)).count, 60)
        XCTAssertEqual(ScriptRunner.logName("hb_1-A"), "hb_1-A.log")
        for id in ["../../x", "a/b", "", ".", "é", String(repeating: "a", count: 300)] {
            XCTAssertEqual(ScriptRunner.logName(id), ScriptRunner.hash(id) + ".log")
        }
    }

    // MARK: Check-ins

    func testQuitHabitsSlipAndLimitsCount() async throws {
        let m = model()
        var quit = HabitDraft()
        quit.name = "Scrolling"
        quit.kind = .quit
        m.save(quit, original: nil)
        var limit = HabitDraft()
        limit.name = "Games"
        limit.kind = .limit
        limit.isNumber = true
        limit.goal = 60
        limit.step = 45
        limit.unit = "min"
        m.save(limit, original: nil)
        var row = try await saved(m, "Scrolling")
        m.tap(row, stamp: row.todayStamp)
        row = try await saved(m, "Scrolling")
        XCTAssertTrue(row.slippedToday)
        XCTAssertEqual(HabitText.line(row).mood, .bad)
        m.tap(row, stamp: row.todayStamp)
        row = try await saved(m, "Scrolling")
        XCTAssertFalse(row.slippedToday, "a second click takes the slip back")

        var games = try await saved(m, "Games")
        m.tap(games, stamp: games.todayStamp)
        games = try await saved(m, "Games")
        XCTAssertFalse(games.isOver)
        XCTAssertEqual(HabitText.avoidNumber(games), "45")
        m.tap(games, stamp: games.todayStamp)
        games = try await saved(m, "Games")
        XCTAssertTrue(games.isOver, "90 of 60 min")
    }

    func testScheduleInsideASentence() {
        XCTAssertEqual(HabitText.inline("Every day"), "every day")
        XCTAssertEqual(HabitText.inline("Thu"), "Thu")
        XCTAssertEqual(HabitText.inline("Once a week"), "once a week")
    }

    // MARK: Drag

    func testDraggingACardPassesTheNextOneHalfwayAndMovesBetweenColumns() {
        let slots = ["morning": ["a", "b", "c"].map { StackSlot(id: $0, linked: false) }, "evening": [StackSlot(id: "d", linked: false)], "afternoon": []]
        func frame(_ i: Int) -> CGRect { CGRect(x: 0, y: CGFloat(i) * 70, width: 300, height: 62) }
        let frames = ["a": frame(0), "b": frame(1), "c": frame(2), "d": frame(0)]
        var drag = DayDrag(id: "a", home: "morning", start: frame(0), frames: frames, slots: slots)
        XCTAssertFalse(drag.moved)
        drag.move.height = 20
        XCTAssertEqual(drag.target(), 0)
        drag.move.height = 50
        XCTAssertEqual(drag.target(), 1, "more than half a card down")
        drag.move.height = 150
        XCTAssertEqual(drag.target(), 2)
        drag.index = 2
        XCTAssertTrue(drag.moved)
        XCTAssertEqual(drag.preview["morning"]?.map(\.id), ["b", "c", "a"])
        drag.part = "evening"
        drag.move.height = 60
        drag.index = drag.target()
        XCTAssertEqual(drag.preview["evening"]?.map(\.id), ["d", "a"])
        XCTAssertEqual(drag.preview["morning"]?.map(\.id), ["b", "c"])
    }

    // MARK: Scripts

    func testScriptOutputIsReadWithoutColours() throws {
        XCTAssertEqual(ScriptRunner.clean("\u{1B}[32mClaimed\u{1B}[0m 2 games"), "Claimed 2 games")
        let file = FileManager.default.temporaryDirectory.appendingPathComponent("zt-tail-\(UUID().uuidString).log")
        defer { try? FileManager.default.removeItem(at: file) }
        try (1...20).map { "line \($0)" }.joined(separator: "\n\n").write(to: file, atomically: true, encoding: .utf8)
        XCTAssertEqual(ScriptRunner.tail(of: file, lines: 2), "line 19\nline 20")
        XCTAssertNotEqual(ScriptRunner.hash("npm run a"), ScriptRunner.hash("npm run b"))
    }

    func testTestingACommandTellsIfItWorked() async {
        let good = await ScriptRunner.shared.test("echo hello", minutes: 1)
        XCTAssertTrue(good.worked)
        let bad = await ScriptRunner.shared.test("echo no games; exit 3", minutes: 1)
        XCTAssertFalse(bad.worked)
        XCTAssertTrue(bad.tail.contains("no games"))
    }

    func testStoppingAScriptStopsWhatItStartedAndNothingElse() async throws {
        func sleeper(_ cmd: String) throws -> Process {
            let p = Process()
            p.executableURL = URL(fileURLWithPath: "/bin/sh")
            p.arguments = ["-c", cmd]
            try p.run()
            return p
        }
        let script = try sleeper("sleep 60 & sleep 60 & wait"), bystander = try sleeper("sleep 60 & wait")
        defer { ProcessTree.stop(bystander.processIdentifier) }
        try await _Concurrency.Task.sleep(for: .milliseconds(300))
        let tree = ProcessTree.pids(script.processIdentifier)
        XCTAssertEqual(tree.count, 3, "the shell and its two children")
        ProcessTree.stop(script.processIdentifier)
        try await _Concurrency.Task.sleep(for: .milliseconds(500))
        XCTAssertFalse(script.isRunning)
        for pid in tree.dropFirst() { XCTAssertNotEqual(kill(pid, 0), 0, "\(pid) still runs") }
        XCTAssertTrue(bystander.isRunning)
        XCTAssertEqual(ProcessTree.pids(bystander.processIdentifier).count, 2)
        XCTAssertTrue(ProcessTree.pids(0).isEmpty)
    }
}
