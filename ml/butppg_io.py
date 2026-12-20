"""Reader for the BUT PPG database (PhysioNet, CC BY 4.0), version 2.0.0.

Two header layouts exist in v2.0.0:
  * records up to ~111xxx: header says "300 signals x 1 sample" (a header quirk); each "signal" is one
    time sample, decoded as (d - baseline) / gain. Values are about -254. Checked against the ECG
    QRS times (ml/train_ppg_quality.py --check-polarity): this trace dips at systole like true red,
    so it is returned as-is (pulse polarity matches; its DC level is not a real red level).
  * later records: 3 interleaved channels PPG_R, PPG_G, PPG_B, 300 samples each.
Both are returned as the red channel (0..255 scale), 30 Hz, 10 s.
"""
import csv
import os
import numpy as np


def _fmt(field):
    g = float(field.split('(')[0])
    b = int(field.split('(')[1].split(')')[0]) if '(' in field else 0
    return g, b


def read_red(root, rid):
    rid = str(rid)
    with open(os.path.join(root, rid, rid + '_PPG.hea')) as f:
        lines = [l for l in f.read().splitlines() if l and not l.startswith('#')]
    name, nsig, fs, nsamp = lines[0].split()[:4]
    nsig, nsamp, fs = int(nsig), int(nsamp), float(fs)
    d = np.fromfile(os.path.join(root, rid, rid + '_PPG.dat'), dtype='<i2').astype(np.float64)
    gb = [_fmt(l.split()[2]) for l in lines[1:1 + nsig]]
    if nsamp == 1:
        g = np.array([x[0] for x in gb]); b = np.array([x[1] for x in gb])
        x = (d[:nsig] - b) / g
        return x, fs, 'single'
    d = d[: nsig * nsamp].reshape(nsamp, nsig)
    names = [l.split()[-1] for l in lines[1:1 + nsig]]
    k = names.index('PPG_R') if 'PPG_R' in names else 0
    g, b = gb[k]
    return (d[:, k] - b) / g, fs, 'rgb'


def read_qrs_seconds(root, rid):
    """QRS positions from the .qrs annotation (WFDB MIT format), in seconds (ECG at 1000 Hz)."""
    rid = str(rid)
    p = os.path.join(root, rid, rid + '.qrs')
    if not os.path.exists(p):
        return None
    raw = np.fromfile(p, dtype='<u2')
    t, out, i = 0, [], 0
    while i < len(raw):
        w = int(raw[i]); typ = w >> 10; inter = w & 0x3FF
        if typ == 0 and inter == 0:
            break
        if typ == 59:  # SKIP: next two words are a 32-bit interval
            inter = (int(raw[i + 1]) << 16) | int(raw[i + 2]); t += inter; i += 3; continue
        if typ >= 59:
            i += 1; continue
        t += inter; out.append(t); i += 1
    return np.array(out) / 1000.0


def labels(root):
    with open(os.path.join(root, 'quality-hr-ann.csv'), encoding='utf-8-sig') as f:
        ann = {r['ID']: r for r in csv.DictReader(f)}
    with open(os.path.join(root, 'subject-info.csv'), encoding='utf-8-sig') as f:
        info = {r['ID']: r for r in csv.DictReader(f)}
    return ann, info


def read_rgb(root, rid):
    """(red, green) for 3-channel records, or None for single-channel records."""
    rid = str(rid)
    with open(os.path.join(root, rid, rid + '_PPG.hea')) as f:
        lines = [l for l in f.read().splitlines() if l and not l.startswith('#')]
    nsig, nsamp = int(lines[0].split()[1]), int(lines[0].split()[3])
    if nsamp == 1:
        return None
    d = np.fromfile(os.path.join(root, rid, rid + '_PPG.dat'), dtype='<i2').astype(np.float64)[: nsig * nsamp].reshape(nsamp, nsig)
    names = [l.split()[-1] for l in lines[1:1 + nsig]]
    out = []
    for ch in ('PPG_R', 'PPG_G'):
        k = names.index(ch); g, b = _fmt(lines[1 + k].split()[2])
        out.append((d[:, k] - b) / g)
    return out[0], out[1]
