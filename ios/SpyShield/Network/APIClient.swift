import Foundation

struct TokenPair: Codable { let accessToken: String; let refreshToken: String }
struct Entitlement: Codable { let premium: Bool; let expiresAt: String? }

enum APIResult<T> { case ok(T), failure(Int, String), offline }

/// REST client for accounts, entitlements and consented features. It never carries call content, audio, contacts
/// or app inventories. TLS only (App Transport Security); optional public-key pinning is configured per environment.
actor APIClient {
    private let base: URL
    private let session: URLSession
    private var refreshing: Task<Bool, Never>?

    init(base: URL, session: URLSession = URLSession(configuration: .ephemeral)) { self.base = base; self.session = session }

    var isSignedIn: Bool { Keychain.get("access") != nil }

    func signIn(register: Bool, email: String, password: String) async -> APIResult<Void> {
        let r: APIResult<TokenPair> = await call("POST", register ? "/v1/auth/register" : "/v1/auth/login", body: ["email": email, "password": password], auth: false)
        switch r {
        case .ok(let t): Keychain.set(t.accessToken, for: "access"); Keychain.set(t.refreshToken, for: "refresh"); return .ok(())
        case .failure(let c, let m): return .failure(c, m)
        case .offline: return .offline
        }
    }

    func signOut() async {
        if let r = Keychain.get("refresh") { let _: APIResult<EmptyBody> = await call("POST", "/v1/auth/logout", body: ["refreshToken": r], auth: false) }
        Keychain.clear()
    }

    func deleteAccount() async -> Bool {
        let r: APIResult<EmptyBody> = await call("DELETE", "/v1/me", body: nil, auth: true)
        if case .ok = r { Keychain.clear(); return true }
        return false
    }

    func exportData() async -> APIResult<Data> { await raw("GET", "/v1/me/export", body: nil, auth: true) }

    func putConsents(analytics: Bool, sync: Bool, assistant: Bool) async {
        let _: APIResult<EmptyBody> = await call("PUT", "/v1/me/consents", body: ["analytics": analytics, "sync": sync, "assistant": assistant], auth: true)
    }

    /// Sends the StoreKit 2 signed transaction (JWS); the server verifies it against Apple's root CA.
    func verifyApple(signedTransaction: String) async -> APIResult<Entitlement> {
        await call("POST", "/v1/billing/apple/verify", body: ["signedTransaction": signedTransaction], auth: true)
    }

    // MARK: transport
    struct EmptyBody: Decodable { init(from decoder: Decoder) throws {} }

    private func call<T: Decodable>(_ method: String, _ path: String, body: [String: Any]?, auth: Bool) async -> APIResult<T> {
        switch await raw(method, path, body: body, auth: auth) {
        case .ok(let d):
            if T.self == EmptyBody.self || d.isEmpty, let e = try? JSONDecoder().decode(T.self, from: Data("{}".utf8)) { return .ok(e) }
            do { return .ok(try JSONDecoder().decode(T.self, from: d)) } catch { return .failure(0, "Unexpected response") }
        case .failure(let c, let m): return .failure(c, m)
        case .offline: return .offline
        }
    }

    private func raw(_ method: String, _ path: String, body: [String: Any]?, auth: Bool, retried: Bool = false) async -> APIResult<Data> {
        var req = URLRequest(url: base.appendingPathComponent(path)); req.httpMethod = method; req.timeoutInterval = 15
        if let body { req.httpBody = try? JSONSerialization.data(withJSONObject: body); req.setValue("application/json", forHTTPHeaderField: "Content-Type") }
        if auth, let t = Keychain.get("access") { req.setValue("Bearer \(t)", forHTTPHeaderField: "Authorization") }
        do {
            let (data, resp) = try await session.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            if code == 401, auth, !retried, await refresh() { return await raw(method, path, body: body, auth: auth, retried: true) }
            return (200..<300).contains(code) ? .ok(data) : .failure(code, String(data: data.prefix(300), encoding: .utf8) ?? "")
        } catch let e as URLError where [.notConnectedToInternet, .timedOut, .networkConnectionLost, .cannotConnectToHost].contains(e.code) {
            return .offline
        } catch { return .failure(0, "Request failed") }
    }

    /// Refresh-token rotation: single-flight so concurrent 401s do not burn the token family.
    private func refresh() async -> Bool {
        if let t = refreshing { return await t.value }
        let task = Task<Bool, Never> {
            guard let r = Keychain.get("refresh") else { return false }
            let res: APIResult<TokenPair> = await self.callNoRetry(r)
            if case .ok(let p) = res { Keychain.set(p.accessToken, for: "access"); Keychain.set(p.refreshToken, for: "refresh"); return true }
            if case .failure(401, _) = res { Keychain.clear() }
            return false
        }
        refreshing = task
        let ok = await task.value
        refreshing = nil
        return ok
    }

    private func callNoRetry(_ refreshToken: String) async -> APIResult<TokenPair> {
        var req = URLRequest(url: base.appendingPathComponent("/v1/auth/refresh")); req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONSerialization.data(withJSONObject: ["refreshToken": refreshToken])
        do {
            let (d, r) = try await session.data(for: req)
            let code = (r as? HTTPURLResponse)?.statusCode ?? 0
            guard (200..<300).contains(code), let p = try? JSONDecoder().decode(TokenPair.self, from: d) else { return .failure(code, "") }
            return .ok(p)
        } catch { return .offline }
    }
}
