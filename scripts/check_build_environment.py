#!/usr/bin/env python3
"""Read-only preflight: never prints local configuration or starts a service."""
from pathlib import Path
import json
import os
import shutil
import sys
from install_firestore_emulator import valid as valid_firestore_jar

ROOT = Path(__file__).resolve().parents[1]
checks = []

def report(label, ok, hint):
    checks.append(ok)
    print(f"{'OK' if ok else 'MISSING'}  {label}" + ('' if ok else f' — {hint}'))


def is_dir(path):
    return bool(path) and Path(path).expanduser().is_dir()


def main():
    report('Java executable', shutil.which('java') is not None, 'Install a compatible JDK 17')
    report('Node executable', shutil.which('node') is not None, 'Install Node 22')
    gradle = Path(os.environ.get('GRADLE_USER_HOME', Path.home() / '.gradle')).expanduser() / 'wrapper/dists/gradle-8.8-bin'
    report('Gradle 8.8 distribution', any(gradle.glob('*/gradle-8.8/bin/gradle')),
           'Install official Gradle 8.8 in the wrapper cache; partial downloads do not count')
    candidates = [os.environ.get('ANDROID_SDK_ROOT'), os.environ.get('ANDROID_HOME'),
                  str(Path.home() / 'Android/Sdk'), '/opt/android-sdk', '/usr/local/lib/android/sdk']
    # local.properties can contain arbitrary machine-specific paths: inspect only sdk.dir, never print it.
    local = ROOT / 'local.properties'
    if local.exists():
        for line in local.read_text(errors='replace').splitlines():
            if line.strip().startswith('sdk.dir='):
                candidates.append(line.split('=', 1)[1].strip().replace('\\:', ':'))
    sdk = next((Path(p).expanduser() for p in candidates if is_dir(p) and (Path(p).expanduser() / 'platforms/android-35/android.jar').is_file()), None)
    report('Android SDK platform 35', sdk is not None, 'Install Android SDK platform 35 and configure sdk.dir')
    build_tools = sdk / 'build-tools' if sdk is not None else None
    # A platform android.jar alone is not an Android SDK or a complete build toolchain.
    tools_ready = bool(build_tools and build_tools.is_dir() and any(
        (v / 'aapt2').is_file() and (v / 'zipalign').is_file()
        for v in build_tools.iterdir() if v.is_dir()
    ))
    report('Android SDK build tools', tools_ready, 'Install official Android SDK build-tools (aapt2 and zipalign)')
    report('Firebase CLI for isolated tests', (ROOT / 'firestore-tests/node_modules/.bin/firebase').is_file(),
           'Run npm ci --prefix firestore-tests')
    cache = Path(os.environ.get('FIREBASE_EMULATORS_PATH', Path.home() / '.cache/firebase/emulators')).expanduser()
    jar = cache / 'cloud-firestore-emulator-v1.19.8.jar'
    report('Firestore emulator 1.19.8 cache', valid_firestore_jar(jar),
           'Provide the official emulator binary via an approved network or local cache')
    staging = ROOT / 'app/src/staging/google-services.json'
    ok = False
    if staging.is_file():
        try:
            data = json.loads(staging.read_text())
            ok = data.get('project_info', {}).get('project_id') == 'demo-quizx' and any(
                c.get('client_info', {}).get('android_client_info', {}).get('package_name') == 'com.studypur.quizx'
                for c in data.get('client', [])
            )
        except (ValueError, OSError, TypeError, AttributeError):
            pass
    report('Isolated staging Firebase client', ok,
           'Provide approved ignored demo-quizx client config for com.studypur.quizx; do not substitute production')
    print('Read-only preflight; no Gradle, emulator, Firebase or network request was started.')
    return 0 if all(checks) else 1


if __name__ == '__main__':
    sys.exit(main())
