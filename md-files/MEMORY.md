# Zyphuel Persistent Project Memory & Feature Evolution Log 🧠

## 📌 Project Identity (v2.6.4.0.0.479 Build 260400479)
* **App Name**: Zyphuel
* **Description**: Pakistan's premier doorstep fuel & drinking water delivery platform operating in Lahore.
* **Target Audience**: Residential customers, commercial fleet managers, bowser drivers, and platform administrators.
* **Current Version**: **v2.6.4.0.0.479 (Build 260400479)** - Sequential micro-versioning transition to 6-part standard

---

## 🏛️ Immutable Architectural Rules (`AGENTS.md`) **🔒**
* **MANDATORY SEQUENTIAL VERSION INCREMENT STANDARD (`0.0.0.0.0.XXX`) — CRITICAL HARD RULE**:
  - **User Explicit Directive**: *"ab ap version is tara update hona chaye , ise sequence ma . update all .md files save in ur memory& app memory , specially in these files bold text mention rules.md, memory.md"*
  - **Sequential Version Progression Table**:
    | **Change** | **Version** |
    | :--- | :--- |
    | **Initial baseline** | **`0.0.0.0.0.100`** |
    | **First completed change** | **`0.0.0.0.0.101`** |
    | **Second completed change** | **`0.0.0.0.0.102`** |
    | **Third completed change** | **`0.0.0.0.0.103`** |
    | **Next completed change** | **`0.0.0.0.0.104`** |
  - **Sequential Increment Rule**: **All version bumps must advance the trailing segment by 1 sequentially (`0.0.0.0.0.100` ➔ `0.0.0.0.0.101` ➔ `0.0.0.0.0.102` ➔ `0.0.0.0.0.103` ➔ `0.0.0.0.0.104` ...) and synchronously advance `versionCode` (`Build 100` ➔ `Build 101` ➔ `Build 102` ...). Both Android and iOS must be bumped simultaneously via `scripts/sync_versions.py --bump`. Manual or floating decimal increments are permanently prohibited.**
* **🚫 No-Deletion Safety Rule (HIGHEST PRIORITY - USER HARD COMMAND)**:
  - **User Explicit Directive**: *"app ma koi be cheez delete nai hone chaye apni memony ma save be karo lo or .md file ma be save karlo global memory"*.
  - **Zero Deletion Policy**: NEVER delete anything in the app — code, features, screens, buttons, functions, UI components, data models, or files.
  - **Audit Master Reference**: See [`GLOBAL_AUDIT_AND_FEATURE_INTEGRITY.md`](/GLOBAL_AUDIT_AND_FEATURE_INTEGRITY.md) for the master audit catalog of working, disconnected, and missing features.
  - All maintenance must be additive, connective, or restorative without ever deleting existing capabilities. Work carefully and make zero accidental mistakes.
* **Documentation Maintenance Rule**: Whenever creating, modifying, or updating any feature, screen, ViewModel method, or database model in Zyphuel, **MUST ALWAYS Update `FEATURES_DOCUMENTATION.md`** and relevant modular docs in `/docs`.
* **UI Stack**: Kotlin with Jetpack Compose (Material 3).
* **State Management**: Centralized `MainViewModel` with Kotlin `StateFlow`.
* **Testing Requirement**: Always assign Compose `testTag` for key interactive UI components (`testTag("login_button")`, `testTag("rating_star_1")`, etc.).
* **Room DB Schema**: Maintain `UserEntity`, `OrderEntity`, `AuditLogEntity`, and `NotificationEntity` table structures.

--- VERSION SYNC GUARD ---
* **Daily CI Guard**: `.github/workflows/version-sync.yml` runs `sync_versions.py --check` daily at 6:00 UTC to prevent drift.
* **Build Guard**: `.github/workflows/android-build.yml` aborts build if version drift detected.
* **PR Blocking**: Pull requests with version drift are blocked from merge.
* **Bump Verification**: `version-bump.yml` verifies sync immediately after version bump.

---

## 📜 Feature Implementation History & Log
* **🚫 No-Deletion Safety Rule (HIGHEST PRIORITY - USER HARD COMMAND)**:
  - **User Explicit Directive**: *"app ma koi be cheez delete nai hone chaye apni memony ma save be karo lo or .md file ma be save karlo global memory"*.
  - **Zero Deletion Policy**: NEVER delete anything in the app — code, features, screens, buttons, functions, UI components, data models, or files.
  - **Audit Master Reference**: See [`GLOBAL_AUDIT_AND_FEATURE_INTEGRITY.md`](/GLOBAL_AUDIT_AND_FEATURE_INTEGRITY.md) for the master audit catalog of working, disconnected, and missing features.
  - All maintenance must be additive, connective, or restorative without ever deleting existing capabilities. Work carefully and make zero accidental mistakes.
* **Documentation Maintenance Rule**: Whenever creating, modifying, or updating any feature, screen, ViewModel method, or database model in Zyphuel, **MUST ALWAYS Update `FEATURES_DOCUMENTATION.md`** and relevant modular docs in `/docs`.
* **UI Stack**: Kotlin with Jetpack Compose (Material 3).
* **State Management**: Centralized `MainViewModel` with Kotlin `StateFlow`.
* **Testing Requirement**: Always assign Compose `testTag` for key interactive UI components (`testTag("login_button")`, `testTag("rating_star_1")`, etc.).
* **Room DB Schema**: Maintain `UserEntity`, `OrderEntity`, `AuditLogEntity`, and `NotificationEntity` table structures.

---

## 📜 Feature Implementation History & Log

### Phase 1: Core Platform Foundation & Multi-Role Commerce
* Implemented multi-role authentication system (`customer`, `rider`, `admin`) with SHA-256 password hashing.
* Built doorstep order placement engine for Super Petrol (Rs. 328.00/L), High-Speed Diesel (Rs. 358.00/L), Pure Drinking Water (Rs. 50.00/Gallon), and LPG cylinders.

---

