#!/usr/bin/env bash
set -euo pipefail
exec > >(tee offline-startup.log) 2>&1
trap 'status=$?; if (( status != 0 )); then python3 -c '\''from pathlib import Path; s="\n".join(Path("offline-startup.log").read_text(errors="replace").splitlines()[-80:]); print("::error title=Offline emulator smoke test::" + s.replace("%","%25").replace("\n","%0A"))'\''; fi' EXIT
adb root
adb wait-for-device
# Fail closed if outbound blocking cannot be installed and verified.
adb shell iptables -I OUTPUT -j REJECT
adb shell iptables -C OUTPUT -j REJECT
# Include the instrumentation failure stack in check annotations when a test fails.
trap 'status=$?; if (( status != 0 )); then python3 scripts/report_android_test_errors.py; fi' EXIT
./gradlew :app:connectedStagingAndroidTest -Pquizx.instrumentStaging=true -Pandroid.testInstrumentationRunnerArguments.class=com.studypur.quizx.app.StartupSmokeTest,com.studypur.quizx.app.StartupProgressSmokeTest --no-daemon --console=plain
