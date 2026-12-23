@echo off
REM Align the Zyphuel website SSR/fallback diesel base with the live JSON
REM (331.00). Live JSON already has 331.00; the fallback was 340.00 and could
REM leak 345.00 (340+5) into prerendered/search snapshots while the app shows 336.00.
setlocal
set "FILE=D:\Games\New folder-web\zyphuel-react\src\data\fuelPrices.js"

if not exist "%FILE%" (
    echo ERROR: website file not found: %FILE%
    pause
    exit /b 1
)

powershell -NoProfile -Command "$p='%FILE%'; $t=Get-Content -Raw -LiteralPath $p; $n=$t -replace 'diesel:\s*340\.00','diesel: 331.00'; if ($n -ne $t) { Set-Content -LiteralPath $p -Value $n -NoNewline; Write-Host 'Updated diesel fallback 340.00 -> 331.00' } else { Write-Host 'No change needed (already 331.00 or pattern not found)' }"

echo.
echo Verify: %FILE%
pause
