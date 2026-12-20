package `in`.paadraksha.app.explain

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Gemma 4 E2B through LiteRT-LM, fully on-device. GPU backend first, CPU fallback.
 *
 * The model (~2.6 GB) is not bundled. It is looked for in:
 *   1. <external files dir>/models/gemma-4-E2B-it.litertlm   (adb push target, see MORNING.md)
 *   2. <external files dir>/gemma-4-E2B-it.litertlm
 *   3. <internal files dir>/models/gemma-4-E2B-it.litertlm
 * The engine is loaded lazily and closed after the result screen is left ([unload]) so the
 * ~2–3 GB of memory is not held while idle.
 */
class GemmaEngine(private val context: Context) {

    data class Stats(val backend: String, val loadMs: Long, val chunks: Int, val chars: Int, val genMs: Long, val firstChunkMs: Long = -1) {
        /** Streaming callbacks per second. LiteRT-LM streams roughly one token per callback, so this approximates tokens/s. */
        val chunksPerSecond: Double get() = if (genMs <= 0) 0.0 else chunks * 1000.0 / genMs
    }

    private val mutex = Mutex()
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var conversationLang: AppLanguage? = null
    var backendName: String? = null; private set
    var lastLoadMs: Long = 0; private set
    /** Why a backend failed to start (e.g. GPU), for the AI-layers screen and logcat. */
    var initErrors: List<String> = emptyList(); private set
    @Volatile var lastStats: Stats? = null; private set

    fun modelFile(): File? = candidates().firstOrNull { it.isFile && it.length() > 100_000_000L }

    fun candidates(): List<File> {
        val ext = context.getExternalFilesDir(null)
        return listOfNotNull(
            ext?.let { File(it, "models/$MODEL_FILE") },
            ext?.let { File(it, MODEL_FILE) },
            File(context.filesDir, "models/$MODEL_FILE"),
        )
    }

    val isLoaded: Boolean get() = engine != null

    /** Loads the model (5–15 s). Tries GPU, then CPU. Throws if no model file or both backends fail. */
    suspend fun load(): String = mutex.withLock { loadLocked() }

    private suspend fun loadLocked(): String = withContext(Dispatchers.IO) {
        engine?.let { return@withContext backendName ?: "?" }
        val file = modelFile() ?: throw IllegalStateException("Gemma model file not found")
        val errors = ArrayList<String>()
        for ((name, backend) in listOf("GPU" to { Backend.GPU() }, "CPU" to { Backend.CPU() })) {
            val t0 = SystemClock.elapsedRealtime()
            try {
                val e = Engine(
                    EngineConfig(
                        modelPath = file.absolutePath, backend = backend(), cacheDir = context.cacheDir.absolutePath,
                        maxNumTokens = MAX_CONTEXT_TOKENS,
                    ),
                )
                e.initialize()
                engine = e
                backendName = name
                lastLoadMs = SystemClock.elapsedRealtime() - t0
                initErrors = errors.toList()
                Log.i(TAG, "Gemma initialised on $name in $lastLoadMs ms" + if (errors.isEmpty()) "" else " (after: ${errors.joinToString()})")
                return@withContext name
            } catch (t: Throwable) {
                errors += "$name: ${t.message}"
                Log.w(TAG, "Gemma $name backend failed: ${t.message}")
            }
        }
        initErrors = errors.toList()
        throw IllegalStateException("Could not start Gemma (${errors.joinToString("; ")})")
    }

    /** Starts a fresh conversation for one result and streams the explanation text (accumulated). */
    fun explain(input: ExplainInput): Flow<String> =
        stream(newConversation = true, lang = input.language, text = PromptBuilder.resultMessage(input), system = PromptBuilder.systemPrompt(input.language))

    /** v2 risk explanation: 2–3 sentences, capped at [MAX_OUTPUT_TOKENS]. Validate with OutputValidator before showing. */
    fun explainRisk(input: RiskExplainInput): Flow<String> =
        stream(newConversation = true, lang = input.language, text = PromptBuilder.riskMessage(input), system = PromptBuilder.riskSystemPrompt(input.language))

    /** Loads the engine in the background if the model is present (called when a screening starts). */
    fun preload(scope: kotlinx.coroutines.CoroutineScope) {
        if (modelFile() == null || isLoaded) return
        scope.launch { runCatching { load() }.onFailure { Log.w(TAG, "Preload failed: ${it.message}") } }
    }

    /** Follow-up question in the same conversation. */
    fun ask(question: String, lang: AppLanguage): Flow<String> =
        stream(newConversation = false, lang = lang, text = PromptBuilder.followUp(question, lang), system = PromptBuilder.riskSystemPrompt(lang))

    private fun stream(newConversation: Boolean, lang: AppLanguage, text: String, system: String): Flow<String> = flow {
        if (!lang.supportsGemma) return@flow
        mutex.withLock {
            loadLocked()
            val e = engine!!
            if (newConversation || conversation == null || conversationLang != lang) {
                conversation?.close()
                conversation = e.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(system),
                        samplerConfig = SamplerConfig(topK = 20, topP = 0.9, temperature = 0.3),
                        maxOutputToken = MAX_OUTPUT_TOKENS,
                        thinkingConfig = ThinkingConfig(enableThinking = false),
                    ),
                )
                conversationLang = lang
            }
            val conv = conversation!!
            val sb = StringBuilder()
            var chunks = 0
            var first = -1L
            val t0 = SystemClock.elapsedRealtime()
            conv.sendMessageAsync(text).collect { msg ->
                val piece = textOf(msg)
                if (piece.isNotEmpty()) {
                    if (first < 0) first = SystemClock.elapsedRealtime() - t0
                    chunks++
                    sb.append(piece)
                    emit(sb.toString())
                }
            }
            lastStats = Stats(backendName ?: "?", lastLoadMs, chunks, sb.length, SystemClock.elapsedRealtime() - t0, first)
            Log.i(TAG, "Gemma generated $chunks chunks in ${lastStats?.genMs} ms on $backendName (first after $first ms)")
        }
    }.flowOn(Dispatchers.Default)

    /** Frees the model's memory. Safe to call any time. */
    suspend fun unload() = mutex.withLock {
        withContext(Dispatchers.IO) {
            runCatching { conversation?.close() }
            runCatching { engine?.close() }
            conversation = null
            engine = null
            conversationLang = null
        }
    }

    companion object {
        const val MODEL_FILE = "gemma-4-E2B-it.litertlm"
        const val TAG = "PaadRaksha"
        /** ~80 tokens ≈ 2–3 short sentences. */
        const val MAX_OUTPUT_TOKENS = 80
        /** Context window: system prompt + result (~350 tokens) + answer + a few follow-ups. Smaller = less memory. */
        const val MAX_CONTEXT_TOKENS = 1536

        fun textOf(m: Message): String = m.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
    }
}
