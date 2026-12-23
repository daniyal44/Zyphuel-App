#!/usr/bin/env python3
"""Legacy one-off price migration — superseded by scripts/sync_fuel_prices.py.

The old hardcoded 310/341/348 replacements are obsolete: the authorized website
now publishes final customer prices (317/336/350) and the app displays them as-is.
This wrapper keeps the historical entry point working by forwarding to the current
sync/check tool.

Usage:
    python scripts/update_prices.py --fetch
    python scripts/update_prices.py --check
    python scripts/update_prices.py --set 317.00 336.00 350.00
"""

from __future__ import annotations

import subprocess
import sys
from pathlib import Path


def main() -> int:
    target = Path(__file__).with_name("sync_fuel_prices.py")
    return subprocess.call([sys.executable, str(target), *sys.argv[1:]])


if __name__ == "__main__":
    raise SystemExit(main())
