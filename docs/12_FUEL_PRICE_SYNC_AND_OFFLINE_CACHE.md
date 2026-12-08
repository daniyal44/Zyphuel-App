# Fuel Price Sync & Offline Cache

## Sources

Fuel prices are read from the officially published Pakistani retail rates of five
independent publishers and **cross-checked** before anything is shown
(`PakistanFuelPriceSources.kt` on Android, the `PakistanFuelPriceSources` enum in
`ios/Zyphuel/Core/Services/FuelPriceService.swift`):

| Publisher | Endpoint | What is read |
|---|---|---|
| PSO | `psopk.com/en/fuels/fuel-prices` | `PREMIER EURO 5`, `HI-CETANE DIESEL EURO 5` rows, plus the per-city `Octane Euro 5` table |
| Shell Pakistan | `shell-station-price-board.model.json` | AEM model JSON carrying the `Product` / `Rs/Litre` table as escaped HTML |
| Attock Petroleum (APL) | `apl.com.pk/locator-data/GasStations.js` | Per-station `PMGPrice` / `HSDPrice` feed (median station price) |
| PetrolRateToday.pk | `petrolratetoday.pk` | `<main data-price-state="YYYY-MM-DD/<petrol>">` plus the diesel card |
| HamariWeb Finance | `hamariweb.com/finance/petrol-prices-in-pakistan/` | Petrol/diesel figures in the page summary |

**Consensus rule.** Petrol and High-Speed Diesel are countrywide ceiling prices, so
the largest cluster of quotes within Rs. 1.50 of each other wins and at least two
publishers must agree. The cluster's **median** is displayed, so a single outlier
(an APL station-level feed, a stale mirror) can never move the price. Hi-Octane is
quoted city by city, so PSO's row for the depot city (`Lahore`) is used.

These are already final pump retail rates, so `PUMP_RATE_MARKUP = 0.00` and no
markup is ever added.

| Fuel | Rate (08-Dec-2026) | Agreeing publishers |
|---|---|---|
| Petrol (Premier Euro 5) | Rs. 315.00/L | PSO, Shell, PetrolRateToday, HamariWeb |
| Diesel (Hi-Cetane Euro 5) | Rs. 341.00/L | PSO, Shell, PetrolRateToday, HamariWeb |
| High-Octane (Euro 5, Lahore) | Rs. 385.00/L | PSO |

**Change history (2026-12-08):** the app previously mirrored the Zyphuel website's
`317/336/350`, which had drifted from the market (diesel was Rs. 5 low, Hi-Octane
Rs. 35 low). The app now fetches and cross-checks the five official/aggregator
publishers above. Every price change is detected on the next sync.

**Historical note (pre-2026-12-08):** PSO and Shell were once excluded as
"JS SPAs that return empty HTML". That is no longer true — PSO serves a
server-rendered table and Shell exposes an AEM `model.json` — and both are now
first-class sources.

## Offline-first behaviour

Prices are cached locally after every **successful live fetch**. A failed or partial
fetch never overwrites a good cache, so the app always shows the newest rates it has
seen, even with no connection.

### Android

| Component | Responsibility |
|---|---|
| `PakistanFuelPriceSources.kt` | Fetches all five publishers in parallel and returns the cross-checked consensus. |
| `AuthorizedFuelPriceService.kt` | Wraps the consensus fetch; `readCachedPrices()` / `persistPrices()` own the cache; falls back to the Zyphuel website JSON → `/order` → cache → last verified constants. |
| SharedPreferences `zyphuel_prices` | Offline cache: `petrol`, `diesel`, `high_octane`, `price_last_updated`, `price_source`, `price_is_live`, `price_effective_date`, `price_last_attempt`. |
| `FuelPriceWorker` | Fetches on launch and every 4 hours (network-constrained WorkManager). Persists and pushes to Firestore **only when the fetch is live**, and notifies **only when a rate actually moved** (`Petrol ↑/↓ Rs. old → new`). |
| `FuelPriceConnectivityMonitor` | Registers a default `NetworkCallback`; on network availability it enqueues a throttled, unique immediate sync. |
| `MainViewModel` | Seeds missing cache values additively, restores the cached prices on startup, and observes Firestore + SharedPreferences changes. |

### iOS

| Component | Responsibility |
|---|---|
| `FuelPriceService.swift` | Fetches the same five publishers with the same consensus rule; returns `isLive = false` on failure. |
| `FuelPriceSyncManager.swift` | Persists live rates in `UserDefaults` using the Android key names, runs a 4-hour loop, and uses `NWPathMonitor` to sync the moment connectivity returns. |
| `SystemConfigService.swift` | Starts from the cached rates and persists `system_config/fuel_rates` snapshots for offline relaunches. |

### Sync triggers

1. App launch (immediate).
2. Every 4 hours in the background (configurable from the admin panel, 1–24h).
3. Connectivity restored (Android `NetworkCallback`, iOS `NWPathMonitor`).
4. Manual admin "sync now".

Firestore `system_config/fuel_rates` remains the cross-device channel; each platform
refreshes from the publishers independently and never regresses to an older snapshot.

## Updating prices

```bash
# Show every publisher's quote and the resulting consensus
python scripts/sync_fuel_prices.py --report
# or verify end-to-end
python test_fuel_apis.py

# Fetch the consensus and update every canonical reference
python scripts/sync_fuel_prices.py --fetch
# or on Windows
sync_fuel_prices.bat

# Verify Android/iOS/test constants agree
python scripts/sync_fuel_prices.py --check

# Manual values (all three required, range 150–600)
python scripts/sync_fuel_prices.py --set 315.00 341.00 385.00
```

After a price change, bump the app version with
`python scripts/sync_versions.py --bump` and rebuild both platforms.

## Verification

```bash
python test_fuel_apis.py
python scripts/sync_fuel_prices.py --report
python scripts/sync_fuel_prices.py --check
./gradlew :app:testDebugUnitTest
```
