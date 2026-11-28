import AppTrackingTransparency
import ComposeApp
import GoogleMobileAds
import UIKit
import UserMessagingPlatform

/// AdMob and Google's consent SDK (UMP) for Kotlin's ads; see `AdsBridge.kt`.
/// Kotlin calls in on the main thread and expects its callbacks there too.
final class ChallengorAds: NSObject, AdsBridge {
    private var rewardedAd: RewardedAd?
    private var rewardedCallbacks: RewardedCallbacks?

    // MARK: Consent

    func gatherConsent(debugGeographyEea: Bool, onDone: @escaping () -> Void) {
        let parameters = RequestParameters()
        if debugGeographyEea {
            let debug = DebugSettings() // simulators are always debug devices
            debug.geography = .EEA
            parameters.debugSettings = debug
        }
        // Consent from an earlier start is enough to start the SDK right away.
        if ConsentInformation.shared.canRequestAds { startSdk() }
        ConsentInformation.shared.requestConsentInfoUpdate(with: parameters) { [weak self] error in
            DispatchQueue.main.async {
                if let error { NSLog("Consent info update failed: \(error.localizedDescription)") }
                ConsentForm.loadAndPresentIfRequired(from: topViewController()) { error in
                    DispatchQueue.main.async {
                        if let error { NSLog("Consent form: \(error.localizedDescription)") }
                        self?.afterConsent(onDone)
                    }
                }
            }
        }
    }

    /// The tracking prompt comes after Google's consent form, and only if ads may be shown at all.
    private func afterConsent(_ onDone: @escaping () -> Void) {
        guard ConsentInformation.shared.canRequestAds else {
            onDone()
            return
        }
        let start = { [weak self] in
            self?.startSdk()
            onDone()
        }
        if ATTrackingManager.trackingAuthorizationStatus == .notDetermined {
            ATTrackingManager.requestTrackingAuthorization { _ in DispatchQueue.main.async(execute: start) }
        } else {
            start()
        }
    }

    private var sdkStarted = false

    private func startSdk() {
        guard !sdkStarted else { return }
        sdkStarted = true
        MobileAds.shared.start(completionHandler: nil)
    }

    func canRequestAds() -> Bool { ConsentInformation.shared.canRequestAds }

    func privacyOptionsRequired() -> Bool {
        ConsentInformation.shared.privacyOptionsRequirementStatus == .required
    }

    func showPrivacyOptions(onDone: @escaping () -> Void) {
        ConsentForm.presentPrivacyOptionsForm(from: topViewController()) { [weak self] error in
            DispatchQueue.main.async {
                if let error { NSLog("Privacy options: \(error.localizedDescription)") }
                // Consent may have been given just now.
                if ConsentInformation.shared.canRequestAds { self?.startSdk() }
                onDone()
            }
        }
    }

    // MARK: Banners

    func makeBanner(unitId: String, width: Double, height: Double, onFailed: @escaping () -> Void) -> UIView {
        BannerContainer(unitId: unitId, size: CGSize(width: width, height: height), onFailed: onFailed)
    }

    // MARK: Rewarded

    func loadRewarded(unitId: String, onLoaded: @escaping () -> Void, onFailed: @escaping () -> Void) {
        RewardedAd.load(with: unitId, request: Request()) { [weak self] ad, error in
            DispatchQueue.main.async {
                guard let self, let ad, error == nil else {
                    if let error { NSLog("Rewarded \(unitId): no ad (\(error.localizedDescription))") }
                    onFailed()
                    return
                }
                self.rewardedAd = ad
                onLoaded()
            }
        }
    }

    func presentRewarded(
        onRewarded: @escaping () -> Void,
        onDismissed: @escaping () -> Void,
        onFailed: @escaping () -> Void
    ) {
        guard let ad = rewardedAd, let root = topViewController() else {
            onFailed()
            return
        }
        let callbacks = RewardedCallbacks(onRewarded: onRewarded, onDismissed: onDismissed, onFailed: onFailed)
        callbacks.release = { [weak self] in
            self?.rewardedAd = nil
            self?.rewardedCallbacks = nil
        }
        rewardedCallbacks = callbacks // the delegate is weak
        ad.fullScreenContentDelegate = callbacks
        ad.present(from: root) { callbacks.earned = true }
    }

    func discardRewarded() {
        rewardedAd = nil
        rewardedCallbacks = nil
    }
}

/// Ends a shown rewarded ad with exactly one of the three callbacks.
private final class RewardedCallbacks: NSObject, FullScreenContentDelegate {
    var earned = false
    var release: () -> Void = {}
    private var onRewarded: (() -> Void)?
    private var onDismissed: (() -> Void)?
    private var onFailed: (() -> Void)?

    init(onRewarded: @escaping () -> Void, onDismissed: @escaping () -> Void, onFailed: @escaping () -> Void) {
        self.onRewarded = onRewarded
        self.onDismissed = onDismissed
        self.onFailed = onFailed
    }

    func adDidDismissFullScreenContent(_ ad: FullScreenPresentingAd) {
        finish(earned ? onRewarded : onDismissed)
    }

    func ad(_ ad: FullScreenPresentingAd, didFailToPresentFullScreenContentWithError error: Error) {
        NSLog("Rewarded ad failed to show: \(error.localizedDescription)")
        finish(onFailed)
    }

    private func finish(_ callback: (() -> Void)?) {
        onRewarded = nil
        onDismissed = nil
        onFailed = nil
        DispatchQueue.main.async {
            callback?()
            self.release()
        }
    }
}

/// Holds a fixed-size banner and loads it once it's in a window (it needs a view controller for clicks).
private final class BannerContainer: UIView, BannerViewDelegate {
    private let banner: BannerView
    private let onFailed: () -> Void
    private var loaded = false

    init(unitId: String, size: CGSize, onFailed: @escaping () -> Void) {
        banner = BannerView(adSize: size.height >= 250 ? AdSizeMediumRectangle : AdSizeBanner)
        self.onFailed = onFailed
        super.init(frame: CGRect(origin: .zero, size: size))
        banner.adUnitID = unitId
        banner.delegate = self
        banner.translatesAutoresizingMaskIntoConstraints = false
        addSubview(banner)
        NSLayoutConstraint.activate([
            banner.centerXAnchor.constraint(equalTo: centerXAnchor),
            banner.centerYAnchor.constraint(equalTo: centerYAnchor),
        ])
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("not used") }

    override func didMoveToWindow() {
        super.didMoveToWindow()
        guard window != nil, !loaded else { return }
        loaded = true
        banner.rootViewController = topViewController()
        banner.load(Request())
    }

    func bannerView(_ bannerView: BannerView, didFailToReceiveAdWithError error: Error) {
        NSLog("Banner \(bannerView.adUnitID ?? ""): no ad (\(error.localizedDescription))")
        onFailed()
    }
}

/// The view controller on top, to present consent forms and full-screen ads from.
private func topViewController() -> UIViewController? {
    let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
    let window = scenes.flatMap(\.windows).first { $0.isKeyWindow } ?? scenes.first?.windows.first
    var top = window?.rootViewController
    while let presented = top?.presentedViewController { top = presented }
    return top
}