### Phase 6: OAuth Continue with Google Role Isolation & Pure Water Pricing Update
* Updated Pure Drinking Water price to Rs. 50.00 / Gallon.
* Fixed Cash-on-Delivery (COD) order confirmation workflow logic to allow smooth order placement without infinite loops or unnecessary blocks.
* Refactored "Continue with Google" sign-in via `GoogleAuthManager` and `androidx.credentials` with role isolation (`targetRole`: `google.customer@zyphuel.com` vs `google.rider@zyphuel.com`), ensuring user account protection without admin privilege escalation.
* Updated `FEATURES_DOCUMENTATION.md`, `MEMORY.md`, `sitemap.xml`, and modular `/docs` files in accordance with project maintenance rules.
* Implemented peak-hour surge pricing calculator and WhatsApp advance payment routing for bulk orders ($\ge 30\text{L}$).

### Phase 2: Real-Time GPS Tracking & Fleet Logistics
* Built live driver tracking map (`DriverRealTimeTrackingMap`) with route polyline, vehicle marker, and geofence visualizers.
* Implemented automated geofence push notification triggers for $1\text{ km}$ boundary (`notifyArrivingSoon`) and arrival destination (`notifyReachedLocation`).

### Phase 3: Security, Biometrics & Notifications
* Integrated AndroidX `BiometricPrompt` API (`BiometricSecurityManager`) for fingerprint and face unlock quick login and order history vault protection.
* Implemented security input validator (`SecurityInputValidator`), brute-force rate limiter (`SecurityRateLimiter`), and AES-256 encrypted storage (`SecureStorageManager`).
* Built multi-channel notification engine supporting Android system push notifications (`zyphuel_order_updates` channel), Firebase Cloud Messaging (`ZyphuelFcmService`), and automated email receipts.

### Phase 4: Post-Delivery Quality & Motion UI Polish
* Added post-delivery rating UI (`PostDeliveryRatingCard`) featuring an interactive 1-5 star selector with spring scaling animations, quick compliment chips (`FlowRow` + `FilterChip`), and optional driver feedback notes.
* Integrated Jetpack Compose transition animations (`OrderStatusAnimatedTransitionHeader`) with vertical sliding, pulsing halo indicator, and custom Canvas floating confetti celebration overlay (`OrderStatusConfettiOverlay`).

### Phase 5: Driver Details & Login Biometric Integration
* Refactored `AddRiderDialog` in Admin Dashboard to include complete driver form fields: Full Name, Phone, Email, Portal Password, Vehicle Type (Bike, Pickup, Bowser), Registration Plate No, CNIC, Driving License ID, Residential Address, and Immediate Verification Checkbox.
* Added `AdminRiderCard` high-contrast summary grid displaying key driver information (Phone, Vehicle, Plate No, CNIC) distinctly on the card.
* Refactored `AdminRiderBiodataDialog` into 4 distinct structured sections (Personal Biodata, Legal Credentials, Vehicle & License, Emergency Contact) displaying strictly provided driver form details without unprovided filler placeholders.
* Added always-visible Biometric Hardware Lock card directly on the main Login Form (`Screens.kt`) for both Customer and Rider logins with instant fallback authentication via `loginWithBiometrics` in `MainViewModel`.
* Updated `FEATURES_DOCUMENTATION.md`, `ARCHITECTURE.md`, `MEMORY.md`, and `/docs` feature files in compliance with project maintenance rules.

### Phase 7: Live GPS Telematics, Clean Order Journey, Play Store Compliance & Release App Bundle
* **Clean Order Dialog**: Completely streamlined `OrderDialog` to focus exclusively on product quantities, destination address, discount vouchers, and pricing breakdown, eliminating duplicate embedded static maps and preview triggers under Grand Total.
* **Unified Live Google Maps in TrackerScreen**: Embedded genuine `GoogleMapsLiveDeliveryTrackingOverlay` into `TrackerScreen`, replacing static iframe tabs and mock driver strings (`Mohammad Ali`, `LEC-8924`, `2.4 km`) with dynamic real-time database assignments and Haversine distance calculations.
* **Daily 1-Time Order Safety GPS Disclaimer (`DailyGpsSafetyDisclaimerDialog`)**: Implemented daily 1-time safety disclosure banner: *"The driver/rider GPS is on during each ride. It helps us follow the order in real time and make your order safely delivered."* Persisted locally using `zyphuel_gps_safety_prefs` timestamp checking.
* **Google Play Policy Compliant Account Deletion (`deleteCurrentAccount`)**: Added prominent "Delete Account / Erase Data" options in both the Customer Sidebar Drawer and Profile Settings Dialog with double confirmation modal (`DeleteAccountConfirmationDialog`), permanently purging user records, marked locations, and session tokens.
### Phase 8: Real-Time Multi-Channel Email Gateway & Admin Full Lifecycle Management
* **Real-Time Triple-Party Gmail Dispatch Gateway (`RealtimeEmailEngine.kt`)**: Production-grade RFC 5321/3207 SMTP engine over TLS/SSL Port 465, Port 587 STARTTLS, and Port 443 Google Apps Script Webhook relay. Dispatches transactional emails directly to Gmail inboxes with 0ms UI blocking.
* **Cross-Device Cloud Firestore Gateway Sync (`system_config/email_gateway`)**: Syncs active SMTP credentials and Webhook URL across all Customer, Rider, and Admin devices via Firestore snapshot listener, ensuring cross-device order dispatch.
* **Admin Order Controls & Self-Delivery Fallback (`adminAcceptOrder`)**: In Admin Dashboard, if no active verified rider is online, automatically assigns the order to the Administrator for direct fulfillment (`m.daniyalkhan490@gmail.com` / `Admin Direct Delivery`).
* **Admin Master Lifecycle Controls (`changeOrderStatus`)**: Equipped `AdminOrderCard` with real-time status buttons (`Start Delivery 🚚` for Assigned orders, `Mark Delivered ✅` for Delivering orders). Admins possess master supervisory authority in `Repository.updateOrderStatus` to transition orders to completion.
### Phase 9: Practical Step-by-Step App Tour, Downloadable PDF Invoices & Delivery Fee Standardization
* **Revamped Practical Step-by-Step App Tour Guide (`AppTourGuideDialog`)**: Replaced generic text with actionable, real-life app usage instructions across 8 stages (Fuel/Water Selection, Liters Stepper & Address, Transparent OGRA Rates & 1-Tap COD, 4-Stage Live Tracker, Direct Driver Call & Live Chat, PDF Invoice Downloads, Sidebar Drawer & History, Biometric Login). Built with fluid `AnimatedContent` slide/fade transitions and animated progress bar (`FastOutSlowInEasing`).
* **Official Order Tax Invoice Generation & PDF Download (`InvoiceGenerator.kt`, `InvoiceDialog`)**: Built official itemized invoice engine for Customer and Rider clarity. Integrates native Android `PrintManager` allowing 1-tap "Save as PDF" to device storage or printing without requiring sensitive storage permissions. Added social text sharing via WhatsApp and Email. Accessible from `TrackerScreen`, `CustomerOrderCard`, and `AdminOrderCard`.
* **Standardized Delivery Fee Calculation (`FeeConstants.kt`)**: Fixed delivery charge for Fuel (**Petrol, Diesel, High-Octane**) and LPG is permanently set to **Rs. 250.00** (Water: Rs. 50.00, 50% multi-item bundle discount) across `OrderDialog`, `OrderSummaryCard`, `TrackerScreen`, `showFareBreakdownDialog`, and official invoices.
* **Streamlined Address Input in `OrderDialog`**: Removed redundant "Saved Addresses (Quick Fill)" and "Save Current" chips to deliver a clean, clutter-free checkout experience.
* **Removed "Stay Updated on Your Fuel Delivery" Bell Icon & Dialog**: Removed the bell icon button from the Order Details header (`TrackerScreen`), removed the automatic prompt trigger from `MainActivity.kt`, and removed the notification banner card from `CustomerHomeScreen`.
* **Customer Order History Isolation & Admin Visibility**:
  - Regular customer: strictly views only their own orders (`getOrdersForCustomerFlow` with case-insensitive `LOWER(customerEmail) = LOWER(:email)`).
  - Administrator: `customerOrders` automatically streams `getAllOrdersFlow()`, viewing all users' orders and Admin's own orders on `CustomerOrderHistoryScreen` and Admin Dashboard with `[Admin Order]` badges and customer details.
