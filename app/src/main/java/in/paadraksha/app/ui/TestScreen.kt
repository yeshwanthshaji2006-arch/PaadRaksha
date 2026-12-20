package `in`.paadraksha.app.ui

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import `in`.paadraksha.app.config.TestConfig
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import `in`.paadraksha.app.AppContainer
import `in`.paadraksha.app.R
import `in`.paadraksha.app.haptics.AmplitudeLadder
import `in`.paadraksha.app.psychophysics.Earphones
import `in`.paadraksha.app.psychophysics.MaskingPlayer
import `in`.paadraksha.app.psychophysics.ScreeningSession
import `in`.paadraksha.app.psychophysics.SessionProgress
import `in`.paadraksha.app.psychophysics.TrialFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class TestViewModel(private val c: AppContainer) : ViewModel() {
    enum class Stage { SETUP, RUNNING, DONE }

    private val _stage = MutableStateFlow(Stage.SETUP)
    val stage: StateFlow<Stage> = _stage
    private val _progress = MutableStateFlow<SessionProgress?>(null)
    val progress: StateFlow<SessionProgress?> = _progress
    private var session: ScreeningSession? = null
    private var job: Job? = null
    val isDemo get() = c.draft.demo
    /** Phone without enough vibration strength steps: show the "Limited mode" badge before the test. */
    val limitedMode = MutableStateFlow(false).also { f ->
        viewModelScope.launch { f.value = runCatching { c.ladder(c.config(demo = c.draft.demo))?.limited == true }.getOrDefault(false) }
    }
    /** Masking noise is on (default), so earphones are required: it must never play through the speaker. */
    val needsEarphones get() = c.prefs.maskingNoise

    /** True when this phone cannot run the nerve test now: no vibrator, no usable calibrated levels, or no accelerometer. */
    private val _cannotTest = MutableStateFlow(false)
    val cannotTest: StateFlow<Boolean> = _cannotTest

    val interrupted = MutableStateFlow(false)

    fun start(checkContact: Boolean) {
        if (job?.isCompleted == false || _stage.value != Stage.SETUP) return
        if (needsEarphones && !Earphones.connected(c.app)) return
        interrupted.value = false
        _cannotTest.value = false
        _progress.value = null
        _stage.value = Stage.RUNNING
        val draft = c.draft
        job = viewModelScope.launch {
            try {
                val base = c.config(demo = draft.demo).copy(footContactCheckEnabled = checkContact)
                val ladder = withContext(Dispatchers.Default) {
                    if (c.recorder.hasAccelerometer) c.ladder(base) else null
                }
                if (ladder == null) {
                    _cannotTest.value = true
                    _stage.value = Stage.SETUP
                    return@launch
                }
                val run = ScreeningSession(
                    base.forLadder(ladder.count), ladder, c.probe, c.recorder,
                    deliveryCheck = (ladder as? AmplitudeLadder)?.isCalibrated ?: true,
                    masking = if (c.prefs.maskingNoise) MaskingPlayer() else null,
                )
                session = run
                run.paused.value = _paused.value
                // Cancelled attempts cannot publish a result after navigation or restart.
                val raw = withContext(Dispatchers.Default) { run.run { _progress.value = it } }
                if (c.draft !== draft) {
                    interrupted.value = true
                    _stage.value = Stage.SETUP
                    return@launch
                }
                c.draft = draft.copy(
                    result = raw.copy(
                        thresholdLevel = base.toStandardLevel(raw.thresholdLevel, ladder.count),
                        ci95Low = base.toStandardLevel(raw.ci95Low, ladder.count),
                        ci95High = base.toStandardLevel(raw.ci95High, ladder.count),
                    ),
                    trials = run.trialRows.toList(), attempts = draft.attempts + 1,
                    hapticMode = ladder.mode.name, ladderLevels = ladder.count, ladderLimited = ladder.limited,
                )
                _stage.value = Stage.DONE
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                android.util.Log.w("NerveSession", failure.javaClass.simpleName)
                interrupted.value = true
                _stage.value = Stage.SETUP
            } finally {
                session = null
                _paused.value = false
            }
        }
    }

    fun onTap(uptimeMs: Long) {
        if (_stage.value == Stage.RUNNING && !_paused.value) session?.onTap(uptimeMs)
    }

    fun stop() {
        if (_stage.value != Stage.RUNNING) return
        job?.cancel()
        _progress.value = null
        _paused.value = false
        interrupted.value = true
        _stage.value = Stage.SETUP
    }

    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused
    fun setPaused(p: Boolean) { _paused.value = p; session?.paused?.value = p }

    override fun onCleared() { job?.cancel() }
}

