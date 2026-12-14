import CoreLocation
import Foundation

struct ForegroundLocationSample: Equatable, Sendable {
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

extension CLLocation {
    var foregroundSample: ForegroundLocationSample {
        ForegroundLocationSample(
            sampleId: UUID(), capturedAt: timestamp, latitude: coordinate.latitude,
            longitude: coordinate.longitude, accuracyMeters: horizontalAccuracy
        )
    }
}