* **Semantic Micro-Versioning**: Adopted versioning scheme `v2.3.0.1` (`versionCode = 4`) for minor patch updates, with `v2.3.x.x` reserved for major feature sets.

### Phase 10: Google Play Store Publication Compliance, Interactive Legal Viewers & Automated Version Lifecycle
* **Automated Version Lifecycle & Bump Rule**: Enforced strict policy in `AGENTS.md` to advance `versionCode` (incremented to `5`) and `versionName` (`2.3.1`) in `app/build.gradle.kts` on every code iteration.
* **Interactive In-App Legal Viewer (`TermsAndPrivacyDialog.kt`)**: Built dual-tab Jetpack Compose dialog presenting complete **Terms & Conditions** and **Privacy Policy**, with dynamic version badge (`v2.3.1 Build 5`), section headers, bullet points, and web browser redirection button.
* **Customer Registration Compliance**: Integrated mandatory "I agree to Terms & Conditions & Privacy Policy" checkbox with interactive clickable legal links on `AuthScreen`.
* **Rider Registration & Profile Compliance**: Connected Terms checkboxes on `AuthScreen` and `RiderCompleteProfileScreen` to open the full legal modal on tap.
* **Sidebar Drawer & Profile Integration**: Added "Terms & Privacy Policy" option and live version badge `Zyphuel v2.3.1 • Build 5` to `CustomerSidebarDrawer`.
* **Security Settings Legal Card**: Added a dedicated "Legal & Play Store Compliance" card in `SecuritySettingsScreen` with verified safety status badge (`Verified 🛡️`) and direct viewing buttons.
* **Target SDK 36 Permission Audit**: Added `android:maxSdkVersion="22"` to `GET_ACCOUNTS` in `AndroidManifest.xml` to prevent Play Console policy warnings on modern Android (API 23–36).
* **Full Production Legal Documents & Web Copy**:
  - `PRIVACY_POLICY.md` (root)
  - `TERMS_AND_CONDITIONS.md` (root)
  - `PLAY_STORE_DATA_SAFETY_AND_COMPLIANCE.md` (root)
  - `web/privacy-policy.html` (web-ready)
  - `web/terms-and-conditions.html` (web-ready)

### Phase 11: 10-Category Marketplace Architecture, Saved Vehicle Profiles & Typo-Tolerant Search (v2.4.1 Build 8)
* **10 Top-Level Categories & 35+ Subcategories**: Launched comprehensive automotive and mobility marketplace (`CategoryCatalogSeed`, `CategoryModels.kt`) with live OGRA fuel pricing, emergency roadside SOS, auto repair, mobile detailing, tyre repair, battery jumpstart/installation, lubricants, EV services, water delivery, and fleet management.
* **Customer Saved Vehicle Profiles ("My Vehicles")**: Added Room entity `VehicleEntity` and `VehicleDao` (Database version 12 at the time of this entry; current database version is 13 with `MIGRATION_12_TO_13` as of <font color="#10b981"><b>2026-10-23</b></font>) with multi-vehicle registration, fuel types, and dynamic service compatibility filtering.
* **Typo-Tolerant Global Search Engine**: Integrated Levenshtein edit-distance matching into `CategoryRepository.kt` with real-time `serviceSearchQuery` and `serviceSearchResults` StateFlows.
* **Location Coverage & Dynamic ETA Engine**: Implemented `LocationCoverageManager.kt` using real Haversine distance and zone mapping across Greater Lahore without mock/fake values.
* **Admin Category Control Tab**: Added Tab 8 in `AdminDashboardScreen` with instant live category availability toggles and pricing overrides.
* **Version Advancement**: Updated `versionCode = 8` and `versionName = "2.4.1"` in `app/build.gradle.kts`.

