# Five-minute judge test

Use a consenting adult for physical testing. Prepare a compatible Android phone, earphones and offline voice beforehand. Use no patient records. Calibration and a full physical visit can exceed five minutes.

| Time | Screen or evidence | Expected behaviour |
|---|---|---|
| 0:00–0:40 | Check the [release digest](../evidence/round2/release.json), switch on airplane mode with Wi-Fi off and open the app. | The language picker or Home is available offline. |
| 0:40–1:30 | Settings → Phone check → Calibrate phone. Inspect the actual phone limits. | Unsupported or limited hardware must stay visible. Do not force a normal result. |
| 1:30–2:15 | Start screening → 9001 → Left → Next. Inspect earphones and foot position. | The patient is prompted to tap once for a felt vibration. Never invent responses in a real visit. |
| 2:15–3:55 | Review the [synthetic fixture](#synthetic-data-and-scope). Follow Repeat left toe → Start → Next → Skip photo → Questions → See result. | A second interruption leaves an uncertain reading. The example shows Refer and a missing photo. |
| 3:55–4:30 | Review the sample actions and the limits of the evidence. | The QA test asserts Save and finish. Persistence after restarting the exact release remains unverified. |
| 4:30–5:00 | [Pilot economics](../BUSINESS.md). Compare 100 versus 50 monthly completions. | The model needs 10 versus 34 new full-year sites at the assumed ₹20 fee. No buyer has committed. |

## Short narration

“When another worker opens a record, a blank box cannot tell them if a signal failed, a photo was skipped or a patient needs review. PaadRaksha makes those differences visible. We can retry just the left toe. Even if that fails, the worker continues, records what is uncertain and explains the next action in a familiar language. Our next test is whether a clinic can document more visits and close more follow-ups at a cost it will pay.”

## Synthetic data and scope

The isolated QA fixture injects a successful nerve result at level 10 with bounds 8–12, 24 accepted trials and six blanks. Both toe recordings are interrupted. Repeat the left once, skip the photo, choose **Not sure** for each history question and **None of these** for shape. The combined example produces Refer. A missing photo alone does not imply referral.

For a separate photo retake demonstration, place the sole partly outside the guide, then frame the entire sole in even light. Show the actual cue and result. Never substitute a reassuring outcome.

## Repeatable test entry points

- [Synthetic workflow](../../app/src/sharedTest/kotlin/in/paadraksha/app/ui/ScreeningFlowTest.kt) runs on Robolectric or the isolated QA package. Never run fixtures against personal records.
- [Emulator-only replay source](replay/JudgeReplayTest.kt) drives the screen composables in a controlled test host. It stops and resumes intake and expects the entered ID to persist. This is distinct from testing process death or all production navigation.
- To reproduce the release check, use a disposable AVD with no private data. Check installed base.apk with sha256sum. Run three force-stopped launches using `adb shell am start -S -W -n in.paadraksha.app/.MainActivity` with 10 seconds between runs. Keep event, crash and ANR logs. Only a matching test signature can instrument this release. Verify ID, foot, category and next-check date again after force-stop and restart.
