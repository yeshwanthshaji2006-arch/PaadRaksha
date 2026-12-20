# Round 2 engineering report

> Historical evidence. See the [published safety APK and verified phone run](PHONE.md) for current results.

PaadRaksha is an offline, structured diabetic-foot screening record that makes uncertainty and follow-up visible.

Base commit [90d0523](https://github.com/yeshwanthshaji2006-arch/PaadRaksha/commit/90d05235238ee23aa8b7bce039c7286dd552d680). Source candidate only. No publication or Reskilll submission.

## Review materials

[Public repository](https://github.com/yeshwanthshaji2006-arch/PaadRaksha) · [Public release](https://github.com/yeshwanthshaji2006-arch/PaadRaksha/releases/tag/v0.1.0-prototype) · [Five-minute guide](TEST.md)

The public APK remains v0.1.0.

## Verification

- Public signed debug build 0.1.0 (1), min SDK 26, compile SDK 37.1, target 37, Java 17, arm64-v8a and x86_64. No INTERNET permission. SHA-256 `44239ABF28B5C5185533B59CE72700C4E3EE6F7C2385CFC2E27B91CA7A1829D5`.
- Downloaded the GitHub asset, compared its SHA-256 with the saved APK, ran apksigner verify --print-certs, aapt dump badging and ZIP integrity checks. Both assets match source byte for byte. [Certificate and model hashes](../evidence/round2/release.json). Gemma weights are optional and excluded.
- Clean checkout rebuild SHA-256 `BA045C59257A4DDEBE17DE22B5C3E525EBD159C0700542BC505810D51C510048`. The rebuilt artifact differs from the published binary. The build is not asserted to be byte reproducible.
- Ran the following from the repository on Windows with Android Studio JBR and cached dependencies.

```powershell
.\gradlew.bat --offline --max-workers=1 '-Dorg.gradle.jvmargs=-Xmx1800m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC' '-Pkotlin.compiler.execution.strategy=in-process' assembleDebug testDebugUnitTest lintDebug --continue
```

Baseline completed in 9m 1s. 285 tests discovered, 284 passed, 1 skipped for absent BUT PPG data. Lint 0 errors, 56 warnings, 2 hints. The original release test record had all 285 passing. Restored the locally available BUT PPG export to ignored ml/data/butppg for the candidate. The dataset is not included in Git.

Local safety candidate **288 tests passed, zero failures, zero skips**. Lint reported 0 errors, 56 warnings, 2 hints. APK SHA-256 `5EA656358667D79ECEEBAB117A7B73CF0B14AC0CD7A6A8C2C80DD338BC8517FA`. Signing certificate and packaged model hashes match the published release. [Suite counts](../evidence/round2/candidate.json). This APK has not been installed on a device.

## Changed files and decision boundaries

- RiskEngine.kt requires explicit photo completion, treats zero accepted trials as unmeasured and prevents a legacy toe warning from returning Normal. Legacy warning values are not created by the current camera. The production screen already provided an explicit photo-completion value. The omission guard protects other callers.
- BurstReview.kt abstains if a no-patch sequence contains border-sensitive evidence. PhotoScreen.kt retains the positive warning after a conflicting retake. ResultScreen.kt handles disputed negatives as incomplete and avoids presenting a legacy warning as a successful reading. No model retraining or vibration threshold changes. More retakes are possible and require evaluation.
- ScreeningBoundaryTest.kt exercises normal controls, invalid inputs, retries, independent referrals and unstable photos. RiskEngineTest.kt and DecisionTableTest.kt explicitly provide completed observations.
- README.md, docs/judge and docs/evidence/round2 contain review links, script, test harness, deck, video, reports and event extracts. Business assumptions are summarized in the README and deck using the existing [pilot](../PILOT_PLAN.md) and [economics](../UNIT_ECONOMICS.md). The calculator returned 34, 10 and 6 new sites at 50, 100 and 150 monthly completions. No revenue claimed.

## Measured device evidence

**Realme RMX3853, released APK.** One ADB start reported 945 ms TotalTime. Cold state was not established. Capture began at the practice buzz at 12:35:18, showed result at 12:39:51 and returned home by 12:40:13. The observed segment took about 295 seconds. Intake was missed, so full-flow duration is unknown. The app reported Monitor, seven usable vibration levels, 30 accepted trials, zero retries, 22/22 weakest reported felt, both waveforms captured and clear photo output. Home count increased from two to three. Restart persistence is unverified. No clinical performance inference follows.

**Separate synthetic handset build.** The seven standard tests passed in 8.278 s and the screenshot test passed separately in 13.159 s. The combined run previously duplicated the injected ID (90019001). This test isolation issue remains open.

## Startup investigation

Earlier [event records](../evidence/round2/competition-settled.log.anr.txt) include a startup timeout for in.paadraksha.app and one for the isolated package. [First boot](../evidence/round2/competition-first-boot-events.txt.anr.txt) also shows system-process failures. No app main-thread stack establishes a cause. Earlier successful repeats do not close this issue.

On disposable PaadQA, Android 16 API 36 x86_64, 1536 MB, two cores, software graphics, boot took 375.478 seconds. [Retained events](../evidence/round2/emulator-events.txt) include system-service ANRs and the system watchdog killing a blocked system process. ADB installation failed. An uncompressed push succeeded but package installation failed with missing service, broken pipe and package service errors. This establishes emulator instability during installation, not the cause of the earlier app ANR. No speculative startup fix was applied.

The replay harness compiled with assembleDebugAndroidTest. No current emulator cold starts, lifecycle replay, restart persistence or emulator video can be claimed. Raw diagnostics remain locally in PaadRaksha/.gradle/judge. Repeat on a stable AVD with matching signing key. Run three am start -S -W trials, retain exit-info, dropbox and main-thread traces, then use the [replay](replay/JudgeReplayTest.kt) and compare saved records after a process restart.

## Provisional assessment

[Official criteria](https://iqoobuilderscup.reskilll.com/). These are estimates based on evidence, not a shortlist prediction.

| Category | Score | Main missing proof |
|---|---:|---|
| Technical merit | 28/35 | Startup trace, repeatability and reference comparisons |
| Innovation | 17/20 | Measured advantage over usual documentation |
| Business viability | 13/20 | Actual buyer decisions and staff timing |
| Phone readiness | 11/15 | Second handset, battery, heat and full-session timing |
| Team video | 4/10 | Team-presented film with actual hardware |
| **Total** | **73/100** | |

**External evidence required** — team presentation, target hardware testing, clinician reference examinations, native-language review, approved comparison visits, buyer interviews, measured costs and a purchasing decision. A working emulator is an engineering dependency, not a clinical result.