### Phase 12: Comprehensive 13-Step Interactive App Tour Overhaul & Modern Compose UI Polish (v2.4.2 Build 9)
* **Comprehensive 13-Step Tour Architecture (`SpotlightOverlay` & `homeTourSteps`)**: Upgraded the on-screen guided tour from an 8/11-step basic walkthrough to a comprehensive 13-stage tour covering 100% of app features (Welcome Overview, Live GPS Pinpoint & Sharing, Universal Typo-Tolerant Search, Emergency SOS Quick Actions, Saved Vehicles Profile, 10-Category Marketplace, 1-Tap COD Ordering, Live 4-Stage Delivery Stepper, Automated Gmail Receipts & PDF Invoices, Notification Alerts, Delivery Dashboard, Sidebar Menu, and Biometric Security).
* **Tesla & Apple Caliber Compose Polish (`SpotlightTour.kt`)**: Added top linear animated progress bar, category badge pills (`Surface`), actionable "💡 Pro Tip:" cards, smooth horizontal `AnimatedContent` slide & fade transitions between steps, and interactive clickable progress indicator dots (`state.jumpTo(targetIndex)`).
* **Help Center & Sidebar Integration**: Re-launchable anytime from both the Navigation Drawer (`Take a Guided Tour 🧭`) and the Help Center / Support Dialog (`Take Guided App Tour (13 Steps) 🧭`).
* **Test Suite Verification**: Updated `ZyphuelComprehensiveAppTest.kt` with 13-step integrity verification.
* **Version Advancement**: Advanced `versionCode = 9` and `versionName = "2.4.2"` in `app/build.gradle.kts`.

### Phase 14: Customer Home Screen & Visual Card Overhaul (v2.4.4 Build 11)
* **Delivery Location Card Overhaul (`user_location_active_card`)**: Modernized with a sleek deep ocean gradient (`#0F172A` -> `#0369A1`), pulsing live GPS telematics indicator, single top-right glassmorphic Share Location badge (`testTag("share_location_badge")` and `testTag("share_location_btn")`), vibrant primary `[ Auto Detect GPS ]` button (`#0284C7`), and clean `[ Change Pin ]` button. Removed redundant duplicate share button and low-contrast outlines.
* **Pill-Shaped Global Service Search Bar (`ServiceSearchBar`)**: Refactored to a modern `RoundedCornerShape(24.dp)` pill with subtle shadow elevation, circular search icon container, and 1-tap query clear button.
* **Quick Actions Bar Polish (`QuickActionsBar`)**: Upgraded to 24.dp pill shape with circular icon badges in brand blue, enhanced contrast, and zero label clipping for roadside assistance and emergency services.
* **Saved Vehicles Profile Card (`SavedVehiclesBar`)**: Refactored to a 16.dp rounded card with crisp subtle border and elevated vehicle management trigger.
* **De-Cluttered Marketplace Category Cards (`CategoryCard`)**: Removed repetitive `"Available Now"` green badge noise from all cards, reserving badges strictly for emergency/SOS services. Expanded card title layout to `minLines = 2, maxLines = 2` with 18.sp line height to completely eliminate text truncation (e.g., "Roadside Assistance" and "Auto Care & Detailing" now render with zero clipping).
* **Delivery Dashboard Clean Text**: Replaced developer-style button text `"View Full Customer Order History Screen 📜"` with clean `"View Full Order History →"`.
* **Elevated Past Order Cards (`CustomerPastOrderCard`)**: Upgraded to 16.dp rounded cards with soft pastel status pills (`#DCFCE7` / `#16A34A` for Completed/Delivered, `#FEE2E2` / `#DC2626` for Cancelled, `#FEF3C7` / `#D97706` for In-Progress) and tinted service icon containers.
* **Version Advancement**: Incremented `versionCode = 11` and `versionName = "2.4.4"` in `app/build.gradle.kts`.

### Phase 16: Comprehensive App Audit, Zero-Deletion Global Memory & Integrity Catalog (v2.6.4.0.0.05 Build 33)
* **Master App Audit & Global Memory File**: Created [`GLOBAL_AUDIT_AND_FEATURE_INTEGRITY.md`](/GLOBAL_AUDIT_AND_FEATURE_INTEGRITY.md) documenting 100% of working features, disconnected/dummy components, UX/safety recommendations, and missing feature blueprints.
* **Permanent Zero-Deletion Directive**: Formally locked in the hard user rule: zero deletions under any circumstances. All past and future work is strictly additive or connective.
* **Cataloged Disconnected Components**: Documented the disconnected state of the 10-Category Marketplace grid, "My Vehicles" launcher, Levenshtein search bar, rider GPS telematics stream in `LiveTrackingRepository`, and local-only chat state in `TrackerScreen`.
* **Missing Features Blueprint**: Mapped out Pakistani digital payments (JazzCash/EasyPaisa), Delivery Verification OTP, Vehicle Tank Capacity Guard, and Urdu language toggle.
### Phase 17: Multi-Language Engine, App-Wide Single Notice Enforcement & Settings Cleanup (v2.6.4.0.0.06 Build 34)
* **Security & Biometrics Cleanup**: Removed the "Legal & App Compliance" card from `SecuritySettingsScreen.kt` per user directive.
* **App-Wide Single-Time Startup Notice**: Bound the Early-Stage Startup Notice in `ProfileSettingsDialog` and `CustomerHomeScreen` to a unified persistent flag (`has_seen_startup_notice`). If dismissed anywhere, it will never show again anywhere in the app.
* **Profile Settings Cleanup**: Removed the "Saved Lahore Addresses" card and "Direct Lahore Support" card from `ProfileSettingsDialog`.
* **Multi-Language Architecture (`AppLanguageManager.kt`)**: Implemented dynamic localization engine supporting 14+ languages (English, Urdu اردو, Punjabi پنجابی, Sindhi سنڌي, Pashto پښتو, Arabic العربية, Persian فارسی, Turkish Türkçe, Spanish Español, French Français, German Deutsch, Chinese 中文, Hindi हिन्दी, Russian Русский) with persistent SharedPreferences storage (`app_language_code`), `MainViewModel` reactive state flow, quick-select regional chips, and a full language selection dialog.
* **Navigation Drawer Language Integration**: Added language indicator and quick-switcher item to `DrawerContent`.
### Phase 18: Admin Dashboard Current Category Spotlight & Persistent Biometric Lifecycle (v2.6.4.0.0.07 Build 35)
* **Admin Dashboard Current Category Spotlight (`AdminCategoryManagementTab`)**: Added a prominent "Current Category Overview Card" at the top of Tab 8 (Categories) in `AdminDashboardScreen` displaying the active category name, ID, icon, live operational toggle (Active/Inactive), delivery fee, response time, coverage area, and quick category switcher chips.
* **Biometric Authentication Lifecycle & Privacy Isolation**:
  - Disabled by default upon fresh install or un-enrolled accounts.
  - Strictly hidden for unregistered / first-time users (`!isRegister && isBioEnabled && !registeredEmail.isNullOrBlank()`).
  - Added infallible dual-layer persistence (`SecureStorageManager` with instance caching + `zyphuel_biometric_device_prefs`) so Keystore fluctuations never lose biometric enrollment or registered email.
  - Preserved biometric enrollment across logouts; updated `logout()` with role-based routing (`login_rider` / `login_customer`) and automatic state refresh.
  - Added 1-tap "Quick Biometric Login" card on `PortalSelectScreen` and 1-tap fingerprint login on `AuthScreen` for registered users.
