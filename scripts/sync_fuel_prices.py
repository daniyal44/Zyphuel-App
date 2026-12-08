#!/usr/bin/env python3
"""Zyphuel fuel price sync (multi-source national market rates).

Reads the officially published Pakistani retail fuel rates from five independent
publishers and cross-checks them:

  PSO               https://psopk.com/en/fuels/fuel-prices
  Shell Pakistan    https://www.shell.com.pk/shell-stations/shell-station-price-board.model.json
  Attock Petroleum  https://www.apl.com.pk/locator-data/GasStations.js
  PetrolRateToday   https://petrolratetoday.pk/
  HamariWeb         https://hamariweb.com/finance/petrol-prices-in-pakistan/

Petrol and High-Speed Diesel are countrywide ceiling prices, so at least two
publishers must agree. Hi-Octane is quoted city by city, so PSO's row for the
delivery city (Lahore) is used.

The identical parsers and consensus rule run in the apps, in
`PakistanFuelPriceSources.kt` and the iOS `PakistanFuelPriceSources` enum.

Usage:
    python scripts/sync_fuel_prices.py --report       # print every source + consensus
    python scripts/sync_fuel_prices.py --fetch        # fetch consensus + update files
    python scripts/sync_fuel_prices.py --check        # verify canonical files agree
    python scripts/sync_fuel_prices.py --set P D O    # set prices manually + update files
"""

from __future__ import annotations

import json
import re
import ssl
import statistics
import sys
import urllib.request
from pathlib import Path

MARKET_SOURCES = {
    "PSO": "https://psopk.com/en/fuels/fuel-prices",
    "Shell": "https://www.shell.com.pk/shell-stations/shell-station-price-board.model.json",
    "APL": "https://www.apl.com.pk/locator-data/GasStations.js",
    "PetrolRateToday": "https://petrolratetoday.pk/",
    "HamariWeb": "https://hamariweb.com/finance/petrol-prices-in-pakistan/",
}

# National retail rates verified 2026-12-08 (PSO effective Dec 08, 2026).
DEFAULT_PRICES = {
    "petrol": 315.00,
    "diesel": 341.00,
    "high_octane": 385.00,
}

DELIVERY_CITY = "Lahore"
MIN_PETROL_DIESEL_SOURCES = 2
MIN_OCTANE_SOURCES = 1
AGREEMENT_TOLERANCE = 1.5
MIN_PRICE = 150.0
MAX_PRICE = 600.0

# The rates from publishers are verified base prices (OGRA ceiling rates).
# The Rs. 5.00/L pump markup is applied exactly once downstream
# by FeeConstants.PUMP_RATE_MARKUP / PricingEngine.pumpRateMarkup.
# Website publishes base rates; app adds markup to get final customer price.
PUMP_RATE_MARKUP = 5.00  # App-side Rs.5.00/L pump markup (matches FeeConstants.kt)
WEBSITE_PUMP_MARKUP = 5.00  # Website's own markup already in its rates

USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
)

# Must stay in sync on both platforms.
MARKUP_CHECKS = [
    ("app/src/main/java/com/example/util/FeeConstants.kt",
     r"PUMP_RATE_MARKUP\s*=\s*([\d.]+)", "Android app markup", PUMP_RATE_MARKUP),
    ("ios/Zyphuel/Core/Pricing/PricingEngine.swift",
     r"pumpRateMarkup\s*=\s*([\d.]+)", "iOS app markup", PUMP_RATE_MARKUP),
    ("app/src/main/java/com/example/util/FeeConstants.kt",
     r"WEBSITE_PUMP_MARKUP\s*=\s*([\d.]+)", "Android website markup", WEBSITE_PUMP_MARKUP),
    ("ios/Zyphuel/Core/Pricing/PricingEngine.swift",
     r"websitePumpMarkup\s*=\s*([\d.]+)", "iOS website markup", WEBSITE_PUMP_MARKUP),
]

