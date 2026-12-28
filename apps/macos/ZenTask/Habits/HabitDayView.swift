import SwiftUI
@preconcurrency import ZenTaskShared

/// Day: quit and limit on top, then Morning, Afternoon and Evening. Cards are dragged to reorder or move; linked ones
/// form a stack. What has no day yet sits under "This week".
struct HabitDayView: View {
    @Environment(HabitsModel.self) private var habits
    @Binding var view: HabitView
    @State private var frames: [String: CGRect] = [:]
    @State private var drag: DayDrag?

    var body: some View {
        GeometryReader { geo in
            ScrollView {
                VStack(alignment: .leading, spacing: Theme.Habits.boardGap) {
                    HabitsHeader(view: $view)
                    if let board = habits.board {
                        if !board.strip.isEmpty { strip(board.strip) }
                        TimelineView(.everyMinute) { t in columns(board, now: t.date) }.frame(maxHeight: .infinity)
                        if !board.week.isEmpty { week(board.week) }
                    }
                }
                .padding(Theme.Habits.edge)
                .frame(minHeight: geo.size.height)
            }
            .habitKeys(habits) { order }
        }
    }

    private func open(_ row: HabitRow) { habits.selection = row.habit.id }

    /// Every habit on the board, top to bottom, column by column.
    private var order: [String] {
        (habits.board?.strip.map(\.habit.id) ?? []) + HabitStacks.shared.PARTS.flatMap { habits.slots($0).map(\.id) }.filter { habits.row($0) != nil } + (habits.board?.week.map(\.habit.id) ?? [])
    }

    // MARK: Quit and limit

    private func strip(_ rows: [HabitRow]) -> some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: Theme.Habits.stripMin), spacing: Theme.Space.m)], spacing: Theme.Space.m) {
            ForEach(rows, id: \.habit.id) { row in
                WideCard(row: row, height: Theme.Habits.stripHeight, line: .init(text: row.slippedToday ? "Slipped today" : HabitText.avoidNumber(row) + " " + HabitText.avoidUnit(row), mood: row.slippedToday || row.isOver ? .bad : .good)) {
                    open(row)
                } trailing: { AvoidButton(row: row) }
            }
        }
    }

    // MARK: This week

    private func week(_ rows: [HabitRow]) -> some View {
        HStack(alignment: .top, spacing: Theme.Space.m) {
            Text("This week").font(.callout.weight(.semibold)).foregroundStyle(Palette.secondaryText)
                .frame(width: Theme.Habits.weekLabel, height: Theme.Habits.weekHeight, alignment: .leading)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: Theme.Habits.weekCardMin, maximum: Theme.Habits.weekCardMax), spacing: Theme.Space.m, alignment: .leading)], alignment: .leading, spacing: Theme.Space.s) {
                ForEach(rows, id: \.habit.id) { row in
                    WideCard(row: row, height: Theme.Habits.weekHeight, line: HabitText.line(row)) { open(row) } trailing: {
                        if row.script != nil { RunButton(row: row) } else { HabitCheck(row: row, size: Theme.Habits.check) { habits.tap(row, stamp: habits.today) } }
                    }
                }
            }
        }
    }

    // MARK: Columns

    private func columns(_ board: HabitDayBoard, now: Date) -> some View {
        let minute = habits.calendar.component(.hour, from: now) * 60 + habits.calendar.component(.minute, from: now)
        let current = HabitStacks.shared.partAt(minute: Int32(minute))
        return HStack(alignment: .top, spacing: Theme.Space.l) {
            ForEach(HabitStacks.shared.PARTS, id: \.self) { part in
                DayColumnView(part: part, slots: drag?.preview[part] ?? habits.slots(part), dragging: drag?.id, isNow: part == current, now: now, open: open) { id, frame in frames[id] = frame }
                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .named(Self.space)) } action: { frames[Self.column(part)] = $0 }
            }
        }
        .frame(maxHeight: .infinity)
        .highPriorityGesture(
            DragGesture(minimumDistance: Theme.Habits.dragDistance, coordinateSpace: .named(Self.space))
                .onChanged(dragged)
                .onEnded { _ in dropped() }
        )
        .overlay(alignment: .topLeading) {
            if let drag, let row = habits.row(drag.id) {
                DayCard(row: row, open: {})
                    .environment(\.narrowHabitCards, (drag.frames[Self.column(drag.home)]?.width ?? Theme.Habits.columnMin) < Theme.Habits.columnMin)
                    .frame(width: drag.start.width, height: drag.start.height)
                    .shadow(color: .black.opacity(Theme.Opacity.chip), radius: Theme.Space.s, y: Theme.Space.xs)
                    .scaleEffect(Motion.reduced ? 1 : Theme.Habits.dragScale)
                    .offset(x: drag.start.minX + drag.move.width, y: drag.start.minY + drag.move.height)
                    .allowsHitTesting(false)
            }
        }
        .coordinateSpace(.named(Self.space))
    }

    private static let space = "habits.day"
    private static func column(_ part: String) -> String { "column:" + part }

    private func dragged(_ g: DragGesture.Value) {
        if drag == nil {
            // Only habits move; a moment stays the head of its stack.
            guard let hit = HabitStacks.shared.PARTS.lazy.flatMap({ part in habits.slots(part).map { (part, $0.id) } })
                .first(where: { habits.row($0.1) != nil && frames[$0.1]?.contains(g.startLocation) == true }), let frame = frames[hit.1] else { return }
            var slots: [String: [StackSlot]] = [:]
            for part in HabitStacks.shared.PARTS { slots[part] = habits.slots(part) }
            drag = DayDrag(id: hit.1, home: hit.0, start: frame, frames: frames, slots: slots)
        }
        guard var d = drag else { return }
        d.move = g.translation
        let columns = HabitStacks.shared.PARTS.compactMap { part in d.frames[Self.column(part)].map { (part, $0) } }
        d.part = columns.min { abs($0.1.midX - g.location.x) < abs($1.1.midX - g.location.x) }?.0 ?? d.home
        d.index = d.target()
        if d.part == drag?.part && d.index == drag?.index { drag?.move = g.translation } else { withAnimation(Motion.rows) { drag = d } }
    }

    private func dropped() {
        guard let d = drag else { return }
        withAnimation(Motion.rows) {
            if d.moved { habits.drop(d.id, part: d.part, index: d.index, preview: d.preview) }
            drag = nil
        }
    }
}

