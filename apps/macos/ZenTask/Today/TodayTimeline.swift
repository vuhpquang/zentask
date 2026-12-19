import SwiftUI
@preconcurrency import ZenTaskShared

/// Today's hours as a column (wide windows, between Today's content and the right column): events and timed tasks
/// as blocks, the now line, and drop targets: a task dragged from Any time / Overdue lands on that time (15-min steps).
struct TodayTimeline: View {
    @Environment(TasksModel.self) private var tasks
    @Environment(\.self) private var env
    @State private var dropMinute: Int?

    private let hour = Theme.Timeline.hourHeight

    var body: some View {
        let board = tasks.today
        let items = board?.schedule ?? []
        let first = firstHour(items)
        VStack(alignment: .leading, spacing: 0) {
            CardCaption(text: "Timeline") {
                Text(Date.now.formatted(.dateTime.weekday(.abbreviated).day())).font(.caption).foregroundStyle(Palette.secondaryText)
            }
            .padding(.horizontal, Theme.Space.l)
            .padding(.top, Theme.Space.xl + Theme.Space.xs)
            .padding(.bottom, Theme.Space.s)
            if let allDay = board?.allDay, !allDay.isEmpty {
                VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                    ForEach(allDay, id: \.id) { e in
                        Block(title: e.title, time: "All day", color: Color(hex: e.color) ?? .themeAccent, task: nil, compact: true)
                            .frame(height: Theme.Timeline.allDayHeight)
                    }
                }
                .padding(.horizontal, Theme.Space.l)
                .padding(.bottom, Theme.Space.s)
            }
            ScrollViewReader { proxy in
                ScrollView {
                    ZStack(alignment: .topLeading) {
                        grid(first)
                        ForEach(placed(items, first), id: \.item.id) { p in
                            let item = p.item
                            Block(title: item.title, time: Clock.time(item.start), color: color(item), task: item.row?.task, compact: p.height < Theme.Timeline.compact)
                                .frame(width: p.width, height: p.height)
                                .offset(x: Theme.Timeline.gutter + p.x, y: p.y)
                                .onTapGesture { if let t = item.row?.task { tasks.todaySelection = t.id } }
                        }
                        if let m = dropMinute {
                            RoundedRectangle(cornerRadius: Theme.Calendar.eventRadius, style: .continuous)
                                .strokeBorder(.tint, style: StrokeStyle(lineWidth: Theme.Habits.ring, dash: [4, 3]))
                                .frame(height: hour / 2)
                                .padding(.leading, Theme.Timeline.gutter)
                                .offset(y: y(minute: m, first: first))
                                .overlay(alignment: .topLeading) {
                                    Text(String(format: "%02d:%02d", m / 60, m % 60)).font(.caption.weight(.semibold)).foregroundStyle(.tint)
                                        .padding(.leading, Theme.Timeline.gutter + Theme.Space.s).offset(y: y(minute: m, first: first) + Theme.Space.xxs)
                                }
                        }
                        nowLine(first)
                    }
                    .frame(maxWidth: .infinity, minHeight: CGFloat(24 - first) * hour, alignment: .topLeading)
                    .padding(.horizontal, Theme.Space.l)
                    .padding(.bottom, Theme.Space.xl)
                    .contentShape(Rectangle())
                    .onDrop(of: [.plainText], delegate: TimelineDrop(minuteAt: { minute(at: $0, first: first) }, dropMinute: $dropMinute) { id, m in
                        guard tasks.index?.task(id: id) != nil else { return }
                        schedule(id, minute: m)
                    })
                }
                .onAppear {
                    let h = max(first, Calendar.current.component(.hour, from: .now) - 1)
                    proxy.scrollTo("h\(h)", anchor: .top)
                }
            }
        }
        .background(.background.opacity(Theme.Timeline.wash))
    }

    // MARK: Layout

    private struct Placed {
        let item: ScheduleItem
        let x: CGFloat
        let y: CGFloat
        let width: CGFloat
        let height: CGFloat
    }

    /// Blocks side by side where they overlap (greedy columns per cluster).
    private func placed(_ items: [ScheduleItem], _ first: Int) -> [Placed] {
        let width = Theme.Timeline.width - Theme.Timeline.gutter - Theme.Space.l * 2
        let sorted = items.sorted { $0.start < $1.start }
        var out: [Placed] = []
        var cluster: [(ScheduleItem, Int)] = []
        var columnsEnd: [Int64] = []
        var clusterEnd: Int64 = 0
        func flush() {
            let n = max(1, columnsEnd.count)
            for (item, col) in cluster {
                let top = y(ms: item.start, first: first)
                let end = max(item.end, item.start + Int64(Theme.Calendar.taskMinutes) * 60_000)
                let h = max(Theme.Calendar.minBlock, y(ms: end, first: first) - top - Theme.Calendar.blockGap)
                out.append(Placed(item: item, x: CGFloat(col) * width / CGFloat(n), y: top, width: width / CGFloat(n) - Theme.Calendar.blockGap, height: h))
            }
            cluster = []; columnsEnd = []
        }
        for item in sorted {
            let end = max(item.end, item.start + Int64(Theme.Calendar.taskMinutes) * 60_000)
            if !cluster.isEmpty && item.start >= clusterEnd { flush() }
            if let free = columnsEnd.firstIndex(where: { $0 <= item.start }) {
                columnsEnd[free] = end
                cluster.append((item, free))
            } else {
                columnsEnd.append(end)
                cluster.append((item, columnsEnd.count - 1))
            }
            clusterEnd = max(clusterEnd, end)
        }
        flush()
        return out
    }

    private func firstHour(_ items: [ScheduleItem]) -> Int {
        let start = Calendar.current.startOfDay(for: .now)
        let earliest = items.map { Date(timeIntervalSince1970: Double($0.start) / 1000) }.filter { $0 >= start }.min()
        return min(Theme.Timeline.firstHour, earliest.map { Calendar.current.component(.hour, from: $0) } ?? Theme.Timeline.firstHour)
    }

    private func y(ms: Int64, first: Int) -> CGFloat {
        let start = Calendar.current.startOfDay(for: .now).timeIntervalSince1970
        let minutes = (Double(ms) / 1000 - start) / 60
        return y(minute: Int(max(0, minutes)), first: first)
    }

    private func y(minute: Int, first: Int) -> CGFloat { CGFloat(minute - first * 60) / 60 * hour }

    private func minute(at y: CGFloat, first: Int) -> Int {
        let m = Int(y / hour * 60) + first * 60
        let snap = Theme.Calendar.snapMinutes
        return max(first * 60, min(24 * 60 - snap, (m / snap) * snap))
    }

    private func schedule(_ id: String, minute: Int) {
        let when = Calendar.current.startOfDay(for: .now).addingTimeInterval(Double(minute) * 60)
        tasks.core.actions.setDue(id: id, due: KotlinLong(value: Int64(when.timeIntervalSince1970 * 1000)), allDay: false)
    }

    private func color(_ item: ScheduleItem) -> Color {
        if let t = item.row?.task, t.priority > 0 { return Palette.priority(t.priority) }
        return Color(hex: item.color) ?? .themeAccent
    }

    // MARK: Drawing

    private func grid(_ first: Int) -> some View {
        VStack(spacing: 0) {
            ForEach(first..<24, id: \.self) { h in
                HStack(alignment: .top, spacing: Theme.Space.s) {
                    Text(h == first ? "" : String(format: "%02d:00", h))
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(Palette.secondaryText)
                        .frame(width: Theme.Timeline.gutter - Theme.Space.s, alignment: .trailing)
                        .offset(y: -Theme.Calendar.labelNudge)
                    Rectangle().fill(Palette.border).frame(height: 1)
                }
                .frame(height: hour, alignment: .top)
                .id("h\(h)")
            }
        }
    }

    @ViewBuilder private func nowLine(_ first: Int) -> some View {
        let now = Int64(Date.now.timeIntervalSince1970 * 1000)
        HStack(spacing: 0) {
            Circle().fill(Palette.high).frame(width: Theme.Calendar.dot, height: Theme.Calendar.dot)
            Rectangle().fill(Palette.high).frame(height: 1.5)
        }
        .padding(.leading, Theme.Timeline.gutter - Theme.Calendar.dot / 2)
        .offset(y: y(ms: now, first: first) - Theme.Calendar.dot / 2)
        .allowsHitTesting(false)
    }

    /// One block: pale tinted fill, a stronger left bar, deep ink; tasks start with their ring.
    private struct Block: View {
        @Environment(\.self) private var env
        let title: String
        let time: String
        let color: Color
        let task: ZTask?
        let compact: Bool

        var body: some View {
            let tone = Tone(color, in: env, block: true)
            HStack(alignment: compact ? .center : .top, spacing: Theme.Space.xs) {
                if let task { TaskRing(task: task).scaleEffect(Theme.Timeline.ringScale) }
                if compact {
                    Text(title).font(.caption.weight(.semibold)).lineLimit(1)
                    Spacer(minLength: Theme.Space.xxs)
                    Text(time).font(.caption2).opacity(0.85).lineLimit(1)
                } else {
                    VStack(alignment: .leading, spacing: 0) {
                        Text(title).font(.caption.weight(.semibold)).lineLimit(2)
                        Text(time).font(.caption2).opacity(0.85)
                    }
                    Spacer(minLength: 0)
                }
            }
            .foregroundStyle(tone.ink)
            .padding(.leading, Theme.Space.s)
            .padding(.trailing, Theme.Space.xs)
            .padding(.vertical, Theme.Space.xxs)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .background(tone.fill, in: RoundedRectangle(cornerRadius: Theme.Calendar.eventRadius, style: .continuous))
            .overlay(alignment: .leading) { Rectangle().fill(tone.fillStrong).frame(width: Theme.Tone.blockBar) }
            .clipShape(RoundedRectangle(cornerRadius: Theme.Calendar.eventRadius, style: .continuous))
            .contentShape(Rectangle())
            .help(title + " · " + time)
        }
    }
}

/// Drop target of the timeline: shows where a dragged task would land (15-minute steps), then gives it that time.
private struct TimelineDrop: DropDelegate {
    let minuteAt: (CGFloat) -> Int
    @Binding var dropMinute: Int?
    let drop: @MainActor (String, Int) -> Void

    func validateDrop(info: DropInfo) -> Bool { info.hasItemsConforming(to: [.plainText]) }

    func dropUpdated(info: DropInfo) -> DropProposal? {
        let m = minuteAt(info.location.y)
        if dropMinute != m { dropMinute = m }
        return DropProposal(operation: .move)
    }

    func dropExited(info: DropInfo) { dropMinute = nil }

    func performDrop(info: DropInfo) -> Bool {
        let m = minuteAt(info.location.y)
        dropMinute = nil
        let providers = info.itemProviders(for: [.plainText])
        guard !providers.isEmpty else { return false }
        let drop = self.drop
        for provider in providers {
            _ = provider.loadObject(ofClass: NSString.self) { object, _ in
                guard let id = object as? String else { return }
                _Concurrency.Task { @MainActor in drop(id, m) }
            }
        }
        return true
    }
}
