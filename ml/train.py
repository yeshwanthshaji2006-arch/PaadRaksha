"""
Train PaadRaksha's "wound-like vs normal skin" photo classifier and export it to .tflite.

Dataset: "Lower Limb and Feet Wound Image Dataset for Medical Analysis", Md Masudul Islam et al.,
Mendeley Data, DOI 10.17632/hsj38fwnvr.3, licence CC BY 4.0.
  https://data.mendeley.com/datasets/hsj38fwnvr/3
Download "Wound Image Dataset.zip" in a browser (no login needed) and save it as
  ml/data/wound_dataset.zip

Model: MobileNetV3-Small (Keras Applications, ImageNet weights, Apache-2.0), transfer learning on CPU.

Usage (from the project root, inside .venv):
  .venv\\Scripts\\python.exe ml\\train.py
Outputs:
  app/src/main/assets/wound_classifier.tflite   input 224x224x3 float32 RGB 0..255, output [1,1] P(wound-like)
  ml/runs/metrics.json                           real validation numbers (copy them into STATUS.md)

HONEST LIMITS: the healthy-foot images and the wound images come from different sources/cameras, so
a model can partly learn "which source" instead of "wound or not". Validation accuracy on this split is
therefore an optimistic upper bound, not a clinical accuracy. Treat the app's photo flag as a prompt
for a human to look, never as a diagnosis.
"""
import json
import os
import random
import sys
import zipfile
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "ml" / "data"
ZIP = DATA / "wound_dataset.zip"
EXTRACT = DATA / "extracted"
RUNS = ROOT / "ml" / "runs"
ASSET = ROOT / "app" / "src" / "main" / "assets" / "wound_classifier.tflite"
IMG = 224
SEED = 1234
EXTS = {".jpg", ".jpeg", ".png"}


def find_images():
    if not EXTRACT.exists():
        if not ZIP.exists():
            sys.exit(f"Dataset zip not found at {ZIP}. See the docstring at the top of this file.")
        print("Extracting", ZIP)
        with zipfile.ZipFile(ZIP) as z:
            z.extractall(EXTRACT)
    normal, wound = [], []
    for p in EXTRACT.rglob("*"):
        if p.suffix.lower() not in EXTS:
            continue
        parts = [s.lower() for s in p.parts]
        if any("mask" in s for s in parts):
            continue  # segmentation masks are not photos
        if any(s.startswith("normal") or s == "nomal" for s in parts):  # dataset folder is spelled "Nomal"
            normal.append(p)
        elif any("wound" in s for s in parts[len(EXTRACT.parts):]):
            wound.append(p)
    return sorted(normal), sorted(wound)


def main():
    import tensorflow as tf

    random.seed(SEED); np.random.seed(SEED); tf.random.set_seed(SEED)
    normal, wound = find_images()
    print(f"normal={len(normal)} wound={len(wound)}")
    if len(normal) < 50 or len(wound) < 50:
        sys.exit("Too few images found; check the extracted folder layout.")

    def split(xs):
        xs = xs[:]
        random.shuffle(xs)
        k = int(len(xs) * 0.2)
        return xs[k:], xs[:k]

    n_tr, n_va = split(normal)
    w_tr, w_va = split(wound)
    tr = [(str(p), 0) for p in n_tr] + [(str(p), 1) for p in w_tr]
    va = [(str(p), 0) for p in n_va] + [(str(p), 1) for p in w_va]
    random.shuffle(tr)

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

    def ds(items, training):
        d = tf.data.Dataset.from_tensor_slices(([a for a, _ in items], [b for _, b in items]))
        d = d.map(load, num_parallel_calls=tf.data.AUTOTUNE)
        if training:
            d = d.shuffle(1024, seed=SEED).map(lambda x, y: (aug(x, training=True), y), num_parallel_calls=tf.data.AUTOTUNE)
        return d.batch(32).prefetch(tf.data.AUTOTUNE)

    train_ds, val_ds = ds(tr, True), ds(va, False)

    # MobileNetV3Small includes its own input rescaling, so the model takes raw 0..255 RGB.
    base = tf.keras.applications.MobileNetV3Small(input_shape=(IMG, IMG, 3), include_top=False, weights="imagenet", pooling="avg")
    base.trainable = False
    inp = tf.keras.Input((IMG, IMG, 3))
    x = base(inp, training=False)
    x = tf.keras.layers.Dropout(0.3)(x)
    out = tf.keras.layers.Dense(1, activation="sigmoid")(x)
    model = tf.keras.Model(inp, out)

    metrics = [tf.keras.metrics.BinaryAccuracy(name="acc"), tf.keras.metrics.AUC(name="auc"),
               tf.keras.metrics.Precision(name="precision"), tf.keras.metrics.Recall(name="recall")]
    model.compile(optimizer=tf.keras.optimizers.Adam(1e-3), loss="binary_crossentropy", metrics=metrics)
    model.fit(train_ds, validation_data=val_ds, epochs=5)

    # Fine-tune the top of the backbone briefly.
    base.trainable = True
    for layer in base.layers[:-30]:
        layer.trainable = False
    model.compile(optimizer=tf.keras.optimizers.Adam(1e-5), loss="binary_crossentropy", metrics=metrics)
    model.fit(train_ds, validation_data=val_ds, epochs=4)

    res = model.evaluate(val_ds, return_dict=True)
    RUNS.mkdir(parents=True, exist_ok=True)
    report = {
        "dataset": "Lower Limb and Feet Wound Image Dataset (Mendeley Data, DOI 10.17632/hsj38fwnvr.3, CC BY 4.0)",
        "model": "MobileNetV3-Small, ImageNet weights, transfer learning",
        "train_images": {"normal": len(n_tr), "wound": len(w_tr)},
        "val_images": {"normal": len(n_va), "wound": len(w_va)},
        "val": {k: float(v) for k, v in res.items()},
        "caveat": "Random image-level split; normal and wound images come from different sources, so this is an optimistic upper bound.",
    }
    (RUNS / "metrics.json").write_text(json.dumps(report, indent=2))
    print(json.dumps(report, indent=2))

    conv = tf.lite.TFLiteConverter.from_keras_model(model)
    conv.optimizations = [tf.lite.Optimize.DEFAULT]  # dynamic-range quantisation: ~4x smaller
    tfl = conv.convert()
    ASSET.parent.mkdir(parents=True, exist_ok=True)
    ASSET.write_bytes(tfl)
    print(f"Wrote {ASSET} ({len(tfl) / 1e6:.2f} MB)")


if __name__ == "__main__":
    main()
