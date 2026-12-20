# Collect the missing evidence

**External evidence required.** Keep completed sheets private. Use only synthetic records for timing before local approval. The blank workbook has no clinic results.

## Compare the same task

Give each worker two matched sets of fictional records with a known next action and date. Alternate which method goes first. Start timing when given the ID. Stop when both fields are reported. Record wrong answers and timeouts alongside the median time for correct lookups. Use the usual paper form, including all its fields. Track staff minutes, retakes and follow-up separately in the approved [pilot](../PILOT_PLAN.md).

## Ask the budget holder

1. Who enters the record, who checks it and who signs a purchase?
2. Show the last documentation problem using a blank form. How many eligible visits occur each month?
3. Observe a synthetic visit. What must change before staff could use it?
4. Would you approve a capped INR 2,000 month at INR 20 per completion? Record a refusal or counteroffer verbatim with permission.
5. Request a written next step, owner and date. Interest, signed terms, paid invoice and renewal are separate evidence.

## Phone readiness

Repeat three times per phone on two handsets. Use one build per comparison. From the repository root run:

    adb devices
    python docs/evidence/phone_run.py SERIAL ../run01.json

Use --apk with a local candidate path for a different digest. With no active record, use adb -s SERIAL shell am start -S -W -n in.paadraksha.app/.MainActivity and record TotalTime. Test background and resume during a separate attempt. Verify the same synthetic record after restart. Record limitations or failures. The script samples battery temperature and PSS before and after a manually timed visit. Missing readings stay blank. A powered run cannot demonstrate battery drain. No raw records, screenshots or serial numbers are written to JSON. The script has only been checked offline so far.
