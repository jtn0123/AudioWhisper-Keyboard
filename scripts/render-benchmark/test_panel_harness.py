"""Adversarial checks for panel fixture targeting and semantic-container normalization."""
from pathlib import Path
import runpy
import unittest

ROOT = Path(__file__).parent
panels = runpy.run_path(str(ROOT / 'panels.py'))
compare = runpy.run_path(str(ROOT / 'compare-panels.py'))


def node(parent, bounds, text=None, kind='android.view.View', enabled=True, visible=True, clickable=False):
    return {'parent': parent, 'bounds': bounds, 'text': text, 'description': None,
            'class': kind, 'enabled': enabled, 'visible': visible, 'clickable': clickable,
            'actions': [{'id': 16}] if clickable else []}


class PanelHarnessTests(unittest.TestCase):
    def test_live_action_bounds_reject_root_offscreen_and_malformed_replies(self):
        self.assertIsNone(panels['panel_bounds']({}))
        self.assertEqual([71, 2045, 217, 2088], panels['panel_bounds']({'buttonBounds': [71, 2045, 217, 2088]}))
        self.assertEqual([287, 1675, 530, 1881], panels['panel_bounds']({'buttonBounds': [287, 1675, 530, 1881]}))
        for bounds in ([0, 1562, 1080, 2274], [71, 2245, 217, 2388], [True, 2045, 217, 2088], [1, 2, 3]):
            with self.subTest(bounds=bounds), self.assertRaises(RuntimeError):
                panels['panel_bounds']({'buttonBounds': bounds})
        with self.assertRaises(ValueError):
            panels['panel_point'](None, 'Unlisted')

    def test_disabled_native_button_never_targets_the_clickable_root(self):
        nodes = [node(-1, [0, 1562, 1080, 2274], kind='android.widget.FrameLayout', clickable=True),
                 node(0, [287, 1686, 530, 1881], 'Copy', 'android.widget.Button', enabled=False)]
        self.assertEqual((408, 1783), panels['center'](panels['named'](nodes, 'Copy')))

    def test_compose_taps_use_the_visible_label_and_comparison_uses_container_state(self):
        nodes = [node(-1, [0, 1562, 1080, 2274], clickable=True),
                 node(0, [287, 1686, 530, 1881], enabled=False),
                 node(1, [368, 1780, 449, 1823], 'Copy', 'android.widget.TextView')]
        self.assertEqual((408, 1801), panels['center'](panels['named'](nodes, 'Copy')))
        target = compare['targets']({'nodes': nodes})['Copy']
        self.assertFalse(target['enabled'])
        self.assertEqual(nodes[1]['bounds'], target['bounds'])

    def test_partly_visible_tile_keeps_its_label_when_the_text_leaf_is_clipped(self):
        nodes = [node(-1, [0, 1562, 1080, 2274]),
                 node(0, [287, 2227, 530, 2263], enabled=False),
                 node(1, [368, 2369, 449, 2412], 'Copy', 'android.widget.TextView', visible=False)]
        target = compare['targets']({'nodes': nodes})['Copy']
        self.assertFalse(target['enabled'])
        self.assertEqual(nodes[1]['bounds'], target['bounds'])
        nodes[1]['visible'] = False
        self.assertNotIn('Copy', compare['targets']({'nodes': nodes}))

    def test_native_text_node_does_not_expand_to_the_root_bounds(self):
        nodes = [node(-1, [0, 132, 1080, 2274], kind='android.widget.FrameLayout', clickable=True),
                 node(0, [44, 708, 1036, 757], 'Sticky action (1)', 'android.widget.TextView')]
        nodes[1]['description'] = nodes[1]['text']
        self.assertEqual(nodes[1]['bounds'], compare['targets']({'nodes': nodes})['Sticky action (1)']['bounds'])

    def keyboard(self, described):
        """Two rows of keys under one container, as both renderers lay them out: a full top row,
        and a bottom row whose widest key is the space bar, with the emoji key just before it."""
        nodes = [node(-1, [0, 0, 1080, 900]), node(0, [0, 300, 1080, 900])]
        nodes += [node(1, [x, 300, x + 108, 450], 'k') for x in range(0, 1080, 108)]
        bottom = [(0, 160), (160, 280), (280, 400), (400, 520), (520, 800), (800, 920), (920, 1080)]
        nodes += [node(1, [left, 750, right, 900]) for left, right in bottom]
        nodes.append(node(1, [0, 750, 1080, 900], visible=False))
        if described:
            nodes[-5]['description'] = panels['EMOJI']
        return nodes

    def test_compose_emoji_key_is_the_key_just_before_the_space_bar(self):
        nodes = self.keyboard(described=False)
        self.assertIs(nodes[-5], panels['emoji_key'](nodes, 'compose'))
        self.assertEqual(7, len(panels['bottom_row'](nodes)))

    def test_rust_emoji_key_is_the_described_key_and_sits_beside_the_space_bar(self):
        nodes = self.keyboard(described=True)
        self.assertIs(nodes[-5], panels['emoji_key'](nodes, 'rust'))
        self.assertIs(nodes[-5], panels['beside_space'](nodes))
        self.assertIsNone(panels['emoji_key'](self.keyboard(described=False), 'rust'))

    def test_no_emoji_key_without_a_keyboard_row(self):
        self.assertIsNone(panels['emoji_key']([], 'compose'))
        nodes = [node(-1, [0, 0, 1080, 900]), node(0, [0, 750, 500, 900]), node(0, [500, 750, 1080, 900])]
        self.assertIsNone(panels['emoji_key'](nodes, 'compose'))
        nodes = [node(-1, [0, 0, 1080, 900]), node(0, [0, 750, 780, 900])]
        nodes += [node(0, [x, 750, x + 100, 900]) for x in (780, 880, 980)]
        self.assertIsNone(panels['beside_space'](nodes))

    def test_a_target_comes_from_the_first_capture_that_shows_it(self):
        first = {'nodes': [node(-1, [0, 0, 100, 100], 'a', clickable=True)]}
        second = {'nodes': [node(-1, [0, 0, 100, 100], 'b', clickable=True)]}
        self.assertIs(second['nodes'][0], panels['shown']((first, second), 'b'))
        self.assertIs(first['nodes'][0], panels['shown']((first, second), 'a'))
        with self.assertRaises(RuntimeError):
            panels['shown']((first, second), 'c')


if __name__ == '__main__':
    suite = unittest.TestSuite([unittest.defaultTestLoader.loadTestsFromTestCase(cls)
                               for cls in (PanelHarnessTests, compare['ComparatorTests'])])
    raise SystemExit(not unittest.TextTestRunner().run(suite).wasSuccessful())
