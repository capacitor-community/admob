import Foundation
import Capacitor
import GoogleMobileAds
import WebViewNativeUIEngine
#if canImport(AppTrackingTransparency)
import AppTrackingTransparency
#endif

@objc(AdMobPlugin)
public class AdMobPlugin: CAPPlugin, CAPBridgedPlugin {
    public let identifier = "AdMob"
    public let jsName = "AdMob"
    public let pluginMethods: [CAPPluginMethod] = [
        CAPPluginMethod(name: "initialize", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "trackingAuthorizationStatus", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "requestConsentInfo", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "showPrivacyOptionsForm", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "requestTrackingAuthorization", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "showConsentForm", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "resetConsentInfo", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "setApplicationMuted", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "setApplicationVolume", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "getAdaptiveBannerSize", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "getBannerSize", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "prepareBanner", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "showBanner", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "resumeBanner", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "hideBanner", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "removeBanner", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "startNativeAdFeed", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "destroyNativeAdFeed", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "loadNativeAd", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "updateNativeAdPlacements", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "removeNativeAd", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "prepareInterstitial", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "showInterstitial", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "prepareRewardVideoAd", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "showRewardVideoAd", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "prepareRewardInterstitialAd", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "showRewardInterstitialAd", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "loadAppOpen", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "showAppOpen", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "isAppOpenLoaded", returnType: CAPPluginReturnPromise)
    ]
    private let appOpenAdPlugin = AppOpenAdPlugin()
    @objc func loadAppOpen(_ call: CAPPluginCall) {
        appOpenAdPlugin.loadAppOpen(
            call,
            notify: { [weak self] eventName, data in
                self?.notifyListeners(eventName, data: data)
            }
        )
    }

    @objc func showAppOpen(_ call: CAPPluginCall) {
        appOpenAdPlugin.showAppOpen(
            call,
            getRootViewController: self.getRootVC,
            notify: { [weak self] eventName, data in
                self?.notifyListeners(eventName, data: data)
            }
        )
    }

    @objc func isAppOpenLoaded(_ call: CAPPluginCall) {
        appOpenAdPlugin.isAppOpenLoaded(call)
    }

    var testingDevices: [String] = []

    private let bannerExecutor = BannerExecutor()
    private let adInterstitialExecutor = AdInterstitialExecutor()
    private let adRewardExecutor = AdRewardExecutor()
    private let adRewardInterstitialExecutor = AdRewardInterstitialExecutor()
    private let consentExecutor = ConsentExecutor()
    private let nativeAdExecutor = NativeAdExecutor()
    private var nativeAdDocument: NativeUIDocumentObservation?

    public override func load() {
        self.consentExecutor.plugin = self
        self.bannerExecutor.plugin = self
    }

    /// Full-screen ads that currently have web media suspended.
    private var webMediaSuspenders = Set<ObjectIdentifier>()

    /// Pauses all web media while a full-screen ad is up, so WebKit releases its audio before the ad plays
    /// and sets it up again afterwards, instead of leaving web audio silent until the app restarts.
    func suspendWebMedia(for owner: AnyObject) {
        Task { @MainActor [weak self] in
            guard let self, self.webMediaSuspenders.insert(ObjectIdentifier(owner)).inserted,
                self.webMediaSuspenders.count == 1
            else { return }
            self.setWebMediaPlaybackSuspended(true)
        }
    }

    /// Only resumes once every ad that suspended has resumed, so a failed present (which can arrive
    /// without a preceding adWillPresentFullScreenContent) can't release another ad's suspension.
    func resumeWebMedia(for owner: AnyObject) {
        Task { @MainActor [weak self] in
            guard let self, self.webMediaSuspenders.remove(ObjectIdentifier(owner)) != nil,
                self.webMediaSuspenders.isEmpty
            else { return }
            self.setWebMediaPlaybackSuspended(false)
        }
    }

    @MainActor
    func setWebMediaPlaybackSuspended(_ suspended: Bool) {
        self.bridge?.webView?.setAllMediaPlaybackSuspended(suspended, completionHandler: nil)
    }

