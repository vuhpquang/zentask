import SwiftUI
@preconcurrency import ZenTaskShared

/// Today's hours as a column (wide windows, between Today's content and the right column): events and timed tasks
/// as blocks, the now line, and drop targets: a task dragged from Any time, Overdue or Suggestions lands on that time
/// (15-min steps). Task blocks move and resize in place; suggested times are dashed until accepted.
struct TodayTimeline: View {
    @Environment(TasksModel.self) private var tasks
    @Environment(\.self) private var env
    @Environment(\.openSettings) private var openSettings
    @State private var dropMinute: Int?
    /// Blocks being dragged, or just dropped and not reloaded yet, by task id.
    @State private var live: [String: MinuteSpan] = [:]
    /// The block being dragged and where it was.
    @State private var origin: MinuteSpan?
    /// A range dragged on empty space (like Calendar): outlined while dragging, then the composer hangs on it.
    @State private var newRange: (start: Int, end: Int)?
    @State private var composing = false

    private let hour = Theme.Timeline.hourHeight

    var body: some View {
        let board = tasks.today
        let items = board?.schedule ?? []
        let first = firstHour(items)
        VStack(alignment: .leading, spacing: 0) {
            CardCaption(text: "Timeline") {
                Text(Date.now.formatted(.dateTime.weekday(.abbreviated).day())).font(.caption).foregroundStyle(Palette.secondaryText)
                IconButton(symbol: "gearshape", help: "Timeline settings") {
                    UserDefaults.standard.set(SettingsPane.timeline.rawValue, forKey: SettingsPane.storageKey)
                    openSettings()
                }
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
                            .contentShape(Rectangle())
                            .gesture(createRange(first))
                        ForEach(placed(items, first), id: \.item.id) { p in block(p, first: first) }
                        if let origin {
                            SpanOutline()
                                .frame(width: blockWidth, height: height(origin))
                                .offset(x: Theme.Timeline.gutter, y: y(minute: Int(origin.start), first: first))
                        }
                        ForEach(tasks.suggested, id: \.taskId) { slot in ghost(slot, first: first) }
                        if let m = dropMinute {
                            RoundedRectangle(cornerRadius: Theme.Calendar.eventRadius, style: .continuous)
                                .strokeBorder(.tint, style: StrokeStyle(lineWidth: Theme.Habits.ring, dash: Theme.Timeline.dash))
                                .frame(height: max(Theme.Calendar.ghostMin, hour * CGFloat(dropMinutes) / 60))
                                .padding(.leading, Theme.Timeline.gutter)
                                .offset(y: y(minute: m, first: first))
                                .overlay(alignment: .topLeading) {
                                    Text(String(format: "%02d:%02d", m / 60, m % 60)).font(.caption.weight(.semibold)).foregroundStyle(.tint)
                                        .padding(.leading, Theme.Timeline.gutter + Theme.Space.s).offset(y: y(minute: m, first: first) + Theme.Space.xxs)
                                }
                        }
                        if let r = newRange {
                            // Laid out by a spacer, not padding or offset: the popover anchors to where the block really sits.
                            VStack(alignment: .leading, spacing: 0) {
                                Color.clear.frame(height: y(minute: r.start, first: first) + 1)
                                GhostBlock(start: r.start, end: r.end, dayStart: Calendar.current.startOfDay(for: .now), hourHeight: hour)
                                    .popover(isPresented: $composing, arrowEdge: .trailing) {
                                        TaskComposer(start: .span(timeOf(r.start), timeOf(r.end))) { composing = false }
                                    }
                                Spacer(minLength: 0)
                            }
                            .frame(maxWidth: .infinity, alignment: .topLeading)
                            .padding(.leading, Theme.Timeline.gutter)
                            .allowsHitTesting(false)
                        }
                        nowLine(first)
                    }
                    .frame(maxWidth: .infinity, minHeight: CGFloat(24 - first) * hour, alignment: .topLeading)
                    .padding(.horizontal, Theme.Space.l)
                    .padding(.bottom, Theme.Space.xl)
                    .contentShape(Rectangle())
                    .onDrop(of: [.plainText], delegate: TimelineDrop(minuteAt: { minute(at: $0, first: first) }, dropMinute: $dropMinute) { id, m in
                        tasks.drop(id, atMinute: m)
                    })
                }
                .onAppear {
                    let suggested = tasks.suggested.map(\.start).min().map { Int(minutes($0)) / 60 }
                    let h = max(first, suggested ?? Calendar.current.component(.hour, from: .now) - 1)
                    proxy.scrollTo("h\(h)", anchor: .top)
                }
                .onChange(of: tasks.suggested.isEmpty) { _, empty in
                    guard !empty, let first = tasks.suggested.map(\.start).min() else { return }
                    withMotion { proxy.scrollTo("h\(Int(minutes(first)) / 60)", anchor: .top) }
                }
            }
            if !tasks.suggested.isEmpty {
                Divider()
                SuggestedFooter().padding(.horizontal, Theme.Space.l).frame(height: Theme.Timeline.footerHeight).background(.background)
            }
        }
        .background(.background.opacity(Theme.Timeline.wash))
        .onChange(of: tasks.today) { _, _ in if origin == nil { live = [:] } }
        .onChange(of: composing) { _, open in if !open { newRange = nil } }
    }

    /// Drag on empty hours to pick a time range (15-min steps), then the composer opens on it.
    private func createRange(_ first: Int) -> some Gesture {
        DragGesture(minimumDistance: 4)
            .onChanged { v in
                guard !composing else { return }
                newRange = span(v.startLocation.y, v.location.y, first: first)
            }
            .onEnded { v in
                guard !composing else { return }
                newRange = span(v.startLocation.y, v.location.y, first: first)
                composing = true
            }
    }

    private func span(_ from: CGFloat, _ to: CGFloat, first: Int) -> (start: Int, end: Int) {
        let a = minute(at: from, first: first), b = minute(at: to, first: first)
        let snap = Theme.Calendar.snapMinutes
        let lo = min(a, b)
        return (lo, min(max(max(a, b), lo + snap), 24 * 60))
    }

    /// Today's date at a minute of the day (the composer takes Dates).
    private func timeOf(_ minute: Int) -> Date {
        Calendar.current.startOfDay(for: .now).addingTimeInterval(Double(minute) * 60)
    }

    private var dropMinutes: Int { Int(tasks.core.timelinePrefs().dropMinutes) }

    // MARK: Blocks

    @ViewBuilder private func block(_ p: Placed, first: Int) -> some View {
        let item = p.item
        let task = item.row?.task
        let span = live[item.id] ?? p.span
        let h = height(span)
        Block(title: item.title, time: String(Durations.shared.clock(minute: span.start)), color: color(item), task: task, compact: h < Theme.Timeline.compact)
            .onTapGesture { if let task { tasks.todaySelection = task.id } }
            .modifier(SpanEdit(span: span, hourHeight: hour, height: h, enabled: task != nil && task?.isDone == false && p.wholeDay,
                               change: { live[item.id] = $0; origin = p.span },
                               commit: { next in
                                   origin = nil
                                   guard next != p.span else { live[item.id] = nil; return }
                                   live[item.id] = next
                                   tasks.place(item.id, start: ms(next.start), end: ms(next.end))
                               }))
            .frame(width: p.width, height: h)
            .offset(x: Theme.Timeline.gutter + p.x, y: y(minute: Int(span.start), first: first))
            .contextMenu { if let task { TaskMenu(task: task) } }
    }

    private func ghost(_ slot: SuggestedSlot, first: Int) -> some View {
        let saved = MinuteSpan(start: minutes(slot.start), end: minutes(slot.start) + slot.minutes)
        let span = live[slot.taskId] ?? saved
        return GhostSlot(slot: slot, time: String(Durations.shared.clock(minute: span.start)))
            .modifier(SpanEdit(span: span, hourHeight: hour, height: height(span),
                               change: { live[slot.taskId] = $0; origin = saved },
                               commit: { next in
                                   origin = nil
                                   live[slot.taskId] = nil
                                   tasks.moveSuggestion(slot.taskId, start: ms(next.start), end: ms(next.end))
                               }))
            .frame(width: blockWidth, height: height(span))
            .offset(x: Theme.Timeline.gutter, y: y(minute: Int(span.start), first: first))
            .transition(.opacity)
    }

    private var blockWidth: CGFloat { Theme.Timeline.blockWidth }

    private func height(_ span: MinuteSpan) -> CGFloat {
        max(Theme.Calendar.minBlock, CGFloat(span.minutes) / 60 * hour - Theme.Calendar.blockGap)
    }

    private var midnight: Int64 { Int64(Calendar.current.startOfDay(for: .now).timeIntervalSince1970 * 1000) }
    private func minutes(_ ms: Int64) -> Int32 { Int32(max(0, min(24 * 60, (ms - midnight) / 60_000))) }
    private func ms(_ minute: Int32) -> Int64 { midnight + Int64(minute) * 60_000 }

    // MARK: Layout

    private struct Placed {
        let item: ScheduleItem
        let span: MinuteSpan
        /// Starts and ends today, so its edges can be dragged.
        let wholeDay: Bool
        let x: CGFloat
        let width: CGFloat
    }

    /// Blocks side by side where they overlap (greedy columns per cluster).
    private func placed(_ items: [ScheduleItem], _ first: Int) -> [Placed] {
        let width = blockWidth
        let sorted = items.sorted { $0.start < $1.start }
        var out: [Placed] = []
        var cluster: [(ScheduleItem, Int)] = []
        var columnsEnd: [Int64] = []
        var clusterEnd: Int64 = 0
        func flush() {
            let n = max(1, columnsEnd.count)
            for (item, col) in cluster {
                let end = item.end > item.start ? item.end : item.start + Int64(Theme.Calendar.taskMinutes) * 60_000
                out.append(Placed(item: item, span: MinuteSpan(start: minutes(item.start), end: minutes(end)),
                                  wholeDay: item.start >= midnight && end <= midnight + 86_400_000,
                                  x: CGFloat(col) * width / CGFloat(n), width: width / CGFloat(n) - Theme.Calendar.blockGap))
            }
            cluster = []; columnsEnd = []
        }
        for item in sorted {
            let end = item.end > item.start ? item.end : item.start + Int64(Theme.Calendar.taskMinutes) * 60_000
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

/// Makes a Today row draggable onto the timeline. Under the pointer it is already a block of the timeline's width,
/// not the whole row.
struct TimelineDraggable: ViewModifier {
    @Environment(\.self) private var env
    let task: ZTask
    var color: Color?

    func body(content: Content) -> some View {
        content.draggable(task.id) { TimelineDragChip(title: task.title, tone: Tone(tint, in: env, block: true)) }
    }

    private var tint: Color { task.priority > 0 ? Palette.priority(task.priority) : color ?? env.themeColors.accent }
}

/// Drawn outside the window's environment, so its colours come in ready.
struct TimelineDragChip: View {
    let title: String
    let tone: Tone

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Calendar.eventRadius, style: .continuous)
        Text(title.isEmpty ? "Untitled" : title)
            .font(.caption.weight(.semibold))
            .lineLimit(1)
            .foregroundStyle(tone.ink)
            .padding(.horizontal, Theme.Space.s)
            .frame(width: Theme.Timeline.blockWidth, height: Theme.Timeline.allDayHeight, alignment: .leading)
            .background(tone.fill, in: shape)
            .overlay(alignment: .leading) { Rectangle().fill(tone.fillStrong).frame(width: Theme.Tone.blockBar) }
            .clipShape(shape)
    }
}

