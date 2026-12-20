"""Train the PPG signal-quality model (AI layer 3) on the BUT PPG database.

Data: Brno University of Technology Smartphone PPG Database (BUT PPG) v2.0.0, PhysioNet,
CC BY 4.0, open access (no login). 3,888 ten-second smartphone-camera PPG recordings, 50 subjects,
finger (rear camera + LED) or ear (front camera). Expert label per recording: 1 = good enough for
heart-rate estimation, 0 = not.

IMPORTANT: trained on fingertip and ear recordings; toe performance has not been measured.

Input (must match the app, see PpgQualityModel.kt): red channel at 30 Hz, 10 s = 300 samples,
zero-phase 2nd-order Butterworth high-pass 0.5 Hz then low-pass 4 Hz (as PpgSignal.bandPass),
z-scored, clipped to +-5. Output: probability that the window is good quality.

Evaluation: 5-fold cross-validation grouped by subject (no subject in both train and test),
pooled out-of-fold predictions. The exported model is then trained on all subjects.

Usage:  .venv/Scripts/python -I ml/train_ppg_quality.py --root ml/data/butppg/extracted/<folder>
"""
import argparse
import json
import os
import shutil
import sys
import time

import numpy as np
from scipy.signal import butter, filtfilt
from sklearn.metrics import roc_auc_score
from sklearn.model_selection import GroupKFold

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from butppg_io import labels, read_red  # noqa: E402

N = 300
FS = 30.0


def preprocess(red):
    x = np.asarray(red, dtype=np.float64)
    if len(x) < N:
        x = np.pad(x, (0, N - len(x)), mode='edge')
    x = x[:N]
    bh, ah = butter(2, 0.5 / (FS / 2), 'high')
    bl, al = butter(2, 4.0 / (FS / 2), 'low')
    y = filtfilt(bl, al, filtfilt(bh, ah, x))
    sd = y.std()
    y = (y - y.mean()) / (sd if sd > 1e-9 else 1.0)
    return np.clip(y, -5, 5).astype(np.float32)


