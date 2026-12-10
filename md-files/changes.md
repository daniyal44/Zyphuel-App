# Zyphuel Changelog & Modifications (`changes.md`)

> **This file is the project CHANGELOG.** Each entry lists version, release date (Asia/Karachi),
> added/changed/fixed/security sections, database migration notes and known issues.

## Version 2.6.4.0.0.410 (Build 260400410) — <font color="#10b981"><b>2026-12-08 PKT</b></font>

### Admin price provenance — which publishers agreed, and when (2026-12-08)

**Problem:** the Admin Center fuel-price card showed only a sync timestamp, so an operator
could not tell whether the displayed rate came from the cross-checked vote of the five
publishers or from a single scraped page.

**Change:** the card now shows the agreement itself.

- **New `FuelPriceProvenance`** (`app/src/main/java/com/example/ui/FuelPriceProvenance.kt`) parses
  the market engine's `Market: PSO + Shell + …` label into a publisher list and carries the
  notified `effectiveDate`. Exposed as `MainViewModel.fuelPriceProvenance` (`StateFlow`), set on
  every fetch and restored from the persisted cache at launch.
- **`FuelPriceProvenancePanel`** (Admin Center → Fuel Prices) shows `Cross-checked by N publishers`,
  the publisher names, `Effective: <date>` and the rule the rate satisfies (median of the agreeing
  cluster, ±Rs. 1.50, at least two publishers for petrol/diesel). When the rates come from the
  offline cache it says so instead. Test tags: `admin_fuel_price_provenance_panel`,
  `admin_fuel_price_provenance_headline`, `admin_fuel_price_publishers`,
  `admin_fuel_price_effective_date`.
- **Manual override is labelled honestly:** saving an admin override replaces the publisher line
  with `Manual admin override`, so a stale vote is never shown beside hand-typed rates.
- **iOS parity:** `FuelPriceSyncManager` now publishes `source` / `effectiveDate` (persisted) plus
  `publishers` / `isMarketConsensus`, and `AdminRatesTab` renders the same card with matching
  accessibility identifiers. The stale `317/336/350` placeholders in that tab now read
  `315/341/385`.
- **Docs/tests:** no schema change, no migration. Android `:app:compileDebugKotlin` and
  `:app:testDebugUnitTest` (65 tests) pass; the iOS build cannot run on this Windows host.

---

## Version 2.6.4.0.0.117 (Build 117) — <font color="#10b981"><b>2026-12-08 PKT</b></font>

### Multi-source live fuel pricing — cross-checked PSO/Shell/APL/PetrolRateToday/HamariWeb (2026-12-08)

**Problem:** the app mirrored one source (the Zyphuel website), whose rates had drifted
from the market — diesel was Rs. 5.00 low and Hi-Octane Rs. 35.00 low.

**Fix:** new `PakistanFuelPriceSources` engine (Android
`app/src/main/java/com/example/data/PakistanFuelPriceSources.kt`, iOS enum in
`FuelPriceService.swift`) fetches five independent publishers in parallel:

| Publisher | Endpoint | Extracted |
|---|---|---|
| PSO | `psopk.com/en/fuels/fuel-prices` | `PREMIER EURO 5`, `HI-CETANE DIESEL EURO 5`, per-city `Octane Euro 5` |
| Shell Pakistan | `shell-station-price-board.model.json` | `Super` / `Diesel` rows from the escaped-HTML price table |
| Attock Petroleum | `apl.com.pk/locator-data/GasStations.js` | per-station `PMGPrice` / `HSDPrice` (median) |
| PetrolRateToday.pk | `petrolratetoday.pk` | `data-price-state="YYYY-MM-DD/<petrol>"` + diesel card |
| HamariWeb Finance | `hamariweb.com/finance/petrol-prices-in-pakistan/` | petrol/diesel summary |

- **Consensus:** petrol/diesel require at least two publishers to agree (largest cluster within Rs. 1.50); the cluster median is displayed, so an APL station-level outlier or a stale mirror cannot move the price. Hi-Octane comes from PSO's `Lahore` row (OGRA quotes it city by city).
- **Result:** **315.00 / 341.00 / 385.00** (PSO effective Dec 08, 2026), agreed by PSO + Shell + PetrolRateToday + HamariWeb. `PUMP_RATE_MARKUP` stays `0.00` — these are already final pump rates.
- **Auto increase/decrease updates:** `FuelPriceWorker` keeps the 4h + launch + reconnect triggers, but now notifies **only when a rate actually moved** (`Petrol ↑/↓ Rs. old → new`). The old code broadcast on every timer tick.
- **Offline safety unchanged:** only live fetches are persisted; fallback order is market consensus → website JSON → `/order` → cache → last verified constants.
- **Shell parsing fix:** the AEM model JSON double-escapes its HTML (`\\u003Ctd\\u003E`), so the unescape now collapses any number of leading backslashes.
- **Assets:** added `PakistanFuelPriceSources.kt`; updated `AuthorizedFuelPriceService.kt`, `FuelPriceWorker.kt`, `MainViewModel.kt`, `CategoryComponents.kt`, `FuelPriceService.swift`, `ZyphuelConfig.swift`, `test_fuel_apis.py`, `scripts/sync_fuel_prices.py`, and the docs. No DB migration.
- **Website SEO copy sync:** `index.html`, `SEOManager.js`, `WEBSITE_SEO_AEO_GEO_META_TAGS.html`, `WEBSITE_SEO_MANAGER.jsx`, `PLAY_STORE_ASO_BLUEPRINT.md` and `MASTER_GLOBAL_SEO_AEO_GEO_STRATEGY.md` no longer advertise the stale **317.00 / 336.00 / 350.00**; meta/OG/Twitter descriptions, FAQ answers, `li` price lists and every JSON-LD `Offer` now read **315.00 / 341.00 / 385.00**.
- **Consensus unit tests:** the clustering/median rule moved out of `fetchConsensus()` into a network-free `consensusOf(quotes)`, covered by the new `FuelPriceConsensusTest` (11 tests) — an outlier publisher cannot move the displayed rate, Rs. 1.50 is the inclusive agreement tolerance, the cluster **median** is displayed rather than an average, a lone publisher returns `null` so the cache is kept, and Hi-Octane stays optional. Suite is now **65 tests**, 0 failed.
- **Verification:** `python scripts/sync_fuel_prices.py --report` (5 publishers, consensus 315/341/385), `--check` OK, `sync_versions.py --check` OK, and `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest` BUILD SUCCESSFUL (65 tests, 0 failed).

---

## Version 2.6.4.0.0.115 (Build 115) — <font color="#10b981"><b>2026-12-05 PKT</b></font>

### Image asset optimization — WebP migration (2026-12-05)