* **Version Advancement**: Incremented `versionCode = 35` and `versionName = "2.6.4.0.0.07"` in `app/build.gradle.kts`.

### Phase 19: Rider Login Integration into Customer Login Sidebar & Portal Switching (v2.6.4.0.0.08 Build 36)
* **Customer Login Sidebar Navigation Drawer (`AuthDrawerContent`)**: Added a full Material 3 navigation drawer to the authentication screen (`AuthScreen`) accessible via the top-bar hamburger menu button (`testTag("auth_sidebar_menu_btn")`).
* **"Switch as Rider" Sidebar Card & Item**: Prominently displays "Switch as Rider" (`testTag("sidebar_switch_as_rider")`) with motorcycle icon and fleet badge inside the customer login sidebar. Clicking it immediately closes the drawer and redirects the user to the Rider Login Form (`login_rider`).
* **Top-Bar Quick Switch Action (`switch_as_rider_top_btn`)**: Added a 1-tap surface chip button on the customer login top bar beside the Back button for instantaneous switching to the rider login form without opening the drawer.
* **Customer In-App Drawer Integration (`DrawerContent`)**: Added "Switch as Rider" under "ACCOUNT & SETTINGS" in the main customer drawer so logged-in customers can switch straight to rider login anytime.
* **Strict App Versioning & Zero-Deletion**: Bumped `versionCode = 36` and advanced `versionName = "2.6.4.0.0.08"` in `app/build.gradle.kts`. Maintained zero deletions of existing code or portals.

### Phase 20: Home Marketplace Wiring, Typo-Tolerant Search, My Vehicles Launcher & Admin Dev-Tool Triggers (v2.6.4.0.0.09 Build 37)
* **10-Category Marketplace Grid Now Visible (`CustomerHomeScreen`)**: Rendered `CategoryGridSection` in the home `LazyColumn` immediately after the Doorstep Services section. Tapping any category opens the existing `CategoryDetailModal`. The full 10-category / 35+ subcategory catalog is no longer invisible.
* **Global Typo-Tolerant Service Search Wired**: Rendered `ServiceSearchBar` directly below the Delivery Location card, bound to `viewModel.serviceSearchQuery` / `serviceSearchResults` / `searchServices()` / `clearServiceSearch()`. Selecting a result clears the query and opens its parent category.
* **"My Vehicles" Launcher Connected**: `SavedVehiclesBar` is now rendered on the home screen and its `onOpenMyVehicles` callback sets `showMyVehiclesDialog = true`, opening the already-functional `MyVehiclesDialog` (Room `VehicleEntity`). This was the previously missing launcher.
* **Admin ASO & FCM Console Triggers**: Added two TopAppBar icon buttons to `AdminDashboardScreen` (`admin_aso_btn` → `showAsoDialog`, `admin_fcm_btn` → `showFcmDialog`), giving the pre-existing dialogs their first entry points.
* **Guided-Tour Index Preservation**: The search bar and vehicles bar share a single `LazyColumn` item so the guided-tour scroll indices stayed stable; only the "Delivery History" step's `revealItem(4)` → `revealItem(6)` needed updating for the new category-grid item.
* **Version Advancement**: Incremented `versionCode = 37` and `versionName = "2.6.4.0.0.09"`. Build verified (`assembleDebug` SUCCESSFUL).

### Phase 21: Startup Crash Resolution, Zero Data Leak Safeguards & Tiered Delivery Rates (v2.6.4.0.0.16 Build 44)
* **Startup Crash Resolution (`NullPointerException` on `_securityReport`)**:
  - Eliminated the instant app-close bug on launch caused by calling `refreshSecurityAndBiometricStates(application)` inside `MainViewModel.init` before the biometric and security `MutableStateFlow` properties were initialized.
  - Reorganized all StateFlow definitions to the top of `MainViewModel`, removed the premature call from `init`, and wrapped `refreshSecurityAndBiometricStates` in defensive `try-catch`.
* **Zero Data Leak & Anti-Breach Safeguards (`DebugLogger.kt`)**:
  - Added regex-based automatic credential and secret redaction (`[REDACTED]`) to `DebugLogger.kt` covering passwords, session tokens, API keys, hashes, and auth tokens.
  - Enforced strict project confidentiality policy forbidding user/admin data leakage under any prompt or instruction.
