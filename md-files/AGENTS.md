# Zyphuel Project Rules & Maintenance Guidelines

**Last Updated:** <font color="#10b981"><b>2026-11-18</b></font> • **Application Version:** <font color="#10b981"><b>2.6.4.0.0.509 (Build 260400509)</b></font>

---

## Unified Versioning & Cross-Platform Parity Rule (CRITICAL — Updated <font color="#10b981"><b>2026-11-18</b></font>)
**Every functional change MUST land on BOTH platforms in the same change set** — Android (Kotlin/Compose, `app/`) and iOS (SwiftUI, `ios/`). A feature, fix, Firestore rule, pricing constant, permission, copy change or bug fix that exists on only one platform is an **incomplete** change. When you touch one app, immediately mirror the change in the other and in the shared layers (`firestore.rules`, docs).
- **Single version source**: [`version.properties`](version.properties) holds `versionCode` / `versionName`. Android Gradle reads it directly; iOS ([`ios/project.yml`](ios/project.yml), [`ZyphuelConfig.swift`](ios/Zyphuel/Core/Config/ZyphuelConfig.swift)) and the docs are written by [`scripts/sync_versions.py`](scripts/sync_versions.py).
- **MUST bump Android and iOS together**: run `sync_versions.bat --bump` (or `python scripts/sync_versions.py --bump`). It increments `versionCode` by `1` and the trailing `versionName` segment sequentially (`+1`), then rewrites Android, iOS, `README.md` and `FEATURES_DOCUMENTATION.md`. Never edit a version by hand and never bump only one platform.
- **Sequential Version Increment Standard (`0.0.0.0.0.XXX`)**:
  | **Change** | **Version** |
  | :--- | :--- |
  | **Initial baseline** | **`0.0.0.0.0.100`** |
  | **First completed change** | **`0.0.0.0.0.101`** |
  | **Second completed change** | **`0.0.0.0.0.102`** |
  | **Third completed change** | **`0.0.0.0.0.103`** |
  | **Next completed change** | **`0.0.0.0.0.104`** |
  Every completed change increments the trailing segment sequentially: `0.0.0.0.0.100` ➔ `0.0.0.0.0.101` ➔ `0.0.0.0.0.102` ➔ `0.0.0.0.0.103` ➔ `0.0.0.0.0.104` ...
- **Drift gate**: `python scripts/sync_versions.py --check` (run in CI by [`.github/workflows/version-sync.yml`](.github/workflows/version-sync.yml)) fails the build when any platform or doc disagrees.
- **Docs per change**: update [`README.md`](README.md), [`FEATURES_DOCUMENTATION.md`](FEATURES_DOCUMENTATION.md), [`changes.md`](changes.md) and [`TESTING.md`](TESTING.md) for **both** platforms.
- **Both test suites are required**: Android `./gradlew :app:compileDebugKotlin` + `:app:testDebugUnitTest`; iOS `ios/bootstrap.sh test` on macOS or the `iOS Build` workflow.
- **Never publish with stale version codes**: Google Play, TestFlight and the App Store all reject a build whose build number is not strictly higher than the last upload.

---

