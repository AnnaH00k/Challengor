import ComposeApp
import StoreKit
import UIKit

/// Apple's StoreKit 2 for Kotlin's purchases; see `StoreKitBridge.kt`. No third-party service:
/// StoreKit verifies every transaction on the device (signed by the App Store).
/// Kotlin calls in on the main thread and gets exactly one callback per call, on the main thread.
final class ChallengorStore: NSObject, StoreKitBridge {
    private var products: [String: Product] = [:]
    private var onUpdate: ((StoreKitStatus) -> Void)?
    private var updates: Task<Void, Never>?

    override init() {
        super.init()
        // Started at launch, as Apple asks, so no transaction is missed: renewals, Ask to Buy approvals,
        // purchases on other devices, refunds, and purchases that were interrupted last time.
        updates = Task.detached { [weak self] in
            for await result in Transaction.updates {
                if case .verified(let transaction) = result { await transaction.finish() }
                let status = await ChallengorStore.status()
                await MainActor.run { self?.onUpdate?(status) }
            }
        }
    }

    deinit { updates?.cancel() }

    func setUpdateListener(onUpdate: @escaping (StoreKitStatus) -> Void) {
        self.onUpdate = onUpdate
    }

    func loadProducts(ids: [String], onResult: @escaping ([StoreKitProduct]) -> Void, onError: @escaping (String) -> Void) {
        Task { @MainActor in
            do {
                let loaded = try await Product.products(for: ids)
                for product in loaded { products[product.id] = product }
                onResult(loaded.map { StoreKitProduct(productId: $0.id, displayPrice: $0.displayPrice) })
            } catch {
                onError(Self.message(for: error))
            }
        }
    }

    func currentStatus(onResult: @escaping (StoreKitStatus) -> Void, onError: @escaping (String) -> Void) {
        Task { @MainActor in onResult(await Self.status()) }
    }

    func purchase(productId: String, onResult: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        Task { @MainActor in
            do {
                guard let product = try await product(for: productId) else {
                    onError("This item isn't available in the store yet.")
                    return
                }
                let result: Product.PurchaseResult
                if let scene = Self.activeScene() {
                    result = try await product.purchase(confirmIn: scene)
                } else {
                    result = try await product.purchase()
                }
                switch result {
                case .success(let verification):
                    guard case .verified(let transaction) = verification else {
                        onError("The App Store couldn't confirm this purchase.")
                        return
                    }
                    // Tips are consumables: finishing is what lets the user tip again.
                    await transaction.finish()
                    onResult(StoreKitBridgeCompanion.shared.PURCHASED)
                case .pending:
                    onResult(StoreKitBridgeCompanion.shared.PENDING)
                case .userCancelled:
                    onResult(StoreKitBridgeCompanion.shared.CANCELLED)
                @unknown default:
                    onResult(StoreKitBridgeCompanion.shared.CANCELLED)
                }
            } catch {
                onError(Self.message(for: error))
            }
        }
    }

    func restore(onResult: @escaping (StoreKitStatus) -> Void, onError: @escaping (String) -> Void) {
        Task { @MainActor in
            do {
                try await AppStore.sync()
                onResult(await Self.status())
            } catch {
                onError(Self.message(for: error))
            }
        }
    }

    @MainActor
    private func product(for id: String) async throws -> Product? {
        if let product = products[id] { return product }
        let product = try await Product.products(for: [id]).first
        if let product { products[id] = product }
        return product
    }

    /// The subscription the user has now, and everything they ever bought. Tips (consumables) show up in
    /// `Transaction.all` because of `SKIncludeConsumableInAppPurchaseHistory` in Info.plist.
    private static func status() async -> StoreKitStatus {
        var active: [String] = []
        var expiresAt: Int64 = -1
        for await result in Transaction.currentEntitlements {
            guard case .verified(let transaction) = result, transaction.revocationDate == nil else { continue }
            if let expiration = transaction.expirationDate {
                guard expiration > Date() else { continue }
                expiresAt = max(expiresAt, Int64(expiration.timeIntervalSince1970 * 1000))
            }
            active.append(transaction.productID)
        }
        var purchased = Set(active)
        for await result in Transaction.all {
            if case .verified(let transaction) = result, transaction.revocationDate == nil {
                purchased.insert(transaction.productID)
            }
        }
        return StoreKitStatus(activeProductIds: active, purchasedProductIds: Array(purchased), adFreeExpiresAtMillis: expiresAt)
    }

    @MainActor
    private static func activeScene() -> UIWindowScene? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        return scenes.first { $0.activationState == .foregroundActive } ?? scenes.first
    }

    private static func message(for error: Error) -> String {
        if let error = error as? StoreKitError {
            switch error {
            case .networkError: return "No connection to the store. Please try again when you're online."
            case .userCancelled: return "Cancelled."
            case .notAvailableInStorefront: return "This item isn't available in your country's App Store."
            case .notEntitled: return "This Apple ID doesn't own this purchase."
            default: break
            }
        }
        if let error = error as? Product.PurchaseError {
            switch error {
            case .productUnavailable: return "This item isn't available in the store yet."
            case .purchaseNotAllowed: return "Purchases aren't allowed on this device."
            default: break
            }
        }
        return error.localizedDescription
    }
}
