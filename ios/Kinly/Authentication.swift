import AuthenticationServices
import Combine
import CryptoKit
import Foundation
import Security
import UIKit

struct AuthConfiguration: Equatable, Sendable {
    let issuer: String
    let authorizeURL: URL
    let tokenURL: URL
    let clientID: String
    let profileURL: URL
    let redirectURL = URL(string: "com.kinly.app://auth/oauth2redirect")!

    var isReady: Bool {
        Self.isHTTPS(issuer)
            && Self.isHTTPS(authorizeURL)
            && Self.isHTTPS(tokenURL)
            && !clientID.isEmpty
            && !clientID.contains(where: \.isWhitespace)
            && (Self.isHTTPS(profileURL) || Self.isDebugLocal(profileURL))
    }

    static func from(bundle: Bundle = .main) -> AuthConfiguration {
        func value(_ key: String) -> String {
            bundle.object(forInfoDictionaryKey: key) as? String ?? ""
        }

        return AuthConfiguration(
            issuer: value("KinlyAuthIssuer"),
            authorizeURL: URL(string: value("KinlyAuthAuthorizeURL")) ?? URL(string: "https://kinly.invalid")!,
            tokenURL: URL(string: value("KinlyAuthTokenURL")) ?? URL(string: "https://kinly.invalid")!,
            clientID: value("KinlyAuthClientID"),
            profileURL: URL(string: value("KinlyAuthMeURL")) ?? URL(string: "https://kinly.invalid")!
        )
    }

    private static func isHTTPS(_ value: String) -> Bool {
        guard let url = URL(string: value) else { return false }
        return isHTTPS(url)
    }

    private static func isHTTPS(_ url: URL) -> Bool {
        url.scheme == "https" && url.host != nil && url.user == nil && url.fragment == nil
    }

    private static func isDebugLocal(_ url: URL) -> Bool {
#if DEBUG
        return url.scheme == "http" && url.host == "localhost"
#else
        return false
#endif
    }
}

struct MinimalProfile: Equatable, Sendable {
    let id: String
    let email: String
    let displayName: String
}

enum AuthState: Equatable, Sendable {
    case checking
    case notConfigured
    case signedOut
    case openingBrowser
    case signedIn(String)
    case cancelled
    case expired
    case revoked
    case offline
    case unavailable
    case failed

    var accessibilityValue: String {
        switch self {
        case .checking: "Checking sign-in status"
        case .notConfigured: "Sign-in is not configured for this build"
        case .signedOut: "Signed out"
        case .openingBrowser: "Opening sign-in in the system browser"
        case let .signedIn(name): "Signed in as \(name)"
        case .cancelled: "Sign-in cancelled"
        case .expired: "Session expired"
        case .revoked: "Session revoked; sign in again"
        case .offline: "Offline"
        case .unavailable: "Sign-in service unavailable"
        case .failed: "Sign-in failed"
        }
    }
}

struct StoredSession: Codable, Equatable, Sendable {
    let accessToken: String
    let expiresAt: Date
}

@MainActor
protocol SessionStoring {
    func load() -> StoredSession?
    func save(_ session: StoredSession)
    func clear()
}

@MainActor
final class KeychainSessionStore: SessionStoring {
    private let service: String
    private let account: String

    init(service: String = "com.kinly.app.auth.session", account: String = "access-token") {
        self.service = service
        self.account = account
    }

    func load() -> StoredSession? {
        var query = baseQuery
        query[kSecReturnData as String] = kCFBooleanTrue as Any
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else { return nil }
        return try? JSONDecoder().decode(StoredSession.self, from: data)
    }

    func save(_ session: StoredSession) {
        guard let data = try? JSONEncoder().encode(session) else { return }
        SecItemDelete(baseQuery as CFDictionary)
        var query = baseQuery
        query[kSecValueData as String] = data
        query[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        let status = SecItemAdd(query as CFDictionary, nil)
        if status == errSecDuplicateItem {
            SecItemUpdate(
                baseQuery as CFDictionary,
                [kSecValueData as String: data] as CFDictionary
            )
        }
    }

    func clear() {
        SecItemDelete(baseQuery as CFDictionary)
    }

    private var baseQuery: [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecUseDataProtectionKeychain as String: kCFBooleanTrue as Any,
        ]
    }
}

