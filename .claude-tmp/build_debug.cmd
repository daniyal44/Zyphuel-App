@echo off
set JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-25.0.4.7-hotspot
cd /d "D:\Games\New folder-web\Claude"
call "C:\Users\mdani\.gradle\wrapper\dists\gradle-9.5.0-bin\bvnork1r7n8i6kp5cnkibsc9q\gradle-9.5.0\bin\gradle.bat" assembleDebug --console=plain > ".claude-tmp\build_debug.log" 2>&1
echo EXIT=%ERRORLEVEL% >> ".claude-tmp\build_debug.log"
call "C:\Users\mdani\.gradle\wrapper\dists\gradle-9.5.0-bin\bvnork1r7n8i6kp5cnkibsc9q\gradle-9.5.0\bin\gradle.bat" testDebugUnitTest --console=plain > ".claude-tmp\test_debug.log" 2>&1
echo EXIT=%ERRORLEVEL% >> ".claude-tmp\test_debug.log"
