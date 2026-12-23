# Zyphuel — On-Demand Fuel Delivery (Lahore, Pakistan)

<p><b>Version 2.6.4.0.0.475 (Build 260400475)</b></p>

![App Version v2.6.4.0.0.423](alt="App Version v2.6.4.0.0.475" https://img.shields.io/badge/App%20Version-v2.6.4.0.0.475%20(Build%20260400475)-green)

Zyphuel is an on-demand mobile fuel delivery service operating in Lahore, Pakistan. It supplies Euro-V Super Petrol, High-Octane 97, commercial generator Diesel, LPG cylinders, and clean water refills directly to homes, construction sites, and corporate fleet yards.

## Platforms

| Platform | Technology | Fuel Price Fetch |
|----------|------------|------------------|
| **Android** | Kotlin + Jetpack Compose + MVVM | `AuthorizedFuelPriceService.kt` fetches from `https://zyphuel.netlify.app/order` |
| **iOS** | Swift + SwiftUI | `FuelPriceService.swift` + `FuelPriceSyncManager.swift` fetch from `https://zyphuel.netlify.app/order` |

## Fuel Price Fetching — Permanent Integration (Both Platforms)

The authorized Zyphuel website is the permanent fuel price source on both Android and iOS:

**Source URL:** `https://zyphuel.netlify.app/order` (permanent integration)

**Secondary JSON source:** `https://zyphuel.netlify.app/fuelPricesLive.json`

The website publishes final retail prices that include the Rs. 5.00/L pump margin (`WEBSITE_PUMP_MARKUP = 5.00`). The app adds this markup via `PUMP_RATE_MARKUP = 5.00` (`FeeConstants.kt`) so the customer sees the correct final price with markup displayed. Parity is enforced across Android and iOS:

| Constant | Android | iOS |
|----------|---------|-----|
| `PUMP_RATE_MARKUP` / `pumpRateMarkup` | `5.00` (`FeeConstants.kt`) | `5.00` (`PricingEngine.swift`) |
| `WEBSITE_PUMP_MARKUP` / `websitePumpMarkup` | `5.00` (documented only) | `5.00` (documented only) |

**Final_Price = Verified_Base_Price + Rs. 5.00/L markup**. The Rs. 5.00 per liter is calculated and added to displayed fuel prices for petrol, diesel, and high-octane. The website's own markup is tracked separately as `WEBSITE_PUMP_MARKUP` for receipts and admin panel display, and is not added again to the price.

### Sync Behavior

- Prices are fetched from the website JSON and kept in sync with the website's live rates.
- Both platforms use the same final retail rate, so the app price always matches the website price.
- When the website rate changes, both platforms reflect that change (no separate iOS/Android markup step).

## Live Rates (as fetched from the website, 2026-12-17)

- **Petrol (Super Euro-V):** Rs. 311.00/L (base) → **Rs. 316.00/L** (with Rs. 5.00/L markup)
- **High-Speed Diesel:** Rs. 331.00/L (base) → **Rs. 336.00/L** (with Rs. 5.00/L markup)
- **High-Octane 97 (RON 97):** Rs. 345.00/L (base) → **Rs. 350.00/L** (with Rs. 5.00/L markup)
- **LPG:** Rs. 450.00/Kg (not currently orderable in-app)

These are the current live website rates. The app seed catalog defaults are Petrol Rs. 315.00, Diesel Rs. 331.00, High-Octane Rs. 341.00 / Rs. 345.00 at parity with the website once the sync runs, with the Rs. 5.00/L markup added to displayed prices.

## Delivery Fees (Volume-Based)

| Liters | Delivery Fee |
|--------|--------------|
| 5L     | Rs. 300      |
| 10L    | Rs. 300      |
| 15L    | Rs. 400      |

Tiered fee per `PricingEngine.fuelTiers` (iOS) / `FeeConstants.kt` (Android): Rs. 300 at 5–10L, Rs. 341 at 13L, Rs. 380 at 14L, Rs. 400 at 15L. App adds Rs. 5.00/L markup to fuel prices (not a separate delivery fee). The customer price = base price + Rs. 5.00/L × quantity + delivery fee.

## Categories (public catalog)

The public app catalog keeps only these orderable fuel categories:

- Petrol (Super Euro-V Petrol)
- Diesel (High-Speed Euro-V Diesel + Generator Diesel)
- High-Octane 97 (RON 97)

Fleet & Business and Withdrawal Requests have been permanently removed from the active public catalog on both Android and iOS.

## Mandatory Security Update

The "mandatory security update" setting is **ON by default** on both platforms:

- **iOS:** `AppVersionInfo.mandatory` placeholder defaults to `true`; the Firestore `mandatory` field fallback is `true`.
- **Android:** the `latest_force_update` shared preference defaults to `true`; the admin force-update switch defaults to ON; devices running an older version than the published one always show the non-dismissible security update banner.

## Admin Dashboard

The admin dashboard keeps only the live operational categories needed for day-to-day operations: **Petrol**, **Diesel**, and **High-Octane** for fuel rates and order analytics. Removed categories (Fleet & Business, Withdrawal Requests) are not available in the admin UI anymore.

## Project Context Files

## Key Features (v2.6.4.0.0.475 Latest)

This release pins the authorized Zyphuel website as the permanent fuel price source, removes Fleet & Business and Withdrawal Requests, and turns mandatory security updates ON by default.

## Website

- **Live site:** [`https://zyphuel.netlify.app/`](https://zyphuel.netlify.app/)
- **Order page (permanent fuel price source):** [`https://zyphuel.netlify.app/order`](https://zyphuel.netlify.app/order)
- **Download app:** [`https://zyphuel.netlify.app/download/`](https://zyphuel.netlify.app/download/)


| # | File | What It Locks Down |
|---|------|---------------------|
| 1 | `architecture.md` | Android Jetpack Compose + MVVM solution design, StateFlow reactive pipelines, APIs, and dependencies |
| 8 | `FEATURES_DOCUMENTATION.md` | component specifications (v2.6.4.0.0.475) |
| 2 | `phases.md` | Zyphuel development phases from MVP to Phase 4 Petrol Pump Rate Engine |
| 3 | `database.md` | Room SQLite schema (`users`, `orders`, `audit_logs`, `notifications`, `marked_locations`, `vehicles`) |
| 4 | `prompts.md` | Google Gemini 2.0 Flash Grounding Prompts, AI Assistant system and task prompts |
| 5 | `security.md` | AES-256 GCM encrypted storage, Biometrics, Root/Frida detection, OGRA compliance & Play Store Data Safety |
| 6 | `error-handling.md` | SecurityErrorFormatter, ValidationResult, AppError hierarchy, and UI notification contracts |
| 7 | `generator-prompt.md` | Base template prompt for generating project context files |

## The Golden Rule

When any AI proposes something that contradicts these specifications, the **context files win** — update the code to maintain consistency with the verified Zyphuel architecture.

## Website

- **Live site:** [`https://zyphuel.netlify.app/`](https://zyphuel.netlify.app/)
- **Order page (permanent fuel price source):** [`https://zyphuel.netlify.app/order`](https://zyphuel.netlify.app/order)
- **Download app:** [`https://zyphuel.netlify.app/download/`](https://zyphuel.netlify.app/download/)

---

## Splash Screen Stub Fix Report (2026-12-18)

### Problem
The Android app displayed an unwanted "Splash Screen stub" text in the top right corner on app launch, along with a dark blue startup background. The stub came from `SplashScreen.kt` and `PlatformTransitionSplashScreen.kt` Composables that rendered placeholder text, and from the Android system theme `android:Theme.DeviceDefault.NoActionBar` which had a dark default background.

### Root Cause
1. `MainViewModel` initialized `_currentScreen` to `"splash"`, causing the app to render the `SplashScreen` Composable on launch.
2. `SplashScreen.kt` displayed `Text("SplashScreen stub")` with no layout modifiers, appearing at top-right.
3. `PlatformTransitionSplashScreen.kt` displayed `Text("PlatformTransitionSplashScreen stub")` during platform transitions.
4. `AndroidManifest.xml` used `android:Theme.DeviceDefault.NoActionBar` without a `windowBackground`, showing the system's default dark blue background before Compose rendered.
5. The navigation `when` block had a `"splash" -> SplashScreen(vm)` case.

### Fix Applied
1. **AndroidManifest.xml**: Added `android:windowBackground="@color/white"` to the MainActivity theme to replace the dark blue startup background with white.
2. **MainViewModel.kt**: Changed initial `_currentScreen` from `"splash"` to `"customer_home"` so the app launches directly to the home screen, skipping the splash screen entirely.
3. **MainActivity.kt**: Removed `"splash" -> SplashScreen(vm)` from the navigation `when` block. Removed the `PlatformTransitionSplashScreen` rendering block.
4. **SplashScreen.kt**: Emptied the Composable to prevent any stub from rendering.
5. **PlatformTransitionSplashScreen.kt**: Emptied the Composable to prevent any stub from rendering.

### Files Modified
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/example/ui/MainViewModel.kt`
- `app/src/main/java/com/example/MainActivity.kt`
- `app/src/main/java/com/example/ui/SplashScreen.kt`
- `app/src/main/java/com/example/ui/PlatformTransitionSplashScreen.kt`

### Build Verification
- `./gradlew :app:compileDebugKotlin` completed successfully with exit code 0.
- No compilation errors after the fix.

### Remaining Issues
- The 5 reference images (bg_loading.webp, bg_login.webp, bg_admin.webp, ic_new_version.webp, ic_biometric.webp) are present in `res/drawable` but the full background wiring for loading, login, and admin screens is still pending. The ic_new_version and ic_biometric icons are already wired in AdminDashboardScreen and CustomerLoginScreen respectively.