struct AuthorizationRequest: Equatable, Sendable {
    let url: URL
    let state: String
    let nonce: String
    let codeVerifier: String
}

enum AuthProtocol {
    static func request(configuration: AuthConfiguration) -> AuthorizationRequest? {
        guard configuration.isReady else { return nil }
        let state = randomString()
        let nonce = randomString()
        let verifier = randomString(length: 64)
        let challenge = base64URL(SHA256.hash(data: Data(verifier.utf8)))
        var components = URLComponents(url: configuration.authorizeURL, resolvingAgainstBaseURL: false)
        components?.queryItems = [
            URLQueryItem(name: "response_type", value: "code"),
            URLQueryItem(name: "client_id", value: configuration.clientID),
            URLQueryItem(name: "redirect_uri", value: configuration.redirectURL.absoluteString),
            URLQueryItem(name: "scope", value: "openid email"),
            URLQueryItem(name: "state", value: state),
            URLQueryItem(name: "nonce", value: nonce),
            URLQueryItem(name: "code_challenge", value: challenge),
            URLQueryItem(name: "code_challenge_method", value: "S256"),
        ]
        guard let url = components?.url else { return nil }
        return AuthorizationRequest(url: url, state: state, nonce: nonce, codeVerifier: verifier)
    }

    static func validCallback(
        _ callback: URL,
        request: AuthorizationRequest,
        configuration: AuthConfiguration
    ) -> Bool {
        guard callback.scheme == configuration.redirectURL.scheme,
              callback.host == configuration.redirectURL.host,
              callback.path == configuration.redirectURL.path,
              callback.fragment == nil,
              let components = URLComponents(url: callback, resolvingAgainstBaseURL: false),
              let code = components.queryItems?.first(where: { $0.name == "code" })?.value,
              !code.isEmpty,
              let state = components.queryItems?.first(where: { $0.name == "state" })?.value else {
            return false
        }
        return state == request.state
    }

    private static func randomString(length: Int = 32) -> String {
        var bytes = [UInt8](repeating: 0, count: length)
        guard SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes) == errSecSuccess else {
            return UUID().uuidString.replacingOccurrences(of: "-", with: "").prefix(length).description
        }
        return base64URL(Data(bytes)).prefix(length).description
    }

    private static func base64URL(_ digest: SHA256.Digest) -> String {
        Data(digest).base64EncodedString().replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
    }

    private static func base64URL(_ data: Data) -> String {
        data.base64EncodedString().replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
    }
}

@MainActor
final class IOSAuthRepository: NSObject, ASWebAuthenticationPresentationContextProviding {
    private struct TokenResponse: Decodable {
        let accessToken: String
        let expiresIn: TimeInterval?

        enum CodingKeys: String, CodingKey {
            case accessToken = "access_token"
            case expiresIn = "expires_in"
        }
    }

    private struct ProfileResponse: Decodable {
        let id: String
        let email: String
        let displayName: String?

        enum CodingKeys: String, CodingKey {
            case id
            case email = "verifiedEmail"
            case displayName = "displayName"
        }
    }

    let configuration: AuthConfiguration
    private let sessions: SessionStoring
    private var authenticationSession: ASWebAuthenticationSession?
    private var pendingRequest: AuthorizationRequest?
    private var completion: (@MainActor (AuthState) -> Void)?

    init(configuration: AuthConfiguration, sessions: SessionStoring = KeychainSessionStore()) {
        self.configuration = configuration
        self.sessions = sessions
    }

    func beginSignIn(completion: @escaping @MainActor (AuthState) -> Void) -> Bool {
        guard let request = AuthProtocol.request(configuration: configuration) else { return false }
        pendingRequest = request
        self.completion = completion
        let session = ASWebAuthenticationSession(
            url: request.url,
            callbackURLScheme: configuration.redirectURL.scheme,
            completionHandler: { [weak self] callback, error in
                Task { @MainActor in
                    await self?.finish(callback: callback, error: error)
                }
            }
        )
        session.presentationContextProvider = self
        session.prefersEphemeralWebBrowserSession = true
        authenticationSession = session
        return session.start()
    }

    func restore() async -> AuthState {
        guard configuration.isReady else { return .notConfigured }
        guard let session = sessions.load() else { return .signedOut }
        guard session.expiresAt > Date().addingTimeInterval(30) else {
            sessions.clear()
            return .expired
        }
        return await profile(using: session.accessToken)
    }

