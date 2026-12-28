import SwiftUI
@preconcurrency import ZenTaskShared

/// New or Edit reward: examples, a preview of its card, name, drawing, colour, price, and whether it can be bought again.
struct RewardEditor: View {
    @Environment(HabitsModel.self) private var habits
    @Environment(\.dismiss) private var dismiss
    let id: String?
    @State private var name = ""
    @State private var icon = "boba"
    @State private var tone = "amber"
    @State private var price = 80
    @State private var again = true
    @State private var loaded = false
    @FocusState private var naming: Bool

    private static let examples = ["boba", "bowl", "movie", "game", "bed", "gift"]
    private static let prices = [80, 200, 800, 3000]

    private var isValid: Bool { !name.trimmingCharacters(in: .whitespaces).isEmpty && price > 0 }

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.l) {
            Text(id == nil ? "New reward" : "Edit reward").font(.title2.weight(.bold))
            if id == nil {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: Theme.Space.s), count: 3), spacing: Theme.Space.s) {
                    ForEach(DrawnArt.rewardIcons.filter { Self.examples.contains($0.id) }) { r in
                        ChoiceTile(selected: icon == r.id && name == r.name, height: Theme.Habits.nameHeight - Theme.Space.s) {
                            HStack(spacing: Theme.Space.s) {
                                if let glyph = DrawnArt.reward(r.id) { DrawnGlyph(glyph: glyph, tone: r.tone, size: Theme.Habits.chipIcon) }
                                Text(r.name).font(.body.weight(.semibold)).lineLimit(1)
                                Spacer(minLength: 0)
                            }
                            .padding(.horizontal, Theme.Space.m)
                        } action: { use(r) }
                    }
                }
            }
            HStack(alignment: .top, spacing: Theme.Space.l) {
                preview
                VStack(alignment: .leading, spacing: Theme.Space.m) {
                    TextField("Name", text: $name)
                        .textFieldStyle(.plain)
                        .font(.title3.weight(.semibold))
                        .focused($naming)
                        .padding(.horizontal, Theme.Card.rowPadding)
                        .frame(height: Theme.Habits.nameHeight)
                        .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(naming ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.border), lineWidth: naming ? Theme.Card.selected : Theme.Card.border))
                    TonePicker(tone: $tone)
                    RewardIconGrid(icon: $icon, tone: tone)
                    VStack(spacing: 0) {
                        SettingRow(glyph: .symbol("circle.circle"), title: "Price") {
                            ForEach(Self.prices, id: \.self) { p in
                                ChoiceTile(selected: price == p, height: Theme.Habits.buttonHeight) {
                                    Text(p.formatted()).font(.body.weight(.semibold)).padding(.horizontal, Theme.Space.s)
                                } action: { price = p }
                                .fixedSize()
                            }
                            TextField("Price", value: $price, format: .number).textFieldStyle(.roundedBorder).multilineTextAlignment(.trailing).frame(width: Theme.Rewards.priceField)
                        }
                        SettingRow(glyph: .symbol("repeat"), title: "Buy again") {
                            Toggle("Buy again", isOn: $again).labelsHidden().toggleStyle(.switch)
                        }
                    }
                    .padding(.horizontal, Theme.Card.rowPadding)
                    .padding(.vertical, Theme.Space.xs)
                    .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
                }
            }
            HStack {
                Button("Cancel", role: .cancel) { dismiss() }.keyboardShortcut(.cancelAction)
                Spacer()
                Button(id == nil ? "Create" : "Save", action: save).keyboardShortcut(.defaultAction).buttonStyle(.borderedProminent).disabled(!isValid)
            }
            .controlSize(.large)
        }
        .padding(Theme.Space.xl)
        .frame(width: Theme.Rewards.editorWidth)
        .onAppear(perform: load)
    }

    private var preview: some View {
        VStack(spacing: Theme.Space.m) {
            VStack(spacing: Theme.Space.m) {
                RewardTile(icon: icon, tone: tone, size: Theme.Rewards.previewTile)
                Text(name.isEmpty ? "Name" : name).font(.title3.weight(.semibold)).foregroundStyle(name.isEmpty ? AnyShapeStyle(Palette.secondaryText) : AnyShapeStyle(.primary)).lineLimit(2).multilineTextAlignment(.center)
                HStack(spacing: Theme.Habits.coinGap) { Text(price.formatted()).monospacedDigit(); Coin(size: Theme.Rewards.priceCoin) }
                    .font(.body.weight(.bold))
                    .foregroundStyle(DrawnArt.tone("gold").ink)
                    .frame(maxWidth: .infinity)
                    .frame(height: Theme.Habits.primaryHeight)
                    .background(DrawnArt.tone("gold").tile, in: Capsule())
            }
            .padding(Theme.Card.rowPadding)
            .padding(.top, Theme.Space.s)
            .frame(width: Theme.Rewards.previewWidth)
            .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
            if let days = habits.rewards?.daysFor(price: Int32(clamping: max(1, price))) {
                Label(days == 1 ? "1 day of habits" : "\(days) days of habits", systemImage: "clock").font(.callout).foregroundStyle(Palette.secondaryText)
            }
        }
    }

    private func use(_ r: DrawnArt.RewardIcon) {
        name = r.name
        icon = r.id
        tone = r.tone
        price = r.price
        again = r.price < 800
    }

    private func load() {
        guard !loaded else { return }
        loaded = true
        guard let id, let reward = habits.core.habits.reward(id: id) else { naming = true; return }
        name = reward.name
        icon = reward.icon
        tone = reward.tone
        price = Int(reward.price)
        again = reward.again
    }

    private func save() {
        guard isValid else { return }
        habits.core.habits.saveReward(id: id, name: name, icon: icon, tone: tone, price: Int32(clamping: price), again: again)
        dismiss()
    }
}

