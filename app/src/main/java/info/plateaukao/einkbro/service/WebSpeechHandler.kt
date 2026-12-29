package info.plateaukao.einkbro.service

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.view.EBWebView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.lang.ref.WeakReference
import java.util.Locale
import kotlin.coroutines.coroutineContext

/**
 * Native backend for the Web Speech API polyfill
 * (assets/speech_synthesis_polyfill.js). Speaks single utterances requested by
 * page JavaScript with the phone's own TextToSpeech voice.
 *
 * Unlike TtsViewModel's article reader this handles one short utterance at a
 * time (queueing lives on the JS side) and honors the page-requested language,
 * rate, and voice instead of the reader's locale settings. It owns a dedicated
 * TextToSpeech instance so switching to a page-requested language can't disturb
 * an ongoing article read in TtsManager.
 */
class WebSpeechHandler(private val context: Context) : KoinComponent {
    private val config: ConfigManager by inject()
    private val coroutineScope: CoroutineScope by inject()

    private var systemTts: TextToSpeech? = null
    private var systemTtsInit: CompletableDeferred<Boolean>? = null

    private var speakJob: Job? = null
    private var webViewRef: WeakReference<EBWebView>? = null
    /** Called on the WebView JS bridge thread; must return quickly. */
    fun getVoicesJson(): String = systemVoicesJson()

    @Synchronized
    fun speak(
        webView: EBWebView,
        text: String,
        lang: String,
        rate: Float,
        pitch: Float,
        utteranceId: String,
    ) {
        cancel()
        webViewRef = WeakReference(webView)
        // NaN passes through coerceIn unchanged (NaN comparisons are false), so
        // guard against a page calling the bridge directly with bad numbers.
        val safeRate = if (rate.isFinite()) rate else 1f
        val safePitch = if (pitch.isFinite()) pitch else 1f
        speakJob = coroutineScope.launch {
            speakBySystemTts(text, lang, safeRate, safePitch, utteranceId)
        }
    }

    @Synchronized
    fun cancel() {
        speakJob?.cancel()
        speakJob = null
        runCatching { systemTts?.stop() }
    }

    private suspend fun speakBySystemTts(
        text: String,
        lang: String,
        rate: Float,
        pitch: Float,
        utteranceId: String,
    ) {
        val ready = withTimeoutOrNull(SYSTEM_TTS_INIT_TIMEOUT_MS) { ensureSystemTtsInit().await() } ?: false
        val tts = systemTts
        if (!ready || tts == null) {
            dispatchEvent(utteranceId, "error")
            return
        }

        val locale = if (lang.isNotBlank()) Locale.forLanguageTag(lang.replace('_', '-')) else config.tts.ttsLocale
        val result = runCatching { tts.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            Log.w(TAG, "no system voice for $locale")
            dispatchEvent(utteranceId, "error")
            return
        }
        tts.setSpeechRate(rate.coerceIn(0.1f, 4f))
        tts.setPitch(pitch.coerceIn(0.5f, 2f))
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = dispatchEvent(id, "start")
            override fun onDone(id: String) = dispatchEvent(id, "end")
            @Deprecated("Deprecated in Java")
            override fun onError(id: String) = dispatchEvent(id, "error")
        })
        // Don't speak an utterance that was cancelled while awaiting engine init.
        coroutineContext.ensureActive()
        // A synchronous failure never reaches the progress listener; without the
        // error event the polyfill's queue would stall forever.
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId) != TextToSpeech.SUCCESS) {
            dispatchEvent(utteranceId, "error")
        }
    }

    @Synchronized
    private fun ensureSystemTtsInit(): CompletableDeferred<Boolean> {
        systemTtsInit?.let { return it }
        val deferred = CompletableDeferred<Boolean>()
        systemTtsInit = deferred
        coroutineScope.launch(Dispatchers.Main) {
            systemTts = TextToSpeech(context) { status ->
                deferred.complete(status == TextToSpeech.SUCCESS)
            }
        }
        return deferred
    }

    private fun systemVoicesJson(): String {
        val initDeferred = ensureSystemTtsInit()
        // Engine still initializing: report nothing yet; the polyfill retries
        // and fires voiceschanged once the list is available.
        if (!initDeferred.isCompleted) return "[]"
        val tts = systemTts ?: return "[]"
        val locales = runCatching { tts.availableLanguages?.toList() }.getOrNull() ?: emptyList()
        val array = JSONArray()
        locales.forEach { locale ->
            array.put(JSONObject().apply {
                put("name", locale.displayName)
                put("lang", locale.toLanguageTag())
                put("localService", true)
                put("default", locale.language == config.tts.ttsLocale.language)
            })
        }
        return array.toString()
    }

    // evaluateJavascript reaches the main frame only: an utterance spoken from
    // an iframe plays but its start/end events are dropped (the main frame's
    // polyfill has no matching utterance and ignores them).
    private fun dispatchEvent(utteranceId: String, event: String) {
        val webView = webViewRef?.get() ?: return
        // Ids are polyfill-generated counters; anything else never gets events.
        val id = utteranceId.takeIf { it.matches(UTTERANCE_ID_REGEX) } ?: return
        webView.post {
            if (webView.isAttachedToWindow) {
                webView.evaluateJavascript(
                    "window.__ebTts && window.__ebTts.dispatch('$id', '$event')",
                    null
                )
            }
        }
    }

    companion object {
        private const val TAG = "WebSpeechHandler"
        private const val SYSTEM_TTS_INIT_TIMEOUT_MS = 5000L
        val UTTERANCE_ID_REGEX = Regex("^[0-9]{1,12}$")
    }
}