    func logout() {
        authenticationSession?.cancel()
        authenticationSession = nil
        pendingRequest = nil
        sessions.clear()
    }

    func accessToken() -> String? {
        guard let session = sessions.load(), session.expiresAt > Date().addingTimeInterval(30) else {
            return nil
        }
        return session.accessToken
    }

    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap(\.windows)
            .first(where: \.isKeyWindow) ?? UIWindow(frame: .zero)
    }

    private func finish(callback: URL?, error: Error?) async {
        defer {
            authenticationSession = nil
            pendingRequest = nil
            completion = nil
        }
        if let error = error as? ASWebAuthenticationSessionError,
           error.code == .canceledLogin {
            completion?(.cancelled)
            return
        }
        guard let callback, let request = pendingRequest,
              AuthProtocol.validCallback(callback, request: request, configuration: configuration) else {
            completion?(.failed)
            return
        }
        guard let code = URLComponents(url: callback, resolvingAgainstBaseURL: false)?.queryItems?
            .first(where: { $0.name == "code" })?.value else {
            completion?(.failed)
            return
        }
        let result = await exchange(code: code, request: request)
        completion?(result)
    }

    private func exchange(code: String, request: AuthorizationRequest) async -> AuthState {
        var tokenRequest = URLRequest(url: configuration.tokenURL)
        tokenRequest.httpMethod = "POST"
        tokenRequest.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
        tokenRequest.httpBody = [
            "grant_type=authorization_code",
            "code=\(encode(code))",
            "client_id=\(encode(configuration.clientID))",
            "redirect_uri=\(encode(configuration.redirectURL.absoluteString))",
            "code_verifier=\(encode(request.codeVerifier))",
        ].joined(separator: "&").data(using: .utf8)
        do {
            let (data, response) = try await URLSession.shared.data(for: tokenRequest)
            guard let http = response as? HTTPURLResponse else { return .failed }
            guard (200..<300).contains(http.statusCode), let token = try? JSONDecoder().decode(TokenResponse.self, from: data),
                  !token.accessToken.isEmpty else {
                switch http.statusCode {
                case 401: return .expired
                case 429, 503: return .unavailable
                default: return .failed
                }
            }
            let session = StoredSession(
                accessToken: token.accessToken,
                expiresAt: Date().addingTimeInterval(token.expiresIn ?? 3600)
            )
            let result = await profile(using: session.accessToken)
            if case .signedIn = result { sessions.save(session) }
            return result
        } catch let error as URLError where error.code == .notConnectedToInternet || error.code == .timedOut {
            return .offline
        } catch {
            return .failed
        }
    }

    private func profile(using accessToken: String) async -> AuthState {
        var request = URLRequest(url: configuration.profileURL)
        request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
        do {
            let (data, response) = try await URLSession.shared.data(for: request)
            guard let http = response as? HTTPURLResponse else { return .failed }
            switch http.statusCode {
            case 200:
                guard let profile = try? JSONDecoder().decode(ProfileResponse.self, from: data),
                      !profile.id.isEmpty, !profile.email.isEmpty else { return .failed }
                return .signedIn(profile.displayName?.isEmpty == false ? profile.displayName! : profile.email)
            case 401:
                sessions.clear()
                if let error = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                   error["code"] as? String == "SESSION_REVOKED" {
                    return .revoked
                }
                return .expired
            case 403, 429, 503:
                return .unavailable
            default:
                return .failed
            }
        } catch let error as URLError where error.code == .notConnectedToInternet || error.code == .timedOut {
            return .offline
        } catch {
            return .failed
        }
    }

    private func encode(_ value: String) -> String {
        value.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? value
    }
}

@MainActor
final class AuthModel: ObservableObject {
    @Published private(set) var state: AuthState = .checking
    private let repository: IOSAuthRepository

    init(repository: IOSAuthRepository) {
        self.repository = repository
    }

    func restore() async {
        state = await repository.restore()
    }

    func signIn() {
        let started = repository.beginSignIn { [weak self] result in self?.state = result }
        guard started else {
            state = repository.configuration.isReady ? .failed : .notConfigured
            return
        }
        state = .openingBrowser
    }

