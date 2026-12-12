#!/usr/bin/env python3
from pathlib import Path
import xml.etree.ElementTree as ET
for path in Path('app/build/outputs/androidTest-results').glob('**/*.xml'):
    try:
        root = ET.parse(path).getroot()
    except ET.ParseError:
        continue
    for test in root.iter('testcase'):
        for failure in list(test.findall('failure')) + list(test.findall('error')):
            message = f'{test.get("classname")}.{test.get("name")}: {failure.get("message", "")}\n{failure.text or ""}'
            print('::error title=Offline test failure::' + message[:12000].replace('%','%25').replace('\r','%0D').replace('\n','%0A'))