# Canonical constants that must always match the fetched market rates.
CANONICAL_CHECKS = [
    ("app/src/main/java/com/example/data/AuthorizedFuelPriceService.kt",
     r"VERIFIED_PETROL_PRICE\s*=\s*([\d.]+)f", "petrol"),
    ("app/src/main/java/com/example/data/AuthorizedFuelPriceService.kt",
     r"VERIFIED_DIESEL_PRICE\s*=\s*([\d.]+)f", "diesel"),
    ("app/src/main/java/com/example/data/AuthorizedFuelPriceService.kt",
     r"VERIFIED_HIGH_OCTANE_PRICE\s*=\s*([\d.]+)f", "high_octane"),
    ("ios/Zyphuel/Core/Services/FuelPriceService.swift",
     r"verifiedPetrolPrice\s*=\s*([\d.]+)", "petrol"),
    ("ios/Zyphuel/Core/Services/FuelPriceService.swift",
     r"verifiedDieselPrice\s*=\s*([\d.]+)", "diesel"),
    ("ios/Zyphuel/Core/Services/FuelPriceService.swift",
     r"verifiedHighOctanePrice\s*=\s*([\d.]+)", "high_octane"),
    ("ios/Zyphuel/Core/Config/ZyphuelConfig.swift",
     r"defaultPetrolRate\s*=\s*([\d.]+)", "petrol"),
    ("ios/Zyphuel/Core/Config/ZyphuelConfig.swift",
     r"defaultDieselRate\s*=\s*([\d.]+)", "diesel"),
    ("ios/Zyphuel/Core/Config/ZyphuelConfig.swift",
     r"defaultHighOctaneRate\s*=\s*([\d.]+)", "high_octane"),
]

FILE_PATTERNS = ["**/*.kt", "**/*.swift", "**/*.md", "**/*.py", "**/*.bat", "**/*.yml"]
SKIP_DIRS = {"node_modules", ".git", ".gradle", "build", "DerivedData", "Pods", ".agents"}

# Lines containing delivery-fee/tier amounts must never be treated as fuel prices.
# Example: FUEL_DELIVERY_FEE_13L = 341.0 would otherwise collide with the diesel rate.
SKIP_LINE_MARKERS = (
    "FUEL_DELIVERY_FEE",
    "deliveryFee",
    "Delivery Fee",
    "delivery fee",
    "fuelTiers",
    "tiered",
    "delivery tier",
)


def root() -> Path:
    return Path(__file__).resolve().parents[1]


def is_skipped(path: Path) -> bool:
    return any(part in SKIP_DIRS for part in path.parts)


def number_variants(value: float) -> dict[str, str]:
    """Formatting variants used across Kotlin/Swift/docs, e.g. 315.00 / 315.0."""

    return {
        f"{value:.2f}": f"{value:.2f}",
        f"{value:.1f}": f"{value:.1f}",
    }


# --------------------------------------------------------------------- fetching


def fetch(url: str, accept: str) -> str | None:
    context = ssl.create_default_context()
    request = urllib.request.Request(
        url,
        headers={
            "User-Agent": USER_AGENT,
            "Accept": accept,
            "Accept-Language": "en-US,en;q=0.9",
        },
    )
    try:
        with urllib.request.urlopen(request, timeout=20, context=context) as response:
            return response.read().decode("utf-8", errors="replace")
    except Exception as exc:  # noqa: BLE001 - offline must be non-fatal
        print(f"  {url} unreachable ({exc})")
        return None


def sane(value: float | None) -> float | None:
    if value is None:
        return None
    return value if MIN_PRICE <= value <= MAX_PRICE else None


def _capture(pattern: str, text: str, group: int = 1) -> str | None:
    match = re.search(pattern, text, re.I | re.S)
    if not match or len(match.groups()) < group:
        return None
    return match.group(group)


def _float(pattern: str, text: str, group: int = 1) -> float | None:
    captured = _capture(pattern, text, group)
    if captured is None:
        return None
    try:
        return sane(float(captured))
    except ValueError:
        return None


def parse_pso(html: str) -> dict | None:
    petrol = _float(
        r"<td[^>]*>\s*PREMIER EURO 5\s*</td>\s*<td[^>]*>\s*Rs\.?\s*([\d.]+)", html
    )
    diesel = _float(
        r"<td[^>]*>\s*HI-CETANE DIESEL EURO 5\s*</td>\s*<td[^>]*>\s*Rs\.?\s*([\d.]+)", html
    )
    octane = _float(
        rf"<td[^>]*>\s*Octane\s*Euro\s*5\s*\(\s*{re.escape(DELIVERY_CITY)}\s*\)\s*</td>"
        r"\s*<td[^>]*>\s*([\d.]+)",
        html,
    )
    if octane is None:
        octane = _float(
            r"<td[^>]*>\s*Octane\s*Euro\s*5\s*\([^)]+\)\s*</td>\s*<td[^>]*>\s*([\d.]+)",
            html,
        )
    if petrol is None and diesel is None and octane is None:
        return None
    date = _capture(r"Effective\s*From:\s*([A-Za-z]{3,9}\s+\d{1,2},?\s+\d{4})", html)
    if date:
        date = re.sub(r"\s+", " ", date).strip()
    return {
        "source": "PSO",
        "petrol": petrol,
        "diesel": diesel,
        "high_octane": octane,
        "effective_date": f"PSO effective {date}" if date else None,
    }


