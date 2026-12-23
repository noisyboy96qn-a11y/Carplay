# One-click additive ad-filter module

This folder contains only the integration bridge and deterministic patcher.

## What the workflow changes

- Adds YTCarAdblockApplication as an additive initializer because the source APK has no custom Application class.
- Adds one fallback call after the existing MediaButtonHelper.shouldInterceptAd() returns null.
- Adds a separate DEX containing the pinned Brave adblock-rust wrapper and this bridge.
- Adds native libadblock_ffi.so files for armeabi-v7a, arm64-v8a, x86 and x86_64.
- Downloads EasyList and EasyPrivacy at runtime, caches them for seven days and fails open if loading fails.

## What it deliberately does not change

- assets/player-bridge.js
- MediaButtonHelper.shouldInterceptAd()
- Existing WebView settings, navigation, media controls and playback logic
- Existing permissions, screens, preferences or package ID

The target APK SHA-256 is pinned in the workflow. The output is a separate candidate artifact and never overwrites the repository source APK.

## Run once

Open GitHub Actions → One-click additive YouTube ad filter → Run workflow. The workflow performs decompilation, native engine build, bridge compilation, minimal patch, APK rebuild, regression checks and optional signing.

For an update-installable APK, configure all four YTCAR signing secrets with the keystore that signed the source APK. The workflow compares certificate SHA-256 fingerprints and refuses to publish a signed candidate with a different certificate.

The request filter only blocks positively matched third-party network resources of selected types. Main-frame navigation, media/font requests and YouTube media/API hostnames are excluded. This does not guarantee removal of YouTube server-delivered in-stream ads.
