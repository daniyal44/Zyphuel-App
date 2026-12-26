@echo off
setlocal enabledelayedexpansion
title Zyphuel - Direct GitHub Push
rem Normalise the script path: %~dp0 ends in a backslash, which can break "cd /d" in some shells.
set "SCRIPT_DIR=%~dp0"
for %%i in ("%SCRIPT_DIR%") do set "SCRIPT_DIR=%%~fi"
cd /d "%SCRIPT_DIR%"

set "TARGET_BRANCH=main"
set "COMMIT_MSG=%~1"
set "NO_PAUSE=0"
if /i "%~2"=="--no-pause" set "NO_PAUSE=1"

echo ============================================================
echo   ZYPHUEL - DIRECT PUSH TO GITHUB
echo ============================================================
echo Folder : %CD%
echo Target : %TARGET_BRANCH%
echo.

where git >nul 2>&1
if errorlevel 1 (
    echo [X] Git is not installed or not on PATH.
    echo     Download it here: https://git-scm.com/download/win
    goto END
)

if not exist ".git" (
    echo [X] This folder is not a git repository.
    goto END
)

rem Refuse to run while another git operation holds the repo
git rev-parse -q --verify MERGE_HEAD >nul 2>&1
if not errorlevel 1 (
    echo [X] A merge is in progress. Resolve it or run "git merge --abort" first.
    goto END
)
git rev-parse -q --verify REBASE_HEAD >nul 2>&1
if not errorlevel 1 (
    echo [X] A rebase is in progress. Finish it or run "git rebase --abort" first.
    goto END
)

rem Fetch the target so the push is judged against current remote state
git fetch origin %TARGET_BRANCH%
if errorlevel 1 (
    echo [X] Fetch failed. Check your connection and repo access.
    goto END
)
git rev-parse -q --verify "origin/%TARGET_BRANCH%" >nul 2>&1
if errorlevel 1 (
    echo [X] origin/%TARGET_BRANCH% does not exist yet. Create it on GitHub first.
    goto END
)

rem Auto-bump the version (code +1, versionName last segment +1) and sync Android/iOS/docs
where python >nul 2>&1
if not errorlevel 1 (
    if exist "scripts\sync_versions.py" (
        echo [1/4] Version bump + sync...
        python scripts\sync_versions.py --bump
        if errorlevel 1 (
            echo [!] Version bump failed. Continuing with the current version.
        )
    )
) else (
    echo [1/4] Python not found, version bump skipped...
)

rem Regenerate the code-based velocity dashboard from real git history
where node >nul 2>&1
if not errorlevel 1 (
    if exist "scripts\generate_github_graph.js" (
        echo [2/4] Codebase velocity graph...
        node scripts\generate_github_graph.js
    )
) else (
    echo [2/4] Node.js not found, graph update skipped...
)

set "APP_VER=unknown"
if exist "version.properties" (
    for /f "tokens=2 delims==" %%i in ('findstr /b /c:"versionName=" version.properties 2^>nul') do (
        set "V=%%i"
        set "V=!V: =!"
        if not "!V!"=="" set "APP_VER=v!V!"
    )
)

if "!COMMIT_MSG!"=="" set "COMMIT_MSG=chore: direct push update - %date% %time% (!APP_VER!)"

echo [3/4] Staging and committing...
git add -A
git diff --cached --quiet
if errorlevel 1 (
    echo       "!COMMIT_MSG!"
    rem --no-verify: this script already ran the version sync and graph, so the
    rem pre-commit hook would redo the same work and fight for the git lock.
    git commit --no-verify -m "!COMMIT_MSG!"
    if errorlevel 1 (
        echo [X] Commit failed. See the git error above.
        goto END
    )
) else (
    echo [i] Nothing new to commit.
)

rem Bring local commits up to date with the remote before pushing (clean tree: everything was committed)
git rebase "origin/%TARGET_BRANCH%"
if errorlevel 1 (
    echo [X] Rebase conflict. Your commits are still local; run "git rebase --abort" or resolve manually.
    goto END
)

echo [4/4] Pushing to origin/%TARGET_BRANCH%...
git push origin HEAD:refs/heads/%TARGET_BRANCH%
if errorlevel 1 (
    echo [i] Push rejected. Rebase once more and retry...
    git fetch origin %TARGET_BRANCH%
    git rebase "origin/%TARGET_BRANCH%"
    if errorlevel 1 (
        echo [X] Rebase conflict during retry. Your commits are still local.
        goto END
    )
    git push origin HEAD:refs/heads/%TARGET_BRANCH%
    if errorlevel 1 (
        echo [X] Push still rejected. The remote may have commits you do not have, or the branch is protected.
        echo     Inspect with: git log --oneline origin/%TARGET_BRANCH%..HEAD
        goto END
    )
)

echo.
echo ============================================================
echo   SUCCESS - Pushed to GitHub
echo   Repository: https://github.com/daniyal44/Zyphuel-App
echo   Branch: %TARGET_BRANCH%
echo ============================================================

:END
echo.
if "%NO_PAUSE%"=="1" goto FINISH
echo Press any key to close...
pause >nul
:FINISH
endlocal