def parse_shell(body: str) -> dict | None:
    # The AEM model JSON carries the price table as HTML escaped once or twice
    # (`\u003Ctd\u003E` / `\\u003Ctd\\u003E`), so collapse any number of
    # leading backslashes before the escape sequence.
    html = re.sub(r"\\+u003[cC]", "<", body)
    html = re.sub(r"\\+u003[eE]", ">", html)
    html = re.sub(r"\\+[rn]", " ", html)
    petrol = _float(
        r"<td[^>]*>\s*Super\s*</td>\s*<td[^>]*>\s*(?:Rs\.?\s*)?(\d{3}(?:\.\d{1,2})?)", html
    )
    diesel = _float(
        r"<td[^>]*>\s*Diesel\s*</td>\s*<td[^>]*>\s*(?:Rs\.?\s*)?(\d{3}(?:\.\d{1,2})?)", html
    )
    if petrol is None and diesel is None:
        return None
    return {"source": "Shell", "petrol": petrol, "diesel": diesel,
            "high_octane": None, "effective_date": None}


def parse_apl(body: str) -> dict | None:
    start, end = body.find("["), body.rfind("]")
    if start < 0 or end <= start:
        return None
    try:
        stations = json.loads(body[start:end + 1])
    except json.JSONDecodeError:
        return None
    pmg = [v for v in (sane(_to_float(s.get("PMGPrice"))) for s in stations) if v]
    hsd = [v for v in (sane(_to_float(s.get("HSDPrice"))) for s in stations) if v]
    if not pmg and not hsd:
        return None
    return {
        "source": "APL",
        "petrol": round(statistics.median(pmg), 2) if pmg else None,
        "diesel": round(statistics.median(hsd), 2) if hsd else None,
        "high_octane": None,
        "effective_date": None,
    }


def _to_float(value) -> float | None:
    try:
        return float(value)
    except (TypeError, ValueError):
        return None


def parse_petrol_rate_today(html: str) -> dict | None:
    state = _capture(r'data-price-state="(\d{4}-\d{2}-\d{2})/([\d.]+)"', html, group=2)
    date = _capture(r'data-price-state="(\d{4}-\d{2}-\d{2})/', html)
    petrol = sane(_to_float(state))
    if petrol is None:
        petrol = _float(r"Petrol price in Pakistan today is Rs\s*([\d.]+)", html)
    diesel = _float(r"High-Speed\s+Diesel.{0,300}?Rs\s*([\d.]+)\s*/\s*L", html)
    if diesel is None:
        diesel = _float(r"diesel\s*Rs\.?\s*([\d.]+)", html)
    if petrol is None and diesel is None:
        return None
    return {
        "source": "PetrolRateToday",
        "petrol": petrol,
        "diesel": diesel,
        "high_octane": None,
        "effective_date": f"Notified {date}" if date else None,
    }


def parse_hamariweb(html: str) -> dict | None:
    summary = _capture(r'<meta\s+name="description"\s+content="([^"]+)"', html)
    text = summary if summary else html[:4000]
    petrol = _float(r"petrol price in pakistan is\s*(?:<b>)?\s*Rs\.?\s*([\d.]+)", text)
    diesel = _float(r"diesel\s*Rs\.?\s*([\d.]+)", text)
    if petrol is None and diesel is None:
        return None
    return {"source": "HamariWeb", "petrol": petrol, "diesel": diesel,
            "high_octane": None, "effective_date": None}


PARSERS = {
    "PSO": (parse_pso, "text/html,application/xhtml+xml,*/*"),
    "Shell": (parse_shell, "application/json,text/plain,*/*"),
    "APL": (parse_apl, "application/javascript,text/javascript,*/*"),
    "PetrolRateToday": (parse_petrol_rate_today, "text/html,*/*"),
    "HamariWeb": (parse_hamariweb, "text/html,*/*"),
}


def collect_quotes() -> list[dict]:
    quotes: list[dict] = []
    for name, url in MARKET_SOURCES.items():
        parser, accept = PARSERS[name]
        body = fetch(url, accept)
        if body is None:
            continue
        try:
            quote = parser(body)
        except Exception as exc:  # noqa: BLE001 - a bad publisher must not break the sync
            print(f"  {name} parse failed: {exc}")
            continue
        if quote:
            quotes.append(quote)
    return quotes


