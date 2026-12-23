# YouTube ad-control engine plan — YoutubeCar v17 Personal

## 1. Scope and verified baseline

Target APK: `YoutubeCar-v17-Personal.apk`  
Package: `com.ltdat.ytcar`  
APK SHA-256: `170bf51a4d536f08aff81cb4ea89eb743f780541f89669df697ce88d13a02a8e`  
Android SDK: min 28, target 36, compile 37.

The APK is a native Android shell around a YouTube WebView. The relevant integration path is:

- `com.otonoj1301.ytcar.ui.PlayerScreen$BrowserClient.shouldInterceptRequest()`
- `com.otonoj1301.ytcar.mod.MediaButtonHelper.shouldInterceptAd()`
- `assets/player-bridge.js`, loaded by `PlayerScreen`

Current behavior observed in the decompiled APK:

1. Native request filtering checks URL strings for `doubleclick.net`, `googlesyndication.com`, `googleadservices.com` and `adservice.google.`, then returns an empty response.
2. The player bridge hides selected ad/promo DOM elements with CSS.
3. A 250 ms polling loop looks for YouTube's `.ad-showing` / `.ad-interrupting` classes, clicks possible skip buttons, mutes the video, tries to seek to the end, then unmutes and resumes playback.

The native host check is narrow and uses substring matching. It is not a complete YouTube in-stream ad engine. The player loop is also timing-sensitive and can interfere with audio/play state.

Decompilation results from the Carplay workflow:

- Apktool 3.0.3: exit code 0; manifest/resources/assets/Smali decoded.
- JADX 1.5.7: 3,199 Java files emitted; exit code 3 with 101 decompilation errors. Treat Java as a navigation aid and verify critical code against Smali and runtime behavior.
- The full output is published as the GitHub Actions artifact `YoutubeCar-v17-decompiled`.

## 2. Recommended architecture

Use a layered design. There is no single reliable drop-in library that can promise to remove every YouTube ad format from a WebView.

### Layer A — generic WebView request filtering

