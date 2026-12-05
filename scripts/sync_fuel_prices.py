#!/usr/bin/env python3
"""Zyphuel fuel price sync (authorized website only).

The single authorized source is https://zyphuel.netlify.app/order (final displayed
prices) and its https://zyphuel.netlify.app/fuelPricesLive.json (base rates + website
Rs. 5.00/L markup). Shell, PSO, Fuel Track Mate and third-party aggregators are
prohibited and are never contacted.

Usage:
    python scripts/sync_fuel_prices.py --fetch          # fetch website + update files
    python scripts/sync_fuel_prices.py --check          # verify canonical files agree
    python scripts/sync_fuel_prices.py --set P D O      # set prices manually + update files

Offline behaviour is handled by the apps themselves: Android persists the last live
rates in SharedPreferences ("zyphuel_prices") and iOS in UserDefaults (same keys),
then syncs immediately when connectivity returns (WorkManager + NWPathMonitor).
"""

from __future__ import annotations

import re
import ssl
import sys
import urllib.request
from pathlib import Path

AUTHORIZED_URL = "https://zyphuel.netlify.app/order"

# Final customer prices displayed on the authorized website (verified 2026-12-05).
# Website base 312/331/345 + website markup 5.00 = 317/336/350.
DEFAULT_PRICES = {
    "petrol": 317.00,
    "diesel": 336.00,
    "high_octane": 350.00,
}

# The website already applies Rs. 5.00/L; the app adds 0.00 to avoid double markup.
PUMP_RATE_MARKUP = 0.00
WEBSITE_PUMP_MARKUP = 5.00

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

PATTERNS = {
    "petrol": r"Petrol.{0,200}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)(?:<[^>]+>)*\s*/\s*L",
    "diesel": r"Diesel.{0,200}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)(?:<[^>]+>)*\s*/\s*L",
    "high_octane": r"High-?Octane.{0,200}?Rs\.?\s*(\d{2,4}(?:\.\d{1,2})?)(?:<[^>]+>)*\s*/\s*L",
}

# Canonical constants that must always match the authorized website.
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
SKIP_DIRS = {"node_modules", ".git", ".gradle", "build", "DerivedData", "Pods"}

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
    """Formatting variants used across Kotlin/Swift/docs, e.g. 317.00 / 317.0 / 317."""

    return {
        f"{value:.2f}": f"{value:.2f}",
        f"{value:.1f}": f"{value:.1f}",
    }


def fetch_authorized_prices() -> dict[str, float] | None:
    context = ssl.create_default_context()
    request = urllib.request.Request(
        AUTHORIZED_URL,
        headers={
            "User-Agent": "Mozilla/5.0 (Zyphuel Official App)",
            "Accept": "text/html,application/xhtml+xml,*/*",
        },
    )
    try:
        with urllib.request.urlopen(request, timeout=20, context=context) as response:
            html = response.read().decode("utf-8", errors="replace")
    except Exception as exc:  # noqa: BLE001 - offline must be non-fatal
        print(f"Warning: authorized website unreachable ({exc}). Keeping current prices.")
        return None

    prices: dict[str, float] = {}
    for fuel, pattern in PATTERNS.items():
        match = re.search(pattern, html, re.I | re.S)
        if not match:
            print(f"Warning: could not parse {fuel} from the authorized website.")
            return None
        value = float(match.group(1))
        if not 150 <= value <= 600:
            print(f"Warning: {fuel} value {value} is out of range.")
            return None
        prices[fuel] = value
    return prices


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
        print("Usage: --fetch | --check | --set PETROL DIESEL OCTANE")
        return 1

    arg = sys.argv[1]

    if arg == "--fetch":
        fetched = fetch_authorized_prices()
        if fetched is None:
            issues = check_sync()
            if issues:
                print(f"Authorized website unavailable and {len(issues)} local mismatch(es):")
                for issue in issues:
                    print(f"  - {issue}")
                return 1
            print("Authorized website unavailable; local canonical prices are consistent.")
            return 0
        old = current_prices()
        print(f"Fetched: {fetched} (was {old})")
        updated = update_files(fetched, old)
        print(f"Synced {updated} file(s) to the authorized website rates.")
        return 0

    if arg == "--check":
        issues = check_sync()
        if issues:
            print(f"Price sync check failed ({len(issues)} issue(s)):")
            for issue in issues:
                print(f"  - {issue}")
            return 1
        print("All canonical fuel price constants match the authorized website values.")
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
        if any(not 150 <= value <= 600 for value in new.values()):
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