* **Tiered Fuel Delivery Rates (Petrol, Diesel, High-Octane)**:
  - **5 Liters**: Rs. 280 Delivery Fee.
  - **10 Liters**: Rs. 300 Delivery Fee.
  - **15 Liters (Max Limit)**: Rs. 350 Delivery Fee.
  - Capped maximum fuel volume per order at **15 Liters** across `FeeConstants.kt`, `OrderDialog`, and `MainViewModel.placeOrder`.
* **Water and LPG Gas Unavailability**:
  - Pure Drinking Water and LPG Gas Cylinders are strictly marked as UNAVAILABLE across all sectors. Orders for these two products are blocked in UI and ViewModel.

### Phase 22: Permanent Removal of Rider Login & Switch as/to Rider (v2.6.4.0.0.17 Build 45)
* **Permanent Elimination of Rider Login**:
  - Removed "Button 2: Rider Portal" and "Rider Login" button (`portal_select_rider_btn`, `rider_login_portal_btn`) from `PortalSelectScreen`.
  - Removed Rider Biometric Login button (`portal_bio_login_rider_btn`) from `PortalSelectScreen`.
  - Configured `SplashScreen` to route directly to `login_customer` on startup when unauthenticated.
  - Locked down routing: `"login_rider"` in `MainActivity` redirects directly to `login_customer`.
  - Hardened `logout()` in `MainViewModel` to strictly route to `login_customer` for all roles.
* **Permanent Removal of Switch as Rider**:
  - Removed "Switch as Rider" card (`sidebar_switch_as_rider`) and sidebar item (`auth_sidebar_switch_as_rider_item`) from `AuthSidebarContent`.
  - Removed "Switch as Rider" quick switch chip button (`switch_as_rider_top_btn`) from `AuthScreen` top bar.
  - Removed "Switch as Rider" role switcher button (`sidebar_switch_as_rider`) from the main customer in-app navigation drawer (`DrawerContent`).
  - Updated all rider register callback and bottom links to navigate to customer login.

### Phase 23: Complete Gas & Water Removal, Sidebar Active Orders & Admin Rider Eradication (v2.6.4.0.0.18 Build 46)
* **Permanent Eradication of LPG Gas & Pure Water**:
  - Removed `lpg_sealed_cylinder` from `CategoryModels.kt` subcategories.
  - Removed Category 9 (`water_delivery`) completely from catalog and dynamic pricing sync.
  - Removed Gas/Water chips from `QuickActionsBar`, replacing with Auto Repair, Roadside SOS, Battery Jump.
  - Removed LPG/Water state and warning cards from `OrderDialog`.
  - Removed LPG/Water price ticker cards from `HomeScreen`.
  - Removed LPG/Water input fields from `AdminDashboardScreen` fuel pricing tab.
* **Customer Sidebar "Active Orders" (All Orders Visibility)**:
  - Renamed drawer item label from "My Active Orders" to **"Active Orders"** (`nav_active_orders`).
  - Switched `MyOrdersDialog` to collect `viewModel.allOrders`, displaying all active orders in the app.
  - Updated title to "Active Orders" and badge to "Total Orders: ${orders.size}".
* **Complete Eradication of Riders from Admin Dashboard**:
  - Removed "Riders" stat card and rider approval/management tab (Tab 1).
  - Re-indexed 8 tabs: Analytics, Customers, Orders, Feedback, Fuel Prices, Email Gateway, Audit Logs, Categories.
  - Removed rider delivery attribution from Customer Feedback cards.
  - Updated Analytics dashboard to show Completed Orders and Canceled Orders instead of rider counters.
  - Updated Email Gateway banner to remove rider dispatch mentions.
* **Rider Login & Switch as/to Rider Cleanups**:
  - Removed rider role switch block from `DrawerContent` and `AuthSidebarContent`.
  - Removed `nav_switch_rider` from `AppLanguageManager.kt`.
  - Removed LPG Gas from `PortalSelectScreen` description.
* **Version Advancement**: Incremented `versionCode = 46` and advanced `versionName = "2.6.4.0.0.18"`.

### Phase 24: Fixed Retail Fuel Price Pump Margin Update to Rs. 5.00/L (v2.6.4.0.0.19 Build 47)
* **Pump Surcharge / Margin Adjustment (Rs. 2.50/L ➔ Rs. 5.00/L)**:
  - Updated `FeeConstants.PETROL_PUMP_RATE_SURCHARGE` to `5.00` (Double).
  - Updated `FeeConstants.PETROL_PUMP_RATE_SURCHARGE_FLOAT` to `5.00f` (Float).
  - Updated `FeeConstants.getPumpRate(baseRate)` to consistently add Rs. 5.00/L across all fuel types (Petrol, Diesel, High-Octane).
  - Synchronized `CategoryRepository.syncLiveFuelPrices()` with current OGRA retail pump prices (0.00 markup).
* **UI & Showcase Card Synchronization**:
  - Updated fallback live fuel rates in `CategoryComponents.kt`:
    - Petrol: Rs. 328.00/L (OGRA retail pump price)
    - Diesel: Rs. 358.00/L (OGRA retail pump price)
    - High-Octane: Rs. 399.00/L (OGRA retail pump price)
  - Replaced legacy Gas chip in hero fuel showcase with High-Octane chip displaying `liveOctane`.
* **Unit Testing & Verification**:
  - Updated unit tests in `FuelPumpPricingTest.kt` validating that `getPumpRate` returns OGRA retail pump prices (0.00 markup) and grand total calculations are accurate.
### Phase 25: Strict 15L Delivery Cap, Tiered Delivery Pricing & Final Gas/Water Removal (v2.6.4.0.0.21 Build 49)
* **Strict 15 Liters Maximum Volume Cap**:
  - Enforced a hard limit of 15 Liters for doorstep fuel delivery (Petrol, Diesel, High-Octane) across `OrderDialog`, steppers, full-tank presets, and `MainViewModel.placeOrder()`.
  - All orders exceeding 15 Liters are strictly prevented and rejected.
