import SwiftUI
@preconcurrency import ZenTaskShared

/// Rewards (rail ⌘8): this week's quests, the store where coins are spent, and the badges.
struct RewardsView: View {
    @Environment(HabitsModel.self) private var habits
    @State private var sheet: RewardSheet?
    @State private var deleting: StoreItem?
    /// What was just bought: its price turns into Undo for a while.
    @State private var bought: Purchase?
    @State private var shelfWidth: CGFloat = 0

    enum RewardSheet: Identifiable, Hashable {
        case new, edit(String), badges
        var id: String { switch self { case .new: "new"; case .edit(let id): "edit:" + id; case .badges: "badges" } }
    }

    private struct Purchase: Equatable { let itemId: String; let entryId: String }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Theme.Space.m) {
                AreaHeader(title: "Rewards", subtitle: "") {
                    if let board = habits.rewards {
                        ShieldPill(count: board.shields)
                        CoinPill(text: board.coins.formatted(), large: true)
                    }
                }
                if let board = habits.rewards {
                    SectionTitle("Quests")
                    HStack(spacing: Theme.Space.m) { ForEach(board.quests, id: \.id) { QuestCard(quest: $0) } }
                    SectionTitle("Habit Store") { AddButton(help: "New reward") { sheet = .new } }
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: Theme.Rewards.itemMin), spacing: Theme.Space.m)], spacing: Theme.Space.m) {
                        ForEach(board.store, id: \.id) { item in store(item) }
                        addTile
                    }
                    SectionTitle("Badges") {
                        Button("\(board.earnedBadges) of \(board.badges.count)") { sheet = .badges }
                            .buttonStyle(.plain).font(.body.weight(.semibold)).foregroundStyle(.tint)
                            .help("All badges")
                    }
                    HStack(alignment: .top, spacing: 0) {
                        ForEach(board.shelf.prefix(max(4, Int(shelfWidth / Theme.Rewards.shelfItem))), id: \.id) { BadgeCell(badge: $0).frame(maxWidth: .infinity) }
                    }
                    .frame(maxWidth: .infinity)
                    .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { shelfWidth = $0 }
                }
            }
            .padding(Theme.Habits.edge)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .onAppear { habits.start(); habits.setVisible(true) }
        .onDisappear { habits.setVisible(false) }
        .sheet(item: $sheet) { s in
            switch s {
            case .new: RewardEditor(id: nil).environment(habits)
            case .edit(let id): RewardEditor(id: id).environment(habits)
            case .badges: BadgesSheet().environment(habits)
            }
        }
        .confirmationDialog("Delete the reward \"\(deleting?.name ?? "")\"?", isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } })) {
            Button("Delete", role: .destructive) {
                if let d = deleting { habits.core.habits.deleteReward(id: d.id) }
                deleting = nil
            }
            Button("Cancel", role: .cancel) { deleting = nil }
        } message: { Text("It leaves the store on every device. Coins already spent on it stay spent.") }
    }

    private var isShield: (StoreItem) -> Bool { { $0.icon == DrawnArt.shieldId } }

    private func store(_ item: StoreItem) -> some View {
        VStack(spacing: Theme.Space.m) {
            RewardTile(icon: item.icon, tone: item.tone, size: Theme.Rewards.tile)
            Text(item.name).font(.body.weight(.semibold)).lineLimit(1)
            if let bought, bought.itemId == item.id {
                Button("Undo") { habits.core.habits.undoBuy(entryId: bought.entryId); self.bought = nil }
                    .buttonStyle(PriceStyle(progress: 0))
                    .task(id: bought) {
                        try? await _Concurrency.Task.sleep(for: .seconds(Theme.Rewards.undoSeconds))
                        if !_Concurrency.Task.isCancelled, self.bought == bought { withMotion { self.bought = nil } }
                    }
            } else {
                Button { buy(item) } label: {
                    HStack(spacing: Theme.Habits.coinGap) {
                        if item.owned { Image(systemName: "checkmark"); Text("Bought") } else { Text(Int(item.price).formatted()).monospacedDigit(); Coin(size: Theme.Rewards.priceCoin) }
                    }
                }
                .buttonStyle(PriceStyle(progress: item.owned ? 0 : item.progress))
                .disabled(!item.affordable || item.owned)
                .help(item.owned ? "Bought once" : item.affordable ? "Buy" : "\(Int(item.price) - Int(habits.coins)) coins to go")
                .accessibilityLabel("\(item.name), \(item.price) coins")
            }
        }
        .padding(.horizontal, Theme.Space.m)
        .padding(.top, Theme.Space.l)
        .padding(.bottom, Theme.Space.m)
        .frame(maxWidth: .infinity)
        .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
        .contextMenu {
            if !isShield(item) {
                Button("Edit…", systemImage: "pencil") { sheet = .edit(item.id) }
                Divider()
                Button("Delete…", systemImage: "trash", role: .destructive) { deleting = item }
            }
        }
    }

    private func buy(_ item: StoreItem) {
        guard let entry = habits.core.habits.buy(itemId: item.id) else { return }
        withMotion { bought = Purchase(itemId: item.id, entryId: entry) }
    }

    private var addTile: some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous)
        return Button { sheet = .new } label: {
            Image(systemName: "plus").font(.title2)
                .foregroundStyle(Palette.secondaryText)
                .frame(maxWidth: .infinity, minHeight: Theme.Rewards.itemHeight)
                .overlay(shape.strokeBorder(Palette.border, style: StrokeStyle(lineWidth: Theme.Habits.ring, dash: Theme.Habits.dash)))
                .contentShape(shape)
        }
        .buttonStyle(.plain)
        .help("New reward")
        .accessibilityLabel("New reward")
    }
}