# -------------------------------------------------------------------- consensus


def _agree(values: list[tuple[str, float]], min_sources: int) -> dict | None:
    if not values:
        return None
    best: list[tuple[str, float]] = []
    for _, anchor in values:
        cluster = [v for v in values if abs(v[1] - anchor) <= AGREEMENT_TOLERANCE]
        if len(cluster) > len(best):
            best = cluster
    if len(best) < min_sources:
        return None
    sources = []
    for source, _ in best:
        if source not in sources:
            sources.append(source)
    return {"value": round(statistics.median([v for _, v in best]), 2), "sources": sources}


def market_consensus(quotes: list[dict]) -> dict | None:
    petrol = _agree(
        [(q["source"], q["petrol"]) for q in quotes if q.get("petrol")],
        MIN_PETROL_DIESEL_SOURCES,
    )
    diesel = _agree(
        [(q["source"], q["diesel"]) for q in quotes if q.get("diesel")],
        MIN_PETROL_DIESEL_SOURCES,
    )
    octane = _agree(
        [(q["source"], q["high_octane"]) for q in quotes if q.get("high_octane")],
        MIN_OCTANE_SOURCES,
    )
    if petrol is None or diesel is None:
        return None
    sources: list[str] = []
    for group in (petrol, diesel, octane):
        if not group:
            continue
        for source in group["sources"]:
            if source not in sources:
                sources.append(source)
    effective = next(
        (q["effective_date"] for q in quotes if q.get("effective_date")), None
    )
    return {
        "petrol": petrol["value"],
        "diesel": diesel["value"],
        "high_octane": octane["value"] if octane else None,
        "agreeing_petrol": len(petrol["sources"]),
        "agreeing_diesel": len(diesel["sources"]),
        "agreeing_octane": len(octane["sources"]) if octane else 0,
        "sources": sources,
        "effective_date": effective,
    }


def print_report(quotes: list[dict], consensus: dict | None) -> None:
    print(f"  Publisher quotes ({len(quotes)}):")
    for quote in quotes:
        def fmt(value):
            return f"{value:.2f}" if value is not None else "  -  "

        print(
            "    %-16s petrol=%-7s diesel=%-7s hi-octane=%-7s %s"
            % (
                quote["source"],
                fmt(quote.get("petrol")),
                fmt(quote.get("diesel")),
                fmt(quote.get("high_octane")),
                quote.get("effective_date") or "",
            )
        )
    if consensus is None:
        print("  No consensus: petrol/diesel not agreed by two publishers.")
        return
    print(
        "  Consensus: petrol=%.2f (%d sources) diesel=%.2f (%d sources) hi-octane=%s (%d sources)"
        % (
            consensus["petrol"],
            consensus["agreeing_petrol"],
            consensus["diesel"],
            consensus["agreeing_diesel"],
            f"{consensus['high_octane']:.2f}" if consensus["high_octane"] is not None else "-",
            consensus["agreeing_octane"],
        )
    )
    print("  Sources:   " + " + ".join(consensus["sources"]))
    if consensus["effective_date"]:
        print("  Effective: " + consensus["effective_date"])


def fetch_market_prices() -> dict[str, float] | None:
    consensus = market_consensus(collect_quotes())
    if consensus is None:
        return None
    prices = {
        "petrol": consensus["petrol"],
        "diesel": consensus["diesel"],
    }
    # Hi-Octane is city-quoted; keep the existing canonical value when no publisher
    # published the delivery city's rate this run.
    prices["high_octane"] = (
        consensus["high_octane"]
        if consensus["high_octane"] is not None
        else current_prices()["high_octane"]
    )
    return prices


# ----------------------------------------------------------------- file updates


def current_prices() -> dict[str, float]:
    """Read the canonical values from the Android service."""

    path = root() / "app/src/main/java/com/example/data/AuthorizedFuelPriceService.kt"
    try:
        text = path.read_text(encoding="utf-8", errors="ignore")
    except OSError:
        return dict(DEFAULT_PRICES)
    keys = {
        "petrol": r"VERIFIED_PETROL_PRICE\s*=\s*([\d.]+)f",
        "diesel": r"VERIFIED_DIESEL_PRICE\s*=\s*([\d.]+)f",
        "high_octane": r"VERIFIED_HIGH_OCTANE_PRICE\s*=\s*([\d.]+)f",
    }
    prices = dict(DEFAULT_PRICES)
    for fuel, pattern in keys.items():
        match = re.search(pattern, text)
        if match:
            prices[fuel] = float(match.group(1))
    return prices


