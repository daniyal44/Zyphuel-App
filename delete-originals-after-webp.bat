@echo off
REM Delete .png/.jpg/.jpeg/.ico originals from .\images ONLY when a matching
REM non-empty .webp file exists. Safe: anything missing a WebP is kept.
setlocal
cd /d "%~dp0"

echo ============================================================
echo  ZYPHUEL - DELETE ORIGINAL IMAGES AFTER WEBP VERIFICATION
echo ============================================================
echo.
echo Folder: %~dp0images
echo This removes .png .jpg .jpeg .ico files ONLY if their .webp exists.
echo Non-matching or unverified files are kept.
echo.

choice /C YN /M "Continue with deletion"
if errorlevel 2 goto :cancelled
if errorlevel 1 goto :run

:run
python scripts\convert_images_to_webp.py --root "%~dp0images" --prune-originals
if errorlevel 1 (
    echo.
    echo Some originals were kept because their WebP was missing or invalid.
) else (
    echo.
    echo Done. Only verified .webp images remain.
)
echo.
pause
exit /b 0

:cancelled
echo Cancelled. Nothing was deleted.
pause
exit /b 0
