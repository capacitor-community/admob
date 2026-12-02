# Native Ads

Native ads are rendered with Google Mobile Ads SDK views owned by this plugin. Your app reserves an HTML slot and supplies a stable key; it does not implement a `NativeAdView` in Kotlin or Swift and does not render ad assets in JavaScript.

Native Ads supports scrolling feeds on iOS and Android. On Android, drags starting on an ad scroll the WebView. On iOS, pass the feed’s [scroll element](#ios-scroll-container) to enable drags that start on an ad. On both platforms, the Google SDK handles ad taps. Virtual-scroll integrations are experimental and unsupported.

Browsers and PWAs are unsupported. `NativeAdFeed.create()` rejects instead of leaving an empty ad slot.

## Create a feed

Create one manager for each visible feed screen after initializing AdMob and obtaining consent.

```ts
import { NativeAdFeed, NativeAdPluginEvents, NativeAdTemplate } from '@capacitor-community/admob';

const nativeAds = await NativeAdFeed.create({
  feedId: 'home-feed',
  template: NativeAdTemplate.Medium,
  isTesting: true,
  style: {
    backgroundColor: '#ffffff',
    cornerRadius: 12,
    headlineColor: '#111827',
    callToActionBackgroundColor: '#2563eb',
  },
});

const paidHandle = await nativeAds.addListener(NativeAdPluginEvents.AdPaid, (event) => {
  console.log(event.slotKey, event.valueMicros, event.currencyCode);
});
```

Use the framework-independent element in your feed markup. `slot-key` must identify the logical ad item, not its array index and not the recycled DOM node.

```html
<capacitor-admob-native feed-id="home-feed" slot-key="sponsored-after-article-42"></capacitor-admob-native>
```

The element reserves `320px` for `Medium` and `120px` for `Small` only when author CSS does not provide a height. Author `display: none` and explicit height rules are respected. `Small` slots must be at least `120×120px`; `Medium` slots must be at least `144×300px`. Smaller slots are not loaded. These are lower bounds, not a guarantee that every creative and font size will fit. On Android, `Medium` stays hidden if its measured media area is smaller than `120×120dp`; increase the slot size to accommodate text, device font scaling, and pixel rounding. Do not animate or dynamically measure the slot height.

`Small` has no video area. If the SDK returns a video ad for this template, the load fails with `NativeAdPluginEvents.FailedToLoad` (code `-1`); it is not displayed or automatically retried. Use `Medium` for ad units that serve video ads.

If a framework does not accept custom elements, attach an ordinary element instead:

```ts
nativeAds.attach('sponsored-after-article-42', element);

// Before the element is destroyed or reused for another logical item:
nativeAds.detach(element);
```

Destroy the manager with its screen:

```ts
await paidHandle.remove();
await nativeAds.destroy();
```

## Virtual-scroll integration experiments

The stable-key lifecycle is designed for later validation with Angular CDK virtual scroll, React Virtuoso, and Vue Virtual Scroller. These integrations are examples for experiments, not a support claim:

- Put the logical ad ID in `slot-key` (Angular binding, React prop/ref, or Vue `:slot-key`). Never use the rendered index.
- Keep the ad row at a fixed height and include that height in the virtual scroller's item-size calculation.
- When a library recycles a row, update the key or call `detach` before calling `attach` with the new key. The plugin hides the old generation before loading or showing the new one.
- Use a single vertical scroll root. Nested scroll containers, horizontal virtual lists, sticky/transformed ancestors, and animated row heights are not in the initial support profile.

For Angular, add `CUSTOM_ELEMENTS_SCHEMA` to the standalone component or NgModule that owns the feed, then bind attributes (not properties) inside the virtual row:

```html
<capacitor-admob-native feed-id="home-feed" [attr.slot-key]="item.stableAdKey"></capacitor-admob-native>
```

With React, `createElement` keeps custom dash-cased attributes type-safe without adding a framework dependency to the plugin:

```tsx
import { createElement } from 'react';

const NativeAdRow = ({ slotKey }: { slotKey: string }) =>
  createElement('capacitor-admob-native', {
    'feed-id': 'home-feed',
    'slot-key': slotKey,
  });
```

For Vue, mark the tag as a custom element in the Vue compiler and bind the stable key:

```ts
// vite.config.ts
vue({
  template: {
    compilerOptions: {
      isCustomElement: (tag) => tag === 'capacitor-admob-native',
    },
  },
});
```

```html
<capacitor-admob-native feed-id="home-feed" :slot-key="item.stableAdKey" />
```

Use a normal HTML `overflow: auto` container or Ionic `ion-content`; Android requires no scroll-specific option. Ads follow the slot and its clipping bounds, but can lag behind fast scrolling. New ads load after scrolling settles.

A feed keeps at most three native ads, including attached offscreen slots; additional visible slots wait for capacity. At most two feed managers may be active. Ads are not automatically refreshed, and failed loads are not silently retried. Call `reload(slotKey)` only at an explicit product-defined retry or refresh point. A detached slot keeps its loaded ad until the capacity is needed; call `release(slotKey)` to destroy it at once, for example after moving an element to a freshly loaded slot.

## Layout and overlay lifecycle

Call `invalidateLayout()` after application-driven layout changes that can move a slot without scrolling, such as expanding an accordion. Slot size changes and captured image-load events are detected automatically.

Native ads sit above WebView content and cannot infer that an Ionic modal, popover, menu, loading indicator, or route transition covers the slot. Hide the feed before presenting an overlay and resume it after dismissal:

```ts
await nativeAds.pause();
await modal.present();
await modal.onDidDismiss();
nativeAds.resume();
```

Call `destroy()` when leaving a screen. On iOS, replacing the main WebView document also releases the previous document’s native ad sessions. Create a new feed in the new document. Await `pause()` before presenting an overlay; it rejects if the native hide update fails. `resume()` waits for the viewport to settle before showing eligible placements again. `invalidateLayout()` likewise resolves only after the stale placement has been hidden.

## API

| Member                                         | Purpose                                                        |
| ---------------------------------------------- | -------------------------------------------------------------- |
| `NativeAdFeed.create(options)`                 | Starts a native feed session. Rejects outside iOS and Android. |
| `feedId`                                       | Normalized feed identifier used by the custom element.         |
| `addListener(event, listener)`                 | Adds a listener filtered to this feed session.                 |
| `attach(slotKey, element)` / `detach(element)` | Advanced lifecycle for an ordinary element.                    |
| `reload(slotKey)`                              | Explicitly removes and reloads one registered slot.            |
| `release(slotKey)`                             | Destroys a detached slot's ad and forgets the slot.            |
| `pause(): Promise<void>` / `resume(): void`    | Hides placements during Web overlays or inactive page states.  |
| `invalidateLayout(): Promise<void>`            | Hides and remeasures after an application-driven reflow.       |
| `destroy()`                                    | Removes listeners and all native resources for the session.    |

`NativeAdFeedOptions` contains `feedId`, `adId`, `template`, `style`, `isTesting`, `npa`, the optional iOS `scrollElement`, Android `androidScrollSnapshot`, and `visibleArea`. Set `isTesting: true` to use Google's platform test ad unit. For production ads, set your platform-specific native ad unit ID in `adId` and omit `isTesting` or set it to `false`. `adId` is required unless `isTesting` is `true`. `feedId` and every `slotKey` must be non-empty and stable; reuse the same feed IDs across WebView reloads so stale native sessions can be replaced safely.

## Rendering and policy boundary

The `Small` and `Medium` templates, attribution, AdChoices, media, and clickable asset registration are owned by the plugin. The public style API intentionally exposes a limited set of cross-platform tokens instead of arbitrary native layouts or HTML asset rendering. This keeps Google SDK impression and click handling inside the native SDK.

Style colors use CSS-style `#RRGGBB` or `#RRGGBBAA` values on both platforms. Dimensions use logical pixels; font sizes use points on iOS and `sp` on Android. Invalid colors fall back to the template defaults. Negative dimensions are clamped to zero; headline, body, and call-to-action fonts are clamped to `12–24`, `10–18`, and `12–18` respectively.

Follow Google's native ad policies and implementation guidance for [Android](https://developers.google.com/admob/android/native/advanced) and [iOS](https://developers.google.com/admob/ios/native/advanced).

## iOS scroll container

For a single Ionic scroll container, pass its actual scroll element when creating the feed:

```ts
const feed = await NativeAdFeed.create({
  feedId: 'articles',
  isTesting: true,
  scrollElement: await ionContent.getScrollElement(),
});
```

On iOS, specifying `scrollElement` enables native scroll tracking for that container, including drags that begin on the native ad. Google SDK views retain their native tap handling. Layout changes still require remeasurement; call `invalidateLayout()` after application-driven changes. Clipping inside the scroll container and at its visible bounds is retained. `pause()` and `destroy()` stop tracking. Other platforms ignore this option and retain JavaScript coordinate updates.

If the specified container cannot be identified unambiguously, the update fails and its ads stay hidden. Use one untransformed, unzoomed overflow scroll container; nested scrolling, document scrolling through this option, and virtual-scroll integrations are not supported.

## Android scroll snapshots

Drags that begin on a native ad are handed to the WebView through Engine's scroll host. Taps remain handled by the Google SDK.

Set `androidScrollSnapshot: true` to display a cached image in the web feed while
scrolling and restore the native ad when scrolling stops. The demo enables this
option by default on Android.

```ts
const feed = await NativeAdFeed.create({
  feedId: 'articles',
  adId: 'YOUR_ANDROID_NATIVE_AD_UNIT_ID',
  androidScrollSnapshot: true,
});
```

Use `isTesting: true` during development to request Google's test ads. For production,
provide your native ad unit ID in `adId` and omit `isTesting` or set it to `false`.
Snapshots are available in either mode. The option is supported only on Android.

WebView Native UI Engine manages snapshot capture and switching between the image
and native view. Each ad slot has its own projection. Images are refreshed when the
ad is reloaded or its layout changes; pausing, detaching, or destroying the feed
hides or removes the corresponding projections.

Video creatives and translucent backgrounds retain native tracking. If a snapshot
is unavailable, not ready, or exceeds the supported dimensions, the native view
continues tracking. Native SDK views handle ad interactions; snapshots do not
forward clicks or synthesize impressions.

## Keeping ads clear of app bars

Native ads are drawn above the WebView, so content that the page scrolls under,
such as a translucent header or a floating tab bar, does not cover them. Pass
`visibleArea` to clip every ad in the feed to the part of the viewport between
those bars. It is read on every placement update, in CSS pixels, and an ad with
no part inside it is hidden. It works with both JavaScript placement and iOS
`scrollElement` tracking. On Android, setting `visibleArea` disables scroll snapshots so the clip stays current.

```ts
const feed = await NativeAdFeed.create({
  feedId: 'home',
  adId: 'YOUR_NATIVE_AD_UNIT_ID',
  visibleArea: () => {
    const top = document.querySelector('ion-header')?.getBoundingClientRect().bottom ?? 0;
    // Only a bar along the bottom edge limits the area; side or top tab bars do not.
    const bar = document.querySelector('ion-tab-bar')?.getBoundingClientRect();
    const alongBottom = bar && bar.width > bar.height && bar.top > window.innerHeight / 2;
    const bottom = alongBottom ? bar.top : window.innerHeight;
    return { x: 0, y: top, width: window.innerWidth, height: Math.max(0, bottom - top) };
  },
});
```