    /**
     * DEPRECATED: It's now ship with Admob UMP Consent
     */
    @objc func requestTrackingAuthorization(_ call: CAPPluginCall) {
        if #available(iOS 14, *) {
            #if canImport(AppTrackingTransparency)
            ATTrackingManager.requestTrackingAuthorization(completionHandler: { _ in
                call.resolve([:])
            })
            #else
            call.resolve([:])
            #endif
        } else {
            call.resolve([:])
        }
    }

    @objc func setApplicationMuted(_ call: CAPPluginCall) {
        if let shouldMute = call.getBool("muted") {
            MobileAds.shared.isApplicationMuted = shouldMute
            call.resolve([:])
        } else {
            call.reject("muted property cannot be null")
            return
        }
    }

    @objc func setApplicationVolume(_ call: CAPPluginCall) {
        if var volume = call.getFloat("volume") {
            // Clamp volumes.
            if volume < 0.0 {volume = 0.0} else if volume > 1.0 {volume = 1.0}

            MobileAds.shared.applicationVolume = volume

            call.resolve([:])
        } else {
            call.reject("volume property cannot be null")
            return
        }
    }

    deinit {
        let executor = nativeAdExecutor
        if Thread.isMainThread {
            executor.destroyAll()
        } else {
            DispatchQueue.main.async { executor.destroyAll() }
        }
    }

    /**
     *  AdMob: Intertitial
     *  https://developers.google.com/admob/ios/interstitial?hl=ja
     */
    @objc func prepareInterstitial(_ call: CAPPluginCall) {
        let adUnitID = getInterstitialAdId(call)
        let request = self.GADRequestWithOption(call.getBool("npa") ?? false)

        DispatchQueue.main.async {
            self.adInterstitialExecutor.prepareInterstitial(call, request, adUnitID)
        }
    }

    @objc func showInterstitial(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            self.adInterstitialExecutor.showInterstitial(call)
        }
    }

    /**
     *  AdMob: Rewarded Ads
     *  https://developers.google.com/ad-manager/mobile-ads-sdk/ios/rewarded-ads
     */
    @objc func prepareRewardVideoAd(_ call: CAPPluginCall) {
        let adUnitID = getAdId(call, "ca-app-pub-3940256099942544/1712485313")
        let request = self.GADRequestWithOption(call.getBool("npa") ?? false)

        DispatchQueue.main.async {
            self.adRewardExecutor.prepareRewardVideoAd(call, request, adUnitID)
        }
    }

    @objc func showRewardVideoAd(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            self.adRewardExecutor.showRewardVideoAd(call)
        }
    }

    /**
     *  AdMob: Rewarded Interstitial Ads
     *  https://developers.google.com/ad-manager/mobile-ads-sdk/ios/rewarded-interstitial
     */
    @objc func prepareRewardInterstitialAd(_ call: CAPPluginCall) {
        let adUnitID = getAdId(call, "ca-app-pub-3940256099942544/6978759866")
        let request = self.GADRequestWithOption(call.getBool("npa") ?? false)

        DispatchQueue.main.async {
            self.adRewardInterstitialExecutor.prepareRewardInterstitialAd(call, request, adUnitID)
        }
    }

    @objc func showRewardInterstitialAd(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            self.adRewardInterstitialExecutor.showRewardInterstitialAd(call)
        }
    }

    @objc func trackingAuthorizationStatus(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            if #available(iOS 14, *) {
                switch ATTrackingManager.trackingAuthorizationStatus {
                case .authorized:
                    call.resolve(["status": AuthorizationStatusEnum.Authorized.rawValue])
                case .denied:
                    call.resolve(["status": AuthorizationStatusEnum.Denied.rawValue])
                case .restricted:
                    call.resolve(["status": AuthorizationStatusEnum.Restricted.rawValue])
                case .notDetermined:
                    call.resolve(["status": AuthorizationStatusEnum.NotDetermined.rawValue])
                @unknown default:
                    call.reject("trackingAuthorizationStatus can't get status")
                }
            } else {
                call.resolve(["status": AuthorizationStatusEnum.Authorized])
            }
        }
    }

    /**
     * Admob: User Message Platform
     * https://support.google.com/admob/answer/10113005?hl=en
     */
    @objc func requestConsentInfo(_ call: CAPPluginCall) {
        let debugGeography = call.getInt("debugGeography", 0)

        let testDeviceJSArray = call.getArray("testDeviceIdentifiers") ?? []
        var testDeviceIdentifiers: [String] = []
        if testDeviceJSArray.count > 0 {
            for deviceId in testDeviceJSArray {
                if let name = deviceId as? String {
                    testDeviceIdentifiers.append(name)
                }
            }
        }

        let tagForUnderAgeOfConsent = call.getBool("tagForUnderAgeOfConsent", false)

        DispatchQueue.main.async {
            self.consentExecutor.requestConsentInfo(call, debugGeography, testDeviceIdentifiers, tagForUnderAgeOfConsent)
        }
    }

    @objc func showConsentForm(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            self.consentExecutor.showConsentForm(call)
        }
    }

    @objc func showPrivacyOptionsForm(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            self.consentExecutor.showPrivacyOptionsForm(call)
        }
    }

    @objc func resetConsentInfo(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            self.consentExecutor.resetConsentInfo(call)
        }
    }

    // https://developers.google.com/admob/ios/test-ads#demo_ad_units
    func getInterstitialAdId(_ call: CAPPluginCall) -> String {
        getAdId(call, "ca-app-pub-3940256099942544/4411468910")
    }

    func getBannerAdId(_ call: CAPPluginCall) -> String {
        let testingID = BannerExecutor.fixedBannerSize(call) == nil
            ? "ca-app-pub-3940256099942544/2435281174"
            : "ca-app-pub-3940256099942544/2934735716"
        return getAdId(call, testingID)
    }

    private func getAdId(_ call: CAPPluginCall, _ testingID: String) -> String {
        let adUnitID = call.getString("adId") ?? testingID
        let isTest = call.getBool("isTesting") ?? false
        if isTest {
            return testingID
        }
        return adUnitID
    }

    private func GADRequestWithOption(_ npa: Bool) -> Request {
        let request = Request()

        if npa {
            let extras = Extras()
            extras.additionalParameters = ["npa": "1"]
            request.register(extras)
        }

        return request
    }

    /**
     * https://developers.google.com/admob/ios/targeting?hl=ja
     */
    private func setRequestConfiguration(_ call: CAPPluginCall) {

        if call.getBool("initializeForTesting") ?? false {
            MobileAds.shared.requestConfiguration.testDeviceIdentifiers = call.getArray("testingDevices", String.self) ?? []
        }

        if let value = call.getBool("tagForChildDirectedTreatment") {
            MobileAds.shared.requestConfiguration.tagForChildDirectedTreatment = NSNumber(value: value)
        }

        if let value = call.getBool("tagForUnderAgeOfConsent") {
            MobileAds.shared.requestConfiguration.tagForUnderAgeOfConsent = NSNumber(value: value)
        }

        if call.getString("maxAdContentRating") != nil {
            switch call.getString("maxAdContentRating") {
            case "General":
                MobileAds.shared.requestConfiguration.maxAdContentRating =
                    GADMaxAdContentRating.general
            case "ParentalGuidance":
                MobileAds.shared.requestConfiguration.maxAdContentRating =
                    GADMaxAdContentRating.parentalGuidance
            case "Teen":
                MobileAds.shared.requestConfiguration.maxAdContentRating =
                    GADMaxAdContentRating.teen
            case "MatureAudience":
                MobileAds.shared.requestConfiguration.maxAdContentRating =
                    GADMaxAdContentRating.matureAudience
            default:
                print("maxAdContentRating can't find value")
            }
        }

    }

    func getRootVC() -> UIViewController? {
        var window: UIWindow? = UIApplication.shared.delegate?.window ?? nil

        if window == nil {
            let scene: UIWindowScene? = UIApplication.shared.connectedScenes.first as? UIWindowScene
            window = scene?.windows.filter({$0.isKeyWindow}).first
            if window == nil {
                window = scene?.windows.first
            }
        }
        return window?.rootViewController
    }
}

