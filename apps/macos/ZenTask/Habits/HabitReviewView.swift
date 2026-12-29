import SwiftUI
@preconcurrency import ZenTaskShared

/// Review: a week or a month in one look. The big ring, the days, four numbers, each habit, and new badges.
struct HabitReviewView: View {
    @Environment(HabitsModel.self) private var habits
    @AppStorage("habits.review") private var period = Period.week
    /// A day of the shown period; 0 = where Review opens.
    @State private var stamp: Int32 = 0
    @State private var review: HabitReview?

    enum Period: String { case week, month }

    /// [preloaded]: snapshots don't wait for the task.
    init(preloaded: HabitReview? = nil) { _review = State(initialValue: preloaded) }

    /// What the review was built for; any change builds it again.
    private struct Key: Equatable { let stamp: Int32; let month: Bool; let rows: [ObjectIdentifier] }
    /// The week or month on screen: another one fades in, a check-in only updates it.
    private struct Shown: Hashable { let stamp: Int32; let month: Bool }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Theme.Card.rowPadding) {
                header
                CrossFade(review, id: review.map { Shown(stamp: $0.firstStamp, month: $0.month) }, alignment: .top) { review in
                    if let review {
                        VStack(alignment: .leading, spacing: Theme.Card.rowPadding) {
                            hero(review)
                            numbers(review)
                            if review.month { monthRows(review) } else { weekRows(review) }
                            if !review.badges.isEmpty { badges(review) }
                        }
                    }
                }
            }
            .padding(Theme.Habits.edge)
            .frame(maxWidth: Theme.Review.maxWidth)
            .frame(maxWidth: .infinity)
        }
        .onExitCommand { habits.reviewing = false }
        .task(id: Key(stamp: stamp, month: period == .month, rows: habits.rows.map(ObjectIdentifier.init))) {
            let center = habits.core.habits, month = period == .month, day = stamp == 0 ? center.reviewStart(month: month) : stamp
            let loaded = await _Concurrency.Task.detached(priority: .userInitiated) { center.review(stamp: day, month: month) }.value
            if !_Concurrency.Task.isCancelled { review = loaded }
        }
    }

    // MARK: Header

    private var header: some View {
        HStack(spacing: Theme.Space.l) {
            HStack(spacing: Theme.Space.xs) {
                IconButton(symbol: "chevron.left", help: "Back to Habits") { habits.reviewing = false }.keyboardShortcut("[", modifiers: .command)
                Text("Review").font(.largeTitle.weight(.bold))
            }
            SegmentBar(items: [.init(value: Period.week, title: "Week"), .init(value: Period.month, title: "Month")], selection: $period)
            Spacer(minLength: 0)
            HStack(spacing: Theme.Space.xs) {
                IconButton(symbol: "chevron.left", help: "Previous") { step(-1) }
                Text(range).font(.title3.weight(.semibold)).frame(minWidth: Theme.Review.rangeWidth)
                IconButton(symbol: "chevron.right", help: "Next") { step(1) }.disabled(review?.hasNext != true)
            }
        }
    }

    private var range: String {
        guard let review else { return "" }
        let first = habits.date(review.firstStamp), last = habits.date(review.lastStamp)
        if review.month { return first.formatted(.dateTime.month(.wide).year()) }
        let end = last.formatted(.dateTime.day().month(.abbreviated))
        let sameMonth = habits.calendar.isDate(first, equalTo: last, toGranularity: .month)
        return (sameMonth ? "\(habits.calendar.component(.day, from: first))" : first.formatted(.dateTime.day().month(.abbreviated))) + " to " + end
    }

    private func step(_ by: Int32) {
        guard let review else { return }
        stamp = habits.core.habits.reviewStep(stamp: review.firstStamp, month: review.month, by: by)
    }

    // MARK: Ring and days

    private func hero(_ r: HabitReview) -> some View {
        ReviewCard {
            HStack(spacing: Theme.Review.heroGap) {
                ZStack {
                    Circle().stroke(Palette.track, lineWidth: Theme.Review.ringWidth).padding(Theme.Review.ringWidth / 2)
                    Circle().trim(from: 0, to: Double(r.percent) / 100)
                        .stroke(Palette.doneFill, style: StrokeStyle(lineWidth: Theme.Review.ringWidth, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                        .padding(Theme.Review.ringWidth / 2)
                    VStack(spacing: 0) {
                        HStack(alignment: .firstTextBaseline, spacing: 0) {
                            Text("\(r.percent)").font(.system(size: Theme.Review.percent, weight: .bold, design: .rounded)).contentTransition(.numericText())
                            Text("%").font(.system(size: Theme.Review.percentSign, weight: .bold, design: .rounded))
                        }
                        Text("done").font(.callout).foregroundStyle(Palette.secondaryText)
                    }
                }
                .frame(width: Theme.Review.ring, height: Theme.Review.ring)
                VStack(alignment: .leading, spacing: Theme.Space.l) {
                    HStack {
                        Text(r.headline).font(.title2.weight(.bold))
                        Spacer(minLength: Theme.Space.s)
                        if let change = r.change { ChangePill(change: Int(change.int32Value), against: against(r)) }
                    }
                    if r.month { bars(r) } else { week(r) }
                }
            }
        }
    }

    private func against(_ r: HabitReview) -> String {
        guard r.month else { return "the week before" }
        let before = habits.calendar.date(byAdding: .month, value: -1, to: habits.date(r.firstStamp)) ?? .now
        return before.formatted(.dateTime.month(.wide))
    }

    private func week(_ r: HabitReview) -> some View {
        HStack(spacing: 0) {
            ForEach(Array(r.days.enumerated()), id: \.element.stamp) { i, day in
                VStack(spacing: Theme.Space.s) {
                    Text(habits.date(day.stamp).formatted(.dateTime.weekday(.abbreviated))).font(.callout.weight(.semibold)).foregroundStyle(Palette.secondaryText)
                    ZStack {
                        if day.full {
                            Circle().fill(Palette.flameWash)
                            Circle().strokeBorder(Palette.flame, lineWidth: Theme.Habits.ringMissed)
                            DrawnPicture(picture: DrawnArt.flame, height: Theme.Review.flame)
                        } else {
                            Circle().stroke(Palette.track, lineWidth: Theme.Review.dayWidth).padding(Theme.Review.dayWidth / 2)
                            Circle().trim(from: 0, to: day.share)
                                .stroke(Palette.doneFill, style: StrokeStyle(lineWidth: Theme.Review.dayWidth, lineCap: .round))
                                .rotationEffect(.degrees(-90))
                                .padding(Theme.Review.dayWidth / 2)
                            if !day.future { Text("\(day.done)").font(.body.weight(.bold).monospacedDigit()) }
                        }
                    }
                    .frame(width: Theme.Review.day, height: Theme.Review.day)
                }
                .help(tip(day))
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(tip(day))
                if i < r.days.count - 1 { Spacer(minLength: 0) }
            }
        }
    }

    private func bars(_ r: HabitReview) -> some View {
        VStack(spacing: Theme.Space.xs) {
            HStack(alignment: .bottom, spacing: Theme.Space.xs) {
                ForEach(r.days, id: \.stamp) { day in
                    UnevenRoundedRectangle(topLeadingRadius: Theme.Space.xs, topTrailingRadius: Theme.Space.xs, style: .continuous)
                        .fill(day.future || day.done == 0 ? AnyShapeStyle(Palette.border) : day.full ? AnyShapeStyle(Palette.flame) : AnyShapeStyle(Palette.doneFill))
                        .frame(height: max(Theme.Habits.levelWidth, Theme.Review.barHeight * day.share))
                        .frame(maxWidth: .infinity)
                        .help(tip(day))
                }
            }
            .frame(height: Theme.Review.barHeight, alignment: .bottom)
            HStack { Text("1"); Spacer(); Text("\(r.days.count)") }.font(.caption).foregroundStyle(Palette.secondaryText)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Habits done each day")
    }

    private func tip(_ day: ReviewDay) -> String {
        let date = habits.date(day.stamp).formatted(.dateTime.day().month(.abbreviated))
        return day.future ? date : "\(date): \(day.done) of \(day.due) done"
    }

    // MARK: Four numbers

    private func numbers(_ r: HabitReview) -> some View {
        HStack(spacing: Theme.Space.m) {
            NumberTile(value: "\(r.perfect)", label: r.perfect == 1 ? "perfect day" : "perfect days", fill: Palette.flameWash, ink: Palette.flameInk) { DrawnPicture(picture: DrawnArt.flame, height: Theme.Review.tileArt) }
            NumberTile(value: "\(r.bestRun)", label: "best run", tone: "amber") { BadgeArt(id: "row_7", earned: true, height: Theme.Review.tileArt) }
            NumberTile(value: "+\(Int(r.coins).formatted())", label: "coins", tone: "gold") { Coin(size: Theme.Review.tileArt) }
            NumberTile(value: "\(r.clean)", label: r.clean == 1 ? "clean day" : "clean days", tone: "blue") { BadgeArt(id: "clean_7", earned: true, height: Theme.Review.tileArt) }
        }
    }

    // MARK: Habits

    private func rowHead(_ row: ReviewRow) -> some View {
        HStack(spacing: Theme.Space.s) {
            IconTile(iconId: row.iconId, emoji: HabitLook.emoji(row.emoji), tone: row.tone, size: Theme.Habits.check)
            Text(row.name).font(.body.weight(.semibold)).lineLimit(1)
            if row.best {
                let gold = DrawnArt.tone("gold")
                Label("Best", systemImage: "trophy")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(gold.ink)
                    .padding(.horizontal, Theme.Space.s)
                    .frame(height: Theme.Habits.wordHeight)
                    .background(gold.tile, in: Capsule())
            }
            Spacer(minLength: Theme.Space.s)
        }
    }

    private func weekRows(_ r: HabitReview) -> some View {
        ReviewCard(padding: Theme.Space.s) {
            VStack(spacing: 0) {
                ForEach(r.rows, id: \.habitId) { row in
                    HStack(spacing: 0) {
                        rowHead(row)
                        ForEach(Array(row.days.enumerated()), id: \.offset) { _, state in
                            ReviewMark(state: state.int32Value, square: row.avoid).frame(width: Theme.Review.dayColumn)
                        }
                        Text("\(row.good)/\(row.count)").font(.body.weight(.bold).monospacedDigit()).frame(width: Theme.Review.valueWidth, alignment: .trailing)
                    }
                    .frame(height: Theme.Review.row)
                }
            }
            .padding(.horizontal, Theme.Space.s)
        }
    }

    private func monthRows(_ r: HabitReview) -> some View {
        HStack(alignment: .top, spacing: Theme.Card.rowPadding) {
            ReviewCard { calendar(r) }.frame(width: Theme.Review.calendarWidth)
            ReviewCard(padding: Theme.Space.s) {
                VStack(spacing: 0) {
                    ForEach(r.rows, id: \.habitId) { row in
                        HStack(spacing: Theme.Space.xs) {
                            rowHead(row)
                            BarTrack(share: row.share, fill: AnyShapeStyle(Palette.doneFill), width: Theme.Review.barWidth, height: Theme.Review.bar)
                            Text(row.share, format: .percent.precision(.fractionLength(0))).font(.body.weight(.bold).monospacedDigit()).frame(width: Theme.Review.valueWidth, alignment: .trailing)
                        }
                        .frame(height: Theme.Review.row)
                        .help("\(row.good) of \(row.count) days")
                    }
                }
                .padding(.horizontal, Theme.Space.s)
            }
        }
    }

    private func calendar(_ r: HabitReview) -> some View {
        let days = Dictionary(uniqueKeysWithValues: r.days.map { ($0.stamp, $0) })
        return Grid(horizontalSpacing: Theme.Review.cellGap, verticalSpacing: Theme.Review.cellGap) {
            GridRow {
                ForEach(Array(habits.weekdayInitials.enumerated()), id: \.offset) { _, s in
                    Text(s).font(.caption.weight(.semibold)).foregroundStyle(Palette.secondaryText).frame(maxWidth: .infinity)
                }
            }
            ForEach(Array(habits.monthGrid(habits.date(r.firstStamp)).enumerated()), id: \.offset) { _, week in
                GridRow {
                    ForEach(Array(week.enumerated()), id: \.offset) { _, date in
                        if let date, let day = days[habits.stamp(date)] {
                            MonthCell(number: habits.calendar.component(.day, from: date), day: day).help(tip(day))
                        } else {
                            Color.clear.frame(height: Theme.Review.cell)
                        }
                    }
                }
            }
        }
    }

    private func badges(_ r: HabitReview) -> some View {
        ReviewCard {
            HStack(spacing: Theme.Space.l) {
                Text("New\nbadges").font(.body.weight(.bold))
                FlowLayout(spacing: Theme.Space.xl) {
                    ForEach(r.badges, id: \.id) { badge in
                        HStack(spacing: Theme.Space.m) {
                            BadgeArt(id: badge.id, earned: true, height: Theme.Review.badge)
                            Text(badge.name).font(.body.weight(.semibold))
                        }
                    }
                }
            }
        }
    }
}

private struct ReviewCard<Content: View>: View {
    var padding: CGFloat = Theme.Space.l
    @ViewBuilder let content: Content

    var body: some View {
        content
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(.background, in: RoundedRectangle(cornerRadius: Theme.Habits.columnRadius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: Theme.Habits.columnRadius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
    }
}

/// "↑ 7% vs the week before".
private struct ChangePill: View {
    let change: Int
    let against: String

    var body: some View {
        HStack(spacing: Theme.Space.xs) {
            if change != 0 { Image(systemName: change > 0 ? "arrow.up" : "arrow.down").font(.caption.weight(.heavy)) }
            Text(change == 0 ? "Same as \(against)" : "\(abs(change))% vs \(against)").font(.callout.weight(.bold)).monospacedDigit()
        }
        .foregroundStyle(change > 0 ? AnyShapeStyle(Palette.goodInk) : AnyShapeStyle(Palette.secondaryText))
        .padding(.horizontal, Theme.Space.m)
        .frame(height: Theme.Habits.segmentHeight)
        .background(change > 0 ? Palette.goodSoft : Palette.track, in: Capsule())
        .fixedSize()
    }
}

private struct NumberTile<Art: View>: View {
    let value: String
    let label: String
    let fill: Color
    let ink: Color
    @ViewBuilder let art: Art

    init(value: String, label: String, fill: Color, ink: Color, @ViewBuilder art: () -> Art) {
        self.value = value; self.label = label; self.fill = fill; self.ink = ink; self.art = art()
    }

    init(value: String, label: String, tone: String, @ViewBuilder art: () -> Art) {
        let t = DrawnArt.tone(tone)
        self.init(value: value, label: label, fill: t.tile, ink: t.ink, art: art)
    }

    var body: some View {
        HStack(spacing: Theme.Card.rowPadding) {
            art.frame(width: Theme.Review.tileArt)
            VStack(alignment: .leading, spacing: 0) {
                Text(value).font(.system(size: Theme.Review.number, weight: .bold, design: .rounded)).foregroundStyle(ink).lineLimit(1).minimumScaleFactor(Theme.Habits.numberShrink).contentTransition(.numericText())
                Text(label).font(.callout).lineLimit(1)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, Theme.Space.l)
        .frame(height: Theme.Review.tile)
        .frame(maxWidth: .infinity)
        .background(fill, in: RoundedRectangle(cornerRadius: Theme.Habits.columnRadius, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

/// A day of one habit: a check when it went well, orange for a slip, an empty ring for a miss.
private struct ReviewMark: View {
    let state: Int32
    let square: Bool

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: square ? Theme.Habits.monthRadius : Theme.Review.mark / 2, style: square ? .continuous : .circular)
        ZStack {
            switch state {
            case DayState.shared.DONE, DayState.shared.CLEAN:
                shape.fill(Palette.doneFill)
                Image(systemName: "checkmark").font(.system(size: Theme.Review.markCheck, weight: .bold)).foregroundStyle(Palette.onAccent)
            case DayState.shared.SLIPPED: shape.fill(Palette.slip)
            case DayState.shared.MISSED, DayState.shared.OPEN, DayState.shared.PARTIAL: shape.strokeBorder(Palette.border, lineWidth: Theme.Habits.ringStrong)
            // Off, skipped or still to come.
            default: Capsule().fill(Palette.border).frame(width: Theme.Review.markDash, height: Theme.Habits.ringStrong)
            }
        }
        .frame(width: Theme.Review.mark, height: Theme.Review.mark)
        .accessibilityHidden(true)
    }
}

private struct MonthCell: View {
    let number: Int
    let day: ReviewDay

    var body: some View {
        VStack(spacing: 0) {
            if day.full { DrawnPicture(picture: DrawnArt.flame, height: Theme.Review.cellFlame) }
            Text("\(number)").font(day.full ? .caption2.weight(.semibold) : .callout.weight(.semibold)).monospacedDigit()
        }
        .foregroundStyle(day.full ? AnyShapeStyle(Palette.flameInk) : day.future ? AnyShapeStyle(Palette.faint) : AnyShapeStyle(.primary))
        .frame(maxWidth: .infinity)
        .frame(height: Theme.Review.cell)
        .background {
            let shape = RoundedRectangle(cornerRadius: Theme.Habits.buttonRadius, style: .continuous)
            if day.full { shape.fill(Palette.flameWash) }
            else if !day.future { shape.fill(Palette.doneFill.opacity(Theme.Review.shade(day.share))) }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(number): \(day.done) of \(day.due)")
    }
}
