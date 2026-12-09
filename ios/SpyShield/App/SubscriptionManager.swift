import Foundation
import StoreKit

/// StoreKit 2. Product identifiers come from Info.plist (`SpyShieldPremiumProductIDs`); prices are always the
/// localised `displayPrice` from the App Store, never hardcoded.
@MainActor
final class SubscriptionManager: ObservableObject {
    @Published private(set) var products: [Product] = []
    @Published private(set) var isPremium = false
    @Published var message: String?

    private let api: APIClient?
    private var updates: Task<Void, Never>?

    init(api: APIClient?) { self.api = api }

    private var productIDs: [String] {
        (Bundle.main.object(forInfoDictionaryKey: "SpyShieldPremiumProductIDs") as? String ?? "")
            .split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }
    }

    func start() {
        updates = Task { [weak self] in
            for await result in Transaction.updates { await self?.handle(result) }
        }
        Task { await load(); await refreshEntitlements() }
    }

    func load() async {
        do { products = try await Product.products(for: productIDs).sorted { $0.price < $1.price } }
        catch { message = "The App Store is unavailable right now." }
    }

    func buy(_ product: Product) async {
        do {
            switch try await product.purchase() {
            case .success(let result): await handle(result)
            case .pending: message = "Your purchase is pending approval."
            case .userCancelled: break
            @unknown default: break
            }
        } catch { message = "Purchase could not be completed. You have not been charged by SpyShield." }
    }

    func restore() async { try? await AppStore.sync(); await refreshEntitlements() }

    func refreshEntitlements() async {
        var active = false
        for await result in Transaction.currentEntitlements {
            if case .verified(let t) = result, productIDs.contains(t.productID), t.revocationDate == nil { active = true }
        }
        isPremium = active
    }

    private func handle(_ result: VerificationResult<Transaction>) async {
        switch result {
        case .verified(let transaction):
            await transaction.finish()
            await refreshEntitlements()
            // Lets the server grant the entitlement to the user's other devices after verifying Apple's signature.
            if let api, await api.isSignedIn { _ = await api.verifyApple(signedTransaction: result.jwsRepresentation) }
        case .unverified:
            message = "The purchase could not be verified."
        }
    }
}
