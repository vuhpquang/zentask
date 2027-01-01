import SwiftUI
@preconcurrency import ZenTaskShared

extension View {
    /// Keeps the model read while this is on screen.
    func subsInUse(_ subs: SubsModel) -> some View {
        onAppear { subs.start(); subs.setVisible(true) }.onDisappear { subs.setVisible(false) }
    }
}

// MARK: Today

/// "Renewals" on Today: what is due, late or paid today, ticked off in place.
struct RenewalsSection: View {
    @Environment(SubsModel.self) private var subs
    let rows: [SubRow]
    let select: (String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Card.captionGap) {
            CardCaption("Renewals")
            VStack(spacing: 0) {
                ForEach(rows, id: \.sub.id) { row in
                    SubListRow(row: row, selected: subs.todaySelection == row.sub.id, plain: true) { select(row.sub.id) }
                        .cardSlice(first: row.sub.id == rows.first?.sub.id, last: row.sub.id == rows.last?.sub.id)
                }
            }
        }
    }
}

// MARK: Calendar

/// What one date is, in front of its name: late, failed, paid, pays itself, by hand.
struct SubDaySign: View {
    let day: SubDay

    var body: some View {
        switch day.state {
        case .paid: Image(systemName: "checkmark.circle.fill").foregroundStyle(Palette.doneFill)
        case .failed: Image(systemName: "xmark.circle")
        case .late: Image(systemName: "circle")
        default: Image(systemName: day.byHand ? "circle" : "repeat")
        }
    }
}

/// The card of a date on the calendar.
struct SubDayCard: View {
    @Environment(SubsModel.self) private var subs
    @Environment(\.dismiss) private var dismiss
    let day: SubDay

    var body: some View {
        if let row = subs.details(day.subId)?.row {
            VStack(alignment: .leading, spacing: Theme.Space.l) {
                HStack(spacing: Theme.Space.m) {
                    SubTile(row: row, size: Theme.Subs.cardTile)
                    SubWords(name: row.sub.name, line: day.line, amount: day.amountText, late: day.needs)
                    Spacer(minLength: 0)
                }
                HStack(spacing: Theme.Space.s) {
                    if day.state == .paid {
                        button("Not paid", .quiet) { subs.notPaid(day.subId, day.due) }
                    } else if day.needs || day.byHand {
                        button("Paid", .primary) { subs.pay(day.subId, day.due) }
                    }
                    if day.state == .failed { button("Skip", .quiet) { subs.skip(day.subId, day.due) } }
                    button("Open", .soft) { LinkRouter.open(.subscription(day.subId)) }
                }
            }
            .padding(Theme.Space.l)
            .frame(width: Theme.Calendar.popoverWidth)
            .subsInUse(subs)
        }
    }

    private func button(_ title: String, _ role: HabitButtonStyle.Role, _ work: @escaping () -> Void) -> some View {
        Button { work(); dismiss() } label: { Text(title).frame(maxWidth: .infinity) }.buttonStyle(SubWideButtonStyle(role: role))
    }
}