Evaluate **[Edsuns/AdblockAndroid](https://github.com/Edsuns/AdblockAndroid)** as the generic WebView filter. It is an Android/Kotlin/C++/JNI library based on Brave's ad-block code and documents EasyList/AdGuard-style filters, cosmetic rules and scriptlets.

Integrate it behind a small app-owned interface (for example `WebRequestFilter`) and call it from the existing `BrowserClient.shouldInterceptRequest()` path. Keep initialization and filter-list updates off the request thread; use an immutable/compiled rules snapshot for request decisions.

Guardrails:

- Parse the URL and match normalized hostnames, not arbitrary `String.contains()` fragments.
- Apply generic filters primarily to third-party ad/tracker resources.
- Do not block YouTube page/API/media infrastructure merely because a hostname is Google-owned.
- Explicitly protect the active player, video/audio media, captions, thumbnails, account/session endpoints and navigation required by playback.
- Never synthesize an empty response for an unknown or failed rule decision; fail open.
- Verify JNI ABIs, Android 9+ compatibility, filter-list update behavior and memory use before adopting it. The upstream repository identifies its license as LGPL-2.1; review attribution, notice and redistribution obligations for the final APK.

Do not use a VPN/DNS-only blocklist or blanket blocks for `youtube.com`, `youtubei.googleapis.com`, `ytimg.com` or `googlevideo.com` as the primary solution. Those broad rules can break search, player APIs, images or video delivery.

### Layer B — YouTube player adapter

Refactor the ad-specific code in `player-bridge.js` into a small state machine with explicit states such as `IDLE`, `AD_DETECTED`, `SKIP_AVAILABLE` and `RECOVERING`.

- Detect only explicit player ad state; do not classify ordinary content by URL alone.
- Prefer a genuine skip control only when it is visible and enabled.
- Do not force mute/unmute or call `play()` to recover from ad transitions.
- Attempt a seek only when the player is definitely in an ad state and the media duration/current-time values are valid and seekable.
- Debounce actions and cancel them as soon as the player leaves ad state.
- If the player state is unknown or the heuristic fails, leave playback unchanged.

This is best-effort UI/player adaptation, not a guarantee against all server-side or changing ad formats. Keep it behind a user setting/feature flag.

### Layer C — SponsorBlock (separate feature)

Use the public SponsorBlock API for community-submitted segments inside video content (sponsor reads, intros/outros, self-promotion, etc.). This is distinct from YouTube-inserted pre-roll and mid-roll ads.

The current Ytbcar proof-of-concept already implements a client in `tools/youtube-sponsorblock.js`:

- requests the `/api/skipSegments/:sha256HashPrefix` endpoint with a four-character SHA-256 prefix;
- verifies the returned full video ID locally;
- sends no cookies and uses `credentials: omit`;
- caches results and fails open when the API is unavailable;
- separates segment skipping from the player-ad detector.

Expose category selection and an enable/disable switch. Start with `sponsor`, `selfpromo`, `intro`, `outro` and `interaction`; make other categories configurable. Do not describe SponsorBlock as a YouTube ad blocker.

API references: [SponsorBlock API docs](https://github.com/ajayyy/SponsorBlock/wiki/API-Docs) and [K-anonymity design](https://github.com/ajayyy/SponsorBlock/wiki/K-Anonymity).

## 3. Why not use ReVanced or replace the player now?

ReVanced patches target the official YouTube Android application and its package/player internals. This target is `com.ltdat.ytcar`, with an embedded WebView and a custom JavaScript bridge; applying YouTube-app patches directly is not the right integration seam.

A larger alternative is replacing the embedded YouTube webpage player with an extraction-based playback stack such as [NewPipe](https://github.com/TeamNewPipe/NewPipe). That is a product-level rewrite, not a small ad-filter integration; it changes authentication, playback, navigation and maintenance behavior and introduces GPL-3.0 review obligations. Keep it as a separate future branch only if the WebView approach becomes untenable.

## 4. Delivery phases

| Phase | Work | Exit criteria |
|---|---|---|
| 0 — Baseline | Keep the decompiled APK, APK hash, manifest, Smali and player bridge as the reference snapshot. | CI artifact is reproducible; critical hooks are documented. |
| 1 — Safe request filter | Add an app-owned filter interface; evaluate AdblockAndroid; replace unsafe substring checks with exact host matching and allowlists. | Search, sign-in, thumbnails, audio/video, live streams and normal navigation still work. |
| 2 — Player adapter | Replace the current 250 ms click/mute/seek loop with a state machine and feature flag. | No forced audio changes; no stuck playback; ad-state transitions are logged in debug builds. |
| 3 — SponsorBlock | Integrate hash-prefix lookup, local video-ID verification, category settings and bounded cache. | Segments skip only in the correct video/time range; offline/API errors fail open. |
| 4 — Regression + release | Test on Android 9+ and representative head units; verify APK alignment/signature and install/update path. | No regressions in media controls, background playback, Car UI, login or video playback. |

## 5. Required test matrix

- Standard VOD, long-form, Shorts and live streams.
- Pre-roll, skippable and non-skippable ad states where test content exposes them.
- SponsorBlock segment present / absent / API unavailable / malformed response.
- Search, recommendations, channel pages, sign-in, captions, thumbnails and playlist navigation.
- Background playback, media buttons, steering-wheel controls, seek, pause/resume and app relaunch.
- Low-memory device and slow network; ensure filter updates never block the WebView request callback.
- Verify normal video and audio delivery is never matched by a generic ad rule.

## 6. Existing proof of concept and signing warning

The same source APK SHA-256 was decoded and patched in the sibling `Ytbcar` repository. Its `Build YoutubeCar Personal - Fermata Skip + SponsorBlock` workflow completed successfully and reported:

- Apktool rebuild and APK ZIP integrity checks passed.
- Embedded JavaScript syntax check passed.
- The legacy Google-domain interceptor was disabled in the rebuilt Smali.
- Fermata-style player seeking and the SponsorBlock client were included.
- APK signature verification passed.

That output is a **candidate build**, not a verified playback release. The workflow used a newly generated one-time signing key because no persistent release key was configured. Its signing certificate does not match an existing installed copy; it cannot update the current installation in place. Do not uninstall the working app just to try this candidate. Configure the same original signing key in GitHub Actions secrets before producing an in-place update.

Build run: https://github.com/noisyboy96qn-a11y/Ytbcar/actions/runs/51367491992  
Decompile run for the Personal APK: https://github.com/noisyboy96qn-a11y/Ytbcar/actions/runs/51350174906

## 7. Decision

For this APK, proceed with **AdblockAndroid (generic WebView filtering) + a conservative YouTube player adapter + SponsorBlock (in-video segments)** as separate, independently switchable layers. Do not promise 100% YouTube ad removal. Do not merge the existing proof-of-concept APK into the release channel until playback regression testing and signing-key continuity are verified.
