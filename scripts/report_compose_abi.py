#!/usr/bin/env python3
"""Inspect the resolved AAR bytecode used by the startup progress indicator."""
import glob
import re
import subprocess
import tempfile
import zipfile
from pathlib import Path

root = Path.home() / '.gradle/caches/modules-2/files-2.1'
report = Path('debugRuntimeClasspath.txt').read_text(encoding='utf-8')
def resolved(pattern):
    match = re.search(pattern, report, re.MULTILINE)
    if not match:
        raise SystemExit(f'Could not find selected version: {pattern}')
    return match.group(1)
material = resolved(r'androidx\.compose\.material3:material3 -> ([0-9.]+)')
animation = resolved(r'androidx\.compose\.animation:animation-core-android:([0-9.]+)\s*$')
artifacts = {
    'material3': (root / f'androidx.compose.material3/material3*/{material}', 'androidx.compose.material3.ProgressIndicatorKt$CircularProgressIndicator$endAngle$1'),
    'animation': (root / f'androidx.compose.animation/animation-core-android/{animation}', 'androidx.compose.animation.core.KeyframesSpec$KeyframesSpecConfig'),
}
with tempfile.TemporaryDirectory() as tmp:
    for name, (directory, klass) in artifacts.items():
        matches = glob.glob(str(directory / '*' / '*.aar'))
        matches = [path for path in matches if Path(path).name.startswith(('material3-', 'animation-core-android-'))]
        if len(matches) != 1:
            raise SystemExit(f'{name}: expected one AAR, found {len(matches)} in {directory}')
        with zipfile.ZipFile(matches[0]) as aar:
            jar = Path(tmp) / f'{name}.jar'
            jar.write_bytes(aar.read('classes.jar'))
        output = subprocess.check_output(['javap', '-c', '-s', '-classpath', str(jar), klass], text=True)
        lines = [line.strip() for line in output.splitlines() if ('KeyframesSpec$KeyframesSpecConfig.at' in line or ' at(' in line or 'descriptor:' in line or 'getDurationMillis' in line or ' at-' in line)]
        if not lines:
            raise SystemExit(f'{name}: no relevant bytecode output')
        print(f'::notice title=Compose ABI {name}::' + '\n'.join(lines).replace('%', '%25').replace('\n', '%0A'))
