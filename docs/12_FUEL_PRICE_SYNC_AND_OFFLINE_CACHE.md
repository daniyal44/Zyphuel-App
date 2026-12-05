# Fuel Price Sync & Offline Cache

## Authorized source

The only price source is the authorized Zyphuel website:

```
https://zyphuel.netlify.app/order
```

Shell, PSO, Fuel Track Mate and third-party aggregators are prohibited and are never
contacted. They are JavaScript SPAs that return empty HTML to server-side requests and
are not a dependable integration target.

The website publishes a self-hosted JSON (base rates) and renders final prices with its
own Rs. 5.00/L markup (`WEBSITE_PUMP_MARKUP = 5.00`). The app displays those final
prices as-is (`PUMP_RATE_MARKUP = 0.00`).

| Fuel | Website base (JSON) | Website final / app display |
|---|---|---|
| Petrol (Premier Euro 5) | Rs. 312.00/L | Rs. 317.00/L |
| Diesel (Hi-Cetane Euro 5) | Rs. 331.00/L | Rs. 336.00/L |
| High-Octane (Euro 5) | Rs. 345.00/L | Rs. 350.00/L |

**Change history (2026-12-05):** the app originally added a second Rs. 5.00/L, producing
322/341/355. That double markup was removed: the website owns the markup, and the app
now mirrors the website's final 317/336/350 exactly.

## Offline-first behaviour

Prices are cached locally after every **successful live fetch**. A failed or partial
fetch never overwrites a good cache, so the app always shows the newest rates it has
seen, even with no connection.

### Android

| Component | Responsibility |
|---|---|
| `AuthorizedFuelPriceService.kt` | Fetches/parses the website; `readCachedPrices()` / `persistPrices()` own the cache. |
| SharedPreferences `zyphuel_prices` | Offline cache: `petrol`, `diesel`, `high_octane`, `price_last_updated`, `price_source`, `price_is_live`, `price_effective_date`, `price_last_attempt`. |
| `FuelPriceWorker` | Fetches on launch and every 4 hours (network-constrained WorkManager). Persists and pushes to Firestore **only when the fetch is live**. |
| `FuelPriceConnectivityMonitor` | Registers a default `NetworkCallback`; on network availability it enqueues a throttled, unique immediate sync. |
| `MainViewModel` | Seeds missing cache values additively, restores the cached prices on startup, and observes Firestore + SharedPreferences changes. |

### iOS

| Component | Responsibility |
|---|---|
| `FuelPriceService.swift` | Fetches/parses the same website; returns `isLive = false` on failure. |
| `FuelPriceSyncManager.swift` | Persists live rates in `UserDefaults` using the Android key names, runs a 4-hour loop, and uses `NWPathMonitor` to sync the moment connectivity returns. |
| `SystemConfigService.swift` | Starts from the cached rates and persists `system_config/fuel_rates` snapshots for offline relaunches. |

### Sync triggers

1. App launch (immediate).
2. Every 4 hours in the background (configurable from the admin panel, 1–24h).
3. Connectivity restored (Android `NetworkCallback`, iOS `NWPathMonitor`).
4. Manual admin "sync now".

Firestore `system_config/fuel_rates` remains the cross-device channel; the website is
the source of truth and every platform refreshes from it independently.

## Updating prices

```bash
# Fetch the authorized website and update every canonical reference
python scripts/sync_fuel_prices.py --fetch
# or on Windows
sync_fuel_prices.bat

# Verify Android/iOS/test constants agree
python scripts/sync_fuel_prices.py --check

# Manual values (all three required, range 150–600)
python scripts/sync_fuel_prices.py --set 317.00 336.00 350.00
```

After a price change, bump the app version with
`python scripts/sync_versions.py --bump` and rebuild both platforms.

## Verification

```bash
python test_fuel_apis.py
python scripts/sync_fuel_prices.py --check
./gradlew :app:testDebugUnitTest
```
