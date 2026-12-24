import XCTest
import Capacitor
@testable import AdMobPlugin

final class AdMobPluginTests: XCTestCase {
    @MainActor
    func testIOSDemoAdUnitsOverrideProvidedIdWhenTesting() throws {
        let plugin = AdMobPlugin()
        let call = try adCall(["adId": "custom", "isTesting": true])
        XCTAssertEqual(plugin.getInterstitialAdId(call), "ca-app-pub-3940256099942544/4411468910")
        XCTAssertEqual(plugin.getBannerAdId(call), "ca-app-pub-3940256099942544/2435281174")

        let fixed = try adCall(["adId": "custom", "isTesting": true, "adSize": "BANNER"])
        XCTAssertEqual(plugin.getBannerAdId(fixed), "ca-app-pub-3940256099942544/2934735716")
    }

    @MainActor
    func testAdIdFallbackWithoutTesting() throws {
        let plugin = AdMobPlugin()
        let custom = try adCall(["adId": "custom"])
        XCTAssertEqual(plugin.getInterstitialAdId(custom), "custom")
        XCTAssertEqual(plugin.getBannerAdId(custom), "custom")
        let missing = try adCall(["adSize": "ADAPTIVE_BANNER"])
        XCTAssertEqual(plugin.getInterstitialAdId(missing), "ca-app-pub-3940256099942544/4411468910")
        XCTAssertEqual(plugin.getBannerAdId(missing), "ca-app-pub-3940256099942544/2435281174")
    }

    private func adCall(_ options: [String: Any]) throws -> CAPPluginCall {
        try XCTUnwrap(CAPPluginCall(callbackId: "test", methodName: "test", options: options,
                                    success: { _, _ in }, error: { _ in }))
    }

    @MainActor
    func testNormalSuspensionAndResume() async {
        await checkSuspensions([(0, true, true), (0, false, false)])
    }

    @MainActor
    func testFailedAdCannotReleaseAnotherAdsSuspension() async {
        await checkSuspensions([(0, true, true), (1, false, nil), (0, false, false)])
    }

    @MainActor
    func testOnlyLastAdResumesMedia() async {
        await checkSuspensions([(0, true, true), (1, true, nil), (0, false, nil), (1, false, false)])
    }

    @MainActor
    private func checkSuspensions(_ steps: [(Int, Bool, Bool?)]) async {
        let plugin = MediaTestPlugin()
        let owners = [NSObject(), NSObject()]

        for (owner, suspend, expected) in steps {
            let called = expectation(description: "WebKit suspension: \(String(describing: expected))")
            called.isInverted = expected == nil
            plugin.onSuspension = { actual in
                XCTAssertEqual(actual, expected)
                called.fulfill()
            }
            if suspend {
                plugin.suspendWebMedia(for: owners[owner])
            } else {
                plugin.resumeWebMedia(for: owners[owner])
            }
            await fulfillment(of: [called], timeout: expected == nil ? 0.1 : 2)
        }
        plugin.onSuspension = nil
    }

    func testNativeFeedSessionsEnforceCapacityAndAllowReplacement() {
        let sessions = NativeAdFeedSessions()

        XCTAssertTrue(sessions.start(feedId: "first", sessionId: "session-1"))
        XCTAssertTrue(sessions.start(feedId: "second", sessionId: "session-2"))
        XCTAssertFalse(sessions.start(feedId: "third", sessionId: "session-3"))
        XCTAssertTrue(sessions.start(feedId: "first", sessionId: "replacement"))
        XCTAssertTrue(sessions.isCurrent(feedId: "first", sessionId: "replacement"))
    }

    func testNativeFeedSessionsRejectStalePlacementSequences() {
        let sessions = NativeAdFeedSessions()
        XCTAssertTrue(sessions.start(feedId: "feed", sessionId: "session"))

        XCTAssertTrue(sessions.accepts(feedId: "feed", sequence: 1))
        XCTAssertFalse(sessions.accepts(feedId: "feed", sequence: 1))
        XCTAssertFalse(sessions.accepts(feedId: "feed", sequence: 0))
        XCTAssertTrue(sessions.accepts(feedId: "feed", sequence: 2))
    }

    func testNativePlacementRejectsWrongFeedAndMalformedRect() {
        let valid: [String: Any] = [
            "visible": true,
            "feedId": "feed",
            "slotKey": "slot",
            "generation": 1,
            "rect": ["x": 0, "y": 0, "width": 144, "height": 300],
            "clipRect": ["x": 0, "y": 0, "width": 144, "height": 300]
        ]

        XCTAssertNotNil(NativeAdPlacementValue(valid, expectedFeedId: "feed"))
        XCTAssertNil(NativeAdPlacementValue(valid, expectedFeedId: "another-feed"))
        var malformed = valid
        malformed["rect"] = ["x": 0, "y": 0, "width": 0, "height": 300]
        XCTAssertNil(NativeAdPlacementValue(malformed, expectedFeedId: "feed"))
    }
}

private final class MediaTestPlugin: AdMobPlugin {
    var onSuspension: ((Bool) -> Void)?

    @MainActor
    override func setWebMediaPlaybackSuspended(_ suspended: Bool) {
        onSuspension?(suspended)
    }
}
