import SwiftUI
import WidgetKit

/// The desktop widgets for the design check, laid out like the boards of the canvas (row "macOS"), with made-up data.
@MainActor
enum WidgetShots {
    private struct Placed: Identifiable {
        let id = UUID()
        let x: CGFloat, y: CGFloat
        let family: WidgetFamily
        let view: AnyView
        var size: CGSize {
            switch family {
            case .systemSmall: CGSize(width: 164, height: 164)
            case .systemMedium: CGSize(width: 344, height: 164)
            case .systemLarge: CGSize(width: 344, height: 344)
            default: CGSize(width: 704, height: 344)
            }
        }
    }

    /// `both` of `Snapshots`: a view, its size and its file name, drawn in light and dark.
    static func render(_ both: (AnyView, CGSize, String) -> Void) {
        let words = WidgetWords(calendar: .current, locale: Locale(identifier: "en_GB"))
        let sample = WidgetSample(stamp: 20_261_230)
        let s = sample.snapshot
        let now = sample.date

        func today(_ s: WidgetSnapshot, _ at: Date, _ f: WidgetFamily, list: WidgetList = .today, _ mode: WidgetRenderingMode = .fullColor) -> AnyView {
            AnyView(TodayWidgetView(snapshot: s, day: WidgetDay(s, at: at), family: f, list: list, words: words, pretend: mode))
        }
        func next(_ s: WidgetSnapshot, _ at: Date, _ f: WidgetFamily, _ mode: WidgetRenderingMode = .fullColor) -> AnyView {
            AnyView(NowWidgetView(snapshot: s, day: WidgetDay(s, at: at), family: f, words: words, pretend: mode))
        }
        func board(_ name: String, width w: CGFloat = 784, height h: CGFloat = 424, mono: Bool = false, _ items: [Placed]) {
            both(AnyView(ZStack(alignment: .topLeading) {
                Rectangle().fill(mono ? Color(widgetHex: "#6C8088") : Color(nsColor: .underPageBackgroundColor))
                ForEach(items) { p in
                    p.view.frame(width: p.size.width, height: p.size.height)
                        .background(mono ? Color(widgetHex: "#262E34").opacity(0.58) : .clear)
                        .clipShape(RoundedRectangle(cornerRadius: WidgetSize.radius, style: .continuous))
                        .offset(x: p.x, y: p.y)
                }
            }.frame(width: w, height: h)), CGSize(width: w, height: h), "widget-" + name)
        }

        board("day", [.init(x: 40, y: 40, family: .systemExtraLarge, view: today(s, now, .systemExtraLarge))])
        board("day-mono", mono: true, [.init(x: 40, y: 40, family: .systemExtraLarge, view: today(s, now, .systemExtraLarge, .vibrant))])
        board("now", [.init(x: 40, y: 40, family: .systemExtraLarge, view: next(s, now, .systemExtraLarge))])
        board("now-mono", mono: true, [.init(x: 40, y: 40, family: .systemExtraLarge, view: next(s, now, .systemExtraLarge, .vibrant))])
        for (suffix, mode) in [("", WidgetRenderingMode.fullColor), ("-mono", .vibrant)] {
            let day = WidgetDay(s, at: now), mono = mode != .fullColor
            board("now-sizes" + suffix, mono: mono, [
                .init(x: 40, y: 40, family: .systemLarge, view: next(s, now, .systemLarge, mode)),
                .init(x: 400, y: 40, family: .systemMedium, view: next(s, now, .systemMedium, mode)),
                .init(x: 400, y: 220, family: .systemSmall, view: next(s, now, .systemSmall, mode)),
            ])
            board("today" + suffix, mono: mono, [
                .init(x: 40, y: 40, family: .systemLarge, view: today(s, now, .systemLarge, mode)),
                .init(x: 400, y: 40, family: .systemMedium, view: today(s, now, .systemMedium, mode)),
                .init(x: 400, y: 220, family: .systemSmall, view: today(s, now, .systemSmall, mode)),
            ])
            board("habits" + suffix, mono: mono, [
                .init(x: 40, y: 40, family: .systemLarge, view: AnyView(HabitsWidgetView(snapshot: s, day: day, family: .systemLarge, pretend: mode))),
                .init(x: 400, y: 40, family: .systemMedium, view: AnyView(HabitsWidgetView(snapshot: s, day: day, family: .systemMedium, pretend: mode))),
                .init(x: 400, y: 220, family: .systemSmall, view: AnyView(HabitRingWidgetView(snapshot: s, day: day, pretend: mode))),
                .init(x: 580, y: 220, family: .systemSmall, view: AnyView(QuitWidgetView(snapshot: s, day: day, chosen: nil, pretend: mode))),
            ])
            var week = s
            week.days[0].anyTime += (1...2).map { sample.task("Task \($0)") }
            board("week" + suffix, mono: mono, [
                .init(x: 40, y: 40, family: .systemLarge, view: today(week, now, .systemLarge, list: .week, mode)),
                .init(x: 400, y: 40, family: .systemMedium, view: AnyView(CountdownWidgetView(snapshot: s, day: day, family: .systemMedium, chosen: nil, words: words, pretend: mode))),
                .init(x: 400, y: 220, family: .systemSmall, view: AnyView(CountdownWidgetView(snapshot: s, day: day, family: .systemSmall, chosen: nil, words: words, pretend: mode))),
                .init(x: 580, y: 220, family: .systemSmall, view: today(s, now, .systemSmall, list: .list("home"), mode)),
            ])
        }

        // Subscriptions: the next one and the three after what is late; paid a moment ago, without a drawing, before a currency, none.
        func subs(_ s: WidgetSnapshot, _ f: WidgetFamily, _ mode: WidgetRenderingMode = .fullColor) -> AnyView {
            AnyView(SubsWidgetView(snapshot: s, day: WidgetDay(s, at: now), family: f, pretend: mode))
        }
        var paid = s, letters = s, unpicked = s, none = s
        paid.subs?[0].rows[0].paid = true
        letters.subs?[0].next = sample.sub("The Mountain Goat Film Club", nil, "amber", away: 1)
        letters.subs?[0].rows = [sample.sub("The Mountain Goat Film Club, family", nil, "violet", away: -12, byHand: true), sample.sub("Notion", nil, "amber", away: 0), sample.sub("Gym", nil, "pink", away: 16, byHand: true)]
        letters.subs?[0].needs = 1
        unpicked.subs = [.init(stamp: sample.stamp, ready: false)]
        none.subs = [.init(stamp: sample.stamp)]
        for (suffix, mode) in [("", WidgetRenderingMode.fullColor), ("-mono", .vibrant)] {
            board("subs" + suffix, width: 624, height: 244, mono: mode != .fullColor, [
                .init(x: 40, y: 40, family: .systemSmall, view: subs(s, .systemSmall, mode)), .init(x: 236, y: 40, family: .systemMedium, view: subs(s, .systemMedium, mode)),
            ])
        }
        board("subs-more", width: 624, height: 804, [
            .init(x: 40, y: 40, family: .systemSmall, view: subs(letters, .systemSmall)), .init(x: 236, y: 40, family: .systemMedium, view: subs(letters, .systemMedium)),
            .init(x: 40, y: 228, family: .systemSmall, view: subs(unpicked, .systemSmall)), .init(x: 236, y: 228, family: .systemMedium, view: subs(unpicked, .systemMedium)),
            .init(x: 40, y: 416, family: .systemSmall, view: subs(none, .systemSmall)), .init(x: 236, y: 416, family: .systemMedium, view: subs(none, .systemMedium)),
            .init(x: 236, y: 604, family: .systemMedium, view: subs(paid, .systemMedium)),
        ])

        // MARK: Other days

        func state(_ name: String, _ s: WidgetSnapshot, _ at: Date) {
            board("state-" + name, width: 1528, height: 784, [
                .init(x: 40, y: 40, family: .systemExtraLarge, view: today(s, at, .systemExtraLarge)),
                .init(x: 40, y: 400, family: .systemExtraLarge, view: next(s, at, .systemExtraLarge)),
                .init(x: 784, y: 40, family: .systemLarge, view: today(s, at, .systemLarge)),
                .init(x: 1144, y: 40, family: .systemMedium, view: today(s, at, .systemMedium)),
                .init(x: 1144, y: 220, family: .systemSmall, view: today(s, at, .systemSmall)),
                .init(x: 784, y: 400, family: .systemLarge, view: next(s, at, .systemLarge)),
                .init(x: 1144, y: 400, family: .systemMedium, view: next(s, at, .systemMedium)),
                .init(x: 1144, y: 580, family: .systemSmall, view: next(s, at, .systemSmall)),
                .init(x: 1324, y: 580, family: .systemSmall, view: today(s, at, .systemSmall, list: .week)),
            ])
        }
        var empty = s
        empty.overdue = []
        empty.days[0].timed = []
        empty.days[0].anyTime = []
        empty.habits = s.habits.map { var h = $0; h.done = ["water", "stretch", "walk", "plants"].contains($0.id); return h }
        state("empty", empty, now)

        var free = s
        free.days[0].timed.removeAll { $0.title == "Pick up the framed photos" }
        state("free", free, sample.at(0, 12, 15))

        var night = s
        night.overdue = []
        night.days[0].anyTime = []
        night.days[0].timed.removeAll(where: \.isTask)
        night.doneToday = 7
        state("late", night, sample.at(0, 22, 40))

        var many = s
        many.overdue = (1...9).map { sample.late(["Book the train to Đà Lạt", "Pay the water bill"][($0 - 1) % 2], 5, days: $0 + 1) }
        state("overdue", many, now)

        var busy = s
        busy.days[0].timed += [sample.event("Dentist", WidgetSample.blue, 10, until: 11, 30), sample.event("Call the plumber", WidgetSample.green, 10, until: 11), sample.task("Post the letter", 5, at: 10, 30)]
        busy.days[0].timed.sort { ($0.start ?? 0) < ($1.start ?? 0) }
        busy.days[0].allDay = [.init(id: "h", title: "School holiday", isTask: false, color: WidgetSample.pink)]
        state("busy", busy, now)

        var viet = s
        viet.overdue = [sample.late("Đặt vé tàu đi Đà Lạt cho cả nhà trước khi hết chỗ", 5, days: 2)]
        viet.days[0].anyTime = [sample.task("Sửa đèn xe đạp và bơm lại hai bánh trước chuyến đi", 3), sample.task("Mua phim cho máy ảnh, loại ISO 400", 1), sample.task("Gia hạn hộ chiếu, nhớ mang theo ảnh thẻ nền trắng")]
        viet.days[0].timed = [
            sample.event("Học đàn guitar, ôn lại bài tuần trước với cả nhóm", WidgetSample.violet, 10, until: 11),
            sample.task("Lấy mấy khung ảnh đã đặt ở tiệm gần nhà", 3, at: 11, 30, color: WidgetSample.amber),
            sample.event("Ăn trưa với bà ngoại và mấy đứa em họ", WidgetSample.pink, 13, until: 14, 30),
            sample.task("Thay chậu cho cây trầu bà ngoài ban công", at: 15, until: 16, color: WidgetSample.green),
            sample.task("Trả sách thư viện", 1, at: 17, color: WidgetSample.blue),
            sample.event("Đêm phim cuối năm", WidgetSample.violet, 19, until: 21),
        ]
        for (i, name) in ["Uống đủ nước", "Giãn cơ buổi sáng", "Đi bộ sau bữa trưa", "Đọc 20 trang sách", "Tưới cây ban công", "Đi ngủ trước 23:00"].enumerated() { viet.habits[i].name = name }
        state("viet", viet, now)

        let day = WidgetDay(viet, at: now)
        var ticked = s
        ticked.lists.append(.init(id: "empty", name: "Garden", lines: []))
        ticked.days[0].anyTime[0].ticked = true
        board("more", [
            .init(x: 40, y: 40, family: .systemLarge, view: AnyView(HabitsWidgetView(snapshot: viet, day: day, family: .systemLarge, pretend: .fullColor))),
            .init(x: 400, y: 40, family: .systemMedium, view: AnyView(HabitsWidgetView(snapshot: viet, day: day, family: .systemMedium, pretend: .fullColor))),
            .init(x: 400, y: 220, family: .systemSmall, view: today(ticked, now, .systemSmall, list: .list("empty"))),
            .init(x: 580, y: 220, family: .systemSmall, view: AnyView(WidgetShell(snapshot: s, pretend: .fullColor) { _ in WidgetOpenApp() })),
        ])
        board("ticked", [.init(x: 40, y: 40, family: .systemExtraLarge, view: today(ticked, now, .systemExtraLarge))])
    }
}