/// Every drawing: the ones made for treats first, then the habits' by group; or what a search finds.
private struct RewardIconGrid: View {
    @Binding var icon: String
    let tone: String
    @State private var search = ""

    private struct Item: Identifiable { let id: String; let name: String }

    private static let treats = DrawnArt.rewardIcons.map { Item(id: $0.id, name: $0.name) }
    private static let groups: [(title: String, items: [Item])] = {
        let taken = Set(treats.map(\.id))
        return [("Treats", treats)] + HabitIcons.shared.GROUPS.map { group in
            (group, HabitIcons.shared.ALL.filter { $0.group == group && !taken.contains($0.id) }.map { Item(id: $0.id, name: $0.name) })
        }.filter { !$0.1.isEmpty }
    }()

    private var found: [Item] {
        let treats = Self.treats.filter { $0.name.localizedCaseInsensitiveContains(search.trimmingCharacters(in: .whitespaces)) }
        return treats + HabitIcons.shared.search(text: search).filter { i in !treats.contains { $0.id == i.id } }.map { Item(id: $0.id, name: $0.name) }
    }

    var body: some View {
        VStack(spacing: Theme.Space.s) {
            TextField("Search \(Self.groups.reduce(0) { $0 + $1.items.count }) icons", text: $search).textFieldStyle(.roundedBorder)
            ScrollViewReader { scroll in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: Theme.Space.m) {
                        if search.trimmingCharacters(in: .whitespaces).isEmpty {
                            ForEach(Self.groups, id: \.title) { group in
                                VStack(alignment: .leading, spacing: Theme.Space.s) {
                                    Text(group.title).font(.callout.weight(.semibold)).foregroundStyle(Palette.secondaryText)
                                    grid(group.items)
                                }
                                .id(group.title)
                            }
                        } else if found.isEmpty {
                            Text("No icons found").foregroundStyle(Palette.secondaryText).frame(maxWidth: .infinity).padding(.vertical, Theme.Space.xl)
                        } else { grid(found) }
                    }
                    .padding(Theme.Space.xxs)
                    .padding(.trailing, Theme.Space.s)
                }
                .frame(height: Theme.Rewards.iconsHeight)
                // Editing: start where the reward's own icon is.
                .onAppear { if let group = Self.groups.first(where: { $0.items.contains { $0.id == icon } }), group.title != "Treats" { scroll.scrollTo(group.title, anchor: .top) } }
            }
        }
    }

    private func grid(_ items: [Item]) -> some View {
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: Theme.Space.s), count: 6), spacing: Theme.Space.s) {
            ForEach(items) { item in
                ChoiceTile(selected: icon == item.id, height: Theme.Rewards.iconCell) {
                    if let glyph = DrawnArt.reward(item.id) { DrawnGlyph(glyph: glyph, tone: tone, size: Theme.Rewards.iconSize) }
                } action: { icon = item.id }
                .help(item.name)
                .accessibilityLabel(item.name)
            }
        }
    }
}
