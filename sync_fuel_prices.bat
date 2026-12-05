@echo off
REM Zyphuel Fuel Price Sync (authorized website only)
REM Source: https://zyphuel.netlify.app/order
REM Updates canonical Android/iOS constants plus .md/.py/.bat/.yml references.
REM Usage: sync_fuel_prices.bat [--fetch^|--check^|--set P D O]

cd /d "%~dp0"

if "%1"=="" (
    echo Fetching prices from the authorized Zyphuel website...
    python scripts/sync_fuel_prices.py --fetch
) else (
    python scripts/sync_fuel_prices.py %*
)

echo.
echo Done. Run 'python scripts/sync_fuel_prices.py --check' to verify.
pause
