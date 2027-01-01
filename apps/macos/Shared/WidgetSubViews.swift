import AppIntents
import SwiftUI
import WidgetKit

/// The next renewals: one on the small size, three on the medium one, late ones first. No amounts, anybody can see a desktop.
struct SubsWidgetView: View {
    let snapshot: WidgetSnapshot
    let day: WidgetDay
    let family: WidgetFamily
    var pretend: WidgetRenderingMode?

    private static let page = WidgetLink.area("subscriptions")
    private static let room = 3

    var body: some View {
        let today = snapshot.subs?.first { $0.stamp == day.stamp }
        WidgetShell(snapshot: snapshot, pretend: pretend) { inks in
            if let today, today.ready {
                if family == .systemSmall, let next = today.next {
                    small(next, inks)
                } else if family != .systemSmall, !today.rows.isEmpty {
                    list(today, inks)
                } else {
                    note("No renewals", inks)
                }
            } else {
                note(today == nil ? "Open ZenTask" : "Pick a currency", inks)
            }
        }
        .widgetURL((family == .systemSmall ? today?.next.map { .subscription($0.id) } ?? Self.page : Self.page).url)
    }

    private func note(_ text: String, _ inks: WidgetInks) -> some View {
        Text(text).ink(WidgetSize.title, .regular, inks.secondary).frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func small(_ next: WidgetSnapshot.Sub, _ inks: WidgetInks) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            WidgetTile(icon: next.icon, letter: next.letter, tone: next.tone, size: 40)
            Spacer(minLength: 0)
            Text(next.name).ink(15, .bold, inks.text, lines: 2)
            Text(next.day).ink(WidgetSize.caption, .regular, inks.text)
            Text(next.away).ink(WidgetSize.caption, .regular, inks.secondary)
        }
        .padding(16)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    private func list(_ s: WidgetSnapshot.Subs, _ inks: WidgetInks) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .firstTextBaseline) {
                Text("Renewals").ink(16, .bold, inks.text)
                Spacer(minLength: 8)
                if s.needs > 0 { Text(s.needs == 1 ? "1 needs you" : "\(s.needs) need you").ink(WidgetSize.caption, .regular, inks.secondary) }
            }
            .frame(height: 20)
            .padding(.bottom, 6)
            ForEach(s.rows.prefix(Self.room)) { SubsWidgetRow(sub: $0) }
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 14)
    }
}

private struct SubsWidgetRow: View {
    @Environment(\.widgetInks) private var inks
    let sub: WidgetSnapshot.Sub

    private static let height: CGFloat = 34

    private struct Style: ToggleStyle {
        let color: Color
        func makeBody(configuration c: Configuration) -> some View { if c.isOn { WidgetCheck() } else { WidgetRing(color: color) } }
    }

    var body: some View {
        HStack(spacing: 0) {
            if sub.byHand || sub.late {
                Toggle(isOn: sub.paid, intent: WidgetTickIntent(sub: sub)) { Text("Paid") }
                    .toggleStyle(Style(color: sub.late ? inks.overdue : inks.accent))
                    .frame(width: WidgetSize.lead, height: Self.height, alignment: .leading)
                    .contentShape(Rectangle())
                    .accessibilityLabel("Paid, \(sub.name)")
                    .id("\(sub.id)@\(sub.due)")
            } else {
                Image(systemName: "repeat").font(.system(size: 11, weight: .semibold)).foregroundStyle(inks.secondary)
                    .frame(width: WidgetSize.ring).frame(width: WidgetSize.lead, height: Self.height, alignment: .leading)
                    .accessibilityHidden(true)
            }
            Link(destination: WidgetLink.subscription(sub.id).url) {
                HStack(spacing: 10) {
                    WidgetTile(icon: sub.icon, letter: sub.letter, tone: sub.tone, size: 24)
                    Text(sub.name).ink(WidgetSize.title, .semibold, inks.text)
                    Spacer(minLength: 8)
                    Text(sub.paid ? "Paid" : sub.line).ink(WidgetSize.caption, .regular, sub.late && !sub.paid ? inks.overdue : inks.secondary).fixedSize()
                }
                .frame(height: Self.height)
                .contentShape(Rectangle())
            }
        }
        .frame(height: Self.height)
    }
}
