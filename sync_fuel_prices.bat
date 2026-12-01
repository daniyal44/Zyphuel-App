@echo off
REM Zyphuel Fuel Price Auto-Sync
REM Fetches current OGRA prices and updates all project files
REM Usage: sync_fuel_prices.bat [--fetch|--check|--set P D O]

cd /d "%~dp0"

if "%1"=="" (
    echo Running fuel price sync with default prices...
    python scripts/sync_fuel_prices.py --fetch
) else (
    python scripts/sync_fuel_prices.py %*
)

echo.
echo Done. Run 'python scripts/sync_fuel_prices.py --check' to verify.
pause