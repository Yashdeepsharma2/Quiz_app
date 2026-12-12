"""Preflight must not mistake a platform jar for a complete build toolchain."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


class BuildEnvironmentTest(unittest.TestCase):
    def test_platform_without_build_tools_is_reported_separately(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            sdk = root / 'sdk'
            platform = sdk / 'platforms/android-35'
            platform.mkdir(parents=True)
            (platform / 'android.jar').write_bytes(b'synthetic, not an SDK')
            env = dict(os.environ, HOME=str(root), ANDROID_HOME=str(sdk), ANDROID_SDK_ROOT=str(sdk))
            env.pop('GRADLE_USER_HOME', None)
            env.pop('FIREBASE_EMULATORS_PATH', None)
            result = subprocess.run(['python3', str(ROOT / 'scripts/check_build_environment.py')],
                                    env=env, text=True, capture_output=True, check=False)
            self.assertEqual(result.returncode, 1)
            self.assertIn('OK  Android SDK platform 35', result.stdout)
            self.assertIn('MISSING  Android SDK build tools', result.stdout)
            self.assertNotIn(str(sdk), result.stdout)


if __name__ == '__main__':
    unittest.main()