extension AdMobPlugin {
    // MARK: SDK initialization

    @objc func initialize(_ call: CAPPluginCall) {
        adInterstitialExecutor.plugin = self
        adRewardExecutor.plugin = self
        adRewardInterstitialExecutor.plugin = self
        adInterstitialExecutor.plugin = self
        nativeAdExecutor.plugin = self
        setRequestConfiguration(call)

        MobileAds.shared.start { _ in
            call.resolve([:])
        }
    }

    // MARK: Banner ads

    @objc func getAdaptiveBannerSize(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.bannerExecutor.getAdaptiveBannerSize(call) }
    }

    @objc func getBannerSize(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.bannerExecutor.getBannerSize(call) }
    }

    @objc func prepareBanner(_ call: CAPPluginCall) {
        let adUnitID = getBannerAdId(call)
        let request = GADRequestWithOption(call.getBool("npa") ?? false)
        DispatchQueue.main.async { self.bannerExecutor.prepareBanner(call, request, adUnitID) }
    }

    @objc func showBanner(_ call: CAPPluginCall) {
        let adUnitID = getBannerAdId(call)
        let request = GADRequestWithOption(call.getBool("npa") ?? false)
        DispatchQueue.main.async {
            self.bannerExecutor.showBanner(call, request, adUnitID)
        }
    }

    @objc func hideBanner(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.bannerExecutor.hideBanner(call) }
    }

    @objc func resumeBanner(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.bannerExecutor.resumeBanner(call) }
    }

    @objc func removeBanner(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.bannerExecutor.removeBanner(call) }
    }

    // MARK: Native ads research preview

    @objc func startNativeAdFeed(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            if self.nativeAdDocument == nil, let webView = self.webView {
                self.nativeAdDocument = NativeUIDocumentObservation(webView: webView) { [weak self] in
                    self?.nativeAdExecutor.destroyAll(documentReplaced: true)
                }
            }
            self.nativeAdExecutor.startFeed(call)
        }
    }

    @objc func destroyNativeAdFeed(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.nativeAdExecutor.destroyFeed(call) }
    }

    @objc func loadNativeAd(_ call: CAPPluginCall) {
        let request = GADRequestWithOption(call.getBool("npa") ?? false)
        DispatchQueue.main.async {
            self.nativeAdExecutor.load(call, request: request)
        }
    }

    @objc func updateNativeAdPlacements(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.nativeAdExecutor.updatePlacements(call) }
    }

    @objc func removeNativeAd(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.nativeAdExecutor.remove(call) }
    }
}