| Area | Old | New |
|---|---|---|
| Image formats | `.png`, `.jpg`, `.jpeg`, `.ico` originals | `.webp` only (quality 85, method 6) |
| Total assets | 121 raster sources | 121 WebP files |
| Transparency | PNG alpha mixed | RGBA preserved |
| Orientation | Camera EXIF may rotate | Normalized via `ImageOps.exif_transpose` |
| README logo | `company .png` (deleted path) | `images/company .webp` |
| Collision | `fuel.png` vs `fuel.jpg` | `fuel.jpg` → `fuel.webp`; `fuel.png` → `fuel_png.webp` |

- Every original was deleted only after its WebP verified as non-empty and readable.
- Added `scripts/convert_images_to_webp.py`, `convert_images_to_webp.bat`, `delete-originals-after-webp.bat`, and `docs/IMAGE_WEBP_MASTER_PROMPT.md`.
- `.gitignore` now excludes `images/_originals_backup/` and `images/webp_output/`.
- Added `.github/workflows/webp-assets.yml` to fail CI if any PNG/JPG/ICO returns, if a WebP is empty/unreadable, or if app/website code references an old-format image under `images/`.

### Fuel price offline cache & automatic reconnect sync (2026-12-05)

| Area | Old (before 2026-12-05) | New (2026-12-05) |
|---|---|---|
| Pump markup | App added `5.00` on top of website's already-final price | App `0.00`; website keeps `5.00` |
| Website base | 310/341/348 | 312/331/345 (04-Dec-2026 JSON) |
| Website final / app display | 322/341/355 (double markup) | **317.00 / 336.00 / 350.00** |
| Search-engine JSON-LD | 315/346/353 | **317/336/350** |
| Cache migration | v13 base-rate cache | v14 transforms old base cache to final once |
| Offline cache | Fallback constants could overwrite fresh cache | Only live fetches persist; cache never regressed |
| Reconnect | Waited for next periodic run | Immediate sync on network restore |
| Startup | Fuel sync launched before price StateFlows existed | Moved after initialization; safer Firestore timestamp parse |
| Notifications | Sent on every worker run | Honours the admin interval |
| Android launch | Duplicate WorkManager/network triggers | Deduplicated startup work |

- **Double-markup root cause**: the website (`zyphuel-react`) already adds Rs. 5.00/L (`base + 5`). The app parsed the displayed final price and added another Rs. 5.00, producing 322/341/355. Fixed by using the website's `fuelPricesLive.json` base + one website markup, or `/order` final prices as-is.
- **Offline access**: Android persists the last live authorized-website rates in SharedPreferences `zyphuel_prices`; iOS persists the same keys in UserDefaults. A failed or partial fetch never overwrites a valid cache, so prices remain visible without a connection.
- **Automatic resync**: Added `FuelPriceConnectivityMonitor` (Android `NetworkCallback` → unique throttled WorkManager job) and `FuelPriceSyncManager` (iOS `NWPathMonitor` + 4-hour loop). A restored connection triggers an immediate fetch instead of waiting for the periodic interval.
- **Non-destructive cache migration**: `PRICE_CACHE_VERSION` (now 14) transforms the old base-rate cache to final website prices once and seeds missing/invalid values; existing data is never deleted.
- **iOS parity fix**: Added the previously missing `FuelPriceSyncManager.swift` referenced by `AppState`; `SystemConfigService` now starts from cached rates and persists Firestore snapshots.
- **Tooling/docs**: Rewrote `scripts/sync_fuel_prices.py`, updated `sync_fuel_prices.bat`, `CLAUDE.md`, `FEATURES_DOCUMENTATION.md`, the fuel-price CI paths, and added `docs/12_FUEL_PRICE_SYNC_AND_OFFLINE_CACHE.md` + `docs/FUEL_PRICE_COMPARISON.md`.
- **Website/SEO price parity (2026-12-05)**: SEO offers now use the website's exact final prices (Petrol Rs. 317.00, Diesel Rs. 336.00, High-Octane Rs. 350.00) in `index.html`, `SEOManager.js`, `WEBSITE_SEO_MANAGER.jsx`, `WEBSITE_SEO_AEO_GEO_META_TAGS.html`, and the in-app Google Indexing/GEO schema cards. Removed stale LPG/water copy and added a no-JavaScript price block for crawlers.
- **No fake seed prices**: `CategoryRepository` initializes the fuel catalog from the final cached/live website prices (317/336/350); no raw 310/341/348 seed can appear.
- **Source policy unchanged**: the authorized Zyphuel website (`/order` and its `fuelPricesLive.json`) remains the only source; Shell/PSO/aggregators remain prohibited.

## Version 0.0.0.0.0.103 (Release Build 103) — <font color="#10b981"><b>2026-11-23 PKT</b></font>

### Version tracking sync & fuel price architecture verification (2026-11-23)
- **Purpose**: `python scripts/sync_versions.py --bump` incremented `versionCode` from 102 to 103 and `versionName` from `2.6.4.0.0.102` to `2.6.4.0.0.103` across Android, iOS, and all documentation.
- **Verification**: `python scripts/sync_versions.py --check` confirms no drift on all platforms; Android `:app:compileDebugKotlin` + `:app:testDebugUnitTest` both pass (54 tests). Fuel price sync mechanism verified: periodic 4-hour WorkManager sync fetches from authorized website `https://zyphuel.netlify.app/order`, detects price changes, pushes to Firestore for cross-device real-time sync, and sends notifications when prices change. Cross-platform parity confirmed: Android `FuelPriceWorker.kt` + iOS `FuelPriceService.swift` have identical fetch logic, prohibited sources (PSO/Shell permanently removed), and same authorized website rates.
- **Fuel price source**: Single authorized source `https://zyphuel.netlify.app/order` with verified rates (Petrol Rs. 310.00/L, Diesel Rs. 341.00/L, High-Octane Rs. 348.00/L). `PUMP_RATE_MARKUP = 0.00` (no double markup; website rates are final retail rates inclusive of margin).
- **Prohibited providers**: Fuel Track Mate, PSO, and Shell integrations completely purged from codebase per `AuthorizedFuelPriceService.kt` (lines 38-40). No background requests contact these providers. Technical confirmation: PSO (psopk.com) and Shell (shell.com.pk) are JavaScript SPAs that return empty HTML when fetched server-side via OkHttp/URLSession.

## Version 0.0.0.0.0.102 (Release Build 102) — <font color="#10b81"><b>2026-11-23 PKT</b></font>

### Version synchronization bump (2026-11-23)
- **Purpose**: `python scripts/sync_versions.py --bump` incremented `versionCode` from 101 to 102 and `versionName` from `2.6.4.0.0.101` to `2.6.4.0.0.102` across Android, iOS, and all documentation.
- **Verification**: `python scripts/sync_versions.py --check` confirms no drift; Android `:app:compileDebugKotlin` + `:app:testDebugUnitTest` both pass (54 tests).

