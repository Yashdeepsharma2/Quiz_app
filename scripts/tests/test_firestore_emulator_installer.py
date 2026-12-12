"""Synthetic tests: no emulator binaries, network, Firebase or user files."""
import hashlib
import importlib.util
from pathlib import Path
import tempfile
import unittest
import zipfile

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location('installer', ROOT / 'scripts/install_firestore_emulator.py')
installer = importlib.util.module_from_spec(spec)
spec.loader.exec_module(installer)


class InstallerTest(unittest.TestCase):
    def test_synthetic_install_and_existing_file_safety(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / 'synthetic.jar'
            with zipfile.ZipFile(source, 'w') as archive:
                archive.writestr('fixture.txt', 'synthetic only')
            expected_size = source.stat().st_size
            expected_hash = hashlib.md5(source.read_bytes(), usedforsecurity=False).hexdigest()
            target = root / 'cache' / 'emulator.jar'
            self.assertEqual(installer.install(source, target, expected_size, expected_hash), 'installed')
            self.assertEqual(installer.install(source, target, expected_size, expected_hash), 'already installed')
            target.write_bytes(b'other data')
            with self.assertRaises(FileExistsError):
                installer.install(source, target, expected_size, expected_hash)
            self.assertEqual(target.read_bytes(), b'other data')

    def test_rejects_bad_checksum_size_and_non_jar(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source, target = root / 'input', root / 'cache' / 'jar'
            source.write_bytes(b'not an emulator')
            fake_hash = hashlib.md5(source.read_bytes(), usedforsecurity=False).hexdigest()
            for size, digest in [(source.stat().st_size, fake_hash), (1, fake_hash), (source.stat().st_size, '0' * 32)]:
                with self.subTest(size=size, digest=digest), self.assertRaises(ValueError):
                    installer.install(source, target, size, digest)
                self.assertFalse(target.exists())


if __name__ == '__main__':
    unittest.main()
