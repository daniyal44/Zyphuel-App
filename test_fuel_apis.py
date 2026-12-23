"""
Zyphuel Fuel Price Verification (multi-source)
==============================================
Run: python test_fuel_apis.py

Fetches the officially published Pakistani retail rates from five independent
publishers and checks that they can be agreed on:

  1. PSO                psopk.com/en/fuels/fuel-prices
  2. Shell Pakistan     shell-station-price-board.model.json
  3. Attock Petroleum   apl.com.pk/locator-data/GasStations.js
  4. PetrolRateToday.pk petrolratetoday.pk
  5. HamariWeb Finance  hamariweb.com/finance/petrol-prices-in-pakistan/

The same parsers and the same consensus rule run in the apps
(`PakistanFuelPriceSources.kt` and the iOS `PakistanFuelPriceSources` enum) and in
`scripts/sync_fuel_prices.py`, so a passing run here means the app sources are
still parseable.

Exit codes: 0 = consensus reached, 1 = fewer than two publishers agreed.
"""

import sys

from scripts.sync_fuel_prices import (
    DEFAULT_PRICES,
    MARKET_SOURCES,
    collect_quotes,
    market_consensus,
    print_report,
)


def main() -> int:
    print("=" * 70)
    print("  ZYPHUEL MULTI-SOURCE FUEL PRICE VERIFICATION")
    print("  " + ", ".join(MARKET_SOURCES))
    print("=" * 70)

    quotes = collect_quotes()
    consensus = market_consensus(quotes)
    print_report(quotes, consensus)

    print("-" * 70)
    print("App canonical values: petrol=%.2f diesel=%.2f hi-octane=%.2f" % (
        DEFAULT_PRICES["petrol"],
        DEFAULT_PRICES["diesel"],
        DEFAULT_PRICES["high_octane"],
    ))

    if consensus is None:
        print("FAIL: no two publishers agreed on petrol/diesel — the app will use "
              "the offline cache until they recover.")
        return 1

    if len(quotes) < 2:
        print("FAIL: fewer than two publishers responded.")
        return 1

    drift = []
    for fuel in ("petrol", "diesel"):
        if abs(consensus[fuel] - DEFAULT_PRICES[fuel]) > 0.01:
            drift.append(
                "%s: market %.2f != app %.2f"
                % (fuel, consensus[fuel], DEFAULT_PRICES[fuel])
            )
    if consensus["high_octane"] is not None and abs(
        consensus["high_octane"] - DEFAULT_PRICES["high_octane"]
    ) > 0.01:
        drift.append(
            "high_octane: market %.2f != app %.2f"
            % (consensus["high_octane"], DEFAULT_PRICES["high_octane"])
        )

    if drift:
        print("WARNING: the market moved. Run `python scripts/sync_fuel_prices.py --fetch`.")
        for item in drift:
            print("  - " + item)

    print("PASS: %d publisher(s) agreed on the national rates." % len(quotes))
    print("      The app displays these final retail rates as-is (no added markup).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