private struct SectionTitle<Trailing: View>: View {
    let title: String
    @ViewBuilder let trailing: Trailing

    init(_ title: String, @ViewBuilder trailing: () -> Trailing = { EmptyView() }) {
        self.title = title
        self.trailing = trailing()
    }

    var body: some View {
        HStack { Text(title).font(.title3.weight(.semibold)); Spacer(); trailing }
            .frame(minHeight: Theme.AddButton.size)
            .padding(.top, Theme.Space.xs)
    }
}

/// How many missed days are covered.
private struct ShieldPill: View {
    let count: Int32

    var body: some View {
        let teal = DrawnArt.tone("teal")
        HStack(spacing: Theme.Habits.coinGap) {
            if let glyph = DrawnArt.reward(DrawnArt.shieldId) { DrawnGlyph(glyph: glyph, tone: "teal", size: Theme.Rewards.pillIcon) }
            Text("\(count)").font(.title3.weight(.bold).monospacedDigit()).contentTransition(.numericText())
        }
        .foregroundStyle(teal.ink)
        .padding(.horizontal, Theme.Space.m)
        .frame(height: Theme.Rewards.pillHeight)
        .background(teal.tile, in: Capsule())
        .fixedSize()
        .help("Streak shields: each one saves a run of 7 or more from one missed day")
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(count) streak shields")
    }
}

private struct QuestCard: View {
    @Environment(HabitsModel.self) private var habits
    let quest: HabitQuest

    var body: some View {
        HStack(spacing: Theme.Space.m) {
            ZStack {
                Circle().stroke(Palette.track, lineWidth: Theme.Habits.levelWidth).padding(Theme.Habits.levelWidth / 2)
                Circle().trim(from: 0, to: quest.goal > 0 ? Double(quest.done) / Double(quest.goal) : 0)
                    .stroke(Palette.doneFill, style: StrokeStyle(lineWidth: Theme.Habits.levelWidth, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                    .padding(Theme.Habits.levelWidth / 2)
                IconTile(iconId: quest.iconId, emoji: HabitLook.emoji(quest.emoji), tone: quest.tone, size: Theme.Rewards.quest - Theme.Habits.levelInset * 2, round: true)
            }
            .frame(width: Theme.Rewards.quest, height: Theme.Rewards.quest)
            VStack(alignment: .leading, spacing: 0) {
                Text(quest.title).font(.body.weight(.semibold)).lineLimit(2)
                Text("\(quest.done) of \(quest.goal)").font(.callout).foregroundStyle(Palette.secondaryText).monospacedDigit()
            }
            Spacer(minLength: 0)
            if quest.claimed {
                Image(systemName: "checkmark").font(.body.weight(.bold)).foregroundStyle(Palette.goodInk).padding(.trailing, Theme.Space.s).accessibilityLabel("Taken")
            } else {
                Button { _ = habits.core.habits.claim(questId: quest.id) } label: {
                    HStack(spacing: Theme.Habits.coinGap) { Text("+\(quest.coins)").monospacedDigit(); Coin(size: Theme.Rewards.priceCoin) }
                }
                .buttonStyle(QuestStyle(ready: quest.ready))
                .disabled(!quest.ready)
                .help(quest.ready ? "Take the coins" : "")
            }
        }
        .padding(Theme.Space.m)
        .frame(maxWidth: .infinity)
        .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
    }
}

private struct QuestStyle: ButtonStyle {
    let ready: Bool

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.callout.weight(.bold))
            .foregroundStyle(ready ? AnyShapeStyle(Palette.onGold) : AnyShapeStyle(Palette.secondaryText))
            .padding(.horizontal, Theme.Space.m)
            .frame(height: Theme.Habits.primaryHeight)
            .background(ready ? AnyShapeStyle(DrawnArt.tone("gold").main) : AnyShapeStyle(Palette.track), in: Capsule())
            .fixedSize()
            .contentShape(Capsule())
            .opacity(configuration.isPressed ? Theme.Opacity.archived : 1)
    }
}

