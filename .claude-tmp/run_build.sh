#!/usr/bin/env bash
export JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-25.0.4.7-hotspot"
cd "/d/Games/New folder-web/Claude" || exit 1
GRADLE="/c/Users/mdani/.gradle/wrapper/dists/gradle-9.5.0-bin/bvnork1r7n8i6kp5cnkibsc9q/gradle-9.5.0/bin/gradle.bat"
"$GRADLE" assembleDebug --console=plain > .claude-tmp/build_debug.log 2>&1
echo "BUILD_EXIT=$?" >> .claude-tmp/build_debug.log
"$GRADLE" testDebugUnitTest --console=plain > .claude-tmp/test_debug.log 2>&1
echo "TEST_EXIT=$?" >> .claude-tmp/test_debug.log
