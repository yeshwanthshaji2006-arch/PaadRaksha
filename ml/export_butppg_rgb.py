"""Export BUT PPG 3-channel recordings (real red/green levels) to CSV, for the Kotlin rule-SQI evaluation
(app/src/test/.../ppg/ButPpgRuleEvalTest.kt). Columns: id, quality, site, then 300 red, then 300 green."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from butppg_io import labels, read_rgb
root, out = sys.argv[1], sys.argv[2]
ann, info = labels(root)
n = 0
with open(out, 'w') as f:
    for rid, r in ann.items():
        rg = read_rgb(root, rid)
        if rg is None or len(rg[0]) < 300:
            continue
        site = 'finger' if info.get(rid, {}).get('Ear/finger') == '1' else 'ear'
        f.write(','.join([rid, r['Quality'], site] + ['%.4f' % v for v in rg[0][:300]] + ['%.4f' % v for v in rg[1][:300]]) + '\n')
        n += 1
print('exported', n)
