import UIKit
import StoreKit
import AppTrackingTransparency
import GoogleMobileAds
import UserMessagingPlatform
import ComposeApp

/// Kotlin tarafındaki NativeBridge: ödüllü reklam (AdMob) ve Pro abonelik (StoreKit 2).
final class NativeBridgeImpl: NSObject, NativeBridge, GADFullScreenContentDelegate {
    static let proIds = ["com.gursoft.perustasi.pro.monthly", "com.gursoft.perustasi.pro.yearly"]

    #if DEBUG
    private let rewardedUnit = "ca-app-pub-3940256099942544/1712485313" // Google test reklamı
    #else
    private let rewardedUnit = "ca-app-pub-1599160306277658/5447099802"
    #endif

    private var prepared = false
    private var earned = false
    private var adResult: BridgeResult?

    // MARK: Yardımcılar

    private func topVC() -> UIViewController? {
        let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
        var vc = scene?.windows.first(where: { $0.isKeyWindow })?.rootViewController
        while let p = vc?.presentedViewController { vc = p }
        return vc
    }

    private func reply(_ r: BridgeResult, _ ok: Bool, _ text: String) {
        DispatchQueue.main.async { r.onResult(ok: ok, text: text) }
    }

    // MARK: Reklam

    /// İzin (UMP) + takip izni (ATT) + AdMob başlatma; bir kez yapılır.
    private func prepare(_ done: @escaping (Bool) -> Void) {
        if prepared { done(UMPConsentInformation.sharedInstance.canRequestAds); return }
        let params = UMPRequestParameters()
        params.tagForUnderAgeOfConsent = false
        UMPConsentInformation.sharedInstance.requestConsentInfoUpdate(with: params) { [weak self] _ in
            guard let self = self else { return }
            let proceed = {
                self.askTracking {
                    GADMobileAds.sharedInstance().start { _ in
                        self.prepared = true
                        done(UMPConsentInformation.sharedInstance.canRequestAds)
                    }
                }
            }
            if let vc = self.topVC() {
                UMPConsentForm.loadAndPresentIfRequired(from: vc) { _ in proceed() }
            } else {
                proceed()
            }
        }
    }

    private func askTracking(_ done: @escaping () -> Void) {
        if #available(iOS 14, *), ATTrackingManager.trackingAuthorizationStatus == .notDetermined {
            ATTrackingManager.requestTrackingAuthorization { _ in DispatchQueue.main.async { done() } }
        } else {
            done()
        }
    }

    func showRewardedAd(result: BridgeResult) {
        DispatchQueue.main.async {
            self.prepare { canAd in
                // Reklam yüklenemezse kullanıcıyı bekletmeyiz: analiz serbest.
                guard canAd else { self.reply(result, true, "no-ads"); return }
                GADRewardedAd.load(withAdUnitID: self.rewardedUnit, request: GADRequest()) { ad, error in
                    guard let ad = ad, error == nil, let vc = self.topVC() else {
                        self.reply(result, true, "no-fill")
                        return
                    }
                    self.earned = false
                    self.adResult = result
                    ad.fullScreenContentDelegate = self
                    ad.present(fromRootViewController: vc) { self.earned = true }
                }
            }
        }
    }

    func adDidDismissFullScreenContent(_ ad: GADFullScreenPresentingAd) {
        if let r = adResult {
            adResult = nil
            reply(r, earned, earned ? "earned" : "closed")
        }
    }

    func ad(_ ad: GADFullScreenPresentingAd, didFailToPresentFullScreenContentWithError error: Error) {
        if let r = adResult {
            adResult = nil
            reply(r, true, "present-failed")
        }
    }

    // MARK: Abonelik (StoreKit 2)

    func loadProducts(result: BridgeResult) {
        Task {
            do {
                let ps = try await Product.products(for: NativeBridgeImpl.proIds)
                let text = ps.map { "\($0.id)|\($0.displayPrice)" }.joined(separator: ";")
                self.reply(result, !ps.isEmpty, text)
            } catch {
                self.reply(result, false, "")
            }
        }
    }

    func purchase(productId: String, result: BridgeResult) {
        Task {
            do {
                guard let p = try await Product.products(for: [productId]).first else {
                    self.reply(result, false, "Ürün bulunamadı. Biraz sonra tekrar deneyin.")
                    return
                }
                switch try await p.purchase() {
                case .success(let v):
                    switch v {
                    case .verified(let t):
                        await t.finish()
                        self.reply(result, true, "ok")
                    case .unverified:
                        self.reply(result, false, "Satın alma doğrulanamadı.")
                    }
                case .userCancelled:
                    self.reply(result, false, "Satın alma iptal edildi.")
                case .pending:
                    self.reply(result, false, "Onay bekleniyor. Onaylandığında Pro açılır.")
                @unknown default:
                    self.reply(result, false, "Satın alma tamamlanamadı.")
                }
            } catch {
                self.reply(result, false, "Satın alma başarısız: \(error.localizedDescription)")
            }
        }
    }

    func restore(result: BridgeResult) {
        Task {
            try? await AppStore.sync()
            let ok = await self.hasPro()
            self.reply(result, ok, ok ? "ok" : "none")
        }
    }

    func checkPro(result: BridgeResult) {
        Task {
            let ok = await self.hasPro()
            self.reply(result, ok, ok ? "ok" : "none")
        }
    }

    private func hasPro() async -> Bool {
        for await e in Transaction.currentEntitlements {
            if case .verified(let t) = e, NativeBridgeImpl.proIds.contains(t.productID), t.revocationDate == nil {
                return true
            }
        }
        return false
    }
}
