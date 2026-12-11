"""Check the launcher contract even on machines without the Android SDK."""
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / 'android/app/src/main'
A = '{http://schemas.android.com/apk/res/android}'

class LauncherContract(unittest.TestCase):
    def xml(self, path):
        self.assertTrue(path.is_file(), f'Missing Android widget resource {path.name}')
        return ET.parse(path).getroot()

    def test_discoverable_home_widget(self):
        manifest = self.xml(MAIN / 'AndroidManifest.xml')
        provider = manifest.find(".//receiver/meta-data[@%sname='android.appwidget.provider']" % A)
        self.assertIsNotNone(provider)
        info = self.xml(MAIN / ('res/' + provider.get(A+'resource')[1:] + '.xml'))
        self.assertEqual(info.get(A+'widgetCategory'), 'home_screen')
        self.assertEqual(info.get(A+'targetCellWidth'), '4')
        self.assertEqual(info.get(A+'targetCellHeight'), '2')
        self.assertEqual(info.get(A+'updatePeriodMillis'), '0')

    def test_distinct_touch_zones(self):
        root = self.xml(MAIN / 'res/layout/radio.xml')
        ids = [v.get(A+'id','').split('/')[-1] for v in root.iter()]
        for name in ['cabinet','previous','toggle','next','dial0','dial1','dial2','dial3']:
            self.assertEqual(ids.count(name),1,name)

    def test_audio_is_private_and_runs_in_foreground(self):
        root = self.xml(MAIN / 'AndroidManifest.xml')
        service = root.find('./application/service')
        self.assertEqual(service.get(A+'foregroundServiceType'),'mediaPlayback')
        self.assertEqual(service.get(A+'exported'),'false')
        self.assertEqual(root.find('application').get(A+'usesCleartextTraffic'),'false')

if __name__ == '__main__': unittest.main()
