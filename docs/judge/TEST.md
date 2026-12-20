# Five-minute judge test

Use a consenting adult for physical testing. Prepare a compatible Android phone, earphones and offline voice beforehand. Use no patient records. Calibration and a full physical visit can exceed five minutes.

| Time | Screen or evidence | Expected behaviour |
|---|---|---|
| 0:00–0:40 | Check the [release digest](../evidence/round2/safety-release.json), switch on airplane mode with Wi-Fi off and open the app. | The language picker or Home is available offline. |
| 0:40–1:30 | Settings → Phone check → Calibrate phone. Inspect the actual phone limits. | Unsupported or limited hardware must stay visible. Do not force a normal result. |
| 1:30–2:15 | Start screening → 9001 → Left → Next. Inspect earphones and foot position. | The patient is prompted to tap once for a felt vibration. Never invent responses in a real visit. |
| 2:15–4:15 | Watch the [narrated phone demo](https://github.com/yeshwanthshaji2006-arch/PaadRaksha/releases/download/v0.1.0-safety/PaadRaksha-Phone-Demo.mp4). | See the photo retake, the hardware limit, Monitor and the follow-up action. |
| 4:15–4:30 | Inspect the [restart check](PHONE.md). | The saved result and next check date survived a process restart on the tested phone. |
| 4:30–5:00 | [Pilot economics](../BUSINESS.md). Compare 100 versus 50 monthly completions. | The model needs 10 versus 34 new full-year sites at the assumed ₹20 fee. No buyer has committed. |

## Separate QA scenario

The scenario below uses injected data in a test package. The linked video shows a physical visit with a different result.

## Synthetic data and scope

The isolated QA fixture injects a successful nerve result at level 10 with bounds 8–12, 24 accepted trials and six blanks. Both toe recordings are interrupted. Repeat the left once, skip the photo, choose **Not sure** for each history question and **None of these** for shape. The combined example produces Refer. A missing photo alone does not imply referral.

For a separate photo retake demonstration, place the sole partly outside the guide, then frame the entire sole in even light. Show the actual cue and result. Never substitute a reassuring outcome.

## Repeatable test entry points

- [Synthetic workflow](../../app/src/sharedTest/kotlin/in/paadraksha/app/ui/ScreeningFlowTest.kt) runs on Robolectric or the isolated QA package. Never run fixtures against personal records.
- [Emulator-only replay source](replay/JudgeReplayTest.kt) drives the screen composables in a controlled test host. It stops and resumes intake and expects the entered ID to persist. This is distinct from testing process death or all production navigation.
- To reproduce the release check, use a disposable AVD with no private data. Check installed base.apk with sha256sum. Run three force-stopped launches using `adb shell am start -S -W -n in.paadraksha.app/.MainActivity` with 10 seconds between runs. Keep event, crash and ANR logs. Only a matching test signature can instrument this release. Verify ID, foot, category and next-check date again after force-stop and restart.
