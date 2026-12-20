# Toe-pulse signal quality (AI layer 3)

**Trained on fingertip and ear recordings; toe reference accuracy remains unmeasured. A live camera waveform was captured on the prior device build. See [clinical evidence](../docs/CLINICAL_EVIDENCE.md).**

## Data

The data is the Brno University of Technology Smartphone PPG Database (BUT PPG), version 2.0.0, from PhysioNet.

- **Licence and access:** CC BY 4.0, open access, no login. DOI: 10.13026/tn53-8153.
- **Contents:** 3,888 ten-second recordings from 50 subjects, at 30 Hz from the camera.
  - About half are finger recordings (rear camera with LED) and half are ear recordings (front camera).
- **Labels:** experts gave each recording a binary label: 1 means good enough to estimate heart rate, 0 means not. There are 830 good and 3,058 poor recordings.
- **File:** `ml/data/butppg/butppg-2.0.0.zip`, SHA-256 `9b910fc884f63eca1c5d3a00c5710f838e0053dce94f8a02196bd0adc2ffa33c`. It is not committed.
- **Header quirk:** 48 early records have the header "300 signals × 1 sample". They are decoded as one 300-sample trace.
  - I checked their polarity against the ECG QRS times: they dip at systole, like the red channel of the RGB records.
  - See `ml/butppg_io.py`.

Please cite the dataset as follows.
- Nemcova A. et al. (2024), *Brno University of Technology Smartphone PPG Database (BUT PPG)* (v2.0.0), PhysioNet, https://doi.org/10.13026/tn53-8153.
- Also cite the original article: Nemcova A. et al., *BioMed Research International*, 2021, https://doi.org/10.1155/2021/3453007.
- Also cite the standard PhysioNet reference.

## Two quality gates and their results

The 1D-CNN and the rule gate were measured on the same 10-second recordings. Positive means good quality.

- **Sensitivity** is the share of good recordings that were accepted.
- **Specificity** is the share of poor recordings that were rejected.

| Gate | How measured | Site | Accuracy | Sensitivity (good) | Specificity (poor) |
|---|---|---|---|---|---|
| 1D-CNN `ppg_quality.tflite` | 5-fold CV grouped by subject (out-of-fold) | all | 0.823 | 0.787 | 0.832 |
| 1D-CNN | same | finger | 0.764 | 0.846 | 0.725 |
| 1D-CNN | same | ear | 0.880 | 0.609 | 0.912 |
| Rule gate (`PpgSignal.analyse`), before tuning | all records | finger | 0.764 | 0.362 | 0.947 |
| Rule gate, tuned | **held-out subjects (odd numbers)** | finger | 0.773 | 0.497 | 0.908 |
| Rule gate AND CNN, as used in the app | finger records (rule tuned on half of them) | finger | 0.775 | 0.451 | 0.923 |

Notes on these numbers:

- **CNN baseline:** the CNN's AUC is 0.855. Always answering "poor" would already score 0.787 accuracy, so read accuracy together with sensitivity and specificity.
- **Rule tuning:** four cut-offs (beat correlation, SQI, good-beat share, motion drift) were grid-searched on the even-numbered subjects' finger recordings only.
  - Constraint: specificity of at least 0.90.
  - Chosen values: minSqi 0.70, minGoodBeatShare 0.50, motion drift 0.15, beat correlation 0.80.
- **What the app does:** the app accepts a toe only if the rule gate passes, because the features need its detected beats, *and* the CNN rates at least half of the 10-second windows as good.
  - On this data the CNN veto changes little. It is kept as a second, independent check.
  - Rejecting a good signal costs a retest ("warm the foot and retest"). Accepting a bad one could give a wrong reading. That is why specificity is favoured.
- **Recording length:** the app records 20 or more seconds of good signal per toe, but these numbers come from 10-second recordings.

## What has not been measured

- No toe recordings. No patients with peripheral artery disease.
- No comparison against Doppler or ankle-brachial index.
- The warning-sign cut-offs in `PpgConfig` (perfusion index, asymmetry, rise time, shape correlation) are **provisional** and unvalidated.
- On-phone CNN inference time: not measured yet.

## Reproduce

```
.venv/Scripts/python -I ml/train_ppg_quality.py --root ml/data/butppg/extracted/<folder>
.venv/Scripts/python -I ml/export_butppg_rgb.py ml/data/butppg/extracted/<folder> ml/data/butppg/butppg_rgb.csv
./gradlew testDebugUnitTest --tests "*ButPpgRuleEvalTest*"   # writes app/build/ppg-rule-eval.txt
.venv/Scripts/python -I ml/eval_ppg_combined.py ml/data/butppg/extracted/<folder> app/build/ppg-rule-per-record.csv
```

Outputs:
- `ml/runs/ppg/metrics.json`
- `ml/runs/ppg/combined_metrics.json`
- `ml/runs/ppg/rule_eval.txt`, a copy of `app/build/ppg-rule-eval.txt`
