"""Rule gate (Kotlin PpgSignal, per-record CSV from ButPpgRuleEvalTest) combined with the CNN's
subject-grouped out-of-fold probabilities (ml/runs/ppg/oof_predictions.npy). Prints metrics."""
import os, sys, json
import numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from butppg_io import labels
root, rule_csv = sys.argv[1], sys.argv[2]
ann, info = labels(root)
ids = list(ann.keys())  # same order as train_ppg_quality.load (no records skipped)
oof = np.load(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'runs', 'ppg', 'oof_predictions.npy'))
cnn = dict(zip(ids, oof))
rule = dict(l.strip().split(',') for l in open(rule_csv) if l.strip())
def m(rows):
    y = np.array([r[0] for r in rows]); p = np.array([r[1] for r in rows])
    tp = int(((p == 1) & (y == 1)).sum()); tn = int(((p == 0) & (y == 0)).sum()); fp = int(((p == 1) & (y == 0)).sum()); fn = int(((p == 0) & (y == 1)).sum())
    return {'n': len(y), 'accuracy': round((tp + tn) / len(y), 3), 'sensitivity_good': round(tp / max(1, tp + fn), 3), 'specificity_poor': round(tn / max(1, tn + fp), 3)}
out = {}
for site in ['finger', 'ear']:
    recs = [i for i in rule if info[i]['Ear/finger'] == ('1' if site == 'finger' else '0')]
    y = lambda i: int(ann[i]['Quality'])
    out[site] = {
        'rule_only': m([(y(i), int(rule[i])) for i in recs]),
        'cnn_only': m([(y(i), int(cnn[i] >= 0.5)) for i in recs]),
        'rule_AND_cnn': m([(y(i), int(rule[i] == '1' and cnn[i] >= 0.5)) for i in recs]),
        'rule_OR_cnn': m([(y(i), int(rule[i] == '1' or cnn[i] >= 0.5)) for i in recs]),
    }
print(json.dumps(out, indent=1))
json.dump(out, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'runs', 'ppg', 'combined_metrics.json'), 'w'), indent=1)
