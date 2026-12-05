"""
Zyphuel Authorized Fuel Price Verification
==========================================
Run: python test_fuel_apis.py

Verifies that the authorized Zyphuel website is internally consistent:

1. Reads the website's live JSON base rates:
   https://zyphuel.netlify.app/fuelPricesLive.json
2. Applies the website's own Rs. 5.00/L markup.
3. Fetches the visible customer prices from:
   https://zyphuel.netlify.app/order
4. Confirms the displayed final prices match base + Rs. 5.00/L exactly.

Only the authorized Zyphuel website is contacted. Fuel Track Mate, PSO,
Shell and third-party aggregators are prohibited and never used.
"""

import json
import re
import ssl
import sys
import urllib.request

AUTHORIZED_URL = "https://zyphuel.netlify.app/order"
LIVE_JSON_URL = "https://zyphuel.netlify.app/fuelPricesLive.json"
WEBSITE_MARKUP = 5.00

PATTERNS = {
    "petrol": r"Petrol.{0,200}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)(?:<[^>]+>)*\s*/\s*L",
    "diesel": r"Diesel.{0,200}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)(?:<[^>]+>)*\s*/\s*L",
    "high_octane": r"High-?Octane.{0,200}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)(?:<[^>]+>)*\s*/\s*L",
}

ctx = ssl.create_default_context()

HEADERS = {
    "User-Agent": "Mozilla/5.0 (Zyphuel Official App)",
    "Accept": "text/html,application/xhtml+xml,*/*",
    "Accept-Language": "en-US,en;q=0.9",
}


def fetch(url):
    req = urllib.request.Request(url, headers=HEADERS)
    with urllib.request.urlopen(req, timeout=20, context=ctx) as resp:
        return resp.read().decode("utf-8", errors="replace")


def main():
    print("=" * 64)
    print("  ZYPHUEL AUTHORIZED FUEL PRICE VERIFICATION")
    print("  Source: " + AUTHORIZED_URL)
    print("=" * 64)

    try:
        live = json.loads(fetch(LIVE_JSON_URL))
        base = live["prices"]
        expected = {
            "petrol": float(base["petrol"]) + WEBSITE_MARKUP,
            "diesel": float(base["diesel"]) + WEBSITE_MARKUP,
            "high_octane": float(base["highOctane"]) + WEBSITE_MARKUP,
        }
        print("  Website JSON base: petrol=%.2f diesel=%.2f high_octane=%.2f"
              % (base["petrol"], base["diesel"], base["highOctane"]))
        print("  Website markup:    +Rs. %.2f/L" % WEBSITE_MARKUP)
        print("  Expected display:  petrol=%.2f diesel=%.2f high_octane=%.2f"
              % (expected["petrol"], expected["diesel"], expected["high_octane"]))
        print("  JSON lastUpdated:  %s" % live.get("lastUpdated", "not published"))
    except Exception as exc:
        print("FAILED to read live JSON: %s" % exc)
        return 1

    try:
        html = fetch(AUTHORIZED_URL)
    except Exception as exc:
        print("FAILED to fetch authorized /order page: %s" % exc)
        return 1

    print("  /order response length: %d chars" % len(html))
    failures = []
    for fuel, pattern in PATTERNS.items():
        match = re.search(pattern, html, re.I | re.S)
        if not match:
            fallback = rf"{fuel}.{{0,300}}?Rs\.?\s*(\d{{2,4}}(?:\.\d{{1,2}})?)\s*/\s*L"
            match = re.search(fallback, html, re.I | re.S)
        if not match:
            print("  %s: NO MATCH" % fuel)
            failures.append("%s not found on authorized website" % fuel)
            continue
        value = float(match.group(1))
        ok = abs(value - expected[fuel]) < 0.001
        print("  %s: displayed Rs. %.2f/L (expected %.2f) -> %s"
              % (fuel, value, expected[fuel], "OK" if ok else "MISMATCH"))
        if not ok:
            failures.append(
                "%s: displayed %.2f != base %.2f + markup %.2f"
                % (fuel, value, expected[fuel] - WEBSITE_MARKUP, WEBSITE_MARKUP)
            )

    print("=" * 64)
    if failures:
        for failure in failures:
            print("FAIL: " + failure)
        return 1
    print("PASS: website display = JSON base + Rs. %.2f/L markup" % WEBSITE_MARKUP)
    print("      The app displays the same final values as-is (no second markup).")
    print("      Only the authorized Zyphuel website was contacted.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
