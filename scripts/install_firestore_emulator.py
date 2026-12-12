#!/usr/bin/env python3
"""Verify and install a locally supplied Firestore emulator; never downloads or runs it."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import tempfile
import zipfile

# Firebase CLI 13.35.1's downloadableEmulators.js. MD5/size identify the
# expected distribution, but are not a cryptographic publisher signature.
VERSION = '1.19.8'
EXPECTED_SIZE = 63634791
EXPECTED_MD5 = '9b43a6daa590678de9b7df6d68260395'


def valid(path, expected_size=EXPECTED_SIZE, expected_md5=EXPECTED_MD5):
    if not path.is_file() or path.stat().st_size != expected_size:
        return False
    digest = hashlib.md5(usedforsecurity=False)
    with path.open('rb') as source:
        for block in iter(lambda: source.read(1024 * 1024), b''):
            digest.update(block)
    return digest.hexdigest() == expected_md5 and zipfile.is_zipfile(path)


def install(source, target, expected_size=EXPECTED_SIZE, expected_md5=EXPECTED_MD5):
    source, target = Path(source), Path(target)
    if not valid(source, expected_size, expected_md5):
        raise ValueError('Input does not match the expected size, checksum and JAR format.')
    if target.exists():
        if valid(target, expected_size, expected_md5):
            return 'already installed'
        raise FileExistsError('A different cache file exists; it was not replaced.')
    target.parent.mkdir(parents=True, exist_ok=True)
    tmp_name = None
    try:
        with tempfile.NamedTemporaryFile(dir=target.parent, prefix='.firestore-', delete=False) as out:
            tmp_name = Path(out.name)
            with source.open('rb') as inp:
                shutil.copyfileobj(inp, out)
        if not valid(tmp_name, expected_size, expected_md5):
            raise ValueError('Copied file failed verification.')
        # Atomic and no-overwrite, including if another process wins the race.
        os.link(tmp_name, target)
        return 'installed'
    finally:
        if tmp_name is not None:
            tmp_name.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('jar', type=Path, help='Path to the locally supplied official JAR')
    args = parser.parse_args()
    cache = Path(os.environ.get('FIREBASE_EMULATORS_PATH', Path.home() / '.cache/firebase/emulators')).expanduser()
    target = cache / f'cloud-firestore-emulator-v{VERSION}.jar'
    try:
        print(f'Firestore emulator {VERSION}: {install(args.jar, target)}')
    except (ValueError, FileExistsError, OSError) as error:
        print(f'Installation failed: {error.__class__.__name__}', file=__import__('sys').stderr)
        return 1
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
