import Combine
import Foundation

enum SharingPrecision: String, Codable, CaseIterable, Sendable {
    case approximate = "APPROXIMATE"
    case precise = "PRECISE"

    var label: String { self == .approximate ? "Approximate" : "Precise" }
}

enum SharingDuration: String, CaseIterable, Identifiable, Sendable {
    case ongoing
    case oneHour
    case eightHours
    case twentyFourHours

    var id: Self { self }
    var label: String {
        switch self {
        case .ongoing: "Ongoing"
        case .oneHour: "1 hour"
        case .eightHours: "8 hours"
        case .twentyFourHours: "24 hours"
        }
    }
    var seconds: TimeInterval? {
        switch self {
        case .ongoing: nil
        case .oneHour: 3_600
        case .eightHours: 28_800
        case .twentyFourHours: 86_400
        }
    }
}

struct SharingAudienceMember: Codable, Equatable, Identifiable, Sendable {
    let accountId: UUID
    let displayName: String?
    let verifiedEmail: String
    let role: CircleRole
    var id: UUID { accountId }
    var label: String { displayName?.isEmpty == false ? displayName! : verifiedEmail }
}

struct SharingGrant: Codable, Equatable, Sendable {
    let circleId: UUID
    let state: String
    let precision: SharingPrecision?
    let expiresAt: String?
    let expiryTimezone: String?
    let version: Int
    let authorizedAudience: [SharingAudienceMember]
    let excludedMembers: [SharingAudienceMember]
    let locationCollectionActive: Bool
}

enum SharingServiceResult<T: Sendable>: Sendable {
    case success(T)
    case signedOut
    case sessionEnded
    case offline
    case unavailable
    case invalid
    case notFound
    case versionConflict
}

@MainActor
protocol SharingServing {
    func grant(circleID: UUID) async -> SharingServiceResult<SharingGrant>
    func change(
        circleID: UUID,
        requestID: UUID,
        expectedVersion: Int,
        state: String,
        precision: SharingPrecision?,
        expiresAt: String?,
        expiryTimezone: String?,
        confirmAudience: Bool
    ) async -> SharingServiceResult<SharingGrant>
}

@MainActor
final class IOSSharingRepository: SharingServing {
    private struct ChangeRequest: Encodable {
        let requestId: UUID
        let expectedVersion: Int
        let state: String
        let precision: SharingPrecision?
        let expiresAt: String?
        let expiryTimezone: String?
        let confirmAudience: Bool
    }

    private unowned let authentication: IOSAuthRepository
    private let baseURL: URL
    private let session: URLSession

    init(authentication: IOSAuthRepository, session: URLSession = .shared) {
        self.authentication = authentication
        self.session = session
        self.baseURL = authentication.configuration.profileURL
            .deletingLastPathComponent().appendingPathComponent("circles")
    }

    func grant(circleID: UUID) async -> SharingServiceResult<SharingGrant> {
        await request(circleID: circleID, method: "GET", body: Optional<String>.none)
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
        await request(
            circleID: circleID,
            method: "PUT",
            body: ChangeRequest(
                requestId: requestID,
                expectedVersion: expectedVersion,
                state: state,
                precision: precision,
                expiresAt: expiresAt,
                expiryTimezone: expiryTimezone,
                confirmAudience: confirmAudience
            )
        )
    }

    private func request<Body: Encodable>(
        circleID: UUID,
        method: String,
        body: Body?
    ) async -> SharingServiceResult<SharingGrant> {
        guard let token = authentication.accessToken() else { return .signedOut }
        let url = baseURL.appendingPathComponent(circleID.uuidString).appendingPathComponent("sharing-grant")
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.timeoutInterval = 3
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let body {
            request.httpBody = try? JSONEncoder().encode(body)
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        do {
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse else { return .unavailable }
            switch http.statusCode {
            case 200:
                guard data.count <= 65_536,
                      let grant = try? JSONDecoder().decode(SharingGrant.self, from: data),
                      grant.circleId == circleID,
                      !grant.locationCollectionActive,
                      grant.authorizedAudience.count + grant.excludedMembers.count <= 49 else {
                    return .unavailable
                }
                return .success(grant)
            case 400: return .invalid
            case 401: return .sessionEnded
            case 404: return .notFound
            case 409: return .versionConflict
            default: return .unavailable
            }
        } catch let error as URLError where error.code == .notConnectedToInternet || error.code == .timedOut {
            return .offline
        } catch {
            return .unavailable
        }
    }
}

@MainActor
final class SharingModel: ObservableObject {
    enum State: Equatable {
        case idle
        case loading(CircleSummary)
        case ready(circle: CircleSummary, grant: SharingGrant, message: String?)
        case offline(CircleSummary)
        case unavailable(CircleSummary)
        case sessionEnded
        case membershipLost
        case invalid(CircleSummary, String)
    }

    @Published private(set) var state: State = .idle
    private let service: SharingServing

    init(service: SharingServing) { self.service = service }

    func load(_ circle: CircleSummary) async {
        state = .loading(circle)
        apply(await service.grant(circleID: circle.id), circle: circle)
    }

    func activate(precision: SharingPrecision, duration: SharingDuration) async {
        guard case let .ready(circle, grant, _) = state else { return }
        let expiry = duration.seconds.map { Self.timestamp(Date().addingTimeInterval($0)) }
        let timezone = expiry == nil ? nil : TimeZone.current.identifier
        state = .loading(circle)
        let result = await service.change(
            circleID: circle.id,
            requestID: UUID(),
            expectedVersion: grant.version,
            state: "ACTIVE",
            precision: precision,
            expiresAt: expiry,
            expiryTimezone: timezone,
            confirmAudience: true
        )
        if case .versionConflict = result {
            apply(
                await service.grant(circleID: circle.id),
                circle: circle,
                message: "Sharing changed on another device. Review the current choice."
            )
        } else {
            apply(result, circle: circle,
                  message: "\(precision.label) sharing choice saved. No location is collected in this build.")
        }
    }

    func pause() async {
        guard case let .ready(circle, grant, _) = state else { return }
        state = .loading(circle)
        apply(
            await service.change(
                circleID: circle.id,
                requestID: UUID(),
                expectedVersion: grant.version,
                state: "PAUSED",
                precision: nil,
                expiresAt: nil,
                expiryTimezone: nil,
                confirmAudience: false
            ),
            circle: circle,
            message: "Sharing paused immediately."
        )
    }

    func clear() {
        state = .idle
    }

    private func apply(
        _ result: SharingServiceResult<SharingGrant>,
        circle: CircleSummary,
        message: String? = nil
    ) {
        switch result {
        case let .success(grant): state = .ready(circle: circle, grant: grant, message: message)
        case .signedOut, .sessionEnded: state = .sessionEnded
        case .offline: state = .offline(circle)
        case .unavailable: state = .unavailable(circle)
        case .invalid: state = .invalid(circle, "Sharing choice was not accepted.")
        case .notFound: state = .membershipLost
        case .versionConflict: state = .invalid(circle, "Sharing changed on another device.")
        }
    }

    private static func timestamp(_ date: Date) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime]
        return formatter.string(from: date)
    }
}