/// A card being dragged: where everything was when it started, and where it would land now.
struct DayDrag {
    let id: String
    let home: String
    let start: CGRect
    let frames: [String: CGRect]
    let slots: [String: [StackSlot]]
    var move: CGSize = .zero
    var part: String
    /// Position in [part], counted without the card itself.
    var index: Int

    init(id: String, home: String, start: CGRect, frames: [String: CGRect], slots: [String: [StackSlot]]) {
        self.id = id
        self.home = home
        self.start = start
        self.frames = frames
        self.slots = slots
        part = home
        index = slots[home]?.firstIndex { $0.id == id } ?? 0
    }

    private var homeIndex: Int { slots[home]?.firstIndex { $0.id == id } ?? 0 }
    var moved: Bool { part != home || index != homeIndex }

    /// How many cards of the column the dragged one has passed (each flips when it is half a card past).
    func target() -> Int {
        let step = start.height + Theme.Space.s
        let y = start.midY + move.height
        var index = 0
        for (i, slot) in (slots[part] ?? []).enumerated() where slot.id != id {
            guard let frame = frames[slot.id] else { continue }
            // Below its old place everything has moved up by one card.
            let mid = frame.midY - (part == home && i > homeIndex ? step : 0)
            if mid + step / 2 < y { index += 1 }
        }
        return index
    }

    /// The three columns as they would be after dropping here.
    var preview: [String: [StackSlot]] {
        guard moved, let from = slots[home] else { return slots }
        var out = slots
        if part == home {
            out[home] = HabitStacks.shared.move(slots: from, from: Int32(homeIndex), to: Int32(index))
        } else {
            out[home] = Array(HabitStacks.shared.move(slots: from, from: Int32(homeIndex), to: Int32(from.count - 1)).dropLast())
            out[part] = HabitStacks.shared.insert(slots: slots[part] ?? [], id: id, to: Int32(index))
        }
        return out
    }
}

/// One part of the day in its tone.
private struct DayColumnView: View {
    @Environment(HabitsModel.self) private var habits
    let part: String
    let slots: [StackSlot]
    let dragging: String?
    let isNow: Bool
    let now: Date
    let open: (HabitRow) -> Void
    let frame: (String, CGRect) -> Void
    @State private var hovering = false
    @State private var narrow = false