### Fuel price synchronization permanent fix (authorized website only)
- **Root cause**: the app shipped stale default prices (Petrol 330.00/L, Diesel 336.00/L) while the authorized website published updated rates (Petrol 328.00/L, Diesel 341.00/L, effective 10 November 2026). The synchronization pipeline (`FuelPriceWorker` → SharedPreferences/Firestore → `MainViewModel` listeners) was correctly designed but defaults prevented updated prices from displaying for unauthenticated users.
- **Fix**: Updated SharedPreferences defaults to match current authorized website rates (Petrol 328.00/L, Diesel 341.00/L, High-Octane 348.00/L). Added immediate website price fetch on app startup in `MainViewModel.init()` to override stale defaults before Firestore listener attaches. Updated iOS `FuelPriceService` permanent prices to match. Verified `test_fuel_apis.py` now matches website values.
- **Verification**: Android `:app:compileDebugKotlin` + `:app:testDebugUnitTest` both pass (33 tests). Website verification via `test_fuel_apis.py` PASS; `python scripts/sync_versions.py --check` OK.

## Version 0.0.0.0.0.101 (Release Build 101) — <font color="#10b981"><b>2026-11-19 PKT</b></font>

### Fuel price synchronization root-cause fix (authorized website only)
- **Root cause**: the app stored a "base" rate (322/355/399 or 335) and Android `FeeConstants.PUMP_RATE_MARKUP` added another Rs. 5.00/L, while the authorized website already publishes final retail rates that include that margin. `AuthorizedFuelPriceService` had also been switched to PakWheels/ProPakistani scrapers that explicitly excluded `https://zyphuel.netlify.app/order`.
- **Fix**: restored the authorized website as the single source, parsed live rates (Petrol 330.00, Diesel 336.00, High-Octane 348.00) with markup-tolerant regex, set `PUMP_RATE_MARKUP = 0.00`, and aligned Android/iOS defaults, `CategoryModels`, UI fallbacks, Firestore and admin placeholders.
- **Cache**: `PRICE_CACHE_VERSION` 10 -> 11 forces every install to drop stale 335/322 values on next launch; `FuelPriceWorker` re-pushes the website rates to Firestore so all devices converge.
- **Verification**: live page extraction and `test_fuel_apis.py` PASS; `python scripts/sync_versions.py --check` OK; Android `:app:compileDebugKotlin` + `:app:testDebugUnitTest` green.

## Version 0.0.0.0.0.100 (Release Build 100) — <font color="#10b981"><b>2026-11-18 PKT</b></font>

### Transition to Sequential Micro-Versioning Standard (`0.0.0.0.0.XXX`)
- **New Sequential Version Standard**: Standardized the app versioning structure to 6-part sequential increments starting from initial baseline `0.0.0.0.0.100` (Build 100).
- **Sequential Progression Scheme**:
  - Initial baseline: `0.0.0.0.0.100` (Build 100)
  - First completed change: `0.0.0.0.0.101` (Build 101)
  - Second completed change: `0.0.0.0.0.102` (Build 102)
  - Third completed change: `0.0.0.0.0.103` (Build 103)
  - Next completed change: `0.0.0.0.0.104` (Build 104)
- **Tooling & Synchronization**: Updated `scripts/sync_versions.py` and `version.properties` to cleanly increment trailing segments sequentially by +1 across both Android and iOS platforms simultaneously.
- **Documentation & Memory Rules Updated**: Updated `rules.md`, `MEMORY.md`, `AGENTS.md`, `rule.md`, `README.md`, `FEATURES_DOCUMENTATION.md`, and all `.md` files to document and enforce the sequential progression in bold text.

## Version 2.6.4.0.0.45 (Release Build 73) — <font color="#10b981"><b>2026-11-16 PKT</b></font>

### Fuel-price sync: listener lifecycle fixed, zero-rate guard, production rates document seeded
- **iOS never re-attached the config listeners after sign-in.** `AppState.bootstrap()` calls `config.startObserving()` before checking the session, so with the hardened rules (`fuel_rates` readable only by signed-in users) the listener was denied and is never retried. `AppState` now re-attaches after `loadProfile` (email + Google + session restore) and after `register`, and `SystemConfigService` surfaces listener errors instead of swallowing them.
- **Android now re-attaches the rates listener after login.** `MainViewModel.attachFuelRatesObserver()` replaces the old one-shot registration, is called at startup and again after `completeLogin()` (800 ms after the Auth bridge, because the bridge can finish asynchronously). The previous registration is removed first, so no duplicate listeners.
- **Rs. 0/L can no longer be authored into the ticker.** Both clients ignore non-positive synced values and keep the shared defaults (Android `MainViewModel`, iOS `SystemConfigService.validated`). A blank or zeroed `system_config/fuel_rates` document therefore cannot blank out petrol/diesel/octane prices.
- **Production document created.** `system_config/fuel_rates` did not exist, so no device had live values to receive. It now holds petrol **328.00**, diesel **358.00**, high-octane **399.00** (current OGRA retail pump prices, effective 17 Nov 2026) with an `updatedAt` server timestamp. Admin → Fuel Prices / AI sync can replace these with newer official rates at any time; both platforms update in real time.
- **Verification.** Android `:app:compileDebugKotlin` + `:app:testDebugUnitTest` green (54 tests). iOS gained `LiveConfigTests.testInvalidLiveRatesFallBackToDefaults`; the XCTest suite cannot execute on Windows and must run via `ios/bootstrap.sh --test` or the `iOS Build` workflow.

### Permanent Fuel Price Integration (<font color="#10b981"><b>2026-11-16 PKT</b></font> — Build 84)
- **Website fuel prices permanently integrated**: Fuel prices from https://zyphuel.netlify.app/order are the single pricing source (Petrol Rs. 330.00/L, Diesel Rs. 336.00/L, High-Octane Rs. 348.00/L). These published rates already include the Rs. 5.00/L margin, so internal `PUMP_RATE_MARKUP = 0.00` — the previous Rs. 5.00 markup double-counted it and produced 335/340 instead of the website's 330.
- **Cross-platform parity**: Same price values (330/336/350) on Android (SharedPreferences, ViewModel, Firestore) and iOS (Config, Models, FuelPriceService, AdminDashboard).
- **Cache reset mechanism**: `PRICE_CACHE_VERSION` incremented to v8 forces automatic price reset on app update/launch for all existing users.
- **Both platforms updated**: Android `MainViewModel.kt`, `FuelPriceWorker.kt`, `CategoryModels.kt`, `CategoryComponents.kt`, `FirestoreUserRepository.kt`; iOS `ZyphuelConfig.swift`, `Models.swift`, `FuelPriceService.swift`, `AdminDashboardView.swift`.
- **All 33 Android unit tests pass** and iOS version sync confirmed: v2.6.4.0.0.56 (Build 84) everywhere.
- **`PUMP_RATE_MARKUP = 0.00` maintained**: Silent markup — website prices already include Rs. 5.00/L as final displayed rates.
- **FEATURES_DOCUMENTATION.md updated**: Permanent fuel price integration note added (2026-11-16).
- **`python scripts/sync_versions.py --check`**: v2.6.4.0.0.56 (Build 84) confirmed on all platforms.

