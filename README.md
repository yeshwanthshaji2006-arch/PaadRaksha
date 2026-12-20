<div align="center">

![PaadRaksha · Offline diabetic foot screening · iQOO Builders Cup Round 2](docs/images/paadraksha.svg)

# PaadRaksha · பாதரக்ஷா · पादरक्षा

**Can a health worker check a foot, explain the findings and plan follow-up when the clinic has no signal?**

iQOO Builders Cup India Edition · HealthTech track · Round 2 prototype<br>
**Yeshwanth S · Sandeep L · Varun C**<br>
KPR Institute of Engineering and Technology

[**Download Android APK**](https://github.com/yeshwanthshaji2006-arch/PaadRaksha/releases/download/v0.1.0-prototype/PaadRaksha-Final.apk)　·　[**View release**](https://github.com/yeshwanthshaji2006-arch/PaadRaksha/releases/tag/v0.1.0-prototype)　·　[**Build locally**](#build-locally)

</div>

## In 30 seconds

At a busy diabetes clinic, a patient may leave with a foot photo, a pulse reading and a verbal reminder. At the next visit, can another worker tell which checks were completed, which were uncertain and what follow-up was planned?

**PaadRaksha brings those answers into one offline record.** A worker guides the checks on a phone, reviews the evidence behind each result and explains the next step in the patient's language.

| | PaadRaksha in the clinic |
|---|---|
| **Who uses it** | A trained health worker with a compatible Android phone and earphones. |
| **What it checks** | Vibration responses, toe pulse signal quality and a sole photo, alongside history and a manual pulse check. |
| **What the person receives** | A plain-language explanation, actions and follow-up guidance. The worker can save a local record or share a PDF with consent. |
| **What works offline** | All six steps and built-in explanations in English, Tamil, Hindi, Telugu, Kannada and Malayalam. |
| **What is proven so far** | [285 automated tests passed](docs/evidence/languages-verified.json). Independent clinical validation and a paid clinic pilot are still pending. |

> [!IMPORTANT]
> **Screening aid, not a diagnosis.** Use this prototype under supervision alongside the clinic's standard examination. A clear photo or captured waveform cannot rule out disease.

[Patient journey](#a-screening-in-six-steps) · [Engineering](#inside-the-phone) · [Decision flow](#how-the-decision-reaches-the-screen) · [Installation](#try-the-prototype) · [Evidence](#what-we-tested) · [Business](#clinic-pilot) · [Team roadmap](#next-milestones)

## From Round 1 to Round 2

| Round 1 idea | Round 2 implementation | What a reviewer can inspect |
|---|---|---|
| Use the phone's vibration motor to explore sensation | Adaptive trials, silent turns, movement checks and explicit limits when a phone cannot resolve a threshold | [Trial logic](app/src/main/java/in/paadraksha/app/psychophysics/AdaptiveTest.kt) |
| Record a pulse using the camera | Toe waveform capture with quality checks and a separate question about manually felt pulses | [Capture session](app/src/main/java/in/paadraksha/app/ppg/ToeCaptureSession.kt) |
| Flag a possible skin mark | Check image quality, compare patches within the sole and review agreement across frames | [Photo review](app/src/main/java/in/paadraksha/app/vision/BurstReview.kt) |
| Explain the result locally | Six languages with fixed guidance, plus optional Gemma explanations in three | [Language review](docs/LANGUAGES.md) |

## A screening in six steps

| Choose a language | Position the foot | Review symptoms | Explain the result |
|:---:|:---:|:---:|:---:|
| ![Language picker showing six scripts](docs/images/01_language.png) | ![Vibration test with foot placement guide](docs/images/04_nerve_test.png) | ![Guided screening question](docs/images/07_questions.png) | ![Illustrative referral with next steps](docs/images/08_result_risk2.png) |

*Four views from automated UI tests with simulated data. The language picker is part of setup.*

| Step | What the worker does | What the app records |
|---|---|---|
| 01 · Intake | Enter a local ID and choose the foot | Screening context |
| 02 · Sensation | Position the toe, connect earphones and ask the person to tap when vibration is felt | Accepted trials, retries and measurement limits |
| 03 · Toe pulse | Guide toe placement over the camera and light | Waveform quality and capture status |
| 04 · Skin | Frame the sole and retake unclear images | Photo observation and uncertainty |
| 05 · Questions | Record history, symptoms and manually checked foot pulses | Answers, including uncertainty |
| 06 · Review | Read the findings, discuss actions and save the record | Result, limitations and follow-up guidance |

## Inside the phone

### Why a completed test can still show Monitor

Imagine the person taps every time the weakest vibration plays. The phone has no weaker setting to try. It can report the response count, but it cannot locate the threshold below its hardware limit. Showing that limit gives the worker a reason to seek a reference exam instead of repeating the same sequence indefinitely.

| Phone component | Processing on the device | Where the method stops |
|---|---|---|
| Vibration motor and motion sensors | [QUEST](app/src/main/java/in/paadraksha/app/psychophysics/Quest.kt) adapts stimulus strength across trials. Silent turns help detect guesses. | A tap count cannot establish protective sensation. |
| Rear camera and light | [Signal processing](app/src/main/java/in/paadraksha/app/ppg/PpgSignal.kt) evaluates changes in light from the toe over time. | Pressure, movement or exposure can spoil a recording. |
| Sole image | [Local colour analysis](app/src/main/java/in/paadraksha/app/vision/SoleAnomaly.kt) looks for a patch that differs from nearby skin. The image model provides a second check. | Shadows, skin tone and framing can affect the result. A worker still needs to examine the foot. |
| Local storage and speech | Room stores the record. Built-in text provides the explanation when optional generation is unavailable. | A spoken explanation requires a compatible installed voice. |

## How the decision reaches the screen

```mermaid
flowchart LR
  A[Vibration trials] --> Q[Signal and quality checks]
  B[Camera pulse] --> Q
  C[Sole photo] --> Q
  Q --> R[Fixed screening rules]
  D[History and manual findings] --> R
  R --> S[Result and actions]
  S --> T[Local record]
  S --> F[Fixed explanation]
  S -. optional .-> G[Gemma with output checks]
  G -. fallback .-> F
```

The [screening rules](app/src/main/java/in/paadraksha/app/rules/RiskEngine.kt) determine **Normal**, **Monitor**, **Refer** or a repeat request. Gemma can explain the result but cannot change it. The [clinical evidence matrix](docs/CLINICAL_EVIDENCE.md) maps each signal to its limitations and reference exam.

### Languages and offline operation

**English · தமிழ் · हिन्दी · తెలుగు · ಕನ್ನಡ · മലയാളം**

All six languages have built-in text. Speech depends on installed voices. Optional [Gemma setup](models/README.md) covers English, Tamil and Hindi. Telugu, Kannada and Malayalam use fixed guidance pending [native-language review](docs/LANGUAGES.md).

The app works without an internet permission. Keep records on the authorized device and share exports only with consent. Use synthetic IDs for evaluation. Keep patient photos, reports and device logs out of Git.

## Try the prototype

1. Open the [prototype release](https://github.com/yeshwanthshaji2006-arch/PaadRaksha/releases/tag/v0.1.0-prototype) and download **PaadRaksha-Final.apk** under **Assets**. GitHub's source archives contain code.
2. On an Android 8+ phone, select a language and run the phone check and calibration in Settings. Prepare earphones and even lighting.
3. Start a screening using a test ID. Review incomplete readings and try the repeat path before saving.

<details>
<summary>Verify the signed debug APK</summary>

SHA-256 for the published file

```text
44239ABF28B5C5185533B59CE72700C4E3EE6F7C2385CFC2E27B91CA7A1829D5
```

```powershell
Get-FileHash .\PaadRaksha-Final.apk -Algorithm SHA256
```

A locally rebuilt debug APK may have a different signing key and digest.

</details>

## Build locally

Use JDK 17, the included Gradle wrapper and Android SDK platform **37.1**. Set the SDK location in Android Studio or through `ANDROID_HOME`. The first build needs access to dependency repositories.

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest lintDebug
```

On macOS or Linux, use `./gradlew` in place of `.\gradlew.bat`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The app includes both LiteRT models. Training datasets, local photo fixtures and optional Gemma weights are excluded.

## What we tested

| Evidence | Latest recorded result |
|---|---|
| [Local JVM and Robolectric run](docs/evidence/languages-verified.json) | 285 passed, 0 failed, 0 skipped |
| Android lint | 0 errors, 62 warnings, 2 hints |
| [Large-text examples](docs/evidence/language-large.png) | Selected automated previews across three new languages |
| Physical handset | Full six-language build retest pending |
| [Photo development replay](docs/SKIN_REPORT.md) | 3 of 10 wound-labelled examples flagged, 7 needed another image |

These engineering checks do not measure clinical accuracy. The [limitations](docs/CLINICAL_LIMITATIONS.md) and [validation plan](docs/CLINICAL_VALIDATION_PLAN.md) describe the evidence still needed.

## Clinic pilot

| Decision | Proposed test |
|---|---|
| Who buys first? | An independent diabetes clinic owner who already pays for screening staff. |
| What counts as a sale? | One completed encounter, even when both feet are checked. No charge for retries, incomplete records or training. |
| When does the fee make sense? | At an assumed ₹300 per staff hour, saving four minutes per completed visit offsets ₹20. Measure time across all attempts. |
| What justifies expansion? | A paid renewal, better documentation, acceptable support costs and clinician review of discrepancies. |

Would a clinic pay for a more complete screening record? The proposed pilot compares the app with paper while keeping the same clinical exam. Track staff time, incomplete attempts, documented follow-up and willingness to renew.

At an **assumed ₹20 per completed encounter**, 100 completions cost a clinic ₹2,000 per month. Retries are free. The [business case](docs/BUSINESS.md) explains the assumptions and [unit economics](docs/UNIT_ECONOMICS.md). Change the assumptions locally with `python docs/clinic_economics.py --help`.

## Explore the source

| Directory | Contents |
|---|---|
| [Android app](app/src/main/java/in/paadraksha/app) | Compose screens, sensor acquisition, rules, explanations and storage |
| [Local tests](app/src/test) · [Device tests](app/src/androidTest) | Automated checks and simulated workflows |
| [Models](app/src/main/assets) · [ML tools](ml) | Bundled inference assets and development scripts |
| [Documentation](docs) | Clinical, engineering and commercial evidence |
| [Third-party notices](licenses) | Fonts and icons |

## Next milestones

- [x] Publish a signed prototype APK, source, automated tests and reproducible build instructions.
- [ ] Repeat a complete screening on the six-language build and test recovery after interruptions.
- [ ] Review the new translations with native-speaking clinicians and test comprehension with users.
- [ ] Compare each signal with its reference exam under the [independent study plan](docs/CLINICAL_VALIDATION_PLAN.md).
- [ ] Test the [one-clinic pilot](docs/PILOT_PLAN.md) and record an actual purchasing decision.

## Sources and credits

- **Clinical context** — The [evidence matrix](docs/CLINICAL_EVIDENCE.md) links the Indian NHM guidance, ADA standards and IWGDF recommendations to specific checks and reference tests.
- **Photo development** — Islam and colleagues, [Lower Limb and Feet Wound Image Dataset](https://doi.org/10.17632/hsj38fwnvr.3), Mendeley Data, CC BY 4.0. The [development report](docs/SKIN_REPORT.md) records sampling and retake limitations.
- **Engineering** — Kotlin, Jetpack Compose, CameraX, Room, LiteRT and LiteRT-LM. See the [optional model setup](models/README.md) and [third-party notices](licenses).

---

<div align="center">

**PaadRaksha · KPR Institute of Engineering and Technology**

[Back to overview](#in-30-seconds) · [Get the prototype](https://github.com/yeshwanthshaji2006-arch/PaadRaksha/releases/tag/v0.1.0-prototype)

</div>

<!-- Add presentation and demo links after publication. -->
