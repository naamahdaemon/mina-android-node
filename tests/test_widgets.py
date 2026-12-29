"""Catch launcher inflation/resource regressions without an Android build."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

RES = Path(__file__).resolve().parents[1] / 'android/app/src/main/res'
A = '{http://schemas.android.com/apk/res/android}'


class WidgetResourcesTest(unittest.TestCase):
    variants = ('attempts', 'timings', 'transactions', 'last', 'health', 'summary')

    def test_mini_panorama_requests_two_by_one_and_can_resize_in_both_directions(self):
        provider = ET.parse(RES / 'xml/widget_node_mini.xml').getroot()
        self.assertEqual('2', provider.attrib[A+'targetCellWidth'])
        self.assertEqual('1', provider.attrib[A+'targetCellHeight'])
        self.assertEqual('horizontal|vertical', provider.attrib[A+'resizeMode'])
        self.assertEqual('0', provider.attrib[A+'updatePeriodMillis'])
        manifest = ET.parse(RES.parent / 'AndroidManifest.xml')
        receiver = next(v for v in manifest.iter('receiver') if v.attrib[A+'name'] == '.MiniPanoramaNodeWidget')
        self.assertEqual('false', receiver.attrib[A+'exported'])
        self.assertEqual('@xml/widget_node_mini', receiver.find('meta-data').attrib[A+'resource'])
        ids = {v.attrib.get(A+'id'): v for v in ET.parse(RES / 'layout/widget_node_mini.xml').iter()}
        for section in ('mini_details', 'mini_power', 'mini_next_time', 'mini_last_block', 'widget_resume'):
            self.assertEqual('gone', ids['@+id/'+section].attrib[A+'visibility'])
        self.assertEqual('48dp', ids['@+id/widget_resume'].attrib[A+'layout_height'])

    def test_recent_attempts_has_five_complete_rows_and_bilingual_title(self):
        import re
        tree = ET.parse(RES / 'layout/widget_production_attempts.xml')
        ids = {v.attrib.get(A+'id'): v.tag for v in tree.iter()}
        for prefix in ('pw_block_', 'pw_state_'):
            self.assertEqual({f'@+id/{prefix}{i}' for i in range(5)}, {name for name in ids if name and re.fullmatch('@\\+id/' + prefix + r'\d+', name)})
        for folder, title in [('values', 'Last five attempts'), ('values-fr', 'Cinq dernières tentatives')]:
            value = next(v for v in ET.parse(RES / folder / 'strings.xml').getroot() if v.attrib.get('name') == 'pw_recent_title')
            self.assertEqual(title, value.text)

    def test_widget_colors_and_surfaces_are_all_addressable_for_theme_updates(self):
        for path in (RES / 'layout').glob('widget*.xml'):
            for view in ET.parse(path).iter():
                if A + 'textColor' in view.attrib or A + 'background' in view.attrib:
                    self.assertIn(A + 'id', view.attrib, path.name)
                background = view.attrib.get(A + 'background', '')
                if background.startswith('@drawable/widget_'):
                    name = background.split('/')[1]
                    self.assertTrue((RES / 'drawable' / (name + '_light.xml')).exists(), name)

    def test_resume_uses_a_private_activity_and_does_not_replace_the_root_action(self):
        manifest = ET.parse(RES.parent / 'AndroidManifest.xml')
        activity = next(v for v in manifest.iter('activity') if v.attrib[A+'name'] == '.WidgetResumeActivity')
        self.assertEqual('false', activity.attrib[A+'exported'])
        for variant in ('detailed', 'wide'):
            views = list(ET.parse(RES / f'layout/widget_node_{variant}.xml').iter())
            resume = next(v for v in views if v.attrib.get(A+'id') == '@+id/widget_resume')
            self.assertEqual('gone', resume.attrib[A+'visibility'])
            self.assertEqual('48dp', resume.attrib[A+'layout_height'])
            self.assertEqual('@string/widget_resume', resume.attrib[A+'text'])

    def test_every_translatable_widget_label_can_be_rebound_in_the_app_language(self):
        for path in (RES / 'layout').glob('widget*.xml'):
            ids = []
            for view in ET.parse(path).iter():
                if A + 'id' in view.attrib:
                    ids.append(view.attrib[A + 'id'])
                if view.tag == 'TextView' and view.attrib.get(A + 'text', '').startswith('@string/'):
                    self.assertIn(A + 'id', view.attrib, f'{path.name}: {view.attrib[A + "text"]}')
            self.assertEqual(len(ids), len(set(ids)), path.name)

    def test_production_widgets_can_inflate_and_resolve_resources(self):
        strings = {v.attrib['name'] for v in ET.parse(RES / 'values/strings.xml').getroot()}
        allowed = {'LinearLayout', 'FrameLayout', 'TextView', 'ImageView'}
        for variant in self.variants:
            provider = ET.parse(RES / f'xml/widget_production_{variant}.xml').getroot()
            self.assertEqual('0', provider.attrib[A + 'updatePeriodMillis'])
            for v in ET.parse(RES / f'layout/widget_production_{variant}.xml').iter():
                self.assertIn(v.tag, allowed)
                self.assertIn(A + 'layout_width', v.attrib)
                self.assertIn(A + 'layout_height', v.attrib)
                for value in v.attrib.values():
                    if value.startswith('@string/'):
                        self.assertIn(value.split('/', 1)[1], strings)

    def test_production_remote_view_targets_have_the_expected_types(self):
        all_ids = {}
        for variant in self.variants:
            views = list(ET.parse(RES / f'layout/widget_production_{variant}.xml').iter())
            ids = {v.attrib.get(A + 'id'): v.tag for v in views}
            for name in ('widget_root', 'pw_updated', 'pw_message', 'pw_network', 'pw_action'):
                self.assertIn('@+id/' + name, ids)
            all_ids.update(ids)
        import re
        source = (RES.parent / 'java/org/minanode/android/ProductionWidgets.kt').read_text(encoding='utf-8')
        for name in re.findall(r'R\.id\.(pw_\w+)', source):
            self.assertIn('@+id/' + name, all_ids)

    def test_remote_views_are_inflatable_and_both_have_native_timers(self):
        # RemoteViews accepts only framework classes explicitly annotated for it.
        allowed = {'LinearLayout', 'FrameLayout', 'TextView', 'Chronometer'}
        for variant in ('compact', 'detailed', 'wide', 'mini'):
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
        for variant in ('compact', 'detailed', 'wide', 'mini'):
            provider = ET.parse(RES / f'xml/widget_node_{variant}.xml').getroot()
            self.assertEqual('0', provider.attrib[A + 'updatePeriodMillis'])
            for path in (RES / f'xml/widget_node_{variant}.xml', RES / f'layout/widget_node_{variant}.xml'):
                for v in ET.parse(path).iter():
                    for value in v.attrib.values():
                        if value.startswith('@string/'):
                            self.assertIn(value.split('/', 1)[1], strings)
                        elif value.startswith('@layout/'):
                            self.assertTrue((RES / 'layout' / (value.split('/', 1)[1] + '.xml')).is_file())

    def test_wide_layout_supports_the_complete_view_update_contract(self):
        detailed = ET.parse(RES / 'layout/widget_node_detailed.xml')
        wide = ET.parse(RES / 'layout/widget_node_wide.xml')
        required = {v.attrib[A + 'id'] for v in detailed.iter() if A + 'id' in v.attrib}
        required.remove('@+id/widget_metrics')
        required.update(('@+id/widget_height', '@+id/widget_peers'))
        available = {v.attrib[A + 'id'] for v in wide.iter() if A + 'id' in v.attrib}
        self.assertTrue(required.issubset(available), required - available)

    def test_timing_axes_use_native_text_outside_the_scaled_plot(self):
        tree = ET.parse(RES / 'layout/widget_production_timings.xml')
        views = {v.attrib.get(A+'id'): v for v in tree.iter() if A+'id' in v.attrib}
        plot = views['@+id/pw_plot']
        self.assertEqual('ImageView', plot.tag)
        self.assertEqual('0dp', plot.attrib[A+'layout_width'])
        self.assertEqual('1', plot.attrib[A+'layout_weight'])
        columns = views['@+id/pw_timing_labels']
        self.assertEqual(5, len(columns))
        for i, cell in enumerate(columns):
            self.assertEqual('1', cell.attrib[A+'layout_weight'])
            self.assertEqual('0dp', cell.attrib[A+'layout_width'])
            for kind in ('height', 'total'):
                label = views[f'@+id/pw_timing_{kind}_{i}']
                self.assertEqual('TextView', label.tag)
                self.assertNotIn(A+'textScaleX', label.attrib)
                self.assertIn(label.attrib[A+'fontFamily'], ('sans-serif', 'sans-serif-medium'))
        for kind in ('max', 'mid', 'zero'):
            self.assertEqual('TextView', views[f'@+id/pw_timing_axis_{kind}'].tag)


if __name__ == '__main__':
    unittest.main()
