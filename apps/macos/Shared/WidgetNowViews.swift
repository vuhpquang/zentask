import SwiftUI
import WidgetKit

/// Now and next: what is on, what comes, the day as a bar.
struct NowWidgetView: View {
    let snapshot: WidgetSnapshot
    let day: WidgetDay
    let family: WidgetFamily
    var words = WidgetWords()
    var pretend: WidgetRenderingMode?

    var body: some View {
        WidgetShell(snapshot: snapshot, background: family == .systemSmall ? { NowCardView.look(day.card, $0).fill } : nil, pretend: pretend) { inks in
            switch family {
            case .systemExtraLarge: extraLarge
            case .systemLarge: large
            case .systemMedium: medium(inks)
            default: NowCardView(day: day, words: words, title: 20, padding: 16, radius: 0, footer: true)
            }
        }
        .widgetURL(link.url)
    }

    /// Small opens what is on; the others the day.
    private var link: WidgetLink {
        if family == .systemSmall, case .on(let l) = day.card { return l.link }
        return .area("today")
    }

    private var extraLarge: some View {
        VStack(spacing: 0) {
            HStack(alignment: .top, spacing: 16) {
                NowCardView(day: day, words: words, title: 26, padding: 16).frame(width: 340)
                NextList(day: day, rows: 4, row: 30, words: words)
            }
            .frame(height: 152)
            Spacer(minLength: 0)
            RibbonView(day: day, height: 28, words: words)
            if !day.habits.isEmpty {
                Spacer(minLength: 0)
                NamedHabits(day: day)
            }
        }
        .padding(16)
    }

    private var large: some View {
        VStack(spacing: 0) {
            NowCardView(day: day, words: words, title: 22, padding: 14).frame(height: 120).padding(.bottom, 8)
            NextList(day: day, rows: 3, row: 28, words: words)
            Spacer(minLength: 0)
            RibbonView(day: day, height: 24, words: words)
        }
        .padding(14)
    }

    private func medium(_ inks: WidgetInks) -> some View {
        let next = NextList.content(day)
        return HStack(alignment: .top, spacing: 12) {
            NowCardView(day: day, words: words, title: 20, padding: 14).frame(width: 160)
            VStack(alignment: .leading, spacing: 0) {
                WidgetHeader(title: next.title, size: 13) { WidgetAddButton(size: 24) }.padding(.bottom, 2)
                VStack(alignment: .leading, spacing: 8) {
                    ForEach(next.lines.prefix(2)) { l in
                        HStack(alignment: .top, spacing: 3) {
                            if l.isTask { WidgetTick(line: l, width: 26, height: 20) }
                            else { WidgetIconGlyph(kind: .calendar, size: 16, color: inks.block(l.color).bar).frame(width: 26, height: 20) }
                            Link(destination: l.link.url) {
                                VStack(alignment: .leading, spacing: 0) {
                                    Text(l.title).ink(WidgetSize.title, .regular, l.ticked ? inks.secondary : inks.text, lines: 2).strikethrough(l.ticked).fixedSize(horizontal: false, vertical: true)
                                    if let s = l.start { Text(words.at(s)).ink(WidgetSize.side, .regular, inks.secondary).monospacedDigit() }
                                }
                                .frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
                            }
                        }
                    }
                }
            }
            .padding(.top, 2)
        }
        .padding(12)
    }
}

struct NowCardView: View {
    @Environment(\.widgetInks) private var inks
    let day: WidgetDay
    var words = WidgetWords()
    let title: CGFloat
    let padding: CGFloat
    var radius: CGFloat = 16
    /// What comes next below a line (small, where there is no room for a list).
    var footer = false

    static func look(_ card: WidgetNow, _ inks: WidgetInks) -> (fill: Color, ink: Color) {
        switch card {
        case .on(let l): inks.big(l.color)
        case .free: (inks.neutral, inks.text)
        case .clear: (inks.good, inks.goodInk)
        }
    }

    private var text: (title: String, sub: String) {
        switch day.card {
        case .on(let l): (l.title, words.span(l))
        case .free(let until?, _): ("Free", "Until \(words.at(until))")
        case .free(nil, let left): ("Free", left == 1 ? "1 task left today" : "\(left) tasks left today")
        case .clear(let done): ("Nothing left for today", done > 0 ? "\(done) done" : "")
        }
    }

