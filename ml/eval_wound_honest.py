"""Honest re-evaluation of the wound photo model (UPGRADE_PROMPT A3).

The dataset has no patient IDs, and the "normal" and "wound" photos come from
different sources. A random image-level split therefore lets near-duplicate
frames of the same foot land on both sides, and lets the model learn "which
camera / background" instead of "is there a wound". This script:

1. Groups near-duplicate photos with a 64-bit difference hash (dHash), linking
   any two images within Hamming distance <= HAMMING (union-find). A group is
   our best stand-in for "same patient / same session".
2. Splits 80/20 by group (no group on both sides).
3. Trains a trivial colour-histogram logistic-regression baseline. If a model
   that only sees colour statistics already scores near-perfectly, the
   high accuracy reflects the source confound, not wound recognition.
4. Retrains MobileNetV3-Small (same recipe and augmentations as train.py) on
   the grouped split and reports accuracy, sensitivity, specificity and AUC.

Outputs ml/runs/wound_honest.json. It does NOT overwrite the app's tflite
unless --write-asset is given.

Run:  .venv/Scripts/python -I ml/eval_wound_honest.py [--write-asset]
"""
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "ml"))
from train import find_images, IMG, SEED, ASSET  # noqa: E402

RUNS = ROOT / "ml" / "runs"
HAMMING = 6


def dhash(path):
    im = Image.open(path).convert("L").resize((9, 8), Image.BILINEAR)
    a = np.asarray(im, dtype=np.int16)
    bits = (a[:, 1:] > a[:, :-1]).flatten()
    return int("".join("1" if b else "0" for b in bits), 2)


def colour_hist(path, bins=8):
    im = Image.open(path).convert("RGB").resize((64, 64))
    a = np.asarray(im).reshape(-1, 3) // (256 // bins)
    idx = a[:, 0] * bins * bins + a[:, 1] * bins + a[:, 2]
    h = np.bincount(idx, minlength=bins ** 3).astype(np.float32)
    return h / h.sum()


def group_ids(hashes):
    n = len(hashes)
    parent = list(range(n))

    def find(i):
        while parent[i] != i:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i

    h = np.array(hashes, dtype=np.uint64)
    for i in range(n):
        x = np.bitwise_xor(h[i + 1:], h[i])
        # popcount via bytes
        d = np.unpackbits(x.view(np.uint8).reshape(-1, 8), axis=1).sum(axis=1)
        for j in np.nonzero(d <= HAMMING)[0]:
            a, b = find(i), find(i + 1 + int(j))
            if a != b:
                parent[a] = b
    return [find(i) for i in range(n)]


def metrics(y, p, thr=0.5):
    from sklearn.metrics import roc_auc_score
    y = np.asarray(y)
    pred = (np.asarray(p) >= thr).astype(int)
    tp = int(((pred == 1) & (y == 1)).sum()); tn = int(((pred == 0) & (y == 0)).sum())
    fp = int(((pred == 1) & (y == 0)).sum()); fn = int(((pred == 0) & (y == 1)).sum())
    return {
        "n": int(len(y)), "accuracy": (tp + tn) / len(y),
        "sensitivity_wound": tp / max(1, tp + fn), "specificity_normal": tn / max(1, tn + fp),
        "auc": float(roc_auc_score(y, p)), "tp": tp, "tn": tn, "fp": fp, "fn": fn,
    }


