import CoreImage
import Network
import XCTest
@testable import ZenTask
@preconcurrency import ZenTaskShared

@MainActor
final class AccountTests: XCTestCase {
    private func model(core: ZenTaskCore = ZenTaskCore.companion.open(dbPath: nil)) -> AppModel {
        AppModel(core: core, keychain: Keychain(service: "com.vuhpquang.zentask.tests.account", directory: FileManager.default.temporaryDirectory.appendingPathComponent("zt-account-secrets")))
    }

    /// What is drawn is what a phone reads.
    func testTheDrawnCodeCanBeRead() throws {
        let link = QrLink.shared.of(server: ZenTaskCore.companion.DEFAULT_SERVER, code: "H4TN9WKC")
        let modules = try XCTUnwrap(QrCodeImage.modules(link))
        XCTAssertEqual(modules.count, modules[0].count)
        XCTAssertTrue(modules[0][0], "no margin: the frame brings its own")
        let side = 8, quiet = 4, size = (modules.count + quiet * 2) * side
        let context = try XCTUnwrap(CGContext(data: nil, width: size, height: size, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue))
        context.setFillColor(gray: 1, alpha: 1)
        context.fill(CGRect(x: 0, y: 0, width: size, height: size))
        context.setFillColor(gray: 0, alpha: 1)
        for (y, row) in modules.enumerated() {
            for (x, dark) in row.enumerated() where dark { context.fill(CGRect(x: (x + quiet) * side, y: size - (y + quiet + 1) * side, width: side, height: side)) }
        }
        let detector = try XCTUnwrap(CIDetector(ofType: CIDetectorTypeQRCode, context: nil))
        let found = detector.features(in: CIImage(cgImage: try XCTUnwrap(context.makeImage()))).compactMap { ($0 as? CIQRCodeFeature)?.messageString }
        XCTAssertEqual(found, [link])
        XCTAssertEqual(model().core.account.code(text: link), "H4TN9WKC")
    }

    func testTheModulesAreWholePointsAndLeaveAMargin() throws {
        let count = CGFloat(try XCTUnwrap(QrCodeImage.modules(QrLink.shared.of(server: ZenTaskCore.companion.DEFAULT_SERVER, code: "H4TN9WKC"))).count)
        let side = floor((Theme.SignIn.square - Theme.SignIn.quiet * 2) / count)
        XCTAssertGreaterThanOrEqual(side, 5)
        XCTAssertGreaterThanOrEqual((Theme.SignIn.square - side * count) / 2, Theme.SignIn.quiet)
    }

    func testSigningOutForgetsTheDevicesAndTheCode() {
        let m = model()
        m.previewSignedIn()
        m.account.info = AccountInfo(devices: [], phoneSignIn: true)
        m.account.step = .refused
        m.signOut()
        XCTAssertFalse(m.signedIn)
        XCTAssertNil(m.account.info)
        XCTAssertEqual(m.account.step, .asking)
        XCTAssertNil(m.core.token)
    }

    /// The server can't be reached: the devices this Mac let in are still signed in, so this Mac is too, and the page says so.
    func testSigningOutWithTheOthersWaitsForTheServer() async {
        let m = model(core: ZenTaskCore.companion.open(dbPath: nil, serverUrl: "http://127.0.0.1:9"))
        m.previewSignedIn()
        m.account.online = true
        m.core.token = "made-up"
        await m.account.attempt { try await m.signOutWithLetIn() }
        XCTAssertTrue(m.signedIn)
        XCTAssertEqual(m.core.token, "made-up")
        XCTAssertNotNil(m.account.problem)
    }

    /// This Mac was signed out before, perhaps alone: it can't stay signed in, and the page doesn't say the others went too.
    func testAnEndedSessionIsNotSigningOutAll() async throws {
        let server = try await RefusingServer.start()
        defer { server.stop() }
        let m = model(core: ZenTaskCore.companion.open(dbPath: nil, serverUrl: server.url))
        m.previewSignedIn()
        m.account.online = true
        m.core.token = "made-up"
        await m.account.attempt { try await m.signOutWithLetIn() }
        XCTAssertFalse(m.signedIn)
        XCTAssertNil(m.core.token)
        XCTAssertEqual(m.signInError, DeviceText.shared.ALREADY_OUT)
    }
}

/// Answers 401 to everything.
private final class RefusingServer: Sendable {
    private let listener: NWListener
    private init(_ listener: NWListener) { self.listener = listener }
    var url: String { "http://127.0.0.1:\(listener.port?.rawValue ?? 0)" }
    func stop() { listener.cancel() }

    static func start() async throws -> RefusingServer {
        let options = NWParameters.tcp
        options.requiredLocalEndpoint = .hostPort(host: "127.0.0.1", port: .any)
        let listener = try NWListener(using: options)
        listener.newConnectionHandler = { connection in
            connection.start(queue: .global())
            connection.receive(minimumIncompleteLength: 1, maximumLength: 65_536) { _, _, _, _ in
                let answer = "HTTP/1.1 401 Unauthorized\r\nContent-Type: application/json\r\nContent-Length: 24\r\nConnection: close\r\n\r\n{\"error\":\"unauthorized\"}"
                connection.send(content: Data(answer.utf8), completion: .contentProcessed { _ in connection.cancel() })
            }
        }
        await withCheckedContinuation { (ready: CheckedContinuation<Void, Never>) in
            listener.stateUpdateHandler = { state in
                if case .ready = state { listener.stateUpdateHandler = nil; ready.resume() }
            }
            listener.start(queue: .global())
        }
        return RefusingServer(listener)
    }
}
