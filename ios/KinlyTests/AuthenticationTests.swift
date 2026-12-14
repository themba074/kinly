import CryptoKit
import XCTest
@testable import Kinly

final class AuthenticationTests: XCTestCase {
    func testConfigurationRequiresProviderAndClientValues() {
        XCTAssertFalse(makeConfiguration().isReady)

        let configured = AuthConfiguration(
            issuer: "https://issuer.example",
            authorizeURL: URL(string: "https://issuer.example/authorize")!,
            tokenURL: URL(string: "https://issuer.example/token")!,
            clientID: "kinly-ios",
            profileURL: URL(string: "https://api.example/api/v1/me")!
        )
        XCTAssertTrue(configured.isReady)
    }

    func testAuthorizationRequestUsesStateNonceAndS256PKCE() throws {
        let configuration = configured()
        let request = try XCTUnwrap(AuthProtocol.request(configuration: configuration))
        let query = try XCTUnwrap(URLComponents(url: request.url, resolvingAgainstBaseURL: false)?.queryItems)
        let values = Dictionary(uniqueKeysWithValues: query.compactMap { item in
            item.value.map { (item.name, $0) }
        })

        XCTAssertEqual(values["response_type"], "code")
        XCTAssertEqual(values["client_id"], configuration.clientID)
        XCTAssertEqual(values["redirect_uri"], configuration.redirectURL.absoluteString)
        XCTAssertEqual(values["state"], request.state)
        XCTAssertEqual(values["nonce"], request.nonce)
        XCTAssertEqual(values["code_challenge_method"], "S256")
        let expectedChallenge = Data(SHA256.hash(data: Data(request.codeVerifier.utf8)))
            .base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
        XCTAssertEqual(values["code_challenge"], expectedChallenge)
    }

    func testCallbackRequiresExactRedirectAndMatchingState() throws {
        let configuration = configured()
        let request = try XCTUnwrap(AuthProtocol.request(configuration: configuration))
        let valid = URL(string: "\(configuration.redirectURL.absoluteString)?code=abc&state=\(request.state)")!
        XCTAssertTrue(AuthProtocol.validCallback(valid, request: request, configuration: configuration))

        let wrongState = URL(string: "\(configuration.redirectURL.absoluteString)?code=abc&state=wrong")!
        let wrongHost = URL(string: "com.kinly.app://other/oauth2redirect?code=abc&state=\(request.state)")!
        XCTAssertFalse(AuthProtocol.validCallback(wrongState, request: request, configuration: configuration))
        XCTAssertFalse(AuthProtocol.validCallback(wrongHost, request: request, configuration: configuration))
    }

    func testRevokedSessionStateIsTruthfulAndAccessible() {
        XCTAssertEqual(AuthState.revoked.accessibilityValue, "Session revoked; sign in again")
    }

    @MainActor
    func testKeychainSessionStoreRoundTrips() {
        let store = KeychainSessionStore(
            service: "com.kinly.app.tests.auth.\(UUID().uuidString)",
            account: "access-token"
        )
        let session = StoredSession(accessToken: "synthetic-token", expiresAt: Date().addingTimeInterval(3600))
        store.clear()
        store.save(session)
        guard let loaded = store.load() else {
            XCTFail("The Keychain session could not be loaded")
            return
        }
        XCTAssertEqual(loaded.accessToken, session.accessToken)
        XCTAssertEqual(loaded.expiresAt.timeIntervalSince(session.expiresAt), 0, accuracy: 1)
    }

    @MainActor
    func testKeychainSessionStoreClears() {
        let store = KeychainSessionStore(
            service: "com.kinly.app.tests.auth.\(UUID().uuidString)",
            account: "access-token"
        )
        let session = StoredSession(accessToken: "synthetic-token", expiresAt: Date().addingTimeInterval(3600))
        store.save(session)
        store.clear()
        XCTAssertNil(store.load())
    }

    private func configured() -> AuthConfiguration {
        AuthConfiguration(
            issuer: "https://issuer.example",
            authorizeURL: URL(string: "https://issuer.example/authorize")!,
            tokenURL: URL(string: "https://issuer.example/token")!,
            clientID: "kinly-ios",
            profileURL: URL(string: "https://api.example/api/v1/me")!
        )
    }

    private func makeConfiguration() -> AuthConfiguration {
        AuthConfiguration(
            issuer: "",
            authorizeURL: URL(string: "https://kinly.invalid")!,
            tokenURL: URL(string: "https://kinly.invalid")!,
            clientID: "",
            profileURL: URL(string: "https://kinly.invalid")!
        )
    }
}

