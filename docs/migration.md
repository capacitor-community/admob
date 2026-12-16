# Migration Guide

## Changes in 9.1.0

Android now uses Google Mobile Ads Next-Gen 1.7.0. Remove any `mobileAdsNextGenVersion` override below 1.7.0 before building. Earlier SDKs lack the location configuration API.

The plugin disables automatic coarse location collection for ad requests by default, even if your app already has location permission. To opt in, pass `coarseLocationCollectionEnabled: true` to `AdMob.initialize()`. This option does not request Android permissions and has no effect on iOS. See [Google’s targeting guide](https://developers.google.com/admob/android/next-gen/targeting#collect_coarse_location).

## Capacitor 9

For a Capacitor 9 app, install AdMob 9.1.0 and sync your native projects.

```sh
npm install --save-exact @capacitor-community/admob@9.1.0
npx cap sync
```

For apps staying on Capacitor 8, install the v8 plugin with `npm install @capacitor-community/admob@8` and run `npx cap sync`.

Android now uses Google Mobile Ads Next-Gen 1.7.0 and requires API 26 or later. Remove the legacy `com.google.android.gms:play-services-ads` dependency from your app and check your mediation adapters for Next-Gen support. The Next-Gen SDK does not support global mute or volume settings. The plugin’s Android mute and volume methods resolve without changing playback. iOS uses Google Mobile Ads 13.13.0.

AdMob 9.1.0 uses WebView Native UI Engine 1.2.1 or later in the 1.x series. Engine 1.2.0 declares Capacitor 9 support. If your app added an npm `overrides` entry for the Engine’s `@capacitor/core` peer while testing `9.0.0-0`, remove that entry when upgrading. CocoaPods users should follow the [local Engine pod setup](configuration.md#cocoapods).

## Changes in 8.2.0

### Capacitor 8.5 or later is required

Update `@capacitor/core`, `@capacitor/cli`, and the native platform packages you use (`@capacitor/android` / `@capacitor/ios`) to 8.5 or later within v8, then run `npx cap sync`.

Older Capacitor versions can consume Android window insets before they reach a banner. Update Capacitor to use its current safe-area handling. Follow the [Capacitor 8.5 update guide](https://capacitorjs.com/docs/updating/8-5) for native project migration steps.

### Android initialization can reject

`AdMob.initialize()` now waits for the native banner parent view. If it does not appear within 5 seconds, initialization rejects; an unavailable activity/content view can fail immediately. This also applies to apps that only use full-screen ads. Previously, a missing child view could let initialization resolve and cause later banner requests to crash.

Handle initialization errors without blocking app startup. Retry when the native view is available. See [Configuration](https://docs.rdlabo.dev/projects/capacitor-admob/docs/configuration) for an example.

### iOS revenue values now use micros

The `valueMicros` field now correctly reports millionths of a currency unit for banners, interstitials, rewarded ads, rewarded interstitials, and app-open ads. For example, a value of `0.0012` currency units previously produced `0`; it now produces `1200`. Android values and event names are unchanged.

Divide `valueMicros` by `1_000_000` to obtain currency units on either platform. Review any iOS-specific workarounds in your analytics pipeline. Historical iOS values were truncated before conversion, so multiplying those stored values cannot recover the lost fractional revenue.

### Consent before SDK initialization

On iOS, `showConsentForm()` and `showPrivacyOptionsForm()` can now be called before `AdMob.initialize()`, matching Android. Request consent information, present a form if required, then initialize the Mobile Ads SDK and load ads only when `canRequestAds` is true. See [Consent](https://docs.rdlabo.dev/projects/capacitor-admob/docs/consent) for the complete sequence. Existing initialize-first integrations remain callable, but should adopt this order.

### Ad load errors preserve native codes

`prepareInterstitial()`, `prepareRewardVideoAd()`, and `prepareRewardInterstitialAd()` now reject SDK load failures with a string `code` and the native error message. Codes are platform-specific, not normalized across Android and iOS. `FailedToLoad` event codes remain numbers; on iOS they now contain the actual SDK code instead of a fixed `0`.

Update error handlers that match the iOS message `Loading failed` or assume an event code of `0`. Use the platform's SDK error definitions when handling no-fill and other failures.

### Rewarded ad click event

`RewardAdPluginEvents.adClicked` is a new optional listener for rewarded ads on Android and iOS. Its event string is `onRewardedVideoAdClicked`. Clicks are separate from earned rewards; continue granting rewards only from the `Rewarded` event or the show result, once. See [Rewarded Ads](https://docs.rdlabo.dev/projects/capacitor-admob/docs/rewarded).

### AGP 9 build compatibility

The Android library now references `proguard-android-optimize.txt`, avoiding AGP 9's rejection of the older default file. This does not enable library minification or upgrade your project's AGP. Other AGP 9 migration steps still apply to the host app.

The version-by-version steps under “Breaking changes from earlier versions” apply to releases before v8.

### Google Mobile Ads SDK versions in v8

Version 8 pinned Android 25.4.x and iOS 13.11.0. The Android pin supported apps below the [SDK 25.5 minimum API level](https://developers.google.com/admob/android/rel-notes).

## Breaking changes from earlier versions

### 1.1.0

- Prepare for iOS 14+
- In file `ios/App/App/AppDelegate.swift` remove the following:

```diff
- import GoogleMobileAds

  @UIApplicationMain
  class AppDelegate: UIResponder, UIApplicationDelegate {

    var window: UIWindow?

    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
-     // Override point for customization after application launch.
-     GADMobileAds.sharedInstance().start(completionHandler: nil)
```

### 0.2.13

- isTest: 'LIVE' | 'TESTING' => boolean

### 0.2.12

**app.component.ts**

```ts
import { Plugins } from '@capacitor/core';

const { AdMob } = Plugins;

@Component({
  selector: 'app-root',
  templateUrl: 'app.component.html',
  styleUrls: ['app.component.scss'],
})
export class AppComponent {
  constructor() {
    // Initialize AdMob for your Application
    +AdMob.initialize('[APP_ID]');
    -AdMob.initialize();
  }
}
```

**admob.component.ts**

```ts
    import { Plugins } from '@capacitor/core';
    import { AdOptions, AdSize, AdPosition } from '@rdlabo/capacitor-admob';

    const { AdMob } = Plugins;

    @Component({
      selector: 'admob',
      templateUrl: 'admob.component.html',
      styleUrls: ['admob.component.scss']
    })
    export class AdMobComponent {

        const options: AdOptions = {
            adId: 'YOUR ADID',
            adSize: AdSize.BANNER,
            position: AdPosition.BOTTOM_CENTER,
-           margin: '0',
+           margin: 0,
        }

        constructor(){
            // Show Banner Ad
            AdMob.showBanner(this.options)
            .then(
                (value) => {
                    console.log(value);  // true
                },
                (error) => {
                    console.error(error); // show error
                }
            );

            // Subscibe Banner Event Listener
            AdMob.addListener('onAdLoaded', (info: boolean) => {
                 console.log("Banner Ad Loaded");
            });

+           // Get Banner Size
+           AdMob.addListener('onAdSize', (info: boolean) => {
+                console.log(info);
+           });
        }
    }
```
