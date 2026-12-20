# What one handset could measure

> Historical evidence. See the [published safety APK and verified phone run](judge/PHONE.md) for current results.

**Scope** — One session on a Realme RMX3853 using the earlier [NerveResponse debug build](evidence/nerve-response-verification.json). These figures come from the team's development notes. They are descriptive observations on one phone. The [six-language APK](evidence/languages-verified.json) needs its own repeat run.

| Reading | Observed |
|---|---:|
| Usable vibration levels after calibration | 7 |
| Accepted trials | 30 |
| Silent trials included above | 6 |
| Responses during silent trials | 0 |
| Lowest-strength presentations reported felt | 22 of 22 |
| Retries | 0 |

The phone could not present a weaker vibration. Counting responses and estimating a threshold answer different questions. The threshold remained below the available range. This observation does not establish normal protective sensation or clinical accuracy.

## A failure we reproduced

During testing, the app could request one more vibration after reaching its retry limit. The test loop now checks whether it has finished before reusing a queued trial. See [AdaptiveTest](../app/src/main/java/in/paadraksha/app/psychophysics/AdaptiveTest.kt) and the [regression tests](../app/src/test/java/in/paadraksha/app/psychophysics/OvernightNerveTest.kt).

## Next repeat

Record the APK digest, phone model, Android version, usable vibration levels, accepted and silent trial counts, retries, completion time and result reason. Check recovery after interruption separately. Use a synthetic identifier and keep raw records off GitHub. The [independent validation plan](CLINICAL_VALIDATION_PLAN.md) covers the proposed reference examinations.
