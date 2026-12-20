package `in`.paadraksha.app.ui

import `in`.paadraksha.app.Draft
import `in`.paadraksha.app.rules.Answer
import `in`.paadraksha.app.rules.Deformity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionMappingTest {
    @Test fun notSureCountsAsYesForHistory() {
        val d = QuestionMapping.apply(Draft(), mapOf(Question.ULCER to Answer.NOT_SURE, Question.AMPUTATION to Answer.NO, Question.KIDNEY to Answer.NOT_SURE), emptySet())
        assertTrue(d.pastUlcer); assertFalse(d.pastAmputation); assertTrue(d.kidneyFailure)
    }

    @Test fun notSureCountsAsNoForSymptoms() {
        val d = QuestionMapping.apply(Draft(), mapOf(Question.NUMBNESS to Answer.NOT_SURE, Question.BURNING to Answer.YES), emptySet())
        assertFalse(d.numbness); assertTrue(d.burning)
    }

    @Test fun pulsesKeepRawAnswerAndUnansweredStaysNull() {
        assertEquals(Answer.NOT_SURE, QuestionMapping.apply(Draft(), mapOf(Question.PULSES to Answer.NOT_SURE), emptySet()).pulsesFelt)
        assertNull(QuestionMapping.apply(Draft(), emptyMap(), emptySet()).pulsesFelt)
    }

    @Test fun deformitiesAndOtherFieldsCarryOver() {
        val d = QuestionMapping.apply(Draft(patientId = "77", foot = "RIGHT"), emptyMap(), setOf(Deformity.CHARCOT))
        assertEquals(setOf(Deformity.CHARCOT), d.deformities); assertEquals("77", d.patientId); assertEquals("RIGHT", d.foot)
        assertFalse(d.pastUlcer)
    }

    @Test fun uncertaintyRemainsSeparateFromReportedSymptoms() {
        val answers = mapOf(Question.NUMBNESS to Answer.NOT_SURE,Question.BURNING to Answer.NO)
        val uncertain = QuestionMapping.apply(Draft(),answers,emptySet())
        check(uncertain.symptomsUncertain && !uncertain.numbness && !uncertain.burning)
        val clarified = QuestionMapping.apply(uncertain,answers + (Question.NUMBNESS to Answer.NO),emptySet())
        check(!clarified.symptomsUncertain)
    }
}
