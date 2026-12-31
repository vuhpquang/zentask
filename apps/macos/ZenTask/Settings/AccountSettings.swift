import CoreImage.CIFilterBuiltins
import SwiftUI
@preconcurrency import ZenTaskShared

/// Settings → Account & sync: signing in (a phone's scan beside the password), and the devices that are signed in.
struct AccountSettings: View {
    @Environment(AppModel.self) private var model
    /// The tick stays for a moment before the devices take its place.
    @State private var celebrating = false

    var body: some View {
        Form {
            Section {
                LabeledContent("Server", value: model.serverHost)
                if model.signedIn {
                    LabeledContent("Status") {
                        HStack(spacing: Theme.Space.m) {
                            if model.syncFailed {
                                ProblemLabel(text: model.syncText)
                            } else {
                                Label(model.syncText, systemImage: "checkmark.icloud").foregroundStyle(.secondary)
                            }
                            Button("Sync now") { model.syncNow() }
                                .keyboardShortcut("r", modifiers: .command)
                        }
                    }
                }
            }
            if model.signedIn && !celebrating {
                DevicesSections(account: model.account)
            } else {
                Section { SignInCard(account: model.account) }
            }
        }
        .formStyle(.grouped)
        .onChange(of: model.signedIn) { _, now in
            guard now, model.account.step == .done else { celebrating = false; return }
            celebrating = true
            _Concurrency.Task {
                try? await _Concurrency.Task.sleep(for: .seconds(Theme.SignIn.tickStays))
                celebrating = false
            }
        }
    }
}

// MARK: Signing in

private struct SignInCard: View {
    @Environment(AppModel.self) private var model
    let account: AccountModel

    var body: some View {
        Group {
            switch account.step {
            case .off: PasswordForm()
            case .done: PhoneHalf(account: account).frame(maxWidth: .infinity)
            default:
                HStack(spacing: Theme.Space.l) {
                    PhoneHalf(account: account).frame(width: Theme.SignIn.half)
                    Divider()
                    PasswordForm()
                }
            }
        }
        .padding(.vertical, Theme.Space.s)
        .background { WindowVisibilityReader { account.card(visible: $0) } }
        .onDisappear { account.cardClosed() }
    }
}

private struct PasswordForm: View {
    @Environment(AppModel.self) private var model
    @State private var password = ""

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.s) {
            Text("Password").font(.headline)
            SecureField("Password", text: $password)
                .labelsHidden()
                .textFieldStyle(.roundedBorder)
                .onSubmit(signIn)
            if let error = model.signInError { ProblemLabel(text: error).font(.callout) }
            HStack {
                Spacer()
                if model.signingIn { ProgressView().controlSize(.small) }
                Button("Sign in", action: signIn)
                    .keyboardShortcut(.defaultAction)
                    .disabled(password.isEmpty || model.signingIn)
            }
        }
        .frame(maxWidth: .infinity)
    }

    private func signIn() {
        let typed = password
        _Concurrency.Task {
            await model.signIn(password: typed)
            if model.signedIn { password = "" }
        }
    }
}

/// The code, then the number to pick on the phone, then how it ended: always one square under one title.
private struct PhoneHalf: View {
    let account: AccountModel

    var body: some View {
        VStack(spacing: Theme.Space.m) {
            Text(title).font(.headline).lineLimit(1).fixedSize()
            square.frame(width: Theme.SignIn.square, height: Theme.SignIn.square)
            if account.step != .done { footer.frame(height: Theme.SignIn.footer) }
        }
        .accessibilityElement(children: .contain)
    }

    private var title: String {
        switch account.step {
        case .pick: "Pick this number on your phone"
        case .expired: "Code expired"
        case .refused: "Refused on your phone"
        case .done: "Signed in"
        default: "Scan with your phone"
        }
    }