* **Tiered Doorstep Delivery Rates**:
  - Standardized delivery fee structure in `FeeConstants.kt`:
    - Up to 5 Liters: Rs. 280.00 (`FUEL_DELIVERY_FEE_5L`)
    - Up to 10 Liters: Rs. 300.00 (`FUEL_DELIVERY_FEE_10L`)
    - Up to 15 Liters: Rs. 348.00 (`FUEL_DELIVERY_FEE_15L`)
  - Integrated across `MainViewModel`, `InvoiceGenerator`, and order history summaries.
* **Complete Deprecation & Blocking of Pure Water and LPG Gas**:
  - Pure Water and LPG Gas are permanently unavailable and rejected.
  - Purged all residual references in `Screens.kt` (hero banners, service cards, tour guides, ASO marketing metadata, Schema JSON-LD, `/llms.txt`, and viral share copy).
  - Purged AI Support Gemini prompts and offline fallback rules in `MainViewModel.kt` to focus exclusively on Euro-V Petrol, High Speed Diesel, and High-Octane 97.
* **Legal & Compliance Synchronization**:
  - Updated `PRIVACY_POLICY.md` and `TERMS_AND_CONDITIONS.md` to Build 49 with prominent disclosures of the 15L safety cap and unavailability of Water/LPG.
  - Verified `TermsAndPrivacyDialog.kt` alignment.
* **Version Advancement & Verification**:
  - Incremented `versionCode = 49` and advanced `versionName = "2.6.4.0.0.21"` in `app/build.gradle.kts`.
  - Full project compilation (`compileDebugKotlin`) and unit tests (`testDebugUnitTest`) verified green.

### Phase 26: Secret Hardening & Untracking Sensitive Google Credentials (v2.6.4.0.0.22 Build 50)
* **API Key & Secret Isolation**:
  - Untracked `app/google-services.json` from git repository index to permanently eliminate Google API key public leak alerts.
  - Added strict ignore rules in `.gitignore` for `app/google-services.json`, `*.jks`, `*.keystore`, and `my-upload-key.jks`.
  - Added sanitized `app/google-services.json.example` public configuration template with placeholder tokens.
  - Retained local `app/google-services.json` on disk to ensure 100% uninterrupted local builds and Firebase sync.
* **Version Advancement & Verification**:
  - Incremented `versionCode = 50` and advanced `versionName = "2.6.4.0.0.22"` in `app/build.gradle.kts`.

### Phase 27: Universal Version Synchronization & Documentation Modernization (v2.6.4.0.0.23 Build 51)
* **Repository Metadata & Badges Synchronization**:
  - Aligned top hero badges, subtitle tags, and version statements in `README.md`, `PLAY_STORE_DATA_SAFETY_AND_COMPLIANCE.md`, `PRIVACY_POLICY.md`, `TERMS_AND_CONDITIONS.md`, and `GLOBAL_AUDIT_AND_FEATURE_INTEGRITY.md` to `v2.6.4.0.0.23 (Build 51)`.
  - Replaced outdated "Clean Water" ecosystem subtitle in `README.md` with "Pakistan's Premier On-Demand Fuel & Clean Energy Ecosystem" in strict accordance with Water & LPG service unavailability rules.
  - Updated key feature entries in `README.md` to reflect official tiered fuel delivery fees (5L: Rs. 280, 10L: Rs. 300, 15L Max: Rs. 350) and strict 15L volume cap.
* **Automation Modernization**:
  - Upgraded `github.bat` to dynamically read `versionName` directly from `app/build.gradle.kts` instead of relying on hardcoded release strings.
* **Version Advancement & Release Sync**:
  - Incremented `versionCode = 51` and advanced `versionName = "2.6.4.0.0.23"` in `app/build.gradle.kts`.
  - Maintained zero leak guarantee, `.gitignore` secret isolation, and Room DB schema integrity.

### Phase 28: Per-Liter Tiered Delivery Rates, Pump Rate Markup Constant, Operating Hours Gate & Trading-Style Graph (v2.6.4.0.0.24 Build 52) — <font color="#10b981"><b>2026-10-09</b></font>
* **Tiered Doorstep Delivery Rates per Liter (<font color="#10b981"><b>2026-10-09</b></font>)**:
  - Configured in `FeeConstants.kt` and `calculateFuelDeliveryFee()`:
    - 1 to 10 Liters (including 5L, 7L, 10L): Flat <font color="#10b981"><b>Rs. 300.00</b></font>
    - 11 Liters: <font color="#10b981"><b>Rs. 320.00</b></font>
    - 12 Liters: <font color="#10b981"><b>Rs. 340.00</b></font>
    - 13 Liters: <font color="#10b981"><b>Rs. 341.00</b></font>
    - 14 Liters: <font color="#10b981"><b>Rs. 380.00</b></font>
    - 15 Liters (Strict Max Cap): <font color="#10b981"><b>Rs. 400.00</b></font>
  - Linear formula: `300.00 + (liters - 10) * 20.00` for liters in 11..15.
  - Enforced consistently in `FeeConstants`, `MainViewModel`, `Screens.kt` (`OrderDialog`), and `TermsAndPrivacyDialog.kt`.
* **Standardized Pump Rate Markup Constant (<font color="#10b981"><b>2026-10-09</b></font>)**:
  - Defined `FeeConstants.PUMP_RATE_MARKUP = 0.00` (Double) and `FeeConstants.PUMP_RATE_MARKUP_FLOAT = 0.00f` (Float) — website rates already include Rs. 5.00/L margin, so no second markup is applied.
  - Applied directly over official OGRA ex-depot base rates for Super Euro-V Petrol, Euro-V Diesel, and High-Octane 97 (`finalRate = ograBase + 5.00`).
  - Zero debug text or markup surcharge labels rendered to customers; UI displays strictly the final pump rate.