@Composable
fun TestScreen(c: AppContainer, onBack: () -> Unit, onFinished: () -> Unit) {
    val vm: TestViewModel = viewModel { TestViewModel(c) }
    val stage by vm.stage.collectAsState()
    val p by vm.progress.collectAsState()
    val paused by vm.paused.collectAsState()
    val cannotTest by vm.cannotTest.collectAsState()
    // Preserve the developer preference. The worker can select manual confirmation for this run.
    val experimental = remember { c.prefs.footContactCheck }
    var checkContact by remember { mutableStateOf(experimental) }
    var footConfirmed by remember { mutableStateOf<Boolean?>(null) }
    val guide = stringResource(R.string.guide_nerve)
    val context = LocalContext.current
    var earphones by remember { mutableStateOf(Earphones.connected(context)) }
    val earphonesOk = earphones || !vm.needsEarphones
    LaunchedEffect(Unit) { while (true) { earphones = Earphones.connected(context); delay(500) } }

    LaunchedEffect(stage) { if (stage == TestViewModel.Stage.DONE) onFinished() }
    LaunchedEffect(Unit) { if (!vm.isDemo) c.speaker.speak(guide, c.prefs.language) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) { vm.stop(); c.speaker.stop() }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); vm.stop(); c.speaker.stop() }
    }

    val running = stage == TestViewModel.Stage.RUNNING
    // Earphones pulled out during the test: stop, so the noise never moves to the speaker. The test restarts from setup.
    LaunchedEffect(earphonesOk, running) { if (running && !earphonesOk) vm.stop() }
    if (running) KeepScreenOn()
    Screen(stringResource(R.string.test_title), onBack = if (running) null else onBack, scroll = true) {
        if (vm.isDemo) Banner(stringResource(R.string.demo_mode_banner), BannerKind.WARN)
        else Stepper(Step.NERVES)
        when (stage) {
            TestViewModel.Stage.SETUP -> {
                if (vm.interrupted.collectAsState().value) Banner(stringResource(R.string.nerve_interrupted), BannerKind.WARN)
                PlacementGuide(Placement.NERVE)
                Text(stringResource(R.string.nerve_tip), style = MaterialTheme.typography.bodyMedium, color = Brand.DeepTeal)
                if (vm.limitedMode.collectAsState().value) { LimitedBadge(); Text(stringResource(R.string.limited_note), style = MaterialTheme.typography.bodySmall, color = Brand.DeepTeal) }
                if (cannotTest) Banner(stringResource(R.string.cannot_run_test), BannerKind.WARN)
                if (earphonesOk) Banner(stringResource(R.string.earphones_note), BannerKind.INFO)
                else Banner(stringResource(R.string.earphones_required), BannerKind.WARN)
                if (experimental && !vm.isDemo) {
                    Card {
                        ToggleRow(stringResource(R.string.foot_contact_check), checkContact) {
                            checkContact = it
                            footConfirmed = null
                        }
                        Text(stringResource(if (checkContact) R.string.contact_auto_note else R.string.contact_manual_note),
                            style = MaterialTheme.typography.bodyMedium, color = Brand.DeepTeal)
                    }
                }
                // Worker confirmation: the always-on fallback for the experimental foot-contact check.
                Card {
                    YesNo(stringResource(R.string.foot_on_spot_q), footConfirmed, stringResource(R.string.yes), stringResource(R.string.no)) { footConfirmed = it }
                }
                BigButton(stringResource(R.string.start), { c.speaker.stop(); vm.start(checkContact) }, enabled = (footConfirmed == true || vm.isDemo) && earphonesOk)
            }
            TestViewModel.Stage.RUNNING, TestViewModel.Stage.DONE -> {
                NerveControls(p, paused, vm::onTap, vm::setPaused) { vm.stop(); onBack() }
            }
        }
    }
}