/// A price: gold when the coins are there, else filled as far as they go.
private struct PriceStyle: ButtonStyle {
    let progress: Double

    func makeBody(configuration: Configuration) -> some View {
        let gold = DrawnArt.tone("gold")
        configuration.label
            .font(.body.weight(.bold))
            .foregroundStyle(progress >= 1 ? AnyShapeStyle(gold.ink) : AnyShapeStyle(.primary))
            .frame(maxWidth: .infinity)
            .frame(height: Theme.Habits.primaryHeight)
            .background {
                GeometryReader { geo in
                    Rectangle().fill(progress >= 1 ? gold.tile : Palette.track)
                    if progress < 1 { Rectangle().fill(gold.main.opacity(Theme.Rewards.fill)).frame(width: geo.size.width * progress) }
                }
                .clipShape(Capsule())
            }
            .contentShape(Capsule())
            .opacity(configuration.isPressed ? Theme.Opacity.archived : 1)
    }
}

/// A badge, its name, and how far a locked one is.
struct BadgeCell: View {
    let badge: HabitBadge
    var showsProgress = true

    var body: some View {
        VStack(spacing: Theme.Space.xs) {
            BadgeArt(id: badge.id, earned: badge.earned, height: Theme.Rewards.badge)
            Text(badge.name).font(.callout.weight(.semibold)).foregroundStyle(badge.earned ? AnyShapeStyle(.primary) : AnyShapeStyle(Palette.secondaryText)).lineLimit(1)
            if showsProgress, !badge.earned { Text("\(badge.progress) of \(badge.goal)").font(.callout).foregroundStyle(Palette.secondaryText).monospacedDigit() }
        }
        .help(badge.earned ? badge.name : "\(badge.name): \(badge.progress) of \(badge.goal)")
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(badge.earned ? "\(badge.name), earned" : "\(badge.name), \(badge.progress) of \(badge.goal)")
    }
}

/// Every badge by family.
struct BadgesSheet: View {
    @Environment(HabitsModel.self) private var habits
    @Environment(\.dismiss) private var dismiss

    private static let families: [(String, String)] = [
        (HabitBadges.shared.STREAK, "In a row"), (HabitBadges.shared.DONE, "Times done"), (HabitBadges.shared.CLEAN, "Clean days"), (HabitBadges.shared.SPECIAL, "Special"),
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.l) {
            HStack {
                Text("Badges").font(.title2.weight(.bold))
                Spacer()
                Button("Done") { dismiss() }.keyboardShortcut(.defaultAction)
            }
            Grid(horizontalSpacing: Theme.Space.l, verticalSpacing: Theme.Space.xl) {
                ForEach(Self.families, id: \.0) { family, title in
                    GridRow {
                        Text(title).font(.body.weight(.semibold)).gridColumnAlignment(.leading)
                        ForEach((habits.rewards?.badges ?? []).filter { $0.family == family }, id: \.id) { BadgeCell(badge: $0, showsProgress: false).frame(maxWidth: .infinity) }
                    }
                }
            }
        }
        .padding(Theme.Space.xl)
        .frame(width: Theme.Rewards.badgesWidth)
        .onExitCommand { dismiss() }
    }
}