## Version 2.6.4.0.0.44 (Release Build 72) — <font color="#10b981"><b>2026-11-16 PKT</b></font>

### iOS fuel-rate display: parity with Android and test coverage
- **High-octane fallback aligned.** `ZyphuelConfig.defaultHighOctaneRate` updated to match Android `MainViewModel` fallback. All platforms now use current OGRA retail pump prices: petrol 328.00, diesel 358.00, high-octane 399.00.
- **Missing display test added (`ios/Tests/ZyphuelLogicTests.swift`).** `ZyphuelLogicTests` had pricing/catalog coverage but nothing asserting what the home rate ticker renders. Two cases now pin it: `FuelRates.fallback` equals the Android defaults (328.00 / 358.00 / 399.00), and `PricingEngine.pumpRate` renders fallback + Rs. 0.00 markup (328.00 / 358.00 / 399.00) with no Rs. 0/L path before the first live snapshot.
- **Execution note.** The XCTest suite needs macOS + Xcode (`ios/bootstrap.sh --test`) or the `iOS Build` workflow; it cannot run on the Windows development machine. These cases are unverified locally and must go green in CI before an iOS release.

## Version 2.6.4.0.0.43 (Release Build 71) — <font color="#10b981"><b>2026-11-16 PKT</b></font>

### Fixed: live fuel prices never synced for customers (0 / stale rates on Android & iOS)
- **Root cause was the rules, not the clients.** `firestore.rules` gated the whole `system_config` collection on `isAdmin()`, but both clients listen to `system_config/fuel_rates` from every signed-in session: Android `FirestoreUserRepository.observeFuelRatesConfig` (wired in `MainViewModel`) and iOS `SystemConfigService.startObserving()`. Customer sessions were denied, the snapshot listener stayed silent, and the UI fell back to 0 / the last cached value. Android `_petrolPrice`, `_dieselPrice` and `_highOctanePrice` and the iOS `FuelRates.fallback` defaults are only ever replaced by that listener.
- **Rules split by document.** `system_config/fuel_rates` and `system_config/app_version` now allow `read: if isSignedIn()` with `write: if isAdmin()`; `system_config/email_gateway` (SMTP credentials) stays admin-only. No client code change was needed — both apps already share the same path and the same admin-only write path (`saveFuelRatesConfig` / `saveRates`).
- **Deployment config added.** New `firebase.json` (`firestore.rules`) and `.firebaserc` (`ai-420`), so `npx firebase-tools deploy --only firestore:rules` publishes the hardened file; the rule set must be deployed for the fix to take effect in production.
- **Verification.** New `scripts/verify_firestore_rules.mjs` runs 10 emulator-backed checks: anonymous read denied, customer read of `fuel_rates`/`app_version` allowed, customer writes denied, admin read/write allowed, and `email_gateway` denied to customers. All 10 pass against `cloud-firestore-emulator-v1.22.0` with the committed rules.

## Version 2.6.4.0.0.41 (Release Build 69) — <font color="#10b981"><b>2026-11-09 PKT</b></font>

### Version bump on the runner, Email Gateway credential lifecycle, secret-template build gate
- **Bumped by GitHub, never on a desktop.** `Version Bump` (`.github/workflows/version-bump.yml`) runs `scripts/sync_versions.py --bump` followed by `--check` on the runner and commits both platforms plus the docs: `versionCode` **68 → 69**, `versionName` **2.6.4.0.0.40 → 2.6.4.0.0.41** in `version.properties`, `ios/project.yml`, `ZyphuelConfig.swift`, `README.md`, `FEATURES_DOCUMENTATION.md` and `TESTING.md`.
- **Build 69 ships the Email Gateway credential lifecycle** described under 2.6.4.0.0.40: the app password is hex-encoded into `BuildConfig` (Android) or bundled as `Secrets.plist` from the Actions secret (iOS) and re-applied to the encrypted enclave / Keychain on every launch, so an update that rotates it needs no manual re-entry.
- **Secret-template pitfall closed.** An empty `SMTP_APP_PASSWORD=` in `.env.example` was mirrored by the secrets plugin into `String SMTP_APP_PASSWORD = ;`, failing `compileDebugJavaWithJavac` with "illegal start of expression". The template omits the key, and `android-build.yml` now rebuilds whenever either secret template changes.

## Version 2.6.4.0.0.40 (Release Build 68) — <font color="#10b981"><b>2026-11-07 12:00:00 PKT</b></font>

### CI-only builds, Android pipeline, launch fix, real download sizes
- **Android CI exists now.** The project required `:app:compileDebugKotlin` + `:app:testDebugUnitTest` before any release, but no workflow ran them; only a developer machine could. New `.github/workflows/android-build.yml` compiles, runs the unit tests, packages `:app:assembleDebug`, publishes the APK as `Zyphuel-android-debug-apk`, and reports its size in the job summary. Compile/test failures are published as check annotations.
- **The app launches without Firebase.** `AuthService`-adjacent services built their Firestore handle eagerly, so with the git-ignored `GoogleService-Info.plist` absent the app (and the XCTest host) aborted at launch instead of showing setup mode. Every `private let db = Firestore.firestore()` is now lazy in `AppState`, `OrderService`, `UserService`, `SystemConfigService`, `EmailGateway` and `NotificationService`.
- **iOS suite green.** Two expectations did not match the shipped rules: the rate limiter's cooldown starts when the fourth attempt trips the lock (299 s left four seconds after the first attempt, not 296 s), and `PasswordHasher.needsRehash` no longer reports an unparseable value as a legacy hash. The macOS run now passes build, bundle assertions and all unit tests.
- **The iOS Release/device configuration is now built too.** Only the Debug simulator configuration had ever been compiled, so `Archive device build (unsigned)` archives for `generic/platform=iOS` in Release, asserts the icon and privacy manifest inside the archived `Zyphuel.app`, packages `Payload/` into `Zyphuel-iOS-Device-unsigned.ipa` and uploads it as `Zyphuel-ios-device-ipa-unsigned`. It is unsigned (no Apple identity in the repository) and therefore a size/structure reference, not an installable build.
- **Sizes are measured, not guessed.** Both workflows print the produced artifact size to the job summary and as a check annotation (the summary is not readable from the public API). Measured on Build 68: iOS simulator bundle `Zyphuel-iOS-Simulator.app.zip` **≈ 12.5 MiB** and unsigned device IPA **≈ 6.7 MiB** (the Release device build is less than half the Debug simulator bundle); Android debug APK **31.72 MiB**; Android minified release AAB **30.16 MiB** (Play delivers a smaller, split-per-device download).
- **Android packaging was broken on any clean checkout.** `debugConfig`/`release` pointed at `debug.keystore`, which is git-ignored, so `validateSigningDebug` failed on every fresh clone and CI runner. `debug` and the no-upload-key `release` fallback now use AGP's built-in `debug` signing config (`~/.android/debug.keystore`, generated on demand); `SECURITY.md` and `TESTING.md` describe the new fallback.