@Composable
private fun feedbackText(f: TrialFeedback?): String? = when (f) {
    TrialFeedback.REPEAT_MOVED -> stringResource(R.string.fb_moved)
    TrialFeedback.FALSE_ALARM -> stringResource(R.string.fb_guessing)
    TrialFeedback.REPEAT_TOO_FAST -> stringResource(R.string.fb_too_fast)
    TrialFeedback.REPEAT_NOT_DELIVERED -> stringResource(R.string.fb_not_delivered)
    TrialFeedback.REPEAT_SENSOR -> stringResource(R.string.fb_sensor)
    TrialFeedback.REPEAT_NO_CONTACT -> stringResource(R.string.fb_no_contact)
    TrialFeedback.SKIPPED_TOO_MANY_REPEATS -> stringResource(R.string.fb_skipped)
    TrialFeedback.ACCEPTED, null -> null
}


@Composable
internal fun NerveControls(
    progress: SessionProgress?, paused: Boolean, onTap: (Long) -> Unit,
    onPause: (Boolean) -> Unit, onStop: () -> Unit,
) {
    val count = progress?.accepted ?: 0
    val maximum = progress?.maxTrials?.coerceAtLeast(1) ?: TestConfig.Default.maxTrials
    val label = stringResource(if (paused) R.string.paused_banner else R.string.tap_when_felt)
    val status = when {
        paused -> stringResource(R.string.nerve_accepted, count, maximum)
        progress?.isPractice == true -> stringResource(R.string.practice_buzz)
        else -> stringResource(R.string.nerve_accepted, count, maximum)
    }
    Text(status, style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
    LinearProgressIndicator(
        progress = { (count.toFloat() / maximum).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(8.dp),
        color = Brand.Teal, trackColor = Brand.Divider,
    )
    // Never expose stimulus timing, including blank windows, through the button.
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val compact = with(density) { window.height.toDp() < 720.dp }
    val stack = density.fontScale >= 1.2f || with(density) { window.width.toDp() < 360.dp }
    val currentTap by androidx.compose.runtime.rememberUpdatedState(onTap)
    Box(
        Modifier.fillMaxWidth().heightIn(min = if (compact) 136.dp else 220.dp)
            .background(if (paused) Brand.DeepTeal else Brand.Teal, RoundedCornerShape(32.dp))
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                if (paused) disabled() else onClick { currentTap(android.os.SystemClock.uptimeMillis()); true }
            }
            .pointerInput(paused) {
                if (!paused) awaitEachGesture { currentTap(awaitFirstDown().uptimeMillis) }
            }.padding(horizontal = 12.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label,
            style = if (stack) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
            color = Color.White, textAlign = TextAlign.Center)
    }
    val feedback = feedbackText(progress?.lastFeedback)
    val pauseText = stringResource(if (paused) R.string.resume else R.string.pause)
    val stopText = stringResource(R.string.stop_test)
    if (stack) {
        SecondaryButton(pauseText, { onPause(!paused) }, Modifier.fillMaxWidth())
        SecondaryButton(stopText, onStop, Modifier.fillMaxWidth())
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton(pauseText, { onPause(!paused) }, Modifier.weight(1f))
            SecondaryButton(stopText, onStop, Modifier.weight(1f))
        }
    }
    if (!paused && feedback != null) Banner(feedback, BannerKind.WARN)
}