    var body: some View {
        let look = Self.look(day.card, inks)
        let next = day.coming.first
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 7) {
                switch day.card {
                case .on(let l):
                    if l.isTask { WidgetTick(line: l, color: look.ink, size: 16, width: 16, height: 16) } else { WidgetIconGlyph(kind: .calendar, size: 15, color: look.ink) }
                case .free: EmptyView()
                case .clear: WidgetCheck(size: 16)
                }
                Text("Now").ink(13, .semibold, look.ink)
            }
            .frame(height: 16)
            Spacer(minLength: 2)
            Text(text.title).ink(title, .bold, look.ink, lines: 2).tracking(-0.01 * title).minimumScaleFactor(0.85)
            if !text.sub.isEmpty {
                Text(text.sub).ink(title < 26 ? 13 : 15, .medium, look.ink).monospacedDigit().padding(.top, 2)
            }
            if footer, let next {
                Rectangle().fill(look.ink.opacity(0.22)).frame(height: 1).padding(.top, 7).padding(.bottom, 6)
                Text("\(next.start.map(words.at) ?? "") \(next.title)").ink(11, .medium, look.ink, lines: 2)
            }
        }
        .padding(padding)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        // The small widget is the card itself.
        .background { if radius > 0 { RoundedRectangle(cornerRadius: radius, style: .continuous).fill(look.fill) } }
    }
}

/// "Next", or tomorrow once nothing comes today.
private struct NextList: View {
    let day: WidgetDay
    let rows: Int
    let row: CGFloat
    var words = WidgetWords()

    static func content(_ day: WidgetDay) -> (title: String, lines: [WidgetLine]) {
        day.coming.isEmpty ? (day.tomorrow.isEmpty ? "Next" : "Tomorrow", day.tomorrow) : ("Next", day.coming)
    }

    var body: some View {
        let c = Self.content(day)
        VStack(alignment: .leading, spacing: 0) {
            WidgetHeader(title: c.title, size: 15) { WidgetAddButton() }.padding(.bottom, 4)
            ForEach(c.lines.prefix(rows)) { l in WidgetLineRow(line: l, side: l.start.map(words.at) ?? "", height: row) }
        }
    }
}

/// The whole day as one bar.
struct RibbonView: View {
    @Environment(\.widgetInks) private var inks
    let day: WidgetDay
    let height: CGFloat
    var words = WidgetWords()

    var body: some View {
        let r = WidgetRibbon(day)
        GeometryReader { g in
            let w = g.size.width
            let x = { (m: Int) in CGFloat(m - r.from * 60) * w / CGFloat((r.to - r.from) * 60) }
            let now = x(r.now)
            ZStack(alignment: .topLeading) {
                ZStack(alignment: .topLeading) {
                    inks.track
                    ForEach(Array(r.pieces.enumerated()), id: \.offset) { _, p in
                        let a = x(p.from), b = max(x(p.to) - 1, a + 6), lane = height / CGFloat(p.lanes)
                        // In one colour there is no card colour to cut the mark out with: the piece itself stops at it.
                        ForEach(Array((inks.mono && a < now && now < b ? [(a, now - 3), (now + 3, b)] : [(a, b)]).enumerated()), id: \.offset) { _, s in
                            RoundedRectangle(cornerRadius: min(5, lane / 3), style: .continuous).fill(inks.block(p.line.color).bar)
                                .frame(width: max(0, s.1 - s.0), height: lane - (p.lanes > 1 ? 1 : 0)).offset(x: s.0, y: lane * CGFloat(p.lane))
                        }
                    }
                }
                .frame(width: w, height: height)
                .clipShape(RoundedRectangle(cornerRadius: 9, style: .continuous))
                .offset(y: 3)
                if !inks.mono { Rectangle().fill(inks.card).frame(width: 6, height: height + 6).offset(x: now - 3) }
                RoundedRectangle(cornerRadius: 1).fill(inks.now).frame(width: 2, height: height + 6).offset(x: now - 1)
                ForEach(r.ticks(width: w, label: 40), id: \.self) { h in
                    let at = x(h * 60)
                    Text(words.hour(h)).ink(WidgetSize.side, .regular, inks.secondary).monospacedDigit().fixedSize()
                        .frame(width: 60, alignment: h == r.from ? .leading : h == r.to ? .trailing : .center)
                        .offset(x: h == r.from ? 0 : h == r.to ? w - 60 : at - 30, y: height + 9)
                }
            }
        }
        .frame(height: height + 23)
        .accessibilityHidden(true)
    }
}