    @ViewBuilder
    private var square: some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous)
        switch account.step {
        case .off, .asking:
            ProgressView().controlSize(.small).frame(maxWidth: .infinity, maxHeight: .infinity).background(Palette.track, in: shape)
        case .scan(_, let link, _):
            QrCodeImage(text: link)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(.white, in: shape) // a scanner wants black on white, in the dark too
                .overlay(shape.strokeBorder(Palette.border, lineWidth: Theme.Card.border))
        case .pick(let number, _):
            Text(verbatim: "\(number)")
                .font(.system(size: Theme.SignIn.number, weight: .bold))
                .monospacedDigit()
                .foregroundStyle(Palette.railSelectedInk)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Palette.railSelected, in: shape)
        case .expired(let link):
            ZStack {
                QrCodeImage(text: link, ink: .primary).opacity(Theme.SignIn.ended).accessibilityHidden(true)
                newCode
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .overlay(shape.strokeBorder(Palette.border, lineWidth: Theme.Card.border))
        case .refused:
            VStack(spacing: Theme.Space.l) {
                Image(systemName: "xmark").font(.system(size: Theme.SignIn.mark, weight: .medium)).foregroundStyle(Palette.missedDayInk).accessibilityHidden(true)
                newCode
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Palette.missedDay, in: shape)
        case .done:
            Image(systemName: "checkmark").font(.system(size: Theme.SignIn.mark, weight: .medium)).foregroundStyle(Palette.goodInk).accessibilityHidden(true)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Palette.goodSoft, in: shape)
        case .problem(let message):
            VStack(spacing: Theme.Space.m) {
                Text(message).font(.callout).multilineTextAlignment(.center)
                Button("Try again") { account.newCode() }
            }
            .padding(Theme.Space.l)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Palette.track, in: shape)
        }
    }

    private var newCode: some View {
        Button { account.newCode() } label: { Label("New code", systemImage: "arrow.clockwise") }
            .buttonStyle(.borderedProminent)
    }

    @ViewBuilder
    private var footer: some View {
        switch account.step {
        case .scan(let code, _, let until):
            HStack(spacing: Theme.Space.l) {
                Text(verbatim: QrLink.shared.spaced(code: code))
                    .font(.headline).tracking(Theme.SignIn.codeTracking)
                    .textSelection(.enabled)
                Countdown(until: until)
            }
        case .pick(_, let until): Countdown(until: until)
        default: Color.clear
        }
    }

    private struct Countdown: View {
        let until: Date

        var body: some View {
            TimelineView(.periodic(from: until, by: 1)) { context in
                Label {
                    Text(verbatim: DeviceText.shared.left(until: Self.ms(until), now: Self.ms(context.date))).monospacedDigit()
                } icon: {
                    Image(systemName: "clock")
                }
                .labelStyle(.titleAndIcon)
                .foregroundStyle(Palette.secondaryText)
            }
        }

        private static func ms(_ date: Date) -> Int64 { Int64(date.timeIntervalSince1970 * 1000) }
    }
}

/// A QR code in whole-point modules, so its edges stay sharp on a 1x screen.
struct QrCodeImage: View {
    let text: String
    var ink: Color = .black

    var body: some View {
        if let modules = Self.modules(text) {
            let count = modules.count
            let side = floor((Theme.SignIn.square - Theme.SignIn.quiet * 2) / CGFloat(count))
            Canvas { context, _ in
                var path = Path()
                for (y, row) in modules.enumerated() {
                    for (x, dark) in row.enumerated() where dark {
                        path.addRect(CGRect(x: CGFloat(x) * side, y: CGFloat(y) * side, width: side, height: side))
                    }
                }
                context.fill(path, with: .color(ink), style: FillStyle(antialiased: false))
            }
            .frame(width: side * CGFloat(count), height: side * CGFloat(count))
            .accessibilityLabel("QR code")
        }
    }

    /// Core Image's code without its margin, one Bool a module.
    static func modules(_ text: String) -> [[Bool]]? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        filter.correctionLevel = "M"
        guard let image = filter.outputImage, let cg = CIContext().createCGImage(image, from: image.extent, format: .L8, colorSpace: CGColorSpaceCreateDeviceGray()),
              let data = cg.dataProvider?.data as Data? else { return nil }
        let rows = (0..<cg.height).map { y in (0..<cg.width).map { x in data[y * cg.bytesPerRow + x] < 128 } }
        let used = rows.indices.filter { rows[$0].contains(true) }
        guard let first = used.first, let last = used.last else { return nil }
        return rows[first...last].map { Array($0[first...last]) }
    }
}

// MARK: Devices

private struct DevicesSections: View {
    @Environment(AppModel.self) private var model
    let account: AccountModel
    @State private var leaving: DeviceInfo?
    @State private var leavingOthers = false
    @State private var password = ""