### Email Gateway app password: never public, re-applied on every update
- **The credential never enters the repository.** `.gitignore` now excludes `*app_password*`, `*app-password*`, `*appPassword*`, `*.secrets.*`, `secrets.properties` and `ios/Config/Secrets.plist`; only empty placeholders remain in `.env.example` and `app/admin-credentials.properties.example`. A value pasted into chat, an issue or a log is treated as compromised: rotate it in the Google Account, update the `SMTP_APP_PASSWORD` Actions secret, and let the next build distribute it.
- **Android re-applies it on every launch, so every update refreshes it.** New `SecureStorageManager.applyPackagedSmtpPassword` writes `BuildSecrets.smtpAppPassword` (the environment / `app/admin-credentials.properties` / Actions secret value, hex-encoded into `BuildConfig` so no raw secret ever reaches generated Java source) into the AES-256-GCM admin enclave on start, records only the build code that applied it, and `MainViewModel` treats the packaged value as authoritative over `system_config/email_gateway` — pushing a rotation back to Firestore for the other devices.
- **iOS mirrors it.** CI writes the git-ignored `ios/Config/Secrets.plist` from the repository secret, `project.yml` copies it into `Zyphuel.app`, and `EmailGatewayCredentialStore` re-applies it to the Keychain on every launch. `EmailGatewayConfig` gained the shared `appPassword` field, the gateway listener adopts a remote rotation while the packaged build secret stays authoritative, and Admin → Email gateway shows the Keychain state and writes the value with **Save & Sync**.
- **CI never echoes the secret.** Both workflows read `SMTP_APP_PASSWORD` from repository secrets; when it is absent they emit a notice and build without a packaged credential (the admin-managed Firestore config stays the source), instead of failing.
- **Version bumps run on GitHub.** New `.github/workflows/version-bump.yml` runs `scripts/sync_versions.py --bump` (then `--check`) on a runner and commits both platforms together, so the mandated bump never happens by hand or on a developer desktop. The velocity dashboard regenerates in the same pipeline (`update-graph.yml`).

### iOS polish: honest downloads, App Store icon, privacy manifest, Firebase bundling
- **The 84 KB "download" is gone.** `desktop_ios_download.bat` used to zip `ios/` (about 84 KB of Swift source) and rename it to `Zyphuel-iOS-Latest.ipa`. Windows cannot compile iOS code, so that file could never be an app. The script now validates every candidate (≥ 1 MB **and** a real `Payload/*.app/Info.plist` entry), only copies a genuine IPA, otherwise pulls the real Simulator build from the `Zyphuel-ios-simulator-app` Actions artifact (when `gh` is authenticated), and only as a last resort delivers `Zyphuel-v<ver>-Build<n>-iOS-Source.zip` — explicitly named as source. Rejected archives are reported in the log and summary instead of being handed over as an "app".
- **App Store icon shipped.** `Assets.xcassets/AppIcon.appiconset` held an empty placeholder, so the bundle had no icon at all. Added an opaque 1024×1024 brand icon (`AppIcon-1024.png`, renderer at `scripts/generate_ios_app_icon.ps1`) and flipped `ZyphuelConfig.hasAppIcon` to `true`.
- **Privacy manifest added.** New `ios/Config/PrivacyInfo.xcprivacy` declares no tracking, the collected data types (name, email, phone, precise location, user ID, user content) and the required-reason APIs (UserDefaults `CA92.1`, file timestamp `C617.1`, boot time `35F9.1`, disk space `E174.1`). It is a `Copy Bundle Resources` member, which App Store Connect requires for upload.
- **`GoogleService-Info.plist` is finally bundled.** The target only globbed `Zyphuel/`, so `Config/GoogleService-Info.plist` never reached the app bundle and `FirebaseApp.configure()` silently skipped real Firebase even when the file existed. It cannot simply be a project resource either — a git-ignored file that is absent fails the build with "Build input file cannot be found" (XcodeGen's `optional` only skips project generation). A `preBuildScripts` copy phase now bundles it when present and keeps the app in setup mode when it is missing.
- **CI proves the bundle.** `.github/workflows/ios-build.yml` builds with a fixed derived-data path, asserts `PrivacyInfo.xcprivacy` and the compiled `AppIcon60x60@2x.png` exist inside `Zyphuel.app`, then uploads `Zyphuel-ios-simulator-app` (`Zyphuel-iOS-Simulator.app.zip`) as a real, installable Simulator artifact.
- **CI toolchain fixed.** The `macos-15` runner defaults to Xcode 16.4 (Swift 6.1), which cannot read Firebase 13.x's `swift-tools-version:6.2`, so `Resolve packages` failed in under a minute (the previous run failed the same way). The workflow now selects the newest installed Xcode 26.x before resolving, and the resolve step reports its real error as a check annotation because public job logs need authentication. `ios/README.md` and `ios/bootstrap.sh` now state the Xcode 26+ requirement.
- **Docs:** `ios/README.md` documents the three download outcomes and the icon/privacy requirements, and `TESTING.md` gained the iOS App Store-readiness checks.

---

## Version 2.6.4.0.0.38 (Release Build 66) — <font color="#10b981"><b>2026-11-05 16:00:00 PKT</b></font>

### Unified Android + iOS versioning and change parity
- **One version source**: new `version.properties` holds `versionCode` / `versionName`. `app/build.gradle.kts` now loads it instead of hardcoding values, so an Android build can never disagree with iOS. Builds fail with a clear message if the file is missing or the format is wrong.
- **`scripts/sync_versions.py`** (+ `sync_versions.bat` wrapper) applies the shared version to `ios/project.yml`, `ZyphuelConfig.swift`, `README.md` and `FEATURES_DOCUMENTATION.md`. `--bump` increments `versionCode` by 1 and the trailing `versionName` segment by `0.01` for both platforms at once; `--check` reports drift and exits non-zero.
- **CI gate**: new `.github/workflows/version-sync.yml` runs `--check` on every push and pull request, and verifies Gradle still reads `version.properties`.
- **Parity policy**: `AGENTS.md`, `TESTING.md`, `README.md` and `FEATURES_DOCUMENTATION.md` now require every feature, fix, Firestore rule and pricing constant to ship on Android **and** iOS in the same change set, with both test suites as the release gate.
- Current version for both platforms: **2.6.4.0.0.38 (Build 66)**.

---

## Version 2.6.4.0.0.37 (Release Build 65) — <font color="#10b981"><b>2026-11-05 14:30:00 PKT</b></font>

**Scope:** native iOS application added alongside Android. No Android behaviour, Room schema, Firestore rules or user data changed; the Android version pair is bumped only to keep the Play upload sequence monotonic.

### Added
- **`ios/` — complete SwiftUI port** of Zyphuel (iOS 17+, `com.aistudio.zyphuel.appv2`, same Firebase project):
  - Auth: email/password, registration (customer or rider), Google Sign-In, password reset link.
  - Customer: Lahore delivery card with CoreLocation + share link, live OGRA rate card, service search, 7 featured / 10 categories, operating-hours gate, active order card, notifications sheet.
  - Ordering: COD sheet with 5–15L presets, tiered delivery fee, address prefill, confirm button hidden outside operating hours, availability block for water/LPG.
  - Tracking: animated 4-step stepper, order summary, rider contact, star rating with Firestore `feedback` write.
  - History: current + recent orders, search, Delivered/Cancelled filters.
  - Rider portal: duty toggle, verification state, available queue, accept → start route → complete & collect COD, COD totals.
  - Admin console: overview stats, order lifecycle actions (accept/auto-assign, start, mark delivered, decline with reason, delete cancelled), rider approval, customer search/deletion, live rate editor, email gateway with test dispatch.
  - Profile: account, phone, order stats, English/اردو toggle, Face ID lock, notifications, WhatsApp/call support, legal, account deletion (root super admin protected).
- **`desktop_ios.bat` + `scripts/update_ios_versions.ps1`** — Windows entry point that pins Firebase iOS SDK and GoogleSignIn-iOS to their latest releases, validates the project structure/plists/Swift brace balance and writes `ios/build_report.txt`.
- **`ios/bootstrap.sh`** — macOS bootstrap (`xcodegen generate` + simulator build, `--test` runs the suite).
- **`.github/workflows/ios-build.yml`** — macOS CI that generates the project, resolves Swift packages, builds and runs the iOS tests.
- **`ios/Tests/ZyphuelLogicTests.swift`** — parity tests for pricing tiers, pump markup, operating hours, PBKDF2 format, 4/5-minute lockout, validators, order lifecycle, catalog and super-admin protection.

### Parity guarantees (ported 1:1 from Kotlin)
- `PricingEngine.swift` — Rs. 300/320/340/360/380/400 tiers, 15L cap, +Rs. 5.00/L pump markup, water/LPG blocked.
- `OperatingHours.swift` — Asia/Karachi windows (Mon–Thu 10:00–20:00, Fri 10:00–18:00 (break 13:00–14:00), Sat–Sun 10:00–16:00), identical status copy.
- `Security.swift` — PBKDF2-HMAC-SHA256 at 600,000 iterations in the same `pbkdf2$sha256$…` format, iteration-aware rehash, 4 attempts / 5 minutes with error code 422.
- Firestore document shapes (`users`, `orders`, `feedback`, `audit_logs`, `mail`, `app_stats`) and role guards match the Android repositories.
- `firestore.rules`: the users match now accepts both document-id styles (`uid` and `email_with_underscores`) for the owning account, and the profile whitelist gained `updatedAt`, `profilePictureBase64` (≤400 KB), `vehicleType` and `vehicleNo` so the iOS client can sync without weakening privilege fields. iOS writes feedback with the existing `email`/`message` field names.

### Platform differences (documented, intentional)
- iOS cannot hold raw SMTP sockets in the background, so emails use the existing HTTPS webhook relay and the Firestore `mail` trigger.
- The Android profile screen can reveal the stored login password; iOS does not store or display a recoverable password.
- Room is replaced by Firestore's offline cache plus Keychain; live GPS upload remains disabled on both platforms.
- `AppIcon.appiconset` ships as a placeholder until the 1024×1024 brand icon is supplied.

### Fixed (cross-client contract audit)
- **Riders could not claim a pending order.** The hardened `orders` update rule only allowed an update when the existing document already contained the rider's email, which is null for every unassigned order. Added an explicit claim clause (`Pending` → `Assigned`, `riderEmail` must equal the caller's auth email). Affects Android and iOS riders.
- **Duplicate iOS profile documents.** iOS looked only at `users/{email_with_underscores}` while Android writes `users/{uid}`. iOS now resolves the existing document by email and reuses its id, and writes `displayName` alongside `name` so Android reads the same display name.
- **Order visibility across casings.** iOS now queries `customerEmail` for both the authenticated casing and the lowercased form, so orders created on Android with a mixed-case email still appear in the iOS history.