    private var tone: String { part == HabitStacks.shared.MORNING ? "amber" : part == HabitStacks.shared.AFTERNOON ? "blue" : "violet" }

    var body: some View {
        let t = DrawnArt.tone(tone)
        let shape = RoundedRectangle(cornerRadius: Theme.Habits.columnRadius, style: .continuous)
        VStack(spacing: 0) {
            header
            VStack(spacing: 0) {
                ForEach(Array(slots.enumerated()), id: \.element.id) { i, slot in
                    VStack(spacing: 0) {
                        if i > 0 { gap(slot) }
                        line(slot).onGeometryChange(for: CGRect.self) { $0.frame(in: .named("habits.day")) } action: { frame(slot.id, $0) }
                    }
                    .zIndex(Double(slots.count - i))
                }
                Button { habits.sheet = .new(part: part) } label: {
                    Image(systemName: "plus").font(.title3)
                        .frame(maxWidth: .infinity)
                        .frame(height: Theme.Habits.addHeight)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .foregroundStyle(t.ink)
                .help("New habit for the \(part)")
                .padding(.top, Theme.Space.s)
            }
            .padding(.horizontal, narrow ? Theme.Space.s : Theme.Space.m)
            .padding(.top, Theme.Space.xs)
            .padding(.bottom, Theme.Card.rowPadding)
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(t.tile, in: shape)
        .overlay(shape.strokeBorder(isNow ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.border), lineWidth: isNow ? Theme.Habits.ringStrong : Theme.Card.border))
        .environment(\.narrowHabitCards, narrow)
        .onGeometryChange(for: Bool.self) { $0.size.width < Theme.Habits.columnMin } action: { narrow = $0 }
        .onHover { hovering = $0 }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(title)
    }

    private var title: String { part == HabitStacks.shared.MORNING ? "Morning" : part == HabitStacks.shared.AFTERNOON ? "Afternoon" : "Evening" }
    private var symbol: String { part == HabitStacks.shared.MORNING ? "sunrise" : part == HabitStacks.shared.AFTERNOON ? "sun.max" : "moon" }

    private var header: some View {
        let mine = slots.compactMap { habits.row($0.id) }.filter { !$0.habit.treat }
        return HStack(spacing: narrow ? Theme.Space.s : Theme.Space.m) {
            Image(systemName: symbol).font(.system(size: Theme.Habits.columnIcon)).frame(width: Theme.Habits.columnIcon + Theme.Space.xs)
            VStack(alignment: .leading, spacing: 0) {
                Text(title).font((narrow ? Font.title3 : .title2).weight(.bold)).lineLimit(1)
                Text(isNow ? "now " + now.formatted(date: .omitted, time: .shortened) : hours).font(narrow ? .caption : .callout).lineLimit(1)
            }
            Spacer(minLength: 0)
            Text("\(mine.filter(\.doneToday).count)/\(mine.count)").font(.title3.weight(.bold).monospacedDigit()).contentTransition(.numericText())
        }
        .foregroundStyle(DrawnArt.tone(tone).ink)
        .padding(.horizontal, narrow ? Theme.Space.m : Theme.Habits.boardGap)
        .frame(height: Theme.Habits.columnHeader)
    }

    private var hours: String { part == HabitStacks.shared.MORNING ? "until 12:00" : part == HabitStacks.shared.AFTERNOON ? "12:00 to 18:00" : "from 18:00" }

    @ViewBuilder private func line(_ slot: StackSlot) -> some View {
        if let row = habits.row(slot.id) {
            DayCard(row: row, open: { open(row) })
                .opacity(dragging == slot.id ? Theme.Habits.dragSlot : 1)
                .contextMenu {
                    menu(slot)
                    Divider()
                    HabitMenu(row: row)
                }
        } else if let moment = HabitStacks.shared.moment(after: slot.id) {
            HStack(spacing: Theme.Space.s) {
                IconTile(iconId: moment.iconId, tone: moment.tone, size: Theme.Habits.momentIcon, round: true)
                Text(moment.name).font(.callout.weight(.medium))
                Spacer(minLength: 0)
            }
            .foregroundStyle(DrawnArt.tone(tone).ink)
            .padding(.horizontal, narrow ? Theme.Space.s : Theme.Card.rowPadding)
            .frame(height: Theme.Habits.momentHeight)
        }
    }

    /// The link button, and keyboard-reachable ways to do what dragging does.
    @ViewBuilder private func menu(_ slot: StackSlot) -> some View {
        if let i = slots.firstIndex(where: { $0.id == slot.id }), i > 0 {
            Button(slot.linked ? "Unlink" : "Link to the one above", systemImage: "link") { habits.toggleLink(slot.id) }
        }
        ForEach(HabitStacks.shared.PARTS.filter { $0 != part }, id: \.self) { other in
            Button("Move to \(other)") { habits.core.habits.move(id: slot.id, part: other, index: Int32(habits.slots(other).count)) }
        }
    }

    /// The middle of the cards' icons.
    private var linkX: CGFloat { narrow ? Theme.Space.s + Theme.Habits.narrowIcon / 2 : Theme.Habits.linkX }

    /// The space above a card: a bar when it follows the one above, and the button that ties or unties them.
    private func gap(_ slot: StackSlot) -> some View {
        let t = DrawnArt.tone(tone)
        let isMoment = habits.row(slot.id) == nil
        return ZStack(alignment: .leading) {
            Color.clear
            if slot.linked {
                Rectangle().fill(t.ink.opacity(Theme.Habits.linkOpacity)).frame(width: Theme.Habits.linkWidth).padding(.leading, linkX - Theme.Habits.linkWidth / 2)
            }
        }
        .frame(height: slot.linked ? Theme.Habits.linkHeight : Theme.Space.s)
        .overlay(alignment: .leading) {
            if hovering, dragging == nil, !isMoment {
                Button { withAnimation(Motion.rows) { habits.toggleLink(slot.id) } } label: {
                    Image(systemName: "link")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(slot.linked ? t.tile : t.ink)
                        .frame(width: Theme.Habits.linkButton, height: Theme.Habits.linkButton)
                        .background(Circle().fill(slot.linked ? AnyShapeStyle(t.main) : AnyShapeStyle(.background)))
                        .overlay(Circle().strokeBorder(t.main, lineWidth: Theme.Habits.ring))
                        .contentShape(Circle())
                }
                .buttonStyle(.plain)
                .help(slot.linked ? "Unlink" : "Do one after the other")
                .padding(.leading, linkX - Theme.Habits.linkButton / 2)
                .transition(.opacity)
            }
        }
    }
}

/// A habit in a column.
private struct DayCard: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow
    let open: () -> Void