    func logout() {
        repository.logout()
        state = .signedOut
    }
}

enum CircleRole: String, Codable, Equatable, Sendable {
    case owner = "OWNER"
    case administrator = "ADMINISTRATOR"
    case member = "MEMBER"

    var label: String {
        switch self {
        case .owner: "Owner"
        case .administrator: "Administrator"
        case .member: "Member"
        }
    }
}

struct CircleSummary: Codable, Equatable, Identifiable, Sendable {
    let id: UUID
    let name: String
    let role: CircleRole
}

enum CircleServiceResult<T: Sendable>: Sendable {
    case success(T)
    case signedOut
    case sessionEnded
    case offline
    case unavailable
    case invalid
    case notFound
    case ownerCannotLeave
}

@MainActor
protocol CircleServing {
    func list() async -> CircleServiceResult<[CircleSummary]>
    func create(name: String, requestID: UUID) async -> CircleServiceResult<CircleSummary>
    func rename(id: UUID, name: String) async -> CircleServiceResult<CircleSummary>
    func leave(id: UUID) async -> CircleServiceResult<Void>
    func delete(id: UUID) async -> CircleServiceResult<Void>
}

@MainActor
final class IOSCircleRepository: CircleServing {
    private struct CreateRequest: Encodable { let requestId: UUID; let name: String }
    private struct RenameRequest: Encodable { let name: String }
    private enum Response {
        case value(Data)
        case empty
        case signedOut
        case sessionEnded
        case offline
        case unavailable
        case invalid(String)
        case notFound
    }

    private let baseURL: URL
    private unowned let authentication: IOSAuthRepository
    private let session: URLSession

    init(authentication: IOSAuthRepository, session: URLSession = .shared) {
        self.authentication = authentication
        self.session = session
        self.baseURL = authentication.configuration.profileURL
            .deletingLastPathComponent().appendingPathComponent("circles")
    }

    func list() async -> CircleServiceResult<[CircleSummary]> {
        switch await request(method: "GET") {
        case let .value(data):
            guard let circles = try? JSONDecoder().decode([CircleSummary].self, from: data),
                  circles.count <= 50,
                  circles.allSatisfy({ Self.validName($0.name) }) else { return .unavailable }
            return .success(circles)
        case let response: return failure(response)
        }
    }

    func create(name: String, requestID: UUID) async -> CircleServiceResult<CircleSummary> {
        await circle(method: "POST", body: CreateRequest(requestId: requestID, name: name))
    }

    func rename(id: UUID, name: String) async -> CircleServiceResult<CircleSummary> {
        await circle(method: "PATCH", path: id.uuidString, body: RenameRequest(name: name))
    }

    func leave(id: UUID) async -> CircleServiceResult<Void> {
        await command(path: "\(id.uuidString)/members/me")
    }

    func delete(id: UUID) async -> CircleServiceResult<Void> {
        await command(path: id.uuidString)
    }

    private func circle<Request: Encodable>(
        method: String,
        path: String = "",
        body: Request
    ) async -> CircleServiceResult<CircleSummary> {
        switch await request(method: method, path: path, body: body) {
        case let .value(data):
            guard let circle = try? JSONDecoder().decode(CircleSummary.self, from: data),
                  Self.validName(circle.name) else { return .unavailable }
            return .success(circle)
        case let response: return failure(response)
        }
    }

    private func command(path: String) async -> CircleServiceResult<Void> {
        switch await request(method: "DELETE", path: path) {
        case .empty: return .success(())
        case let response: return failure(response)
        }
    }