* **Delivery Operating Hours & Order Placement Gate (<font color="#10b981"><b>2026-10-09</b></font>)**:
  - Created `DeliveryOperatingHoursManager.kt` using Pakistan Standard Time (`Asia/Karachi`, UTC+5):
    - **Monday – Thursday**: <font color="#10b981"><b>10:00 AM – 08:00 PM PKT</b></font>
    - **Friday**: <font color="#10b981"><b>10:00 AM – 06:00 PM (Break 01:00 PM – 02:00 PM) PKT</b></font>
    - **Saturday – Sunday**: <font color="#10b981"><b>10:00 AM – 04:00 PM PKT</b></font>
  - UI Gate: Hides "Order Now" FloatingActionButton (`home_fab`) and modal confirmation buttons (`confirmButton`) when outside operating hours.
  - Order History: Hides "Reorder 🔁" button on past orders when outside operating hours.
  - Category Cards: Toast prompt informing customer of operational hours if attempting to click fuel products when closed.
  - Hard Guard in ViewModel: `MainViewModel.placeOrder()` checks `isDeliveryOpen` and rejects submissions with user-facing message if outside hours.
  - Live Status Banner: Renders open/closed status card with operational windows directly on `CustomerHomeScreen`.
* **Trading-Style Codebase Movement Graph Engine (<font color="#10b981"><b>2026-10-09</b></font>)**:
  - Upgraded `scripts/generate_github_graph.js` to pure code-based dynamic visualization (Zero static SVG files).
  - Directly parses `git log --numstat` to evaluate code churn (+/- lines, files changed) and classifies each update as Major Shift, Moderate Shift, or Minor Shift.
  - Dynamically renders native GitHub Mermaid `xychart-beta`, Mermaid `gitGraph`, and ASCII/Unicode Trading Terminal directly into `README.md`.
  - Automatically updates on every Git commit via `.git/hooks/pre-commit`, `github.bat`, and GitHub Actions.
* **Testing & Verification (<font color="#10b981"><b>2026-10-09</b></font>)**:
  - Created unit tests in `FuelPumpPricingTest.kt` validating markup calculations, all per-liter tiered rates (5L, 7L, 10L, 11L, 12L, 13L, 14L, 15L), and all operating schedule boundaries across days of week and times of day.
  - 100% test pass verified across full suite.
* **Version Advancement & Release Sync (<font color="#10b981"><b>2026-10-09</b></font>)**:
  - Incremented `versionCode = 52` and advanced `versionName = "2.6.4.0.0.24"` in `app/build.gradle.kts`.

### Phase 29: Git Push, Rebase & Velocity Graph Sync Conflict Immunity Engine (v2.6.4.0.0.25 Build 53) - <font color="#10b981"><b>2026-10-09</b></font>
* **Problem Solved**: GitHub Actions bot commits to `main` caused race conditions with local `github.bat` commits, triggering merge conflicts in `README.md` on every rebase.
* **Solution Implemented**:
  - Configured `.gitattributes` with `README.md merge=ours` and registered `git config merge.ours.driver true`.
  - Upgraded `github.bat` with upstream pre-fetch, automatic stash and rebase before committing, and automated `-X ours` recovery on push failures.
  - Added `[skip ci]` flag to automatic `github.bat` commits to break the CI commit loop.
  - Sanitized `scripts/generate_github_graph.js` to automatically ensure merge driver configuration and strip conflict markers.
* **Version Advancement**: Incremented `versionCode = 53` and advanced `versionName = "2.6.4.0.0.25"` in `app/build.gradle.kts`.

### Phase 30: Strict Admin Password Git Exclusion & Zero-Leak Credential Isolation (v2.6.4.0.0.26 Build 54) - <font color="#10b981"><b>2026-10-09</b></font>
* **Problem Solved**: Ensured that the admin login password and credentials files can NEVER be pushed to GitHub or revealed to anyone cloning the repository.
* **Solution Implemented**:
  - Enhanced `.gitignore` with comprehensive exclusions (`*admin*password*`, `admin-credentials.properties`, `app/admin-credentials.properties`, `admin_credentials.json`, `*admin_pass*`, `admin_password.txt`, `.admin.env`).
  - Created unpopulated public template `app/admin-credentials.properties.example` for public clones.
  - Decoupled admin credentials to git-ignored `app/admin-credentials.properties` and injected dynamically into `SecurityCrypto.kt` via `BuildConfig.MASTER_ADMIN_HASH`.
* **Version Advancement**: Incremented `versionCode = 54` and advanced `versionName = "2.6.4.0.0.26"` in `app/build.gradle.kts`.

### Phase 31: Transition to Sequential Micro-Versioning Standard (v0.0.0.0.0.100 Build 100) — <font color="#10b981"><b>2026-11-18</b></font>
* **Standardized 6-Segment Version Progression (`0.0.0.0.0.XXX`)**:
  - Established new baseline version **`0.0.0.0.0.100` (Build 100)** across Android, iOS, and all documentation.
  - Locked in the user-directed sequential increment model:
    - Initial baseline: `0.0.0.0.0.100` (Build 100)
    - First completed change: `0.0.0.0.0.101` (Build 101)
    - Second completed change: `0.0.0.0.0.102` (Build 102)
    - Third completed change: `0.0.0.0.0.103` (Build 103)
    - Next completed change: `0.0.0.0.0.104` (Build 104)
  - Synchronized `version.properties`, `scripts/sync_versions.py`, `rules.md`, `MEMORY.md`, `AGENTS.md`, `rule.md`, `CLAUDE.md`, and all `.md` files in accordance with the memory persistence command.

---


## 🗄️ Database Entity Schema Reference
* `UserEntity`: `email` (PK), `name`, `passwordHash`, `role`, `phoneNumber`, `residentialAddress`, `isVerified`.
* `OrderEntity`: `id` (PK), `customerEmail`, `customerName`, `serviceType`, `fuelVolumeLiters`, `totalAmountPkr`, `status`, `assignedRiderEmail`, `assignedRiderName`, `deliveryAddress`, `etaMinutes`, `rating`, `feedback`.
* `AuditLogEntity`: `id` (PK), `timestamp`, `action`, `performedBy`, `details`.
* `NotificationEntity`: `id` (PK), `timestamp`, `title`, `message`, `targetRole`, `isRead`.
