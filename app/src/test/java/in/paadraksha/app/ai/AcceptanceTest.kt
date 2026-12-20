package `in`.paadraksha.app.ai

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Part 0 acceptance numbers for layers 1 (QUEST) and 2 (Buzz Check) on simulated data.
 * Writes build/ai-acceptance.txt (copied into STATUS.md).
 */
class AcceptanceTest {
    private fun record(line: String) {
        File("build").mkdirs()
        File("build/ai-acceptance.txt").appendText(line + "\n")
        println(line)
    }

    @Test fun questAmplitudeMode() {
        val r = SelfTests.quest(ladderLevels = 40)
        record("QUEST amplitude  $r")
        assertTrue(r.toString(), r.pass)
    }

    @Test fun questDutyModeFullLadder() {
        val r = SelfTests.quest(ladderLevels = 20)
        record("QUEST duty-20    $r")
        assertTrue(r.toString(), r.pass)
    }

    @Test fun questDutyModeLimitedLadder() {
        // Limited mode (< 12 levels): coarse by design, numbers recorded, not held to the full criteria.
        record("QUEST duty-8 (limited, informational) ${SelfTests.quest(ladderLevels = 8)}")
    }

    @Test fun buzzCheck() {
        for (fs in listOf(400.0, 200.0)) {
            val r = SelfTests.buzz(sampleRateHz = fs)
            record("BUZZ CHECK       $r")
            record("   misses by calibrated rise / foot damping: ${r.missesByExpected}")
            assertTrue(r.toString(), r.pass)
        }
    }
}
