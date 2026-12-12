"""Fast pre-build checks for module boundaries and shared string resources."""
from collections import defaultdict
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
errors = []
classes = defaultdict(set)


def resources(folder):
    keys = set()
    for xml in (root / 'core-ui/src/main/res' / folder).glob('*.xml'):
        for item in ET.parse(xml).findall('string'):
            name = item.attrib['name']
            if name in keys:
                errors.append(f'{xml}: duplicate {name}')
            keys.add(name)
    return keys


base = resources('values')
hindi = resources('values-hi')
if not base or base != hindi:
    errors.append(f'English/Hindi string mismatch: {sorted(base ^ hindi)}')

for folder in ['app', 'common', 'core-ui', 'core-firebase', 'test-engine', 'feature', 'data']:
    for source in (root / folder).rglob('*.kt'):
        if '/src/main/' not in source.as_posix():
            continue
        text = source.read_text(encoding='utf-8')
        package = re.search(r'^package (\S+)', text, re.M)
        if not package:
            continue
        for symbol in re.findall(r'^(?:(?:public|data|sealed|open|enum|abstract|internal|value) )*(?:class|interface|object) (\w+)', text, re.M):
            classes[f'{package[1]}.{symbol}'].add(source)
        if folder != 'app' and re.search(r'com\.studypur\.quizx\.R\b', text):
            errors.append(f'{source}: app resource reference in library')
        if 'com.studypur.quizx.core.ui.R' in text:
            for key in re.findall(r'(?<!\.)\bR\.string\.(\w+)|com\.studypur\.quizx\.core\.ui\.R\.string\.(\w+)', text):
                if (key[0] or key[1]) not in base:
                    errors.append(f'{source}: unresolved string {key[0] or key[1]}')

for name, files in classes.items():
    if len(files) > 1:
        errors.append(f'Duplicate class {name}: {files}')
if errors:
    sys.exit('\n'.join(errors))
print(f'{len(base)} matching string keys, {len(classes)} unique class names')
