# Fuel Price Comparison — App vs Website vs Search Engine

Last verified: **2026-12-05** using the website's own data files
(`zyphuel-react/public/fuelPricesLive.json` and `zyphuel-react/src/data/fuelPrices.js`).

## Root cause of the mismatch

The authorized website already adds **Rs. 5.00/L** to its base rates:

- Website base: `312 / 331 / 345`
- Website displayed/customer price: `312+5 / 331+5 / 345+5` = **317 / 336 / 350**

The app was fetching the website's **already-final** displayed prices and then adding
another Rs. 5.00/L, producing **322 / 341 / 355** — a double markup.

## Corrected comparison

| Source | Petrol | Diesel | High-Octane |
|---|---:|---:|---:|
| Website JSON base (`fuelPricesLive.json`, 04-Dec-2026) | 312.00 | 331.00 | 345.00 |
| Website markup | +5.00 | +5.00 | +5.00 |
| **Website displayed / customer price** | **317.00** | **336.00** | **350.00** |
| **App display (new code)** | **317.00** | **336.00** | **350.00** |
| **Search-engine structured data** (`index.html`) | **317.00** | **336.00** | **350.00** |
| App vs website | ✅ Match | ✅ Match | ✅ Match |
| App vs search engine | ✅ Match | ✅ Match | ✅ Match |

## What changed (2026-12-05)

| Component | Old behaviour | New behaviour |
|---|---|---|
| Android `FeeConstants.PUMP_RATE_MARKUP` | `5.00` added to fetched price | `0.00` — fetched price is final |
| iOS `PricingEngine.pumpRateMarkup` | `5.00` added | `0.00` — fetched price is final |
| App price source | `/order` visible price + Rs. 5 | `/fuelPricesLive.json` base + website Rs. 5, or `/order` final as-is |
| Cached prices | Old base-rate cache | Migrated once to final website prices (v14) |
| SEO JSON-LD | 315 / 346 / 353 | 317 / 336 / 350 |
| App defaults/catalog | 310 / 341 / 348 | 317 / 336 / 350 |

## Search-engine note

`index.html` now publishes **317 / 336 / 350** with `dateModified: 2026-12-05`.
Google/Bing may keep the old snippet until they re-crawl. Request re-indexing in
Google Search Console and Bing Webmaster Tools. The live website itself
(`zyphuel-react`) already renders `base + 5` from `FuelPriceContext`, so it matches.

## Website repo note

The website source lives outside this app repo at
`D:\Games\New folder-web\zyphuel-react`. Its live JSON already carries diesel `331.00`,
but the SSR/fallback value in `src/data/fuelPrices.js` is diesel `340.00` → fallback
display `345.00`, which can appear in prerendered/search snapshots while the app shows
`336.00`. Change that fallback to **`diesel: 331.00`** so prerender, live JSON, app and
search engines all agree. A ready-to-run helper is included:
`fix-website-price-fallback.bat`.

## Verify

```powershell
python test_fuel_apis.py
python scripts/sync_fuel_prices.py --check
```

## Rule going forward

- **Website owns the Rs. 5.00/L markup.**
- **App displays the website's final price as-is.**
- Never add Rs. 5.00/L a second time in the app.
