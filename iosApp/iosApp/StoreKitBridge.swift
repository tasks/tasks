import Foundation
import StoreKit
import ComposeApp

final class StoreKitBridge: AppStoreBridge {
    private var updates: Task<Void, Never>?

    func fetchProducts(ids: [String], callback: @escaping ([AppStoreBridgeProduct]?, String?) -> Void) {
        Task {
            do {
                let products = try await Product.products(for: ids)
                var bridged: [AppStoreBridgeProduct] = []
                for product in products {
                    bridged.append(await Self.bridge(product))
                }
                callback(bridged, nil)
            } catch {
                callback(nil, error.localizedDescription)
            }
        }
    }

    func purchase(id: String, callback: @escaping (AppStoreBridgeStatus, AppStoreBridgeTransaction?, String?) -> Void) {
        Task { @MainActor in
            do {
                guard let product = try await Product.products(for: [id]).first else {
                    callback(.error, nil, nil)
                    return
                }
                switch try await product.purchase() {
                case .success(let verification):
                    switch verification {
                    case .verified(let transaction):
                        let renewal = try? await Self.renewalInfo(transaction)
                        let bridged = Self.bridge(transaction, verification.jwsRepresentation, renewal)
                        await transaction.finish()
                        callback(.success, bridged, nil)
                    case .unverified(_, let error):
                        callback(.error, nil, error.localizedDescription)
                    }
                case .pending:
                    callback(.pending, nil, nil)
                case .userCancelled:
                    callback(.cancelled, nil, nil)
                @unknown default:
                    callback(.error, nil, nil)
                }
            } catch {
                callback(.error, nil, error.localizedDescription)
            }
        }
    }

    func currentEntitlements(callback: @escaping ([AppStoreBridgeTransaction]?, String?) -> Void) {
        Task {
            do {
                var transactions: [AppStoreBridgeTransaction] = []
                for await verification in Transaction.currentEntitlements {
                    guard case .verified(let transaction) = verification,
                          transaction.productType == .autoRenewable,
                          transaction.revocationDate == nil,
                          !transaction.isUpgraded
                    else { continue }
                    let renewal = try await Self.renewalInfo(transaction)
                    transactions.append(Self.bridge(transaction, verification.jwsRepresentation, renewal))
                }
                callback(transactions, nil)
            } catch {
                callback(nil, error.localizedDescription)
            }
        }
    }

    func sync(callback: @escaping (AppStoreBridgeStatus, String?) -> Void) {
        Task {
            do {
                try await AppStore.sync()
                callback(.success, nil)
            } catch StoreKitError.userCancelled {
                callback(.cancelled, nil)
            } catch {
                callback(.error, error.localizedDescription)
            }
        }
    }

    func listen(onUpdate: @escaping () -> Void) {
        updates?.cancel()
        updates = Task.detached {
            for await verification in Transaction.updates {
                if case .verified(let transaction) = verification {
                    await transaction.finish()
                }
                onUpdate()
            }
        }
    }

    private static func bridge(_ product: Product) async -> AppStoreBridgeProduct {
        var trialDays = 0
        if let subscription = product.subscription,
           let offer = subscription.introductoryOffer,
           offer.paymentMode == .freeTrial,
           await subscription.isEligibleForIntroOffer {
            trialDays = days(offer.period)
        }
        var scaled = product.price * 100
        var rounded = Decimal()
        NSDecimalRound(&rounded, &scaled, 0, .plain)
        let cents = NSDecimalNumber(decimal: rounded).int32Value
        return AppStoreBridgeProduct(
            id: product.id,
            displayPrice: product.displayPrice,
            priceCents: cents,
            currencyCode: product.priceFormatStyle.currencyCode,
            trialDays: Int32(trialDays)
        )
    }

    private static func days(_ period: Product.SubscriptionPeriod) -> Int {
        switch period.unit {
        case .day: return period.value
        case .week: return period.value * 7
        case .month: return period.value * 30
        case .year: return period.value * 365
        @unknown default: return 0
        }
    }

    private static func bridge(
        _ transaction: Transaction,
        _ signedTransaction: String,
        _ renewal: Product.SubscriptionInfo.RenewalInfo?
    ) -> AppStoreBridgeTransaction {
        AppStoreBridgeTransaction(
            productId: transaction.productID,
            originalTransactionId: String(transaction.originalID),
            expiresAt: Int64((transaction.expirationDate?.timeIntervalSince1970 ?? 0) * 1000),
            signedTransaction: signedTransaction,
            willAutoRenew: renewal?.willAutoRenew ?? true,
            familyShared: transaction.ownershipType == .familyShared,
            renewsTo: renewal?.autoRenewPreference
        )
    }

    private static func renewalInfo(_ transaction: Transaction) async throws -> Product.SubscriptionInfo.RenewalInfo? {
        guard let group = transaction.subscriptionGroupID else { return nil }
        let statuses = try await Product.SubscriptionInfo.status(for: group)
        for status in statuses {
            guard case .verified(let renewal) = status.renewalInfo,
                  renewal.originalTransactionID == transaction.originalID
            else { continue }
            return renewal
        }
        return nil
    }
}
