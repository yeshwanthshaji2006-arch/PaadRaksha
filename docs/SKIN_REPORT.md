> Historical engineering notes. Raw photo audits and local captures are excluded. See [current build evidence](evidence/languages-verified.json).

# Sole review • 19 December 2026

## Competition regression • 19 December 2026

The update meters the centre if supported and checks four consecutive usable previews. It resets after a long interval, a pause, a centre shift exceeding 4.5% per axis, a luminance change exceeding 14 or a central skin share change exceeding 12 percentage points. Lighting comparison uses the largest skin component. An interrupted sequence must begin again. The app keeps the existing confirmation and disagreement settings. The practical effect on first-pass success needs a real camera.

| Static replay | Total | Clear | Warning | Retake |
|---|---:|---:|---:|---:|
| Personal healthy or marked | 0 | — | — | — |
| Normal-labelled development | 10 | 9 | 0 | 1 |
| Wound-labelled development close-ups | 10 | 0 | 3 | 7 |
| Synthetic on development | 10 | 0 | 10 | 0 |
| Synthetic on public controls | 10 | 0 | 8 | 2 |
| Unlabelled public controls | 4 | 4 | 0 | 0 |

Among 20 labelled development examples there were 3 true warnings, 9 correct clear decisions, no false warnings, no false clears and 8 abstentions. Coverage was 12/20. Conditional sensitivity among determinate cases was 3/3 and conditional specificity 9/9. These fractions exclude 70% of positive cases and 10% of negative cases. Counting unresolved cases as failures gives 3/10 positive detection and 9/10 negative clearance. This convenience set was used in development. It cannot support clinical claims. No patient-level sensitivity or specificity is known. Never interpret retakes as negative.

The independent software grid in SoleStressTest covers four RGB baselines, three exposure offsets and two gradient directions, each with and without a red area. All 24 pairs passed the local detector check. This bypasses the camera and model and cannot measure real skin-tone equity. All 1,024 binary vote patterns passed. No weights or thresholds were fit on these tests.

### Dataset decision