def update_files(new_prices: dict[str, float], old_prices: dict[str, float]) -> int:
    base = root()
    updated = 0
    for pattern in FILE_PATTERNS:
        for path in base.glob(pattern):
            if not path.is_file() or is_skipped(path):
                continue
            try:
                text = path.read_text(encoding="utf-8")
            except (OSError, UnicodeDecodeError):
                continue
            original = text
            new_lines: list[str] = []
            for line in text.splitlines(keepends=True):
                if any(marker in line for marker in SKIP_LINE_MARKERS):
                    new_lines.append(line)
                    continue
                for fuel, old_value in old_prices.items():
                    new_value = new_prices[fuel]
                    if abs(old_value - new_value) < 0.001:
                        continue
                    for token, _ in number_variants(old_value).items():
                        for suffix in ("", "f"):
                            old_token = token + suffix
                            decimals = 2 if len(token.split(".")[1]) == 2 else 1
                            new_token = f"{new_value:.{decimals}f}" + suffix
                            line = re.sub(
                                rf"(?<![\d.]){re.escape(old_token)}(?![\d])",
                                new_token,
                                line,
                            )
                new_lines.append(line)
            text = "".join(new_lines)
            if text != original:
                path.write_text(text, encoding="utf-8")
                updated += 1
                print(f"  Updated: {path.relative_to(base)}")
    return updated


def check_sync() -> list[str]:
    base = root()
    issues: list[str] = []
    for relative, pattern, fuel in CANONICAL_CHECKS:
        path = base / relative
        if not path.is_file():
            issues.append(f"{relative}: missing")
            continue
        match = re.search(pattern, path.read_text(encoding="utf-8", errors="ignore"))
        if not match:
            issues.append(f"{relative}: {fuel} constant not found")
            continue
        value = float(match.group(1))
        if abs(value - DEFAULT_PRICES[fuel]) > 0.001:
            issues.append(
                f"{relative}: {fuel} {value:.2f} != {DEFAULT_PRICES[fuel]:.2f}"
            )

    for relative, pattern, label, expected in MARKUP_CHECKS:
        path = base / relative
        if not path.is_file():
            issues.append(f"{relative}: missing")
            continue
        match = re.search(pattern, path.read_text(encoding="utf-8", errors="ignore"))
        if not match:
            issues.append(f"{relative}: {label} not found")
        elif abs(float(match.group(1)) - expected) > 0.001:
            issues.append(
                f"{relative}: {label} {float(match.group(1)):.2f} != {expected:.2f}"
            )
    return issues


def main() -> int:
    if len(sys.argv) < 2:
        print("Usage: --report | --fetch | --check | --set PETROL DIESEL OCTANE")
        return 1

    arg = sys.argv[1]

    if arg == "--report":
        quotes = collect_quotes()
        consensus = market_consensus(quotes)
        print_report(quotes, consensus)
        return 0 if consensus else 1

    if arg == "--fetch":
        fetched = fetch_market_prices()
        if fetched is None:
            issues = check_sync()
            if issues:
                print(f"No publisher consensus and {len(issues)} local mismatch(es):")
                for issue in issues:
                    print(f"  - {issue}")
                return 1
            print("No publisher consensus; local canonical prices are consistent.")
            return 0
        old = current_prices()
        print(f"Fetched: {fetched} (was {old})")
        updated = update_files(fetched, old)
        print(f"Synced {updated} file(s) to the cross-checked market rates.")
        return 0

    if arg == "--check":
        issues = check_sync()
        if issues:
            print(f"Price sync check failed ({len(issues)} issue(s)):")
            for issue in issues:
                print(f"  - {issue}")
            return 1
        print("All canonical fuel price constants match the cross-checked market rates.")
        return 0

    if arg == "--set":
        if len(sys.argv) < 5:
            print("Usage: --set PETROL DIESEL OCTANE")
            return 1
        try:
            new = {
                "petrol": float(sys.argv[2]),
                "diesel": float(sys.argv[3]),
                "high_octane": float(sys.argv[4]),
            }
        except ValueError:
            print("Prices must be numeric.")
            return 1
        if any(not MIN_PRICE <= value <= MAX_PRICE for value in new.values()):
            print("Prices must be between 150 and 600.")
            return 1
        old = current_prices()
        updated = update_files(new, old)
        print(f"Set {new}; updated {updated} file(s).")
        return 0

    print(f"Unknown argument: {arg}")
    return 1


if __name__ == "__main__":
    sys.exit(main())
