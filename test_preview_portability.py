"""Narrow source regression checks; local AI-assisted MIT authorship, 2026-11-24.
These static checks do not execute a game, command or world placement.
"""
from pathlib import Path
import json
import subprocess
import sys
import unittest

ROOT = Path(__file__).resolve().parent
JAVA = ROOT / 'src/main/java/local/monocreate/villages'

class PreviewPortabilityTests(unittest.TestCase):
    def test_no_capture_location_lookup(self):
        source = (JAVA / 'FortPreviewCommand.java').read_text(encoding='utf-8')
        self.assertNotIn('getWorldData()', source)
        self.assertNotIn('getLevelName()', source)
        self.assertNotIn('protectedRegions', source)

    def test_other_preview_safeguards_retained(self):
        source = (JAVA / 'FortPreviewCommand.java').read_text(encoding='utf-8')
        for marker in ('source.hasPermission(2)', 'Commands.literal("confirm")',
                       'source.getPlayerOrException()', '!level.dimension().equals(Level.OVERWORLD)',
                       '!player.isCreative() && !player.isSpectator()',
                       'floor < level.getMinBuildHeight() + 1 || floor + 36 >= level.getMaxBuildHeight()',
                       'level.getWorldBorder().isWithinBounds', 'if (template.isEmpty())',
                       'size.getX() != part.width()', 'size.getY() != part.height()', 'size.getZ() != part.depth()',
                       'amendments:wall_lantern', 'create:white_sail', 'No preview blocks placed.',
                       'Use an empty disposable test area.'):
            self.assertIn(marker, source)

    def test_ctov_and_required_mixins_retained(self):
        source = (ROOT / 'src/main/resources/META-INF/neoforge.mods.toml').read_text()
        self.assertIn('modId="ctov"', source)
        self.assertIn('versionRange="[3.6.4]"', source)
        mixins = json.loads((ROOT / 'src/main/resources/monocreate-villages.mixins.json').read_bytes())
        self.assertTrue(mixins['required'])
        self.assertEqual(mixins['injectors']['defaultRequire'], 1)

    def test_installer_rejected(self):
        result = subprocess.run([sys.executable, '-B', str(ROOT / 'build.py'),
                                 '--libraries', '.', '--mods', '.', '--install'], capture_output=True, text=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn('unrecognized arguments', result.stderr)

if __name__ == '__main__':
    unittest.main()
