"""WCAG contrast checks for selected QuizX theme text/surface pairs.

This is a token-level check, not a substitute for rendered accessibility testing.
"""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
COLOR_FILE = ROOT / 'core-ui/src/main/java/com/studypur/quizx/ui/theme/Color.kt'
THEME_FILE = ROOT / 'core-ui/src/main/java/com/studypur/quizx/ui/theme/Theme.kt'


def luminance(hex_value):
    channels = [int(hex_value[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    linear = [c / 12.92 if c <= .04045 else ((c + .055) / 1.055) ** 2.4 for c in channels]
    return .2126 * linear[0] + .7152 * linear[1] + .0722 * linear[2]


def contrast(a, b):
    low, high = sorted((luminance(a), luminance(b)))
    return (high + .05) / (low + .05)


class ContrastTest(unittest.TestCase):
    def test_role_text_on_primary_and_container(self):
        values = dict(re.findall(r'val\s+(\w+)\s*=\s*Color\(0xFF([0-9A-Fa-f]{6})\)', COLOR_FILE.read_text()))
        for prefix in ('md_theme_light', 'md_theme_dark', 'creator_light', 'creator_dark', 'owner_light', 'owner_dark'):
            for foreground, background in (('onPrimary', 'primary'), ('onPrimaryContainer', 'primaryContainer')):
                with self.subTest(role=prefix, foreground=foreground):
                    self.assertGreaterEqual(contrast(values[f'{prefix}_{foreground}'], values[f'{prefix}_{background}']), 4.5)

    def test_shared_surface_variant_text(self):
        text = THEME_FILE.read_text()
        pairs = re.findall(r'surfaceVariant = androidx\.compose\.ui\.graphics\.Color\(0xFF([0-9A-Fa-f]{6})\),\s*onSurfaceVariant = androidx\.compose\.ui\.graphics\.Color\(0xFF([0-9A-Fa-f]{6})\)', text)
        self.assertEqual(len(pairs), 6)
        for bg, fg in pairs:
            self.assertGreaterEqual(contrast(fg, bg), 4.5)


if __name__ == '__main__':
    unittest.main()
