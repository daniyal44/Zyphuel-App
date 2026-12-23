@echo off
REM Push the WebP migration + repository polish to GitHub on a feature branch.
setlocal
cd /d "%~dp0"

echo ============================================================
echo  ZYPHUEL - PUSH WEBP ASSETS + REPO POLISH
echo ============================================================
echo.

git switch -c chore/webp-assets-repo-polish 2>nul
if errorlevel 1 git switch chore/webp-assets-repo-polish

echo [1/4] Staging all changes...
git add -A
if errorlevel 1 goto :failed

echo [2/4] Creating commit...
git commit -m "chore: migrate images to WebP and polish repository" -m "- convert 121 raster assets to WebP (quality 85, method 6, alpha/EXIF preserved)" -m "- remove verified originals; keep WebP-only images directory" -m "- add conversion and safe-prune tooling plus master prompt" -m "- fix README logo path, add media section, ignore backup/output folders" -m "Co-Authored-By: Claude Code <noreply@anthropic.com>"
if errorlevel 1 (
    echo No new changes to commit, continuing to push...
)

echo [3/4] Pushing branch to origin...
git push -u origin chore/webp-assets-repo-polish
if errorlevel 1 goto :failed

echo [4/4] Done.
echo.
echo Open a pull request:
echo https://github.com/daniyal44/Zyphuel-App/compare/main...chore/webp-assets-repo-polish?expand=1
echo.
pause
exit /b 0

:failed
echo.
echo Push failed. Check the Git error above (auth/remote/network).
pause
exit /b 1