    private func request<Request: Encodable>(
        method: String,
        path: String = "",
        body: Request?
    ) async -> Response {
        guard let token = authentication.accessToken() else { return .signedOut }
        let url = path.isEmpty ? baseURL : URL(string: "\(baseURL.absoluteString)/\(path)")!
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
            case 200, 201: return data.count <= 65_536 ? .value(data) : .unavailable
            case 204: return .empty
            case 400:
                let code = (try? JSONSerialization.jsonObject(with: data) as? [String: Any])?["code"] as? String
                return .invalid(code ?? "")
            case 401: return .sessionEnded
            case 404: return .notFound
            case 409: return .invalid("")
            default: return .unavailable
            }
        } catch let error as URLError where error.code == .notConnectedToInternet || error.code == .timedOut {
            return .offline
        } catch {
            return .unavailable
        }
    }

    private func request(method: String, path: String = "") async -> Response {
        await request(method: method, path: path, body: Optional<String>.none)
    }

    private func failure<T: Sendable>(_ response: Response) -> CircleServiceResult<T> {
        switch response {
        case .signedOut: .signedOut
        case .sessionEnded: .sessionEnded
        case .offline: .offline
        case .notFound: .notFound
        case let .invalid(code) where code == "OWNER_MUST_DELETE_OR_TRANSFER": .ownerCannotLeave
        case .invalid: .invalid
        case .unavailable, .value, .empty: .unavailable
        }
    }

    private static func validName(_ name: String) -> Bool {
        !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && name.count <= 80
            && name.unicodeScalars.allSatisfy { !CharacterSet.controlCharacters.contains($0) }
    }
}

@MainActor
final class CircleModel: ObservableObject {
    enum State: Equatable {
        case signedOut
        case loading
        case empty
        case ready([CircleSummary], selectedID: UUID?)
        case offline
        case unavailable
        case sessionEnded
        case invalid(String)
    }

    @Published private(set) var state: State = .signedOut
    private let service: CircleServing
    private var selectedID: UUID?
    private var pendingCreateID: UUID?

    init(service: CircleServing) {
        self.service = service
    }

    func refresh() async {
        state = .loading
        apply(await service.list())
    }

    func select(_ id: UUID?) {
        selectedID = id
        guard case let .ready(circles, _) = state else { return }
        state = .ready(circles, selectedID: id.flatMap { value in
            circles.contains(where: { $0.id == value }) ? value : nil
        })
    }

    func create(_ name: String) async {
        guard let name = valid(name) else {
            state = .invalid("Enter a circle name using 1 to 80 characters.")
            return
        }
        let requestID = pendingCreateID ?? UUID()
        pendingCreateID = requestID
        switch await service.create(name: name, requestID: requestID) {
        case let .success(circle):
            pendingCreateID = nil
            selectedID = circle.id
            apply(await service.list())
        case let result: applyFailure(result)
        }
    }

    func rename(_ circle: CircleSummary, to name: String) async {
        guard let name = valid(name) else {
            state = .invalid("Enter a circle name using 1 to 80 characters.")
            return
        }
        switch await service.rename(id: circle.id, name: name) {
        case .success: apply(await service.list())
        case let result: applyFailure(result)
        }
    }

    func leave(_ circle: CircleSummary) async { await mutate(circle, deleting: false) }
    func delete(_ circle: CircleSummary) async { await mutate(circle, deleting: true) }

    func clear() {
        selectedID = nil
        pendingCreateID = nil
        state = .signedOut
    }

    private func mutate(_ circle: CircleSummary, deleting: Bool) async {
        let result: CircleServiceResult<Void>
        if deleting {
            result = await service.delete(id: circle.id)
        } else {
            result = await service.leave(id: circle.id)
        }
        switch result {
        case .success:
            if selectedID == circle.id { selectedID = nil }
            apply(await service.list())
        case let failure: applyFailure(failure)
        }
    }

    private func apply(_ result: CircleServiceResult<[CircleSummary]>) {
        switch result {
        case let .success(circles):
            selectedID = selectedID.flatMap { id in circles.contains(where: { $0.id == id }) ? id : nil }
            state = circles.isEmpty ? .empty : .ready(circles, selectedID: selectedID)
        case let failure: applyFailure(failure)
        }
    }

    private func applyFailure<T>(_ result: CircleServiceResult<T>) {
        switch result {
        case .signedOut: state = .signedOut
        case .sessionEnded: state = .sessionEnded
        case .offline: state = .offline
        case .unavailable: state = .unavailable
        case .invalid: state = .invalid("Circle details were not accepted.")
        case .notFound: state = .invalid("That circle is no longer available.")
        case .ownerCannotLeave:
            state = .invalid("An owner must delete the circle or transfer ownership before leaving.")
        case .success: break
        }
    }

    private func valid(_ candidate: String) -> String? {
        let value = candidate.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty, value.count <= 80,
              value.unicodeScalars.allSatisfy({ !CharacterSet.controlCharacters.contains($0) }) else {
            return nil
        }
        return value
    }
}
