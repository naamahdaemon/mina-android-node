"""Catch launcher inflation/resource regressions without an Android build."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

RES = Path(__file__).resolve().parents[1] / 'android/app/src/main/res'
A = '{http://schemas.android.com/apk/res/android}'


class WidgetResourcesTest(unittest.TestCase):
    def test_remote_views_are_inflatable_and_both_have_native_timers(self):
        # RemoteViews accepts only framework classes explicitly annotated for it.
        allowed = {'LinearLayout', 'TextView', 'Chronometer'}
        for variant in ('compact', 'detailed'):
            tree = ET.parse(RES / f'layout/widget_node_{variant}.xml')
            views = list(tree.iter())
            self.assertTrue(all(v.tag in allowed for v in views))
            ids = {v.attrib.get(A + 'id'): v.tag for v in views}
            for name in ('slot', 'power'):
                self.assertEqual('Chronometer', ids[f'@+id/widget_{name}_timer'])
            for v in views:
                self.assertIn(A + 'layout_width', v.attrib)
                self.assertIn(A + 'layout_height', v.attrib)

    def test_picker_resources_and_translations_resolve(self):
        strings = {v.attrib['name'] for v in ET.parse(RES / 'values/strings.xml').getroot()}
        for variant in ('compact', 'detailed'):
            provider = ET.parse(RES / f'xml/widget_node_{variant}.xml').getroot()
            self.assertEqual('0', provider.attrib[A + 'updatePeriodMillis'])
            for path in (RES / f'xml/widget_node_{variant}.xml', RES / f'layout/widget_node_{variant}.xml'):
                for v in ET.parse(path).iter():
                    for value in v.attrib.values():
                        if value.startswith('@string/'):
                            self.assertIn(value.split('/', 1)[1], strings)
                        elif value.startswith('@layout/'):
                            self.assertTrue((RES / 'layout' / (value.split('/', 1)[1] + '.xml')).is_file())


if __name__ == '__main__':
    unittest.main()
