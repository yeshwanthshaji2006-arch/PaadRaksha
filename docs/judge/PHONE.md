# Safety release on a physical phone

[Download APK](https://github.com/yeshwanthshaji2006-arch/PaadRaksha/releases/download/v0.1.0-safety/PaadRaksha-Safety.apk) | [Narrated phone demo](https://github.com/yeshwanthshaji2006-arch/PaadRaksha/releases/download/v0.1.0-safety/PaadRaksha-Phone-Demo.mp4) | [Hashes and measurements](../evidence/round2/safety-release.json)

**One completed screening on a Realme GT 6T (RMX3853), Android 16.** The record survived a forced process restart. This is a software workflow check with a test ID. Clinical accuracy was outside its scope.

## Reproduction

1. Build commit [d3bb133](https://github.com/yeshwanthshaji2006-arch/PaadRaksha/commit/d3bb133e67ed0ebeb04b30df4fd1ffc3d48fefa4) with the Android Studio JDK. Run the following from the repository root in PowerShell.

   ```powershell
   .\gradlew.bat --offline --max-workers=1 '-Dorg.gradle.jvmargs=-Xmx1800m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC' '-Pkotlin.compiler.execution.strategy=in-process' assembleDebug testDebugUnitTest lintDebug --continue
   ```

   Gradle succeeded, reusing up-to-date outputs. The test reports contained 288 passes and zero skips. Lint reported 0 errors, 56 warnings and 2 hints. The [earlier engineering report](REPORT.md) covers separate synthetic tests and emulator failures.
2. Download the signed debug APK from the safety release. Compare SHA-256, install with `adb install -r PaadRaksha-Safety.apk` and compare the installed base APK digest. All three copies matched `5EA656358667D79ECEEBAB117A7B73CF0B14AC0CD7A6A8C2C80DD338BC8517FA`. Use the digest because Android version 0.1.0 (1) is shared with earlier builds.
3. Complete the guided steps with a fresh test ID. The app reported seven usable vibration levels. Manual pulses and a captured waveform appeared as separate observations. The photo checks disagreed and the retake passed. The vibration threshold was below the device range. The app displayed Monitor and suggested a 10 g monofilament exam.
4. Save and finish. The Home count increased by one. Force-stop the app, check the old process is gone and relaunch. The process ID changed. History matched the test ID, side, Monitor status and next check date. The ID and dates are hidden in the edit.

## Timing and limits

| Observation | Result |
|---|---|
| Three cold launches, Android TotalTime | 1,384 / 1,132 / 964 ms |
| After saving and force-stopping | 1,242 ms to launch |
| Intake to result / return Home | About 302 / 346 seconds from capture timestamps, including review time |
| USB-powered snapshots | Battery 75% at both points, temperature 37.5 to 39.7 C, app PSS 331,628 to 170,145 KiB. These snapshots cannot establish energy cost or peak memory. |

The 1 min 58 s edit uses real phone screen captures and synthesized narration. It shows the sole retake at about 0:59 and History around 1:40. Two capture gaps interrupted observation. The toe waveform status comes from the result screen. No matching app crash or ANR appeared in the available event buffer. The earlier emulator startup issue remains unconfirmed.

**External evidence required.** A second handset, mid-visit interruption recovery, independent reference exams and clinic-buyer feedback remain open. The proposed 50 visits and fee are assumptions. No clinician endorsement or pilot commitment is claimed.