def load(root):
    ann, info = labels(root)
    X, y, g, site, ids = [], [], [], [], []
    skipped = 0
    for rid, r in ann.items():
        try:
            red, fs, _ = read_red(root, rid)
        except Exception:
            skipped += 1
            continue
        if fs != FS or len(red) < N * 0.9 or not np.all(np.isfinite(red)):
            skipped += 1
            continue
        X.append(preprocess(red)); y.append(int(r['Quality'])); g.append(int(rid) // 1000)
        site.append('finger' if info.get(rid, {}).get('Ear/finger') == '1' else 'ear'); ids.append(rid)
    return np.stack(X), np.array(y), np.array(g), np.array(site), ids, skipped


def build_model():
    import tensorflow as tf
    L = tf.keras.layers
    inp = L.Input((N, 1))
    x = inp
    for f, k in [(16, 7), (32, 5), (32, 5), (64, 3)]:
        x = L.Conv1D(f, k, padding='same', use_bias=False)(x)
        x = L.BatchNormalization()(x)
        x = L.ReLU()(x)
        x = L.MaxPool1D(2)(x)
    x = L.GlobalAveragePooling1D()(x)
    x = L.Dropout(0.3)(x)
    x = L.Dense(32, activation='relu')(x)
    out = L.Dense(1, activation='sigmoid')(x)
    m = tf.keras.Model(inp, out)
    m.compile(optimizer=tf.keras.optimizers.Adam(1e-3), loss='binary_crossentropy', metrics=['accuracy'])
    return m


def augment(X, rng):
    """Random circular shift and small Gaussian noise (the signal is already z-scored)."""
    shifts = rng.integers(0, N, size=len(X))
    Xa = np.stack([np.roll(x, s) for x, s in zip(X, shifts)])
    return (Xa + rng.normal(0, 0.1, Xa.shape)).astype(np.float32)


def fit(X, y, epochs, seed):
    import tensorflow as tf
    tf.keras.utils.set_random_seed(seed)
    rng = np.random.default_rng(seed)
    m = build_model()
    w1 = len(y) / (2.0 * max(1, y.sum())); w0 = len(y) / (2.0 * max(1, (1 - y).sum()))
    for _ in range(epochs):
        m.fit(augment(X, rng)[..., None], y, epochs=1, batch_size=64, verbose=0, class_weight={0: w0, 1: w1})
    return m


def metrics(y, p, thr=0.5):
    pred = (p >= thr).astype(int)
    tp = int(((pred == 1) & (y == 1)).sum()); tn = int(((pred == 0) & (y == 0)).sum())
    fp = int(((pred == 1) & (y == 0)).sum()); fn = int(((pred == 0) & (y == 1)).sum())
    sens = tp / max(1, tp + fn); spec = tn / max(1, tn + fp)
    return {
        'n': int(len(y)), 'good': int(y.sum()), 'poor': int((1 - y).sum()),
        'accuracy': (tp + tn) / max(1, len(y)),
        'sensitivity_good': sens, 'specificity_poor': spec, 'balanced_accuracy': (sens + spec) / 2,
        'auc': float(roc_auc_score(y, p)) if 0 < y.sum() < len(y) else None,
        'tp': tp, 'tn': tn, 'fp': fp, 'fn': fn,
    }


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--root', required=True)
    ap.add_argument('--out', default=os.path.join(os.path.dirname(os.path.abspath(__file__)), 'runs', 'ppg'))
    ap.add_argument('--epochs', type=int, default=30)
    ap.add_argument('--assets', default=os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'assets'))
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    t0 = time.time()
    X, y, g, site, ids, skipped = load(a.root)
    print(f'loaded {len(y)} recordings ({y.sum()} good, {(1 - y).sum()} poor), {len(set(g))} subjects, skipped {skipped}')

    oof = np.zeros(len(y))
    for k, (tr, te) in enumerate(GroupKFold(n_splits=5).split(X, y, g)):
        assert not set(g[tr]) & set(g[te])
        m = fit(X[tr], y[tr], a.epochs, seed=k)
        oof[te] = m.predict(X[te][..., None], verbose=0).ravel()
        print(f'fold {k}: test subjects {sorted(set(g[te]))}, acc {metrics(y[te], oof[te])["accuracy"]:.3f}')

    res = {
        'dataset': 'BUT PPG v2.0.0 (PhysioNet, CC BY 4.0), doi:10.13026/tn53-8153',
        'caveat': 'Trained on fingertip and ear recordings; toe performance not yet measured.',
        'evaluation': '5-fold cross-validation grouped by subject (pooled out-of-fold predictions, threshold 0.5). Positive class = good quality.',
        'input': '300 samples, 30 Hz red, band-pass 0.5-4 Hz zero-phase (2nd-order HP then LP), z-score, clip +-5',
        'skipped_records': skipped,
        'all': metrics(y, oof),
        'finger': metrics(y[site == 'finger'], oof[site == 'finger']),
        'ear': metrics(y[site == 'ear'], oof[site == 'ear']),
        'majority_class_accuracy': float(max(y.mean(), 1 - y.mean())),
    }
    np.save(os.path.join(a.out, 'oof_predictions.npy'), oof)

    final = fit(X, y, a.epochs, seed=99)
    import tensorflow as tf
    conv = tf.lite.TFLiteConverter.from_keras_model(final)
    tfl = conv.convert()
    path = os.path.join(a.out, 'ppg_quality.tflite')
    open(path, 'wb').write(tfl)
    # Sanity: the tflite model reproduces the Keras model.
    it = tf.lite.Interpreter(model_content=tfl); it.allocate_tensors()
    i0 = it.get_input_details()[0]; o0 = it.get_output_details()[0]
    diffs = []
    for x in X[:50]:
        it.set_tensor(i0['index'], x[None, :, None]); it.invoke()
        diffs.append(abs(float(it.get_tensor(o0['index'])[0, 0]) - float(final.predict(x[None, :, None], verbose=0)[0, 0])))
    res['tflite_bytes'] = len(tfl)
    res['tflite_max_abs_diff_vs_keras'] = float(max(diffs))
    res['input_shape'] = [int(v) for v in i0['shape']]
    res['train_seconds'] = round(time.time() - t0, 1)
    json.dump(res, open(os.path.join(a.out, 'metrics.json'), 'w'), indent=2)
    if a.assets and os.path.isdir(a.assets):
        shutil.copy(path, os.path.join(a.assets, 'ppg_quality.tflite'))
    print(json.dumps(res, indent=2))


if __name__ == '__main__':
    main()