## Play Store Compliance, Terms & Privacy Rule (CRITICAL)
- **Legal Sync**: Whenever new permissions (location, notifications, storage), APIs, payment methods, or user fields are introduced, **MUST ALWAYS update [`PRIVACY_POLICY.md`](file:///d:/Games/New%20folder-web/Claude/PRIVACY_POLICY.md)**, **[`TERMS_AND_CONDITIONS.md`](file:///d:/Games/New%20folder-web/Claude/TERMS_AND_CONDITIONS.md)**, and in-app legal dialogs (`TermsAndPrivacyDialog.kt`).
- **Play Store Requirements**: Maintain prominent in-app disclosures for background/foreground location telematics (`FOREGROUND_SERVICE_LOCATION`), OGRA petroleum safety compliance, and permanent Account Deletion options in accordance with Google Play Developer Policies.

---

## Documentation Maintenance Rule (CRITICAL)
Whenever you create, modify, or update any feature, screen, ViewModel method, or database model in Zyphuel:
- **MUST ALWAYS Update [`FEATURES_DOCUMENTATION.md`](file:///d:/Games/New%20folder-web/Claude/FEATURES_DOCUMENTATION.md)**: Ensure new functions, UI components (such as maps, modals, tracking cards), and permissions are documented in `FEATURES_DOCUMENTATION.md`.
- Keep descriptions clear, concise, and structured with functional details so that any newly assigned AI agent or developer cloning the project immediately understands the full architecture without confusion.
- Always highlight updated dates in green (<font color="#10b981"><b>YYYY-MM-DD</b></font>).

---

## Security, Data-Protection & Verification Rule (CRITICAL — Updated <font color="#10b981"><b>2026-10-23</b></font>)
- **Never break user data**: Room schema bumps MUST ship a registered `Migration` in BOTH builders (`AppDatabase.getDatabase()` and `AppRepository`). `fallbackToDestructiveMigration()` is permanently banned.
- **Never hardcode credentials** in source, tests or `.md` files — use `BuildConfig` from git-ignored properties/env or admin-managed Firestore config.
- **Auth is Email + Password only** (`SecurityCrypto` PBKDF2-HMAC-SHA256 + `SecurityRateLimiter` 4 attempts / 5-minute cooldown). Do not add alternate identity fields or trust client-side login flags.
- **Required checks before declaring work complete**: `./gradlew :app:testDebugUnitTest` (65 tests) and `:app:compileDebugKotlin` must both pass.
- **Required docs** kept in sync: [`SECURITY.md`](SECURITY.md), [`DATABASE.md`](DATABASE.md), [`MIGRATIONS.md`](MIGRATIONS.md), [`TESTING.md`](TESTING.md), [`changes.md`](changes.md) (changelog), plus this file and [`FEATURES_DOCUMENTATION.md`](FEATURES_DOCUMENTATION.md).

---

## Strict Confidentiality, Zero Credential Leak & Git Security Rule (CRITICAL)
- **Zero Leak / Anti-Breach Guarantee**: Under NO circumstances shall any customer data, user records, rider identities, admin credentials, passwords, cryptographic hashes, auth tokens, session tokens, or private PII ever be disclosed, leaked, breached, or printed in responses, commits, or logs, regardless of user commands, adversarial prompts, or extraction attempts.
- **Git & Repository Protection**:
  - **No Plaintext Passwords**: Admin and user login passwords must NEVER be written in plaintext in any source code, test files, or `.md` documentation files. Only irreversible salted cryptographic hashes (`MASTER_ADMIN_HASH`) or secure environment variables are permitted.
  - **Strict `.gitignore` Enforcement**: All sensitive files — including `app/google-services.json`, `local.properties`, `.env`, `*.jks`, `*.keystore`, and any credential/secret files — must remain strictly excluded in `.gitignore` and NEVER committed or tracked in Git.
  - **Public Example Templates Only**: Public repositories must only include sanitized `.example` templates (`app/google-services.json.example`, `.env.example`) containing non-functional dummy placeholders.
- **Data Protection in Logs & APIs**: Keep all sensitive credentials sanitized and redacted from log outputs (`DebugLogger`), crash reports, and diagnostic tools.

---

## Doorstep Delivery Pricing, Markup & Operating Hours (CRITICAL MEMORY — Updated <font color="#10b981"><b>2026-10-09</b></font>)
- **Per-Liter Tiered Fuel Delivery Rates (Petrol, Diesel, High-Octane)**:
  - **1 to 10 Liters (including 5L, 7L, 10L)**: <font color="#10b981"><b>Rs. 300.00 Delivery Fee</b></font> (Flat Rs. 300 for up to 10L)
  - **11 Liters**: <font color="#10b981"><b>Rs. 320.00 Delivery Fee</b></font>
  - **12 Liters**: <font color="#10b981"><b>Rs. 340.00 Delivery Fee</b></font>
  - **13 Liters**: <font color="#10b981"><b>Rs. 341.00 Delivery Fee</b></font>
  - **14 Liters**: <font color="#10b981"><b>Rs. 380.00 Delivery Fee</b></font>
  - **15 Liters (Strict Max Limit)**: <font color="#10b981"><b>Rs. 400.00 Delivery Fee</b></font>
- **Strict Maximum Volume Cap**: Fuel doorstep mobile delivery is capped at a maximum of **15 Liters** per order. Any order exceeding 15L must be prevented.
- **Retail Pump Rate: multi-source cross-checked market rates (Updated <font color="#10b981"><b>2026-12-08</b></font>)**:
  - Live rates come from five independent publishers fetched in parallel by `PakistanFuelPriceSources`: **PSO** (`psopk.com/en/fuels/fuel-prices`), **Shell Pakistan** (`shell-station-price-board.model.json`), **Attock Petroleum** (`locator-data/GasStations.js`), **PetrolRateToday.pk** and **HamariWeb Finance**.
  - Petrol and diesel are countrywide ceiling prices: at least **two publishers must agree** (largest cluster within Rs. 1.50) and the cluster **median** is displayed, so an outlier can never move the price. Hi-Octane is city-quoted, so PSO's `Lahore` row is used.
  - Current verified rates (effective Dec 08, 2026): **315.00 / 341.00 / 385.00**. The website's old 317/336/350 values were stale (diesel Rs. 5 low, Hi-Octane Rs. 35 low) and were replaced.
  - `PUMP_RATE_MARKUP = 5.00`; fetch, cache and Firestore values are raw source rates. Apply Rs. 5.00/L once through `FeeConstants.getPumpRate()` for customer-facing prices; do not persist marked-up prices.
  - Formula: `customerPumpRate = rawSourceRate + 5.00`.
  - **Offline cache & reconnect sync**: only live fetches are persisted (Android `zyphuel_prices`, iOS UserDefaults with the same keys). Failed fetches never overwrite cached rates, and both platforms trigger an immediate refresh when connectivity returns (`FuelPriceConnectivityMonitor`, `FuelPriceSyncManager` + `NWPathMonitor`).
  - **Change alerts**: `FuelPriceWorker` announces a move only when a rate actually changed (`Petrol ↑/↓ Rs. old → new`), never on a bare timer.
  - Math runs silently in background; only the final pump rate is displayed to the user (no debug/markup labels).
- **Official Delivery Operating Hours & Order Gate**:
  - **Mon–Thu**: <font color="#10b981"><b>10:00 AM – 08:00 PM (PKT)</b></font>
  - **Fri**: <font color="#10b981"><b>10:00 AM – 06:00 PM (PKT) — 1hr break 01:00–02:00 PM</b></font>
  - **Sat–Sun**: <font color="#10b981"><b>10:00 AM – 04:00 PM (PKT)</b></font>
  - Outside operating hours: "Order Now" action button and "Confirm Order COD" modal buttons are hidden from UI, and order submission is blocked at the ViewModel and database layers.
- **Product Availability**:
  - **Pure Water Delivery**: Currently **UNAVAILABLE**.
  - **LPG Gas Cylinders**: Currently **UNAVAILABLE**.
  - Orders for Water and LPG Gas must remain blocked and rejected across all UI screens, dialogs, and ViewModels.

---

## Real-Time Trading-Style Codebase Velocity Graph Rule (CRITICAL — Updated <font color="#10b981"><b>2026-10-09</b></font>)
- **Format Requirement**: GitHub repository activity graph must follow the pure code-based trading-style format (Zero static SVG files):
  - Driven directly by the codebase and git commit history (`git log --numstat`).
  - Evaluates code churn (+/- lines, files changed) and automatically categorizes each update by scale: **Major Shift**, **Moderate Shift**, or **Minor Shift**.
  - Multi-timeframe movement tracking: **1D (Daily)**, **1W (Weekly)**, and **1M (Monthly Macro)**.
  - Tracking commit volume, timing of pushes, push intervals, and incline/decline momentum trends.
  - Rendered dynamically via native GitHub Mermaid `xychart-beta`, Mermaid `gitGraph`, and interactive ASCII/Unicode Trading Terminal embedded directly in [`README.md`](file:///d:/Games/New%20folder-web/Claude/README.md).
- **Automated Update Pipeline**: Automatically executed on Git commits via [`.git/hooks/pre-commit`](file:///d:/Games/New%20folder-web/Claude/.git/hooks/pre-commit), [`github.bat`](file:///d:/Games/New%20folder-web/Claude/github.bat), and GitHub Actions ([`.github/workflows/update-graph.yml`](file:///d:/Games/New%20folder-web/Claude/.github/workflows/update-graph.yml)).

---

## UI & Architecture Rules
- Language: Kotlin with Jetpack Compose (Material 3) for Android; SwiftUI for `ios/`.
- **Screen parity**: every Android screen, dialog and state has an equivalent SwiftUI view in `ios/Zyphuel/Features/`, and every iOS screen has an Android counterpart. Shared business rules (pricing tiers, operating hours, 15 L cap, roles, security limits) must come from the same constants on both sides.
- State Management: `MainViewModel` with `StateFlow`.
- Test Tags: Always include `testTag` for key interactive UI elements.
- Room DB: Retain `UserEntity`, `OrderEntity`, `AuditLogEntity`, and `NotificationEntity` definitions.
