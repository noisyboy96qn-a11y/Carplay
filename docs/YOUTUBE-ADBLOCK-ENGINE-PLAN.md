# Add-only ad-filter integration plan — YoutubeCar v17 Personal

## Non-regression rule

This plan adds an optional filter layer only. It must not replace, disable, refactor or rewrite any existing app behavior.

Protected unchanged components:
- Existing `BrowserClient` behavior and its current request handler.
- Existing `MediaButtonHelper.shouldInterceptAd()` rules.
- `assets/player-bridge.js`, including its current ad UI behavior.
- WebView settings, navigation, sign-in, search, playlists and video playback.
- Audio/background playback, media buttons, steering-wheel controls and notifications.
- Existing layouts, settings screens and user preferences.

The original APK remains the baseline and is never overwritten. All work is done on a feature branch and published as a separate candidate artifact.

## Verified baseline

- APK: `YoutubeCar-v17-Personal.apk`
- Package: `com.ltdat.ytcar`
- min SDK 28; target SDK 36; compile SDK 37.
- WebView request path: `PlayerScreen$BrowserClient.shouldInterceptRequest()` → `MediaButtonHelper.shouldInterceptAd()`.
- Existing page logic: `assets/player-bridge.js`.
- The decoded APK contains three DEX files and Kotlin runtime classes, but no bundled `lib/<abi>/*.so` native libraries.
- Apktool successfully decoded manifest/resources/Smali. JADX emitted 3,199 Java files with 101 internal decompilation errors; verify critical methods against Smali.

## Recommended engine and integration seam

Primary candidate: **AdblockAndroid** — an Android WebView ad-filter library supporting EasyList/AdGuard-style rules and using Kotlin, C++, JNI. Upstream documents request filtering through `AdFilter.shouldIntercept(...)` and optional cosmetic/scriptlet injection through `performScript(...)`. License: LGPL-2.1. Review notices and redistribution obligations before release.

Repository: https://github.com/Edsuns/AdblockAndroid

Use it as a second-stage fallback only:

1. Run the app's existing request-interception logic exactly as it runs today.
2. If the existing logic returns a response, return that exact response. Do not reinterpret or override it.
3. Only when the existing logic has no decision (`null`), pass the request to the new AdblockAndroid adapter.
4. If the new engine has no matching rule or throws an error, return `null` so WebView continues loading normally.
5. Do not replace the current `WebViewClient`; add one small call at the existing callback's fallback point.
6. For the first release, enable network filtering only. Do not call `performScript` and do not change the current player JavaScript. Consider cosmetic rules separately after playback regression tests.

The adapter must use exact normalized host matching and a conservative allowlist. Never block broad YouTube, Google or video-delivery hostnames. Fail open on uncertainty. Filter initialization/list updates must happen outside the WebView request callback; request decisions must use an already initialized rules snapshot.

### Packaging note for this APK

The repository currently provides a prebuilt APK and patch workflows, not the full original Android Gradle source project. The decompiled APK has no bundled native JNI libraries. AdblockAndroid is therefore not a safe one-line APK patch: its compiled classes, native ABI libraries and required dependencies must be packaged together and verified. Build a small helper/library module with a pinned version, then merge/package it in a controlled build step. If the native packaging or ABI checks are not clean, stop rather than silently falling back to an improvised blocker.

## What is deliberately out of scope for the first pass

- Do not change or replace `player-bridge.js`.
- Do not disable the current Google-domain filter.
- Do not alter skip-button, mute, seek or playback recovery behavior.
- Do not add SponsorBlock in the same change. SponsorBlock is a separate optional feature for community-marked segments inside video content, not a general YouTube ad-network blocker.
- Do not add VPN, DNS or broad domain blocking.
- Do not change user settings, permissions, package ID or signing identity.

SponsorBlock can be a later, isolated feature using its public hash-prefix API. It must be clearly labeled as sponsor-segment skipping, not YouTube ad blocking. API: https://github.com/ajayyy/SponsorBlock/wiki/API-Docs

## Fast implementation workflow

1. Create `feature/additive-adfilter`; keep the original APK SHA-256 as the immutable baseline.
2. Add the pinned AdblockAndroid package and native ABI files in a new adapter/module. Do not edit existing ad logic.
3. Add only the fallback call in `BrowserClient.shouldInterceptRequest()`: existing handler first, new filter second, WebView default last.
4. Start with network rules only, conservative allowlist and fail-open behavior. Keep the original page bridge byte-for-byte identical.
5. Build a separate candidate APK and verify ZIP integrity, manifest, DEX count, JNI library ABIs and APK signature.
6. Run regression tests: launch/navigation, search, login, playlists, thumbnails, VOD, Shorts, live, captions, background audio, media keys, steering controls and relaunch.
7. Compare the candidate against the original. If any protected behavior changes or a core YouTube request is blocked, disable the new engine and reject the candidate.
8. Release only after signing with the same original keystore. Never use a one-time generated key for an in-place update.

## Acceptance criteria

- Existing ad filter and player bridge remain unchanged.
- No existing app feature is removed, renamed or repurposed.
- Only requests positively matched by the additional filter are blocked.
- Unknown/error cases fail open.
- Playback and all protected controls pass regression tests.
- APK signature remains compatible with the currently installed app.

## Honest limitation

A WebView request filter can block matching network resources, trackers and third-party ad assets. It cannot guarantee removal of every YouTube server-delivered in-stream ad. The existing player behavior remains in place and is not claimed to be improved by this first additive layer.