@MainActor
final class CircleModelTests: XCTestCase {
    func testLoadsSelectsCreatesRenamesAndDeletesWithoutPersistingSelection() async {
        let service = FakeCircleService()
        let model = CircleModel(service: service)
        await model.refresh()
        XCTAssertEqual(model.state, .empty)

        await model.create("  Family care  ")
        guard case let .ready(circles, selectedID) = model.state,
              let circle = circles.first else {
            XCTFail("Expected one created circle")
            return
        }
        XCTAssertEqual(circle.name, "Family care")
        XCTAssertEqual(selectedID, circle.id)
        XCTAssertEqual(Set(service.createRequestIDs).count, 1)

        await model.rename(circle, to: "Trusted people")
        guard case let .ready(renamed, _) = model.state else {
            XCTFail("Expected renamed circle")
            return
        }
        XCTAssertEqual(renamed.first?.name, "Trusted people")

        await model.delete(renamed[0])
        XCTAssertEqual(model.state, .empty)
        model.clear()
        XCTAssertEqual(model.state, .signedOut)
    }

    func testValidationOfflineOwnerAndStaleMembershipStatesAreTruthful() async {
        let service = FakeCircleService()
        let model = CircleModel(service: service)
        await model.create("   ")
        guard case let .invalid(validation) = model.state else {
            XCTFail("Expected validation state")
            return
        }
        XCTAssertTrue(validation.contains("1 to 80"))

        service.listResult = .offline
        await model.refresh()
        XCTAssertEqual(model.state, .offline)

        let circle = CircleSummary(id: UUID(), name: "Care", role: .owner)
        service.leaveResult = .ownerCannotLeave
        await model.leave(circle)
        guard case let .invalid(ownerMessage) = model.state else {
            XCTFail("Expected owner rule")
            return
        }
        XCTAssertTrue(ownerMessage.contains("owner"))

        service.deleteResult = .notFound
        await model.delete(circle)
        guard case let .invalid(staleMessage) = model.state else {
            XCTFail("Expected stale membership state")
            return
        }
        XCTAssertTrue(staleMessage.contains("no longer available"))
    }

    func testInvitationReviewAndAcceptanceStaySeparateFromSharing() async {
        let service = FakeCircleService()
        let model = CircleModel(service: service)
        await model.create("Trusted adults")
        guard case let .ready(circles, _) = model.state, let circle = circles.first else {
            XCTFail("Expected circle"); return
        }
        await model.manage(circle)
        guard case .ready = model.membershipState else { XCTFail("Expected members"); return }
        await model.invite(circle, email: "adult@example.invalid")
        guard case let .ready(_, _, _, secret, _, message) = model.membershipState else {
            XCTFail("Expected invitation"); return
        }
        XCTAssertNotNil(secret)
        XCTAssertTrue(message?.contains("does not enable sharing") == true)
        await model.reviewInvitation(service.invitationSecret)
        guard case let .ready(_, _, _, _, review, _) = model.membershipState else {
            XCTFail("Expected review"); return
        }
        XCTAssertEqual(review?.circleName, "Trusted adults")
        await model.acceptReviewedInvitation()
        XCTAssertTrue(service.accepted)
    }
}

@MainActor
@MainActor
final class SharingModelTests: XCTestCase {
    func testLoadsActivatesAndPausesSubjectsChoice() async {
        let service = FakeSharingService()
        let model = SharingModel(service: service)

        await model.load(service.circle)
        guard case let .ready(_, initial, _) = model.state else {
            return XCTFail("Expected initial sharing choice")
        }
        XCTAssertEqual(initial.state, "PAUSED")

        await model.activate(precision: .approximate, duration: .oneHour)
        guard case let .ready(_, active, _) = model.state else {
            return XCTFail("Expected active sharing choice")
        }
        XCTAssertEqual(active.state, "ACTIVE")
        XCTAssertEqual(active.precision, .approximate)
        XCTAssertNotNil(active.expiresAt)
        XCTAssertTrue(service.lastConfirmAudience)

        await model.pause()
        guard case let .ready(_, paused, _) = model.state else {
            return XCTFail("Expected paused sharing choice")
        }
        XCTAssertEqual(paused.state, "PAUSED")
    }

    func testVersionConflictRefreshesAndClearRemovesAudience() async {
        let service = FakeSharingService()
        let model = SharingModel(service: service)
        await model.load(service.circle)
        service.conflictNext = true

        await model.activate(precision: .precise, duration: .ongoing)

        guard case let .ready(_, grant, message) = model.state else {
            return XCTFail("Expected refreshed sharing choice")
        }
        XCTAssertEqual(grant, service.current)
        XCTAssertEqual(service.loadCount, 2)
        XCTAssertTrue(message?.contains("another device") == true)
        model.clear()
        XCTAssertEqual(model.state, .idle)
    }
}

@MainActor
private final class FakeSharingService: SharingServing {
    let circle: CircleSummary
    var current: SharingGrant
    var conflictNext = false
    var lastConfirmAudience = false
    var loadCount = 0