[Islam and colleagues, Mendeley Data v3](https://data.mendeley.com/datasets/hsj38fwnvr/3) lists CC BY 4.0. The existing source-confounded development images remain unsuitable as an independent clinical cohort. [DFUC challenge data](https://dfuc2022.grand-challenge.org/dataset/) is a candidate for segmentation research pending documented access, use rights and participant linkage. The previous external patch audit has unresolved licence and linkage issues. No new external photos were distributed, no new training was attempted and no test set was promoted to validation. Use the split and review rules in [CLINICAL_EVIDENCE.md](CLINICAL_EVIDENCE.md).

## Previous build notes

**Small sample, not clinically validated.** This is a prototype for testing. The personal acceptance target is unverified. Neither private folder contained photos, the app had not saved the original camera frames, and the inline screenshot was unavailable as a local image. Its preview shows an earlier warning without a location. The original trigger cannot be identified from that screenshot alone.

## What the test measures

The test decodes files with Android ImageDecoder using native Robolectric graphics. It runs the app quality, segmentation, Lab analysis, crop, bitmap resize, edge probes and final vote code. The same packaged MobileNetV3 weights run on host LiteRT through a memory pipe. Android JNI, device rotation, actual camera focus and timing require a phone. The fixture harness repeats one prediction five times to test the decision deterministically. This cannot measure motion or temporal reliability. Separate unit tests cover partial bursts, changing locations, and disagreement. Files and per-image scores stay local in the ignored test_photos directory.

## Results

| Image group | Images | Clear | Mark | Retake |
|---|---:|---:|---:|---:|
| Personal healthy | 0 | — | — | — |
| Personal marked | 0 | — | — | — |
| Normal-labelled development soles | 10 | 9 | 0 | 1 |
| Synthetic marks on those soles | 10 | 0 | 10 | 0 |
| Public unlabelled controls | 4 | 4 | 0 | 0 |
| Synthetic marks on public images | 10 | 0 | 8 | 2 |
| Wound-labelled development close-ups | 10 | 0 | 3 | 7 |

Observed normal-labelled false alarms were 0 of 10, with one quality rejection. Personal false alarms and recall are unknown. Of the seven wound retakes, four failed image quality and three had extreme model disagreement. Repeated retakes remain a significant limitation. The requested all-clear personal acceptance test could not run.

Retakes are included in the denominator. A retake is neither a detection nor a clear result. These samples guided tuning and overlap development data. They cannot estimate clinical sensitivity or specificity. A detected image also does not prove the box outlines the correct physical finding.

- Ten normal-labelled examples come from the [original dataset](https://doi.org/10.17632/hsj38fwnvr.3), selected for visible soles before testing. The ten wound-labelled examples are the first ten sorted wound_main JPEGs. They are lower-limb close-ups outside the intended whole-sole framing.
- Four unlabelled public controls test varied lighting and backgrounds. Their health status is unknown.
- The ten synthetic development copies and ten public overlays contain drawn dark or red circles. They are software tests only. The originals and overlays stay out of the APK.

## Decision rules

1. An upright image is sampled at up to 200 pixels on the long side. The camera guide uses four consecutive acceptable previews spaced at least 250 ms apart before automatic capture. Manual capture is available. Every still must pass. The targets are five stills over about one second, subject to device latency.
2. Mean luminance must be 55–225. The gate rejects more than 35% near-white pixels, central glare above 3.5%, Laplacian variance below 40 globally or centrally, and skin-quadrant luminance spread above 70. At least 30% of the centre must be skin-coloured. The largest connected YCbCr region needs 12% of frame area, spans of 30% per axis and central overlap. This heuristic can misidentify skin-coloured surfaces.
3. Within its bounds, actual skin pixels establish Lab medians and median absolute deviations (MAD). Enclosed dark islands remain eligible. For a 3 × 3 neighbourhood the primary thresholds are a lightness decrease above max(22, 3.5 MAD), red increase above max(15, 4 MAD) or blue shift above max(15, 4 MAD) with a lightness decrease above 10. A separate irregular-red pass needs a red increase above max(13, 3 MAD) and a* of at least 23.
4. Each blob needs at least 16 pixels, 0.15% of the image and 0.3% of the skin area. The compact pass requires 60% bounding-box coverage, aspect ratio up to 1.9 and contrast along 15 of 16 directions. The red pass allows 35% coverage, aspect ratio up to 3 and 10 directions. Nearby ring contrast and an inset from the mask edge reduce shadow and crease triggers. Small, peripheral, diffuse or low-contrast findings may be missed.
5. The confirmation crop is a square three times the longest patch dimension, limited by the image. This intentional change of context differs from the original full-frame training distribution. The input remains filtered 224 × 224 RGB float values from 0–255 with built-in rescaling and one sigmoid. No channel, rescaling or label inversion was found. See input audit.
6. At least four of five images need a local patch with model score at least 0.80 within 7% of the supporting frame centre on each axis. The outline belongs to a supporting image. With no patches, four or more full-frame scores at or above 0.98 trigger retake. Other patch disagreements also trigger retake. Five usable frames with no patch and no such extreme disagreement yield “Skin looks clear”. A warning alone can yield Monitor. Existing independent referral rules still apply.

## Iteration history

The original full-image confirmation flagged 3 of 10 public overlays at 0.70. Cropping to four times the patch size increased this to 7. A loose shape test with a three-times crop flagged 5 of 10 normal-labelled feet and incorrectly cleared 5 of 10 wound close-ups. Stricter shape tests, local lighting and extreme-disagreement abstention removed those observed errors but initially sent every wound example to retake. The separate red pass restored some detections. The 0.80 confirmation and 0.98 abstention settings are provisional engineering choices. There was no personal calibration, held-out validation or retraining.

## Reproduce locally

Place consented originals under test_photos/healthy and test_photos/marked. Run the commands below from the repository root on Windows with the repository TensorFlow environment, Pillow and the listed local source images available. The first command regenerates synthetic fixtures. Use the second alone to test existing files.

```powershell
python ml/sole_controls.py
.\gradlew.bat testDebugUnitTest --tests "*LocalPhotoTest*" --rerun-tasks
Get-Content test_photos/scores.csv
```

CSV indices are one-based in sorted path order within each group. Scores for quality-rejected photos are diagnostic only and the app never classifies those frames. Model scores are not calibrated probabilities. Do not rely on clear results to rule out a wound.

Screening aid, not a diagnosis.

## Build verification

Debug assembly succeeded. All 260 JVM tests passed. Lint reported 0 errors, 60 warnings and 1 hint, including a Bitmap.scale style suggestion. English, Hindi and Tamil labels at 200% fit at 320 dp. Verified the debug signature, bundled model and checksum. No phone was connected at build time. See the subsequent live run below.

Saved APKs/PaadRaksha-SoleReview-20261219-100132.apk with SHA-256 5B9B31CB66C54AF5ECAFD1B3721F1ABEA1AF1123229324E4000AA632CBC39EAF.

## Live phone check • 19 December 2026

Installed the signed SoleReview debug update on RMX3853 and verified the installed base APK SHA-256 against the archived file. Monitored foreground UI text during one user-operated screening. No camera images were saved by the monitor.

| Local time | Observed skin screen |
|---|---|
| 10:42:24 | Retake for uneven lighting |
| 10:42:47 | Retake for disagreement |
| 10:43:15 | Retake for disagreement |
| 10:43:33 | Skin looks clear with Next available |

The same app process remained active. The sampled AndroidRuntime and FootPhoto logs showed no errors. The two disagreement messages do not identify individual scores or votes. These four observed outcomes are from one session without clinical labels. They do not establish a false-alarm rate. Retake frequency remains a usability concern.
