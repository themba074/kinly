import SwiftUI

@main
@MainActor
struct KinlyApp: App {
    @StateObject private var statusModel: BackendStatusModel
    @StateObject private var authModel: AuthModel
    @StateObject private var circleModel: CircleModel
    @StateObject private var sharingModel: SharingModel
    private let queuedLocationService: QueuedForegroundLocationService

    init() {
        let client = URLSessionBackendStatusClient(
            endpoint: AppConfiguration.backendReadinessURL()
        )
        _statusModel = StateObject(
            wrappedValue: BackendStatusModel(client: client)
        )
        let authentication = IOSAuthRepository(configuration: AuthConfiguration.from())
        queuedLocationService = QueuedForegroundLocationService(
            delegate: HTTPForegroundLocationService(authentication: authentication)
        )
        _authModel = StateObject(wrappedValue: AuthModel(repository: authentication))
        _circleModel = StateObject(
            wrappedValue: CircleModel(service: IOSCircleRepository(authentication: authentication))
        )
        _sharingModel = StateObject(
            wrappedValue: SharingModel(service: IOSSharingRepository(authentication: authentication))
        )
    }

    var body: some Scene {
        WindowGroup {
            appRoot
                .task { _ = await queuedLocationService.flush() }
        }
    }

    @ViewBuilder
    private var appRoot: some View {
#if DEBUG
        if ProcessInfo.processInfo.arguments.contains("--kinly-ui-showcase") {
            DebugShowcaseView()
        } else {
            KinlyRootView(statusModel: statusModel, authModel: authModel,
                          circleModel: circleModel, sharingModel: sharingModel)
        }
#else
        KinlyRootView(statusModel: statusModel, authModel: authModel,
                      circleModel: circleModel, sharingModel: sharingModel)
#endif
    }
}