    var body: some View {
        @Bindable var account = account
        Section("Devices") {
            if let info = account.info {
                ForEach(info.devices, id: \.id) { device in
                    DeviceRow(device: device) { leaving = device }
                }
            } else if account.problem == nil {
                ProgressView().controlSize(.small).frame(maxWidth: .infinity)
            }
            if let problem = account.problem {
                HStack {
                    ProblemLabel(text: problem)
                    Spacer()
                    Button("Try again") { _Concurrency.Task { await account.load() } }
                }
            }
        }
        .task { await account.load() }
        .confirmationDialog(leaving.map { "Sign out \($0.name)?" } ?? "", isPresented: Binding(get: { leaving != nil }, set: { if !$0 { leaving = nil } }), presenting: leaving) { device in
            if letIn(device).isEmpty {
                Button("Sign out", role: .destructive) { signOut(device, all: false) }
            } else {
                Button("Sign out all \(letIn(device).count + 1)", role: .destructive) { signOut(device, all: true) }
                Button("Only \(device.name)", role: .destructive) { signOut(device, all: false) }
            }
            Button("Cancel", role: .cancel) {}
        } message: { device in
            if !letIn(device).isEmpty { Text("It let in \(DeviceText.shared.names(devices: letIn(device)))") }
        }

        if let info = account.info {
            Section {
                Toggle("Sign in with a phone", isOn: Binding(get: { info.phoneSignIn }, set: { on in _Concurrency.Task { await account.setPhoneSignIn(on) } }))
                if info.devices.count > 1 {
                    LabeledContent("Other devices") {
                        Button("Sign out all…", role: .destructive) { leavingOthers = true }.foregroundStyle(Palette.overdue)
                    }
                }
            }
            .confirmationDialog("Sign out all other devices?", isPresented: $leavingOthers) {
                Button("Sign out \(info.devices.count - 1)", role: .destructive) { _Concurrency.Task { await account.signOutOthers() } }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("\(DeviceText.shared.names(devices: info.devices.filter { !$0.current })) will have to sign in again")
            }
            .alert("Type the password once on this Mac", isPresented: $account.needsPassword) {
                SecureField("Password", text: $password)
                Button("Cancel", role: .cancel) { password = "" }
                Button("Continue") {
                    let typed = password
                    password = ""
                    _Concurrency.Task { await account.confirm(password: typed) }
                }
            }
        }
    }

    private func letIn(_ device: DeviceInfo) -> [DeviceInfo] { account.info?.devices.filter { device.letIn.contains($0.id) } ?? [] }

    private func signOut(_ device: DeviceInfo, all: Bool) {
        if !device.current {
            _Concurrency.Task { await account.signOut(device, withLetIn: all) }
        } else if all {
            _Concurrency.Task { await account.attempt { try await model.signOutWithLetIn() } }
        } else {
            model.signOut()
        }
    }
}

private struct DeviceRow: View {
    let device: DeviceInfo
    let signOut: () -> Void

    var body: some View {
        HStack(spacing: Theme.Space.m) {
            Image(systemName: symbol).foregroundStyle(Palette.secondaryText).frame(width: Theme.SignIn.deviceIcon).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                HStack(spacing: Theme.Space.s) {
                    Text(verbatim: device.name).font(.body.weight(.semibold)).lineLimit(1)
                    if device.current {
                        Text("This Mac").font(.caption.weight(.semibold)).foregroundStyle(Palette.goodInk)
                            .padding(.horizontal, Theme.Space.s).padding(.vertical, Theme.Space.xxs)
                            .background(Palette.goodSoft, in: RoundedRectangle(cornerRadius: Theme.Radius.sidebarRow, style: .continuous))
                    }
                }
                Text(verbatim: detail).font(.callout).foregroundStyle(Palette.secondaryText).lineLimit(1)
            }
            Spacer(minLength: Theme.Space.s)
            Button("Sign out", action: signOut).accessibilityLabel("Sign out \(device.name)")
        }
    }

    /// "Yesterday 21:30, let in by Pixel 9".
    private var detail: String {
        let at = Date(timeIntervalSince1970: Double(device.lastSeenAt) / 1000)
        let seen = "\(DeviceText.shared.day(at: device.lastSeenAt, now: Int64(Date.now.timeIntervalSince1970 * 1000))) \(at.formatted(date: .omitted, time: .shortened))"
        return device.approvedByName.map { "\(seen), let in by \($0)" } ?? seen
    }

    private var symbol: String {
        switch DeviceText.shared.kind(device: device) {
        case .mac: "laptopcomputer"
        case .computer: "desktopcomputer"
        case .phone: "smartphone"
        case .tablet: "ipad.landscape"
        case .watch: "applewatch"
        case .ai: "sparkles"
        default: "display"
        }
    }
}