/// A suggested time: dashed accent edge, ring, title, time, ✕ (not now) and ✓ (add).
private struct GhostSlot: View {
    @Environment(TasksModel.self) private var tasks
    let slot: SuggestedSlot
    let time: String

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Calendar.eventRadius, style: .continuous)
        let task = slot.row.task
        HStack(spacing: Theme.Space.xs) {
            TaskRing(task: task).scaleEffect(Theme.Timeline.ringScale)
            Text(task.title.isEmpty ? "Untitled" : task.title).font(.caption.weight(.semibold)).lineLimit(1)
            Spacer(minLength: Theme.Space.xxs)
            Text(time).font(.caption2.monospacedDigit())
            SlotButtons(slot: slot)
        }
        .foregroundStyle(Palette.railSelectedInk)
        .padding(.leading, Theme.Space.s)
        .padding(.trailing, Theme.Space.xs)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(.background, in: shape)
        .overlay(shape.strokeBorder(.tint, style: StrokeStyle(lineWidth: 1, dash: Theme.Timeline.dash)))
        .contentShape(Rectangle())
        .help("Suggested: \(task.title). Drag it to another time")
    }
}

/// ✕ and ✓ of one suggested time.
struct SlotButtons: View {
    @Environment(TasksModel.self) private var tasks
    let slot: SuggestedSlot

