<div align="center">

# PaadRaksha · பாதரக்ஷா · पादरक्षा

### Catch the numb foot before the wound.

**One offline Android app helps health workers record foot sensation, toe pulse signals and skin findings, then explain the next step in six languages.**

iQOO Builders Cup India Edition · HealthTech · Round 2<br>
**Yeshwanth S · Sandeep L · Varun C**<br>
KPR Institute of Engineering and Technology

</div>

---

## Quick Links

- **[View the Round 2 pitch deck](https://drive.google.com/file/d/1oA5f0JxP5DF-puNE_WSgFgxNs5PA3SVy/view?usp=drivesdk)** · PDF on Google Drive
- **[Download the Android app](https://drive.google.com/file/d/1p_Ao4yS2Ec0peXh6tkcnZ1lMCQjF-Xni/view?usp=drivesdk)** · Google Drive · Android 8+
- **[Watch the prototype demo](https://youtu.be/kKPWmb8m49c)** · YouTube · [Jump to the live screening at 2:31](https://youtu.be/kKPWmb8m49c?t=151)
- **[Watch the team video](https://www.youtube.com/watch?v=XxWUhSQ3NJ0)** · YouTube
- **[Explore the source code](https://github.com/yeshwanthshaji2006-arch/PaadRaksha#explore-the-source)** · [Five-minute judge test](docs/judge/TEST.md) · [Phone test results](docs/judge/PHONE.md)

## In 30 seconds

**If a person feels the weakest vibration the phone can produce, what should the worker record?**

| At a glance | PaadRaksha in practice |
|---|---|
| **Problem** | A person with reduced sensation can miss an injury. A blank entry leaves the next worker unsure whether a check was skipped, failed or needs follow-up. |
| **Solution** | A trained worker uses an Android phone and earphones to record vibration responses, toe pulse signals, a sole photo and the person's history. |
| **Output** | **Normal**, **Monitor** or **Refer**, with reasons and a next step. When a reading is unclear, the app can ask for a repeat. |
| **Access** | The screening works offline. Six languages have built-in text. Speech uses an installed voice. Gemma is optional. |
| **Working prototype** | On a [verified Android 16 visit](docs/judge/PHONE.md), the phone reached its vibration limit. The app saved **Monitor** and the follow-up date. Both were still there after a restart. |

| **6 languages** | **1 offline record** | **288 tests passed** | **₹20 proposed fee** |
|:---:|:---:|:---:|:---:|
| [Built-in guidance](docs/LANGUAGES.md) | [Six guided steps](#a-screening-in-six-steps) | [Engineering results](docs/evidence/round2/safety-release.json) | [Per completed encounter](#clinic-pilot) |

> [!IMPORTANT]
> **Screening aid, not a diagnosis.** PaadRaksha is a supervised prototype. A clinician remains responsible for examination and care. Independent clinical validation is pending.

## Contents

| Follow a visit | Inspect the evidence | Try it yourself |
|---|---|---|
| [01. The problem](#why-this-visit-matters) | [05. Phone readiness](#phone-readiness) | [09. Install the APK](#try-the-prototype) |
| [02. Six steps on screen](#a-screening-in-six-steps) | [06. Tests and benchmarks](#what-we-tested) | [10. Build locally](#build-locally) |
| [03. Five processing layers](#inside-the-phone) | [07. Clinician discussion](#hospital-visit-and-clinical-validation) | [11. Source map](#explore-the-source) |
| [04. Safety and privacy](#how-the-decision-reaches-the-screen) | [08. Impact and business model](#clinic-pilot) | [12. Roadmap](#next-milestones) |

---

## Why this visit matters

The [2023 ICMR-INDIAB estimate](https://www.pib.gov.in/PressReleasePage.aspx?PRID=1944600) put the number of people with diabetes in India at **101 million**. Diabetes can make a cut harder to feel and poor blood flow can slow healing. [NIDDK explains how these risks interact](https://www.niddk.nih.gov/health-information/diabetes/overview/preventing-problems/foot-problems).

A [Mumbai primary health centre](https://pmc.ncbi.nlm.nih.gov/articles/PMC7412605/) reported **0% compliance with standardised foot assessment** at the start of a quality improvement project. That figure describes one centre. It gives us a practical question for a pilot. Can a worker finish the checks and leave a clear plan during a routine visit?

### A field visit in practice

> **Illustrative example.** A community health worker records a clear pulse waveform but is unsure whether a foot pulse can be felt by hand. The worker selects **Not sure**. At follow-up, the clinician can see both observations and knows which finding needs review.

The camera recording and the manual check answer different questions. Keeping both in one offline record is the improvement we want to measure against a paper checklist.

## A screening in six steps

### One visit on the safety APK

**Realme GT 6T (RMX3853) / Android 16 / [v0.1.0-safety](https://github.com/yeshwanthshaji2006-arch/PaadRaksha/releases/tag/v0.1.0-safety)**

The photo passed on the second attempt. The phone captured a toe waveform, but its weakest vibration was still above the estimated threshold. The app showed **Monitor** and saved the follow-up plan.

| Vibration test | Pulse summary |
|:---:|:---:|
| ![Toe placement and vibration instructions](docs/images/safety/vibration.png) | ![Result screen lists felt foot pulses and a captured toe waveform separately](docs/images/safety/pulse.png) |
| **Sole photo after the retake** | **Final result** |
| ![The retaken photo passed the app check](docs/images/safety/retake.png) | ![Monitor because the exact vibration threshold could not be measured](docs/images/safety/monitor.png) |
| **Recommended follow-up** | **History after restart** |
| ![The app suggests a monofilament exam by a health worker or doctor](docs/images/safety/action.png) | ![History shows the saved Monitor entry with its ID hidden](docs/images/safety/history.png) |

These images show one realme visit. The pulse view comes from the result summary. [Read the restart check and recording limits](docs/judge/PHONE.md).

### What each step records

| Step | What the worker does | What the app records |
|---|---|---|
| 01 · Intake | Enter a local ID and choose the foot | Screening context |
| 02 · Sensation | Position the toe, connect earphones and ask the person to tap when vibration is felt | Accepted trials, retries and measurement limits |
| 03 · Toe pulse | Guide toe placement over the camera and light | Waveform quality and capture status |
| 04 · Skin | Frame the sole and retake unclear images | Photo observation and uncertainty |
| 05 · Questions | Record history, symptoms and manually checked foot pulses | Answers, including uncertainty |
| 06 · Review | Read the findings, discuss actions and save the record | Result, limitations and follow-up guidance |

## From Round 1 to Round 2

| Round 1 idea | Round 2 implementation | What a reviewer can inspect |
|---|---|---|
| Use the phone's vibration motor to explore sensation | Adaptive trials, silent turns, movement checks and explicit limits when a phone cannot resolve a threshold | [Trial logic](app/src/main/java/in/paadraksha/app/psychophysics/AdaptiveTest.kt) |
| Record a pulse using the camera | Toe waveform capture with quality checks and a separate question about manually felt pulses | [Capture session](app/src/main/java/in/paadraksha/app/ppg/ToeCaptureSession.kt) |
| Flag a possible skin mark | Check image quality, compare patches within the sole and review agreement across frames | [Photo review](app/src/main/java/in/paadraksha/app/vision/BurstReview.kt) |
| Explain the result locally | Six languages with fixed guidance, plus optional Gemma explanations in three | [Language review](docs/LANGUAGES.md) |

## Inside the phone

### Why a completed test can still show Monitor

Imagine the person taps every time the weakest vibration plays. The phone has no weaker setting to try. It can report the response count, but it cannot locate the threshold below its hardware limit. Showing that limit gives the worker a reason to seek a reference exam instead of repeating the same sequence indefinitely.

### Five processing layers and their safeguards

| Layer | What runs on the phone | How uncertainty is handled |
|---|---|---|
| **1. Adaptive sensation test** | [QUEST](app/src/main/java/in/paadraksha/app/psychophysics/Quest.kt) uses earlier responses to choose the next vibration strength. | Silent trials help identify unreliable responses. A tap count alone cannot establish protective sensation. |
| **2. Trial quality** | [Motion checks](app/src/main/java/in/paadraksha/app/sensing/TrialQuality.kt) use sensor readings to check movement and vibration delivery. | A disturbed trial can be repeated. The app shows device limitations. |
| **3. Toe pulse** | [Signal processing](app/src/main/java/in/paadraksha/app/ppg/PpgSignal.kt) extracts a waveform. A [1D neural network](app/src/main/java/in/paadraksha/app/ppg/PpgQualityModel.kt) helps assess recording quality. | A readable waveform cannot rule out vascular disease. The worker records manual findings separately. |
| **4. Sole photo** | [MobileNetV3-Small](app/src/main/java/in/paadraksha/app/vision/WoundClassifier.kt) scores images alongside local colour comparisons. | A mark needs agreement on the same area in [four of five frames](app/src/main/java/in/paadraksha/app/vision/BurstReview.kt). Conflicting evidence can prompt a retake. |
| **5. Explanation** | [Gemma 4 E2B](app/src/main/java/in/paadraksha/app/explain/GemmaEngine.kt) can explain a result locally after model import. | Fixed guidance remains available if generation fails. The language model cannot change the screening decision. |

### What the toe camera measures

The worker places a big toe over the camera and light. The phone samples changes in brightness, filters the signal and checks for a repeating pulse. The worker can review each side and repeat a poor capture. **Signal quality describes the recording.** A 99% quality reading does not mean 99% diagnostic accuracy.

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

### Languages, privacy and offline operation

**English · தமிழ் · हिन्दी · తెలుగు · ಕನ್ನಡ · മലയാളം**

All six languages have built-in text. Speech depends on installed voices. Optional [Gemma setup](models/README.md) covers English, Tamil and Hindi. Telugu, Kannada and Malayalam use fixed guidance pending [native-language review](docs/LANGUAGES.md).

The app works without an internet permission. Keep records on the authorized device and share exports only with consent. Use synthetic IDs for evaluation. Keep patient photos, reports and device logs out of Git.

## Phone readiness

**Four phones reported by the team. Three named devices with result photos. One APK independently checked against its published checksum on the test phone.**

The team grouped the devices by price tier for this demonstration. Each row describes a separate screening. Different results across visits cannot establish which phone measures more accurately.

| Phone | Team tier | What the team observed |
|---|---|---|
| Samsung Galaxy M31 | Budget | **Monitor** in Limited mode. The app accepted 30 vibration trials with zero retries. The participant felt 13 of 18 presentations at the weakest setting. The exact threshold remained below the measurable range. |
| vivo Y200e | Mid-range | **Normal** in Limited mode. The result screen showed a normal nerve screening result, manually felt pulses, a captured toe waveform and a clear photo check. |
| realme GT 6T (RMX3853) | High-end | One photo shows a normal nerve result, felt pulses, a captured waveform and a clear photo check. A [separate verified Android 16 run](docs/judge/PHONE.md) returned **Monitor** with seven usable vibration levels. |

**How to read Limited mode.** The badge describes a hardware constraint. The screening outcome depends on the evidence collected during that visit. On the M31, an accepted tap sequence still left the exact threshold unknown. A Normal screen on another visit does not establish clinical accuracy.

**Evidence boundary.** Device names come from the team. The photographs show the app's output. Only the documented realme run has a verified APK hash, three cold starts (0.96 to 1.38 seconds) and a saved record confirmed after restart. The fourth handset remains undocumented. We omit identifiable visit photos from this comparison.

### iQOO validation plan

**Can an iQOO handset distinguish more low vibration settings?** Finer control could help when a person still feels the weakest available setting. We have no measured iQOO result yet.

1. Install the [same APK](https://drive.google.com/file/d/1p_Ao4yS2Ec0peXh6tkcnZ1lMCQjF-Xni/view?usp=drivesdk), record the model, Android version and vibration settings, then calibrate the handset.
2. Repeat three screens under consistent conditions. Compare usable levels, below-range results, silent-trial responses, capture retries, elapsed time and restart persistence using the [device test procedure](docs/evidence/phone_run.py).
3. Assess repeatability separately from clinical accuracy. Compare threshold estimates against a calibrated reference instrument under the [study plan](docs/CLINICAL_VALIDATION_PLAN.md) before making accuracy claims.

## What we tested

**One completed visit on the safety APK.** The first sole photo needed a retake. The second passed. The phone could not measure the exact vibration threshold, so the result stayed **Monitor** with a suggested follow-up exam. After a force-stop and restart, the same record and follow-up date appeared in History. [See the phone test and capture limits](docs/judge/PHONE.md).

| Evidence source | Scope |
|---|---|
| [Earlier release](docs/evidence/round2/release.json) | Signed debug APK. Realme RMX3853 reported 30 accepted vibration trials, zero retries, 22/22 weakest responses, two captured waveforms, clear photo output and Monitor. Home count rose from two to three. No raw personal media published. |
| [Synthetic QA](docs/judge/TEST.md) | Separate handset test package with injected nerve data, interrupted toes and skipped photo. Seven tests passed separately from the one capture test. |
| Android 16 emulator | System-service failures blocked an earlier installation attempt. Previous launch results cannot establish a fix. |
| [Safety release](docs/evidence/round2/safety-release.json) | Additional safety guards, 288 passing tests and a verified installation on a Realme RMX3853 with Android 16. Three cold launches took 1,384, 1,132 and 964 ms. |
| Planned clinical work | Independent reference exams, language review and supervised clinic pilot require external evidence. |


**A signal we could explain.** On an earlier build, one Realme RMX3853 session accepted 30 trials, including six silent turns. The participant made zero false taps on those turns and reported feeling all 22 presentations at the weakest available strength. That handset offered just seven usable vibration levels. The app could document what the person felt while leaving the exact threshold unresolved.

[Handset observation and regression test](docs/HANDSET_EVIDENCE.md) · [Earlier build fingerprint](docs/evidence/nerve-response-verification.json)

| Evidence | What it supports | What remains open |
|---|---|---|
| [Six-language release](docs/evidence/languages-verified.json) | 285 local JVM and Robolectric tests passed with zero failures or skips. Lint reported 0 errors, 62 warnings and 2 hints. | A Realme RMX3853 run reached Monitor with the verified release. Steps 2–6 were captured. Repeat on a second handset. |
| [Interface review](docs/evidence/language-large.png) | Selected large-text previews across the three added languages | Independent language review, speech availability and patient comprehension |
| [Skin development replay](docs/SKIN_REPORT.md) | Of 10 wound-labelled examples, 3 were flagged and 7 needed another image. Of 10 normal-labelled examples, 9 cleared and 1 needed another image. | Retakes remain a major usability issue. Include every attempt in a prospective study. |

See the [clinical limitations](docs/CLINICAL_LIMITATIONS.md) and [validation protocol](docs/CLINICAL_VALIDATION_PLAN.md) for the planned comparisons with reference examinations.

## What the record preserves

A **Monitor** label alone cannot tell the next worker whether the photo was skipped or the toe recording was unreadable. We compared a status-only summary against retaining the three check states across the [90 synthetic combinations](docs/evidence/synthetic-comparison.csv) in the [decision table](app/src/test/java/in/paadraksha/app/rules/DecisionTableTest.kt). The status uniquely identified the exact missing-check pattern in 1 of 90 cases. Retaining the three fields made it explicit in all 90 by construction. Of 78 cases with missing evidence, none had an expected Normal result.

This [reproducible calculation](docs/evidence/compare.py) tests information loss in a simplified summary. A well-designed paper form can also retain the fields. We still need to measure actual retrieval time and completion rates against the clinic’s usual form.

## Hospital visit and clinical validation

**On 19 December 2026, our team discussed PaadRaksha with a clinician during a hospital visit.** The team reports interest in exploring validation. We have no written clinical endorsement, study approval or patient comparison results.

The next review will ask whether a worker can explain an uncertain result and choose the correct follow-up. We propose bringing two examples to the clinician, a below-range vibration result and a readable toe waveform with uncertain manual pulses.

| Review question | Evidence we will collect |
|---|---|
| Could the wording give false reassurance? | Record the clinician's suggested wording, the original screen and any changes made. |
| How often does the app miss a finding or flag a concern unnecessarily? | Compare each check with an independent reference examination. Count missed findings, false alarms and unreadable tests separately. |
| Does the recommended action match the clinician's plan? | Review disagreements before expanding use and document which cases need a repeat or professional assessment. |

[Clinical evidence matrix](docs/CLINICAL_EVIDENCE.md) / [Proposed clinical study](docs/CLINICAL_VALIDATION_PLAN.md)

## Clinic pilot

### What changes for the patient, worker and clinic?

A patient should leave knowing what to do next. A worker should be able to reopen a visit and explain why a check needs repeating. A clinic owner needs evidence that better records justify the extra time and cost. The pilot below measures each of those outcomes.

[Blank comparison workbook](docs/judge/Pilot-and-phone-checks.xlsx) · [Buyer and handset checklist](docs/judge/FIELD.md)

**Who would pay?** An independent diabetes clinic owner. The worker uses the app, the clinician reviews findings, and the owner decides whether better documentation and follow-up justify the cost. We have no signed clinic, paid pilot or renewal yet.

### What the clinic would pay for

The proposed fee covers a completed record with findings, uncertainties and a follow-up plan that staff can retrieve. Retries and incomplete visits carry no extra software fee. The clinic still bears staff time and cleaning costs on every attempt.

| Buyer question | Illustrative answer to test |
|---|---|
| What would a clinic pay monthly? | At ₹20 per completed visit, 100 completions cost ₹2,000 in software fees. |
| What does a completed visit cost in practice? | With 80 completions from 100 attempts, eight staff minutes per attempt at ₹180/hour and ₹3 cleaning per attempt, the estimate is ₹53.75 per completion including software, before equipment and clinician time. |
| When would we expand? | Start with one clinic, train a worker and compare against usual documentation. Seek a paid renewal only after reviewing completion, staff time, follow-up and clinical disagreements with the owner. |

These are [planning assumptions](docs/UNIT_ECONOMICS.md). A clinician discussion does not establish buyer demand.

### The first 50 visits

With approvals and supervision, compare **25 consecutive consenting visits using usual documentation** with **25 using usual care plus PaadRaksha**. Keep the clinical exam in both phases. Track declined visits and unsuccessful attempts. The proposed four weeks cover enrollment. Follow each referral for 30 days before comparing attendance.

| Who benefits | Question to answer | How we will measure it |
|---|---|---|
| Patient | Can I explain the next step in my own words? | Count correct explanations among everyone asked. Report missing responses separately. |
| Worker | Is the record more complete without slowing the queue? | Compare completed records per eligible visit, median staff minutes including cleanup, and retakes. |
| Clinician | Did the referral lead to a visit? | Compare confirmed attendance within 30 days per referral, with unknown outcomes shown separately. |
| Owner | Is the improvement worth paying for? | Ask for a written purchase decision, then track the first paid invoice and renewal separately. |

### What ₹20 would have to buy

At **100 completed encounters per month**, the proposed bill is **₹2,000**. Both feet count as one encounter. Retries, training and incomplete records are free. If staff time costs ₹300 per hour, the app must save **four minutes per completion** to cover the fee through time savings alone. If it saves less, the owner must decide what improved documentation is worth.

| Illustrative monthly completions per site | Monthly bill | Contribution after ₹4 variable cost per completion | New sites needed to cover modeled year-one costs |
|---:|---:|---:|---:|
| 50 | ₹1,000 | ₹800 | 34 |
| 100 | ₹2,000 | ₹1,600 | 10 |
| 150 | ₹3,000 | ₹2,400 | 6 |

These scenarios assume 12 active months per site, ₹6,000 onboarding per new clinic and ₹120,000 annual fixed costs. They exclude founder salaries, clinical validation, insurance and regulatory costs. The [three-year base case](docs/UNIT_ECONOMICS.md) still shows a **₹93,600 cumulative shortfall**. We would expand only after a paid renewal, better documentation and clinical review of discrepancies.

[Buyer evidence](docs/BUSINESS_EVIDENCE.md) · [Pilot protocol](docs/PILOT_PLAN.md) · [Business case](docs/BUSINESS.md) · [Editable calculator](docs/clinic_economics.py)

```sh
python docs/clinic_economics.py --volume 100 --price 20 --months 12
```

## Try the prototype

1. [Download PaadRaksha.apk from Google Drive](https://drive.google.com/file/d/1p_Ao4yS2Ec0peXh6tkcnZ1lMCQjF-Xni/view?usp=drivesdk) and install it on a test phone. The [GitHub release](https://github.com/yeshwanthshaji2006-arch/PaadRaksha/releases/tag/v0.1.0-safety) provides a backup copy.
2. On an Android 8+ phone, select a language and run the phone check and calibration in Settings. Prepare earphones and even lighting.
3. Start a screening using a test ID. Review incomplete readings and try the repeat path before saving.

<details>
<summary>Verify the signed debug APK</summary>

SHA-256 for the published file

```text
5EA656358667D79ECEEBAB117A7B73CF0B14AC0CD7A6A8C2C80DD338BC8517FA
```

```powershell
Get-FileHash .\PaadRaksha.apk -Algorithm SHA256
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
- [ ] Publish comparable results for all four phones using the same safety APK, including restart and interrupted screening recovery.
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

[Back to overview](#in-30-seconds) · [Get the prototype](https://drive.google.com/file/d/1p_Ao4yS2Ec0peXh6tkcnZ1lMCQjF-Xni/view?usp=drivesdk)

</div>