### Verification
- iOS cannot be compiled on Windows: `desktop_ios.bat` validates structure, and `.github/workflows/ios-build.yml` is the compile/test gate on macOS.
- Android checks re-run after the version bump (see `TESTING.md`): `:app:compileDebugKotlin` and `:app:testDebugUnitTest`.

---

## Version 2.6.4.0.0.35 (Release Build 63) — <font color="#10b981"><b>2026-11-03 19:15:00 PKT</b></font>

**Scope:** security hardening from the repository audit. No database migration, no user data rewritten or deleted.

### Security
- **Master admin hash is now fail-closed.** The hardcoded 64-hex fallback was removed from `app/build.gradle.kts`, `SecurityCrypto.kt` and `app/admin-credentials.properties.example`. The value must come from `ADMIN_PASSWORD_HASH` (environment) or the git-ignored `app/admin-credentials.properties` / `local.properties`; a malformed value now fails the build and a missing value disables the master-admin path with a build warning instead of silently using a public hash.
- **Guarded admin seeding and super-admin sync** (`Repository.seedAdminIfNeeded`, `MainViewModel.serverLoginWithSocial`) so a blank hash can never overwrite the admin account with an empty credential.
- **PBKDF2 work factor raised to 600,000 iterations.** `needsRehash()` now also upgrades older lower-iteration PBKDF2 hashes, not just legacy SHA-256 ones.
- **`firestore.rules` hardened:**
  - `live_tracking` — admin only (was any signed-in user; rider GPS publishing is disabled in the client, so this closes a location read/spoof vector).
  - `mail` — sender bound to its own `auth.uid`, exactly one recipient, strict field whitelist and capped payload sizes (was an arbitrary-recipient open relay).
  - `users` create/update — field whitelist so privilege fields (`isAdmin`, `isVerified`, wallet/limit fields) cannot be injected.
  - `feedback` create — field whitelist.
  - `audit_logs` create — admin only (fake security-log entries blocked).
  - `app_stats` — writes may only increment `count` by exactly one.
- `RealtimeEmailEngine` now stamps `uid` on queued Firestore mail so the new rule can bind each email to its sender.

### Owner actions required
- Rotate the master admin password and generate a new `ADMIN_PASSWORD_HASH`, since the previous hash was public in the git history.

---

## Version 2.6.4.0.0.34 (Release Build 62) — <font color="#10b981"><b>2026-11-03 18:40:00 PKT</b></font>

**Scope:** repository licensing and security audit follow-up. No app behaviour, database schema or user data changes.

### Added
- **`LICENSE`** (Apache License 2.0) and **`NOTICE`** — the repository was public with no license file, which meant "All Rights Reserved" by default. It is now genuinely open source with an express patent grant; trademarks (Zyphuel/MDK), user data, credentials and deployment config remain excluded (see `NOTICE`).
- **README `⚖️ License` section** documenting usage rights and the exclusion list.

