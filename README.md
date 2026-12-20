<div align="center">

# PaadRaksha

**Offline diabetic foot screening for trained health workers**

One Android phone guides a worker through a foot check, records what could be measured and explains the next step in the patient's language.

![Android 8+](https://img.shields.io/badge/Android-8%2B-00695C?style=flat-square)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack_Compose-5348A8?style=flat-square)
![Languages](https://img.shields.io/badge/Languages-6-00695C?style=flat-square)
![Prototype](https://img.shields.io/badge/Prototype-Clinical_review_pending-975A16?style=flat-square)

[**Download the APK**](https://github.com/yeshwanthshaji2006-arch/PaadRaksha/releases/download/v0.1.0-prototype/PaadRaksha-Final.apk) · [Build locally](#build-locally) · [Test evidence](#what-we-tested) · [Clinic pilot](#clinic-pilot)

</div>

> [!IMPORTANT]
> **Screening aid, not a diagnosis.** This prototype needs independent clinical validation. A reassuring result cannot rule out a wound, loss of sensation or poor circulation. Use it under supervision alongside the clinic's usual examination.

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

The camera and the manual pulse question are separate. A captured waveform cannot answer whether a worker felt a pulse. Likewise, a completed vibration sequence can still be outside the phone's measurable range.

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

The rules determine **Normal**, **Monitor**, **Refer** or a repeat request. Gemma can explain the result but cannot change it. The [clinical evidence matrix](docs/CLINICAL_EVIDENCE.md) maps each signal to its limitations and reference exam.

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

<!-- Add presentation and demo links here once the materials are published. -->