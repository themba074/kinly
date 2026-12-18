import Foundation

struct PendingForegroundLocation: Codable, Equatable, Sendable {
    let circleID: UUID
    let sample: ForegroundLocationSample
}

@MainActor
protocol ForegroundLocationPendingStoring {
    func add(circleID: UUID, sample: ForegroundLocationSample)
    func remove(sampleID: UUID)
    func pending() -> [PendingForegroundLocation]
    func clear()
}

@MainActor
final class UserDefaultsForegroundLocationPendingStore: ForegroundLocationPendingStoring {
    private let defaults: UserDefaults
    private let key = "kinly.foreground-location.pending.v1"

    init(defaults: UserDefaults = .standard) { self.defaults = defaults }

    func add(circleID: UUID, sample: ForegroundLocationSample) {
        var values = pending()
        guard !values.contains(where: { $0.sample.sampleId == sample.sampleId }) else { return }
        values.append(PendingForegroundLocation(circleID: circleID, sample: sample))
        defaults.set(try? JSONEncoder().encode(values), forKey: key)
    }

    func remove(sampleID: UUID) {
        let values = pending().filter { $0.sample.sampleId != sampleID }
        defaults.set(try? JSONEncoder().encode(values), forKey: key)
    }

    func pending() -> [PendingForegroundLocation] {
        guard let data = defaults.data(forKey: key) else { return [] }
        return (try? JSONDecoder().decode([PendingForegroundLocation].self, from: data)) ?? []
    }

    func clear() { defaults.removeObject(forKey: key) }
}

@MainActor
final class QueuedForegroundLocationService: ForegroundLocationServing {
    private let delegate: ForegroundLocationServing
    private let store: ForegroundLocationPendingStoring

    init(delegate: ForegroundLocationServing, store: ForegroundLocationPendingStoring = UserDefaultsForegroundLocationPendingStore()) {
        self.delegate = delegate
        self.store = store
    }

    func upload(circleID: UUID, sample: ForegroundLocationSample) async -> ForegroundLocationResult {
        store.add(circleID: circleID, sample: sample)
        let result = await delegate.upload(circleID: circleID, sample: sample)
        if case .uploaded = result { store.remove(sampleID: sample.sampleId) }
        return result
    }

    func flush() async -> [ForegroundLocationResult] {
        var results: [ForegroundLocationResult] = []
        for pending in store.pending() {
            let result = await delegate.upload(circleID: pending.circleID, sample: pending.sample)
            if case .uploaded = result { store.remove(sampleID: pending.sample.sampleId) }
            results.append(result)
        }
        return results
    }

    func clearOnLogoutOrRevocation() { store.clear() }
}