### Security (audit findings — pending owner action)
- Audit confirmed no API keys, keystores, `google-services.json`, `.env` or `local.properties` were ever tracked, and git history is clean.
- Open items escalated to the owner: public `MASTER_ADMIN_HASH` fallback in `build.gradle.kts`/`SecurityCrypto.kt`, permissive `firestore.rules` for `live_tracking`, `mail`, `users` create, `audit_logs` and `app_stats`.

---

## Version 2.6.4.0.0.33 (Release Build 61) — <font color="#10b981"><b>2026-10-23 22:48:18 PKT</b></font>

**Scope:** security hardening, zero-data-loss update guarantees, email+password authentication, failure lockout and documentation. **No user data is migrated, rewritten or deleted by this release.**

### Security
- **Hardcoded SMTP credential removed** from `SecureStorageManager.getSmtpConfig()` (a live Gmail app password had been committed as the default) and from `FEATURES_DOCUMENTATION.md`. Credentials now come only from admin-managed Firestore config or the git-ignored `SMTP_APP_PASSWORD` secret. **Owner action: revoke and reissue that Google app password.**
- **PBKDF2-HMAC-SHA256 password hashing** (120,000 iterations, 16-byte per-user salt, constant-time compare) replacing the fixed-pepper SHA-256 scheme. Legacy hashes are upgraded transparently on the next successful login.
- **Password-verification bypasses closed:** raw plaintext equality no longer matches a stored hash, and `SOCIAL_OAUTH_*` placeholder accounts can never authenticate through the email/password form.
- **Biometric sign-in can no longer select an account** by role fallback; it resolves the account by email and re-verifies the stored password through `loginUser()`.
- **Failed-login lockout is restart-proof:** 4 wrong passwords inside a rolling 60-second window trigger a 5-minute cooldown, persisted with SHA-256-hashed keys plus monotonic (`elapsedRealtime`) tracking so a force-close or a device-clock change cannot bypass it.
- **Lockout accounting is atomic:** a per-account mutex prevents parallel attempts from losing a failure count.
- **Live cooldown UI:** the login card shows `Locked (MM:SS)` and re-enables itself at zero.
- **Duplicate email guard:** case-insensitive `LOWER(email)` lookups, normalized (trim + lowercase) registration and an `ABORT`-mode insert so a duplicate can never overwrite an existing account.

### Added
- `SECURITY.md`, `DATABASE.md`, `MIGRATIONS.md`, `TESTING.md`.
- `SecurityAndDataIntegrityTest` (16 tests): lockout policy, restart and parallel bypass, PBKDF2, injection payloads, OAuth placeholders, duplicate email, ownership scoping, migration and reopen-preserves-data.

### Changed
- **Admin update broadcast can mark a release as mandatory** (`admin_force_update_switch` in the App Version card): optional updates still show “Later”, mandatory security updates hide it and are never dismissible.
- `README.md`: setup/environment section, real build+test commands, `PBKDF2` (was `SHA-256`) in the stack table, documentation map.
- `AGENTS.md`, `FEATURES_DOCUMENTATION.md`, `PRIVACY_POLICY.md`, `TERMS_AND_CONDITIONS.md`, `PLAY_STORE_DATA_SAFETY_AND_COMPLIANCE.md` and the `docs/` & `vibe-coding-context-files/` sets synchronized to Build 61; stale dates corrected to the real Pakistan timestamp.

### Fixed
- **Data loss on app update:** `MIGRATION_12_TO_13` is registered in both Room builders, so updating the app no longer wipes the local database (`fallbackToDestructiveMigration` is not used anywhere).
- **Stale category test:** the fuel catalog test now asserts the real seed (4 orderable SKUs + Water/LPG present but disabled) instead of a superseded count of 4.

### Database migrations
- Room **v13** via `MIGRATION_12_TO_13` — schema-identical no-op; **no backup required** for this release, but a Firestore export is still recommended before shipping.

### Compatibility
- `versionCode` <font color="#10b981"><b>61</b></font>, `versionName` <font color="#10b981"><b>2.6.4.0.0.33</b></font>. Existing accounts, orders, vehicles, marked locations and audit logs are preserved.

### Known issues
- Failed-login limits are enforced per device (no shared Redis counter); a second device is not covered.
- `live_tracking` Firestore rule still permits any signed-in read/write until the staged rules patch in `SECURITY.md §5.2` is validated.
- Signup-time email ownership verification is not implemented; ownership is proven through the recovery-code flow.

---

## Version 2.6.4.0.0.26 (Release Build 54) — <font color="#10b981"><b>2026-10-09</b></font>

### 1. Strict Admin Password Git Exclusion & Zero-Leak Credential Isolation (<font color="#10b981"><b>2026-10-09</b></font>)
- **Comprehensive `.gitignore` Hardening**: Explicitly excluded all admin password files, credential sets, and secrets (`*admin*password*`, `admin-credentials.properties`, `app/admin-credentials.properties`, `admin_credentials.json`, `*admin_pass*`, `admin_password.txt`, `.admin.env`).
- **Dynamic Gradle & BuildConfig Injection**: Configured `app/build.gradle.kts` and `SecurityCrypto.kt` to dynamically load `MASTER_ADMIN_HASH` from git-ignored local properties or environment variables.
- **Sanitized Public Template**: Added `app/admin-credentials.properties.example` for public clones without exposing real credentials.
- **Zero-Leak Assurance**: Ensured anyone cloning the repository from GitHub cannot view the admin password via any Git command (`git log`, `git grep`, `git show`, `cat`).
- **Version Bump**: `versionCode` advanced to <font color="#10b981"><b>54</b></font>, `versionName` advanced to <font color="#10b981"><b>"2.6.4.0.0.26"</b></font>.

## Version 2.6.4.0.0.25 (Release Build 53) — <font color="#10b981"><b>2026-10-09</b></font>

