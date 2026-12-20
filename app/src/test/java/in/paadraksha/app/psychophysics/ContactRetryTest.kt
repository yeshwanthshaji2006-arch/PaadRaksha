package `in`.paadraksha.app.psychophysics

import `in`.paadraksha.app.config.TestConfig
import `in`.paadraksha.app.sensing.TrialVerdict
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class ContactRetryTest {
    @Test fun contactLossIsNotAFalseAlarmOrEvidenceOfLossOfSensation() {
        val test = AdaptiveTest(TestConfig.Default, Random(3))
        test.submit(checkNotNull(test.next()), Response.NOT_FELT, TrialVerdict.OK)
        repeat(100) {
            val trial = test.next() ?: return@repeat
            test.submit(trial, Response.FELT, TrialVerdict.NO_FOOT_CONTACT)
        }
        val outcome = test.result()
        assertEquals(TestOutcome.CANNOT_TEST, outcome.outcome)
        assertEquals(1, outcome.acceptedTrials)
        assertEquals(0, outcome.falseAlarms)
    }
}