    var body: some View {
        HStack(spacing: Theme.Space.xxs) {
            Button { tasks.dismissSuggestion(slot.taskId) } label: {
                Image(systemName: "xmark").font(.system(size: Theme.Timeline.acceptIcon, weight: .medium))
                    .foregroundStyle(Palette.secondaryText)
                    .frame(width: Theme.Timeline.accept, height: Theme.Timeline.accept).contentShape(Rectangle())
            }
            .help("Not now")
            .accessibilityLabel("Not now")
            Button { tasks.accept(slot) } label: {
                Image(systemName: "checkmark").font(.system(size: Theme.Timeline.acceptIcon, weight: .bold))
                    .foregroundStyle(Palette.onAccent)
                    .frame(width: Theme.Timeline.accept, height: Theme.Timeline.accept)
                    .background(.tint, in: RoundedRectangle(cornerRadius: Theme.Calendar.eventRadius, style: .continuous))
            }
            .help("Add at this time")
            .accessibilityLabel("Add at this time")
        }
        .buttonStyle(.plain)
    }
}

/// "3 suggested times · Not now · Add all 3".
struct SuggestedFooter: View {
    @Environment(TasksModel.self) private var tasks

    var body: some View {
        let n = tasks.suggested.count
        HStack(spacing: Theme.Space.m) {
            Text(Plural.count(n, "suggested time")).font(.callout).lineLimit(1)
            Spacer(minLength: 0)
            Button("Not now") { tasks.dismissSuggestions() }
                .buttonStyle(.plain).fontWeight(.semibold).foregroundStyle(.tint)
            Button(n == 1 ? "Add" : "Add all \(n)") { tasks.acceptAll() }.buttonStyle(.borderedProminent)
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
