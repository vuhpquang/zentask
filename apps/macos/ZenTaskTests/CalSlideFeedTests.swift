import XCTest
@testable import ZenTask

final class CalSlideFeedTests: XCTestCase {
    private func json(_ feed: CalSlideFeedFile) throws -> [String: Any] {
        try XCTUnwrap(JSONSerialization.jsonObject(with: CalSlideFeedFile.encoder.encode(feed)) as? [String: Any])
    }

    func testFeedKeysAreTheFileFormat() throws {
        let feed = CalSlideFeedFile(
            generatedAt: 1_764_460_800_000,
            lists: [.init(id: "inbox", name: "Inbox", color: nil), .init(id: "work", name: "Work", color: "#3B82F6")],
            items: [.init(id: "t@1", taskId: "t", listId: "work", title: "Pay rent", start: 1, end: 2, allDay: false, done: true)])
        let root = try json(feed)
        XCTAssertEqual(Set(root.keys), ["version", "generatedAt", "lists", "items"])
        XCTAssertEqual(root["version"] as? Int, 1)
        let lists = try XCTUnwrap(root["lists"] as? [[String: Any]])
        XCTAssertEqual(Set(lists[0].keys), ["id", "name"], "a missing colour is omitted")
        XCTAssertEqual(Set(lists[1].keys), ["id", "name", "color"])
        let items = try XCTUnwrap(root["items"] as? [[String: Any]])
        XCTAssertEqual(Set(items[0].keys), ["id", "taskId", "listId", "title", "start", "end", "allDay", "done"])
    }

    func testSameContentIgnoresGeneratedAt() {
        var a = CalSlideFeedFile(lists: [.init(id: "inbox", name: "Inbox", color: nil)], items: [])
        var b = a
        a.generatedAt = 1; b.generatedAt = 2
        XCTAssertTrue(a.sameContent(as: b))
        b.lists[0].name = "Other"
        XCTAssertFalse(a.sameContent(as: b))
    }

    func testRoundTripThroughDecoder() throws {
        let feed = CalSlideFeedFile(generatedAt: 5, lists: [.init(id: "inbox", name: "Inbox", color: nil)], items: [])
        let back = try JSONDecoder().decode(CalSlideFeedFile.self, from: CalSlideFeedFile.encoder.encode(feed))
        XCTAssertEqual(back, feed)
    }
}
