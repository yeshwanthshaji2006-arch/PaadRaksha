package `in`.paadraksha.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.paadraksha.app.AppContainer
import `in`.paadraksha.app.R
import `in`.paadraksha.app.rules.Answer
import `in`.paadraksha.app.rules.Deformity

/** The history questions, in order. Not sure on a history item counts as yes (conservative, see DECISIONS.md). */
enum class Question(val text: Int) {
    ULCER(R.string.q_past_ulcer), AMPUTATION(R.string.q_past_amputation), KIDNEY(R.string.q_kidney),
    NUMBNESS(R.string.q_numbness), BURNING(R.string.q_burning), PULSES(R.string.q_pulses_felt),
}

/** Maps answers to the draft. Pure, so it is unit-tested. */
object QuestionMapping {
    fun historyYes(a: Answer?): Boolean = a == Answer.YES || a == Answer.NOT_SURE
    fun symptomYes(a: Answer?): Boolean = a == Answer.YES

    fun apply(d: `in`.paadraksha.app.Draft, answers: Map<Question, Answer>, deformities: Set<Deformity>) = d.copy(
        pastUlcer = historyYes(answers[Question.ULCER]),
        pastAmputation = historyYes(answers[Question.AMPUTATION]),
        kidneyFailure = historyYes(answers[Question.KIDNEY]),
        numbness = symptomYes(answers[Question.NUMBNESS]),
        burning = symptomYes(answers[Question.BURNING]),
        symptomsUncertain = listOf(Question.BURNING, Question.NUMBNESS).any {
            answers[it] == null || answers[it] == Answer.NOT_SURE
        },
        pulsesFelt = answers[Question.PULSES],
        deformities = deformities,
    )
}

@Composable
fun QuestionsScreen(c: AppContainer, onDone: () -> Unit) {
    val answers = remember { mutableStateMapOf<Question, Answer>() }
    var index by remember { mutableIntStateOf(0) }
    var deformities by remember { mutableStateOf<Set<Deformity>?>(null) }
    val all = Question.entries
    val total = all.size + 1
    val onChecklist = index >= all.size
    val lang = c.prefs.language
    DisposableEffect(Unit) { onDispose { c.speaker.stop() } }

    val spoken = if (onChecklist) stringResource(R.string.deformity_title) else stringResource(all[index].text)
    val hint = if (!onChecklist && all[index] == Question.PULSES) stringResource(R.string.manual_pulse_hint) else null
    val narration = listOfNotNull(spoken, hint).joinToString(" ")
    LaunchedEffect(index) { c.speaker.speak(narration, lang) }

    Screen(stringResource(R.string.step_questions), onBack = if (index > 0) ({ index-- }) else null) {
        Stepper(Step.QUESTIONS)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.q_progress, index + 1, total),
                style = MaterialTheme.typography.titleSmall,
                color = Brand.DeepTeal,
            )
            LinearProgressIndicator(
                progress = { (index + 1).toFloat() / total },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                color = Brand.Teal,
                trackColor = Brand.Sand,
            )
        }
        if (!onChecklist) {
            val q = all[index]
            Card {
                Text(spoken, style = MaterialTheme.typography.headlineSmall, color = Brand.Ink)
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium, color = Brand.DeepTeal)
                SecondaryButton(
                    stringResource(R.string.hear_again),
                    { c.speaker.speak(narration, lang) },
                    leadingIcon = { SpeakerIcon(color = Brand.DeepTeal) },
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((a, label) in listOf(Answer.YES to R.string.yes, Answer.NO to R.string.no, Answer.NOT_SURE to R.string.not_sure)) {
                    Choice(stringResource(label), answers[q] == a, Modifier.fillMaxWidth()) {
                        answers[q] = a
                        index++
                    }
                }
            }
        } else {
            Card {
                Text(spoken, style = MaterialTheme.typography.headlineSmall, color = Brand.Ink)
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium, color = Brand.DeepTeal)
                SecondaryButton(
                    stringResource(R.string.hear_again),
                    { c.speaker.speak(narration, lang) },
                    leadingIcon = { SpeakerIcon(color = Brand.DeepTeal) },
                )
            }
            Card {
                for (d in Deformity.entries) {
                    val sel = deformities?.contains(d) == true
                    Choice(stringResource(deformityLabel(d)), sel, Modifier.fillMaxWidth()) {
                        deformities = (deformities ?: emptySet()).let { if (sel) it - d else it + d }
                    }
                }
                HorizontalDivider(color = Brand.Divider)
                Choice(stringResource(R.string.deformity_none), deformities?.isEmpty() == true, Modifier.fillMaxWidth()) { deformities = emptySet() }
            }
            BigButton(stringResource(R.string.questions_done), {
                c.draft = QuestionMapping.apply(c.draft, answers, deformities!!)
                onDone()
            }, enabled = deformities != null && answers.size == all.size)
        }
    }
}
