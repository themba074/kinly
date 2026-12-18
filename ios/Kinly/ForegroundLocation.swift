import CoreLocation
import Foundation

struct ForegroundLocationSample: Codable, Equatable, Sendable {
    let sampleId: UUID
    let capturedAt: Date
    let latitude: Double
    let longitude: Double
    let accuracyMeters: Double
}

enum ForegroundLocationPermission: Sendable {
    case denied
    case reducedAccuracy
    case fullAccuracy
}

enum ForegroundLocationResult: Sendable {
    case uploaded(outcome: String)
    case membershipLost
    case offline
    case unavailable
    case permissionDenied
}

@MainActor
protocol ForegroundLocationServing {
    func upload(circleID: UUID, sample: ForegroundLocationSample) async -> ForegroundLocationResult
}

@MainActor
protocol ForegroundLocationSourcing {
    func current() async -> ForegroundLocationSample?
}

@MainActor
final class ForegroundLocationModel: ObservableObject {
    enum State: Equatable {
        case idle
        case permissionRequired(String)
        case loading
        case uploaded(ForegroundLocationSample, outcome: String)
        case membershipLost
        case offline
        case unavailable
    }

    @Published private(set) var state: State = .idle
    private let source: ForegroundLocationSourcing
    private let service: ForegroundLocationServing

    init(source: ForegroundLocationSourcing, service: ForegroundLocationServing) {
        self.source = source
        self.service = service
    }

    func collect(circleID: UUID, permission: ForegroundLocationPermission) async {
        if case .denied = permission {
            state = .permissionRequired("Kinly uses your location only while you choose to share in this circle.")
            return
        }
        state = .loading
        guard let sample = await source.current() else {
            state = .unavailable
            return
        }
        switch await service.upload(circleID: circleID, sample: sample) {
        case let .uploaded(outcome): state = .uploaded(sample, outcome: outcome)
        case .membershipLost: state = .membershipLost
        case .offline: state = .offline
        case .unavailable: state = .unavailable
        case .permissionDenied:
            state = .permissionRequired("Location permission is required only for this foreground sharing action.")
        }
    }

    func clear() { state = .idle }
}

@MainActor
final class HTTPForegroundLocationService: ForegroundLocationServing {
    private unowned let authentication: IOSAuthRepository
    private let session: URLSession
    private let baseURL: URL

    init(authentication: IOSAuthRepository, session: URLSession = .shared) {
        self.authentication = authentication
        self.session = session
        self.baseURL = authentication.configuration.profileURL
            .deletingLastPathComponent().appendingPathComponent("circles")
    }

    func upload(circleID: UUID, sample: ForegroundLocationSample) async -> ForegroundLocationResult {
        guard let token = authentication.accessToken() else { return .permissionDenied }
        let url = baseURL.appendingPathComponent(circleID.uuidString)
            .appendingPathComponent("location-samples")
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.timeoutInterval = 3
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.setValue("Bearer (token)", forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try? JSONEncoder().encode(UploadBody(sample: sample))
        do {
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse else { return .unavailable }
            switch http.statusCode {
            case 201:
                guard data.count <= 65_536,
                      let result = try? JSONDecoder().decode(UploadResponse.self, from: data) else {
                    return .unavailable
                }
                return .uploaded(outcome: result.outcome)
            case 401: return .permissionDenied
            case 404: return .membershipLost
            default: return .unavailable
            }
        } catch let error as URLError where error.code == .notConnectedToInternet || error.code == .timedOut {
            return .offline
        } catch {
            return .unavailable
        }
    }

    private struct UploadBody: Encodable {
        let sampleId: UUID
        let capturedAt: Date
        let latitude: Double
        let longitude: Double
        let accuracyMeters: Double
        let source = "FOREGROUND"

        init(sample: ForegroundLocationSample) {
            sampleId = sample.sampleId; capturedAt = sample.capturedAt
            latitude = sample.latitude; longitude = sample.longitude
            accuracyMeters = sample.accuracyMeters
        }
    }

    private struct UploadResponse: Decodable {
        let outcome: String
    }
}

extension CLLocation {
    var foregroundSample: ForegroundLocationSample {
        ForegroundLocationSample(
            sampleId: UUID(), capturedAt: timestamp, latitude: coordinate.latitude,
            longitude: coordinate.longitude, accuracyMeters: horizontalAccuracy
        )
    }
}
