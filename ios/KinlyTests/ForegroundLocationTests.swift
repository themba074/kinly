import XCTest
@testable import Kinly

@MainActor
final class ForegroundLocationTests: XCTestCase {
    func testDeniedPermissionDoesNotCollect() async {
        let source = FakeSource()
        let model = ForegroundLocationModel(source: source, service: FakeService())
        await model.collect(circleID: UUID(), permission: .denied)
        XCTAssertEqual(model.state, .permissionRequired("Kinly uses your location only while you choose to share in this circle."))
        XCTAssertEqual(source.calls, 0)
    }

    func testQueuedSamplePersistsUntilSuccessfulRetry() async {
        let defaults = UserDefaults(suiteName: "kinly.queue.tests")!
        defaults.removePersistentDomain(forName: "kinly.queue.tests")
        let store = UserDefaultsForegroundLocationPendingStore(defaults: defaults)
        let sample = ForegroundLocationSample(sampleId: UUID(), capturedAt: Date(), latitude: -33.9, longitude: 18.4, accuracyMeters: 20)
        store.add(circleID: UUID(), sample: sample)
        XCTAssertEqual(store.pending().count, 1)
        store.remove(sampleID: sample.sampleId)
        XCTAssertTrue(store.pending().isEmpty)
        store.clear()
    }

    func testMembershipLossFailsClosedAndClearRemovesSample() async {
        let model = ForegroundLocationModel(source: FakeSource(), service: FakeService(result: .membershipLost))
        await model.collect(circleID: UUID(), permission: .reducedAccuracy)
        XCTAssertEqual(model.state, .membershipLost)
        model.clear()
        XCTAssertEqual(model.state, .idle)
    }

    @MainActor
    private final class FakeSource: ForegroundLocationSourcing {
        var calls = 0
        func current() async -> ForegroundLocationSample? {
            calls += 1
            return ForegroundLocationSample(sampleId: UUID(), capturedAt: Date(), latitude: -33.9, longitude: 18.4, accuracyMeters: 20)
        }
    }

    @MainActor
    private final class FakeService: ForegroundLocationServing {
        let result: ForegroundLocationResult
        init(result: ForegroundLocationResult = .uploaded(outcome: "ACCEPTED")) { self.result = result }
        func upload(circleID: UUID, sample: ForegroundLocationSample) async -> ForegroundLocationResult { result }
    }
}
