"""Compare the existing public glide/candidate/cancel traces with agent-device idle.

python3 -I scripts/render-benchmark/input-glide.py OUTPUT [BASELINE] [--dictionary fixture|device]
Glide ranks candidates with the learned words, so this runs from the committed dictionary fixture
unless told otherwise, and prints the state it used by name and hash (store-session.py).
"""
import argparse
import json
import os
from pathlib import Path
import runpy
import sys

api=runpy.run_path(str(Path(__file__).with_name('a11y_device.py')))
panels=runpy.run_path(str(Path(__file__).with_name('panels.py')))
stores=runpy.run_path(str(Path(__file__).with_name('store-session.py')))


def check(args):
    d=api['Device'](args.output)
    root=d.output
    original=d.original_accessibility()
    results={}
    try:
        d.mute()
        d.probe()
        for renderer in ('compose','rust'):
            d.renderer(renderer)
            d.probe()
            d.services(api['SERVICE'])
            tree=d.capture('ready-'+renderer,lambda ns:any(n.get('text') in ('e','E') for n in ns))
            if any(n.get('text')=='E' for n in tree['nodes']):d.tap(70,2060)
            panels['observer_off'](d)
            saved=sys.argv
            sys.argv=['gestures.py',api['steady']['path']() if os.environ.get('AGENT_DEVICE') else str(Path(__file__).with_name('adb-input.sh').resolve()),str(root/renderer),'--glide-only']
            try:runpy.run_path(str(Path(__file__).with_name('gestures.py')),run_name='__main__')
            finally:sys.argv=saved
            results[renderer]=json.loads((root/renderer/'gestures.json').read_text())
        assert results['compose']==results['rust'],'Glide renderer state differs'
        d.save('glide.json',results)
        if args.baseline:
            baseline=json.loads(Path(args.baseline).read_text())
            assert results.keys()==baseline.keys(),'Glide renderer cohorts differ'
            for renderer,steps in baseline.items():
                assert len(results[renderer])==len(steps),'Glide checkpoint count differs'
                for actual,expected in zip(results[renderer],steps):
                    assert all(actual[key]==value for key,value in expected.items()),'Pre/post glide state differs'
        print('Both renderers match existing glide/candidate/cancel digest checkpoints')
    finally:d.restore_accessibility(original)


parser=argparse.ArgumentParser(description=__doc__,formatter_class=argparse.RawDescriptionHelpFormatter)
parser.add_argument('output');parser.add_argument('baseline',nargs='?')
stores['add_dictionary_option'](parser)
args=parser.parse_args()
with stores['dictionary_session'](Path(args.output)/'stores',args.dictionary):
    check(args)