    var body: some View {
        WideCard(row: row, height: Theme.Habits.cardHeight, icon: Theme.Habits.cardIcon, line: HabitText.dayLine(row, names: habits.names), open: open) {
            HStack(spacing: Theme.Space.s) {
                ComebackPill(row: row)
                if row.script != nil, !row.doneToday { RunButton(row: row) }
                else { HabitCheck(row: row, size: Theme.Habits.checkBig) { habits.tap(row, stamp: habits.today) } }
            }
        }
    }
}

/// Icon, name and one line on a white card, with a control on the right.
private struct WideCard<Trailing: View>: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow
    let height: CGFloat
    var icon = Theme.Habits.stripIcon
    let line: HabitText.Line
    let open: () -> Void
    @ViewBuilder let trailing: Trailing
    @Environment(\.narrowHabitCards) private var narrow

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous)
        HStack(spacing: narrow ? Theme.Space.s : Theme.Space.m) {
            HabitIcon(habit: row.habit, size: narrow ? Theme.Habits.narrowIcon : icon)
            VStack(alignment: .leading, spacing: 0) {
                Text(row.habit.name).font((narrow ? Font.callout : .body).weight(.semibold)).lineLimit(narrow ? 2 : 1)
                Text(line.text).font(narrow ? .caption : .callout).mood(line.mood).lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            trailing
        }
        .padding(.leading, narrow ? Theme.Space.s : Theme.Card.rowPadding)
        .padding(.trailing, narrow ? Theme.Space.s : Theme.Space.m)
        .frame(height: height)
        .background(.background, in: shape)
        .habitCardEdge(selected: habits.selection == row.habit.id)
        .contentShape(shape)
        .onTapGesture(perform: open)
        .accessibilityElement(children: .contain)
        .accessibilityAction(named: "Open", open)
    }
}

private extension EnvironmentValues {
    /// A Day column in a small window: smaller icon, the name on two lines.
    @Entry var narrowHabitCards = false
}