def main():
    write_asset = "--write-asset" in sys.argv
    normal, wound = find_images()
    paths = normal + wound
    labels = [0] * len(normal) + [1] * len(wound)
    print(f"{len(normal)} normal, {len(wound)} wound")

    hashes = [dhash(p) for p in paths]
    groups = group_ids(hashes)
    uniq = sorted(set(groups))
    sizes = np.bincount([uniq.index(g) for g in groups]) if len(uniq) < 20000 else None
    print(f"{len(uniq)} near-duplicate groups (Hamming <= {HAMMING})")

    # Groups that mix labels would leak either way; report them.
    mixed = 0
    by_group = {}
    for g, y in zip(groups, labels):
        by_group.setdefault(g, set()).add(y)
    mixed = sum(1 for s in by_group.values() if len(s) > 1)

    rng = np.random.default_rng(SEED)
    perm = rng.permutation(uniq)
    val_groups = set(perm[: int(len(perm) * 0.2)].tolist())
    is_val = np.array([g in val_groups for g in groups])
    y = np.array(labels)
    tr_idx, va_idx = np.nonzero(~is_val)[0], np.nonzero(is_val)[0]

    # Colour-histogram baseline.
    from sklearn.linear_model import LogisticRegression
    X = np.stack([colour_hist(p) for p in paths])
    lr = LogisticRegression(max_iter=2000, C=10.0)
    lr.fit(X[tr_idx], y[tr_idx])
    base = metrics(y[va_idx], lr.predict_proba(X[va_idx])[:, 1])
    print("colour-histogram baseline:", json.dumps(base))

    # MobileNetV3-Small on the grouped split (same recipe as train.py).
    import tensorflow as tf
    tf.keras.utils.set_random_seed(SEED)

    def load(path, label):
        img = tf.io.decode_image(tf.io.read_file(path), channels=3, expand_animations=False)
        img = tf.image.resize(img, (IMG, IMG))
        return tf.cast(img, tf.float32), tf.cast(label, tf.float32)

    aug = tf.keras.Sequential([
        tf.keras.layers.RandomFlip("horizontal_and_vertical"),
        tf.keras.layers.RandomRotation(0.1),
        tf.keras.layers.RandomZoom(0.15),
        tf.keras.layers.RandomBrightness(0.2, value_range=(0, 255)),
        tf.keras.layers.RandomContrast(0.2),
    ])

    def ds(idx, training):
        d = tf.data.Dataset.from_tensor_slices(([str(paths[i]) for i in idx], [labels[i] for i in idx]))
        d = d.map(load, num_parallel_calls=tf.data.AUTOTUNE)
        if training:
            d = d.shuffle(1024, seed=SEED).map(lambda a, b: (aug(a, training=True), b), num_parallel_calls=tf.data.AUTOTUNE)
        return d.batch(32).prefetch(tf.data.AUTOTUNE)

    train_ds, val_ds = ds(tr_idx, True), ds(va_idx, False)
    bb = tf.keras.applications.MobileNetV3Small(input_shape=(IMG, IMG, 3), include_top=False, weights="imagenet", pooling="avg")
    bb.trainable = False
    inp = tf.keras.Input((IMG, IMG, 3))
    out = tf.keras.layers.Dense(1, activation="sigmoid")(tf.keras.layers.Dropout(0.3)(bb(inp, training=False)))
    model = tf.keras.Model(inp, out)
    model.compile(optimizer=tf.keras.optimizers.Adam(1e-3), loss="binary_crossentropy")
    model.fit(train_ds, validation_data=val_ds, epochs=5, verbose=2)
    bb.trainable = True
    for layer in bb.layers[:-30]:
        layer.trainable = False
    model.compile(optimizer=tf.keras.optimizers.Adam(1e-5), loss="binary_crossentropy")
    model.fit(train_ds, validation_data=val_ds, epochs=4, verbose=2)
    p = model.predict(val_ds, verbose=0).ravel()
    cnn = metrics(y[va_idx], p)
    print("MobileNetV3-Small grouped split:", json.dumps(cnn))

    report = {
        "split": f"group split 80/20 by dHash near-duplicate groups (Hamming <= {HAMMING}), seed {SEED}",
        "images": {"normal": len(normal), "wound": len(wound)},
        "groups": len(uniq), "largest_group": int(sizes.max()) if sizes is not None else None,
        "groups_with_both_labels": mixed,
        "train_images": int(len(tr_idx)), "val_images": int(len(va_idx)),
        "colour_histogram_baseline": base,
        "mobilenetv3_small_grouped": cnn,
        "caveat": ("No patient IDs exist, so dHash groups only approximate patients. Normal and wound photos come "
                   "from different sources; if the colour-histogram baseline is also near-perfect, the numbers "
                   "measure source separation, not wound recognition on real patients. Not validated clinically."),
    }
    RUNS.mkdir(parents=True, exist_ok=True)
    (RUNS / "wound_honest.json").write_text(json.dumps(report, indent=2))
    print(json.dumps(report, indent=2))

    if write_asset:
        conv = tf.lite.TFLiteConverter.from_keras_model(model)
        conv.optimizations = [tf.lite.Optimize.DEFAULT]
        ASSET.write_bytes(conv.convert())
        print("Wrote", ASSET)


if __name__ == "__main__":
    main()