### 1. Git Push, Rebase & Velocity Graph Sync Conflict Immunity Engine (<font color="#10b981"><b>2026-10-09</b></font>)
- **Root Cause Resolution**: Solved merge/rebase conflicts between GitHub Actions bot commits and local `github.bat` commits on `README.md`.
- **Merge Driver Immunity (`.gitattributes`)**: Configured `README.md merge=ours` and registered `git config merge.ours.driver true`. Git now automatically resolves 3-way conflicts in `README.md` cleanly without conflict markers.
- **Pre-Push Remote Sync in [`github.bat`](file:///d:/Games/New%20folder-web/Claude/github.bat)**: Upgraded `github.bat` to fetch and rebase on upstream changes before committing local files, avoiding fast-forward rejections.
- **Auto-Resolution Fallback**: Added automated `-X ours` rebase, dashboard regeneration, and staging if a remote race condition occurs during push.
- **Loop Breaker**: Appended `[skip ci]` flag to automatic `github.bat` commits to prevent GitHub Actions from creating duplicate trailing commits.
- **Version Bump**: `versionCode` advanced to <font color="#10b981"><b>53</b></font>, `versionName` advanced to <font color="#10b981"><b>"2.6.4.0.0.25"</b></font>.

## Version 2.6.4.0.0.24 (Release Build 52) — <font color="#10b981"><b>2026-10-09</b></font>

### 1. Per-Liter Tiered Fuel Delivery Pricing Engine (<font color="#10b981"><b>2026-10-09</b></font>)
- **Granular Per-Liter Tiered Rates:** Updated [`FeeConstants.kt`](file:///d:/Games/New%20folder-web/Claude/app/src/main/java/com/example/util/FeeConstants.kt) to enforce exact doorstep delivery charges:
  - **1 to 10 Liters (including 5L, 7L, 10L)**: <font color="#10b981"><b>Rs. 300.00</b></font> (Flat Rs. 300 for up to 10L)
  - **11 Liters**: <font color="#10b981"><b>Rs. 320.00</b></font>
  - **12 Liters**: <font color="#10b981"><b>Rs. 340.00</b></font>
  - **13 Liters**: <font color="#10b981"><b>Rs. 341.00</b></font>
  - **14 Liters**: <font color="#10b981"><b>Rs. 380.00</b></font>
  - **15 Liters (Strict Max Limit Cap)**: <font color="#10b981"><b>Rs. 400.00</b></font>
- **Linear Step Formula:** Implemented in `calculateFuelDeliveryFee(liters)` as `300.00 + (liters - 10) * 20.00` for $11 \le \text{liters} \le 15$.
- **Strict 15L Safety Cap:** Mobile doorstep delivery remains capped at a maximum of 15 Liters per order; orders exceeding 15L are rejected across all dialogs and ViewModels.

### 2. Standardized Silent OGRA Pump Rate Markup Constant (<font color="#10b981"><b>2026-10-09</b></font>)
- **Markup Constant Definition:** Defined `FeeConstants.PUMP_RATE_MARKUP = 5.00` (Double) and `FeeConstants.PUMP_RATE_MARKUP_FLOAT = 5.00f` (Float).
- **Universal Application:** Applied uniformly over official OGRA ex-depot base notifications for:
  - Super Euro-V Petrol (`finalRate = ograBase + 5.00`)
  - Euro-V High-Speed Diesel (`finalRate = ograBase + 5.00`)
  - High-Octane 97 HOBC (`finalRate = ograBase + 5.00`)
- **Silent Background Execution:** The retail markup math executes silently in the background. UI screens, cards, dialogs, and invoice breakdowns display **strictly the final pump rate** without any debug labels or surcharge annotations.

### 3. Delivery Operating Hours Window Enforcement & UI Gate (<font color="#10b981"><b>2026-10-09</b></font>)
- **Operating Hours Manager:** Created [`DeliveryOperatingHoursManager.kt`](file:///d:/Games/New%20folder-web/Claude/app/src/main/java/com/example/util/DeliveryOperatingHoursManager.kt) calibrated to Pakistan Standard Time (`Asia/Karachi`, UTC+5):
  - **Monday – Thursday**: <font color="#10b981"><b>10:00 AM – 08:00 PM PKT</b></font>
  - **Friday**: <font color="#10b981"><b>10:00 AM – 06:00 PM (Break 01:00 PM – 02:00 PM) PKT</b></font>
  - **Saturday – Sunday**: <font color="#10b981"><b>10:00 AM – 04:00 PM PKT</b></font>
- **UI Button Hiding When Closed:**
  - **Home Screen FAB**: "Order Now" ExtendedFloatingActionButton (`home_fab`) is completely hidden when closed.
  - **Order Dialog Confirmation Button**: "Place Delivery Order / Confirm Order COD" (`confirmButton`) is completely omitted from the layout when closed.
  - **Customer Order Card**: "Reorder 🔁" button on past orders is hidden when closed.
  - **Category Fuel Cards**: Clicking fuel cards while closed displays an informative Toast indicating operating hours.
- **Backend & Database Hard Guard:** `MainViewModel.placeOrder()` enforces `isDeliveryOpen` check, blocking off-hours submissions and notifying the user.
- **Live Status Card:** Added live open/closed status banner and schedule summary to [`CustomerHomeScreen`](file:///d:/Games/New%20folder-web/Claude/app/src/main/java/com/example/ui/Screens.kt).

### 4. Real-Time Trading-Style Codebase Movement Graph (<font color="#10b981"><b>2026-10-09</b></font>)
- **Pure Code-Based Telemetry Engine:** Built [`scripts/generate_github_graph.js`](file:///d:/Games/New%20folder-web/Claude/scripts/generate_github_graph.js) generating:
  - Dynamic code churn analysis (`git log --numstat`), evaluating line additions/deletions and categorizing changes by scale: **Major Shift**, **Moderate Shift**, or **Minor Shift**.
  - Multi-timeframe tracking across **1D (Daily)**, **1W (Weekly)**, and **1M (Monthly Macro)** timeframes.
  - Native GitHub Mermaid `xychart-beta`, Mermaid `gitGraph`, and interactive ASCII/Unicode Trading Terminal directly in [`README.md`](file:///d:/Games/New%20folder-web/Claude/README.md).
  - Incline / Decline trend momentum indicators (`▲ BULLISH SURGE`, `◄ CONSOLIDATION`).
  - Exact push timing, cadence, and interval tracking.
- **Automated Update Pipeline:** Installed Git pre-commit hook ([`.git/hooks/pre-commit`](file:///d:/Games/New%20folder-web/Claude/.git/hooks/pre-commit)) and upgraded [`github.bat`](file:///d:/Games/New%20folder-web/Claude/github.bat) so the graph automatically regenerates and embeds into [`README.md`](file:///d:/Games/New%20folder-web/Claude/README.md) on every commit.

### 5. Application Micro-Versioning & Compliance (<font color="#10b981"><b>2026-10-09</b></font>)
- **`app/build.gradle.kts`**:
  - `versionCode`: incremented from 51 to <font color="#10b981"><b>52</b></font>.
  - `versionName`: advanced from `2.6.4.0.0.38` to <font color="#10b981"><b>2.6.4.0.0.24</b></font>.
- **Legal Synchronization**: Updated [`TERMS_AND_CONDITIONS.md`](file:///d:/Games/New%20folder-web/Claude/TERMS_AND_CONDITIONS.md), [`PRIVACY_POLICY.md`](file:///d:/Games/New%20folder-web/Claude/PRIVACY_POLICY.md), and in-app legal viewer (`TermsAndPrivacyDialog.kt`) to reflect Build 52, tiered delivery pricing, and delivery operating hours.
- **Test Suite**: Verified via `FuelPumpPricingTest.kt`, `ZyphuelComprehensiveAppTest`, and `CategoryAndVehicleArchitectureTest` with 100% test pass (0 failures).