    init() {
        let circle = CircleSummary(id: UUID(), name: "Trusted adults", role: .member)
        self.circle = circle
        current = SharingGrant(
            circleId: circle.id,
            state: "PAUSED",
            precision: nil,
            expiresAt: nil,
            expiryTimezone: nil,
            version: 0,
            authorizedAudience: [
                SharingAudienceMember(
                    accountId: UUID(),
                    displayName: "Morgan",
                    verifiedEmail: "morgan@example.invalid",
                    role: .member
                )
            ],
            excludedMembers: [],
            locationCollectionActive: false
        )
    }

    func grant(circleID: UUID) async -> SharingServiceResult<SharingGrant> {
        loadCount += 1
        return .success(current)
    }

    func change(
        circleID: UUID,
        requestID: UUID,
        expectedVersion: Int,
        state: String,
        precision: SharingPrecision?,
        expiresAt: String?,
        expiryTimezone: String?,
        confirmAudience: Bool
    ) async -> SharingServiceResult<SharingGrant> {
        if conflictNext {
            conflictNext = false
            return .versionConflict
        }
        lastConfirmAudience = confirmAudience
        current = SharingGrant(
            circleId: circleID,
            state: state,
            precision: precision,
            expiresAt: expiresAt,
            expiryTimezone: expiryTimezone,
            version: expectedVersion + 1,
            authorizedAudience: current.authorizedAudience,
            excludedMembers: current.excludedMembers,
            locationCollectionActive: false
        )
        return .success(current)
    }
}

private final class FakeCircleService: CircleServing {
    var circles: [CircleSummary] = []
    var createRequestIDs: [UUID] = []
    var listResult: CircleServiceResult<[CircleSummary]>?
    var leaveResult: CircleServiceResult<Void> = .success(())
    var deleteResult: CircleServiceResult<Void> = .success(())
    let invitationSecret = String(repeating: "x", count: 43)
    var accepted = false

    func list() async -> CircleServiceResult<[CircleSummary]> {
        listResult ?? .success(circles)
    }

    func create(name: String, requestID: UUID) async -> CircleServiceResult<CircleSummary> {
        createRequestIDs.append(requestID)
        let circle = CircleSummary(id: UUID(), name: name, role: .owner)
        circles.append(circle)
        return .success(circle)
    }

    func rename(id: UUID, name: String) async -> CircleServiceResult<CircleSummary> {
        guard let index = circles.firstIndex(where: { $0.id == id }) else { return .notFound }
        let renamed = CircleSummary(id: id, name: name, role: circles[index].role)
        circles[index] = renamed
        return .success(renamed)
    }

    func leave(id: UUID) async -> CircleServiceResult<Void> { leaveResult }

    func delete(id: UUID) async -> CircleServiceResult<Void> {
        if case .success = deleteResult { circles.removeAll { $0.id == id } }
        return deleteResult
    }

    func members(circleID: UUID) async -> CircleServiceResult<[CircleMember]> { .success([]) }
    func invitations(circleID: UUID) async -> CircleServiceResult<[CircleInvitation]> { .success([]) }
    func invite(circleID: UUID, email: String, requestID: UUID) async -> CircleServiceResult<InvitationCreated> {
        .success(InvitationCreated(id: UUID(), circleId: circleID, intendedEmail: email,
                                   state: "PENDING", expiresAt: "2030-01-01T00:00:00Z",
                                   secret: invitationSecret))
    }
    func review(secret: String) async -> CircleServiceResult<InvitationReview> {
        .success(InvitationReview(id: UUID(), circleId: circles[0].id, circleName: circles[0].name,
                                  inviterDisplayName: "Owner", role: "MEMBER",
                                  expiresAt: "2030-01-01T00:00:00Z"))
    }
    func accept(secret: String, requestID: UUID) async -> CircleServiceResult<CircleMember> {
        accepted = true
        return .success(CircleMember(accountId: UUID(), displayName: "Adult",
                                     verifiedEmail: "adult@example.invalid", role: .member))
    }
    func decline(secret: String) async -> CircleServiceResult<Void> { .success(()) }
    func cancel(circleID: UUID, invitationID: UUID) async -> CircleServiceResult<Void> { .success(()) }
    func changeRole(circleID: UUID, accountID: UUID, role: CircleRole,
                    requestID: UUID) async -> CircleServiceResult<CircleMember> {
        .success(CircleMember(accountId: accountID, displayName: "Adult",
                              verifiedEmail: "adult@example.invalid", role: role))
    }
    func remove(circleID: UUID, accountID: UUID) async -> CircleServiceResult<Void> { .success(()) }
    func transfer(circleID: UUID, accountID: UUID,
                  requestID: UUID) async -> CircleServiceResult<CircleMember> {
        .success(CircleMember(accountId: accountID, displayName: "Adult",
                              verifiedEmail: "adult@example.invalid", role: .owner))
    }
}
