package info.plateaukao.einkbro.browser

import android.util.Log
import android.webkit.JavascriptInterface
import info.plateaukao.einkbro.data.remote.GoogleTranslator
import info.plateaukao.einkbro.database.BookmarkManager
import info.plateaukao.einkbro.database.TRANSLATION_BY_GOOGLE
import info.plateaukao.einkbro.database.TRANSLATION_CACHE_EXPIRATION_DAYS
import info.plateaukao.einkbro.database.TranslationCache
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.service.WebSpeechHandler
import info.plateaukao.einkbro.unit.DownloadHelper
import info.plateaukao.einkbro.util.TranslationLanguage
import info.plateaukao.einkbro.view.EBWebView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private const val CACHE_MAX_TEXT_LENGTH = 10_000
private const val MAX_DOWNLOAD_ID_LENGTH = 64
private const val MAX_TTS_TEXT_LENGTH = 4000

// The only shape a callback name from the page may have before it goes into evaluateJavascript.
private val JS_IDENTIFIER_REGEX = Regex("^[A-Za-z_$][A-Za-z0-9_$]*$")

private val BLOCKED_BLOB_EXTENSIONS = setOf(".apk", ".xapk", ".apks", ".dex", ".sh")
private const val ANDROID_APK_MIME = "application/vnd.android.package-archive"

internal fun isBlockedBlobDownloadFile(fileName: String, mimeType: String): Boolean {
    val lowerName = fileName.trim().lowercase()
    if (BLOCKED_BLOB_EXTENSIONS.any { lowerName.endsWith(it) }) return true
    return mimeType.trim().lowercase().startsWith(ANDROID_APK_MIME)
}

class JsWebInterface(
    private val webView: EBWebView,
    private val jsBrowserCallback: JsBrowserCallback? = null,
) : KoinComponent {
    private val configManager: ConfigManager by inject()
    private val webSpeechHandler: WebSpeechHandler by inject()

    private val bookmarkManager: BookmarkManager by inject()
    private val coroutineScope: CoroutineScope by inject()
    private val translator = GoogleTranslator()

    // A page can ask for 60 paragraphs at once. This one suspends: a blocking semaphore
    // would park every IO thread and nothing would ever finish.
    private val translationTurns = Semaphore(4)

    // Every page sees this interface. The token is minted when the person asks for a
    // translation and goes inside our own script, so a page can't translate on its own.
    @Volatile
    private var translationToken: String? = null

    @Volatile
    private var blobDownloadToken: String? = null

    fun beginTranslationSession(): String = generateSessionToken().also { translationToken = it }

    fun endTranslationSession() { translationToken = null }

    fun beginBlobDownloadSession(): String {
        val token = generateSessionToken()
        blobDownloadToken = token
        return token
    }

    fun endBlobDownloadSession() {
        blobDownloadToken = null
    }

    private fun generateSessionToken(): String {
        val bytes = ByteArray(16)
        java.security.SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** Our script asks for one paragraph; the answer goes back through [callback], empty if there was none. */
    @JavascriptInterface
    fun getTranslation(token: String, originalText: String, elementId: String, callback: String) {
        val to = webView.translateTo
        if (translationToken == null || token != translationToken || to == null || !callback.matches(JS_IDENTIFIER_REGEX)) {
            Log.w("JsWebInterface", "getTranslation rejected")
            return
        }
        coroutineScope.launch(Dispatchers.IO) {
            val translated = translate(originalText, to)
            withContext(Dispatchers.Main) {
                // Meanwhile the page may have changed, or the language.
                if (webView.isAttachedToWindow && webView.translateTo == to) {
                    val arguments = listOf(elementId, originalText, translated).joinToString { JSONObject.quote(it) }
                    webView.evaluateJavascript("$callback($arguments)", null)
                }
            }
        }
    }

    private suspend fun translate(text: String, to: TranslationLanguage): String {
        val now = System.currentTimeMillis()
        val hash = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        bookmarkManager.getTranslation(hash, to.value)?.let {
            val days = TimeUnit.MILLISECONDS.toDays(now - it.timestamp)
            if (days < TRANSLATION_CACHE_EXPIRATION_DAYS) {
                if (days >= 1) bookmarkManager.saveTranslation(it.copy(timestamp = now))
                return it.translatedText
            }
        }
        val translated = translationTurns.withPermit { translator.translate(text, to)?.text }.orEmpty()
        if (translated.isNotEmpty() && text.length <= CACHE_MAX_TEXT_LENGTH) {
            bookmarkManager.saveTranslation(TranslationCache(hash, to.value, TRANSLATION_BY_GOOGLE, translated, now))
        }
        return translated
    }

    @JavascriptInterface
    fun getAnchorPosition(left: Float, top: Float, right: Float, bottom: Float) {
        Log.d("touch", "rect: $left, $top, $right, $bottom")
        jsBrowserCallback?.updateSelectionRect(left, top, right, bottom)
    }

    @JavascriptInterface
    fun dismissActionMode(): Boolean {
        val callback = jsBrowserCallback ?: return false
        return if (callback.isActionModeActive()) {
            webView.post { callback.dismissActionMode() }
            true
        } else false
    }

    @JavascriptInterface
    fun ebookPageUp() {
        webView.post {
            if (!configManager.touch.switchTouchAreaAction) webView.pageUpWithNoAnimation()
            else webView.pageDownWithNoAnimation()
        }
    }

    @JavascriptInterface
    fun ebookPageDown() {
        webView.post {
            if (!configManager.touch.switchTouchAreaAction) webView.pageDownWithNoAnimation()
            else webView.pageUpWithNoAnimation()
        }
    }

    @JavascriptInterface
    fun onInnerScrollChanged(isAtTop: Boolean, scrollTop: Int, scrollHeight: Int, clientHeight: Int) {
        webView.isInnerScrollAtTop = isAtTop
        webView.innerScrollTop = scrollTop
        webView.innerScrollHeight = scrollHeight
        webView.innerClientHeight = clientHeight
        webView.post { webView.updatePageInfo() }
    }

    @JavascriptInterface
    fun setTouchOnInnerScrollable(value: Boolean) {
        webView.isTouchOnInnerScrollable = value
    }

    @JavascriptInterface
    fun onBlobDownloadChunk(downloadId: String, base64Chunk: String) {
        if (downloadId.length > MAX_DOWNLOAD_ID_LENGTH) {
            Log.w("JsWebInterface", "Ignoring blob download chunk with invalid id")
            return
        }
        DownloadHelper.appendBlobDownloadChunk(downloadId, base64Chunk)
    }

    @JavascriptInterface
    fun onBlobDownloadComplete(downloadId: String, mimeType: String) {
        if (downloadId.length > MAX_DOWNLOAD_ID_LENGTH) {
            Log.w("JsWebInterface", "Ignoring blob download completion with invalid id")
            return
        }
        DownloadHelper.completeBlobDownload(downloadId, mimeType)
    }

    @JavascriptInterface
    fun onBlobDownloadError(downloadId: String, message: String?) {
        if (downloadId.length > MAX_DOWNLOAD_ID_LENGTH) {
            Log.w("JsWebInterface", "Ignoring blob download error with invalid id")
            return
        }
        DownloadHelper.failBlobDownload(downloadId, message)
    }

    @JavascriptInterface
    fun beginBlobDownload(token: String?, fileName: String?, mimeType: String?): String {
        val activeToken = blobDownloadToken
        if (activeToken == null || token != activeToken) {
            Timber.w("beginBlobDownload rejected: invalid session token")
            return ""
        }
        if (!webView.consumeRecentUserTouch()) {
            Timber.w("beginBlobDownload rejected: no recent user interaction")
            return ""
        }
        val activity = webView.context as? android.app.Activity ?: return ""
        val safeFileName = fileName?.takeIf { it.isNotBlank() } ?: "download"
        if (isBlockedBlobDownloadFile(safeFileName, mimeType.orEmpty())) {
            Timber.w("beginBlobDownload rejected: blocked executable file type")
            return ""
        }
        return DownloadHelper.beginBlobDownload(activity, safeFileName, mimeType.orEmpty())
    }

    // Web Speech API bridge for assets/speech_synthesis_polyfill.js: WebView has
    // no native speechSynthesis, so the polyfill forwards page utterances here.
    // Require foreground + prior user interaction on the current page (matching
    // Chromium's Web Speech user-activation policy) so unprompted or background
    // pages cannot speak.
    @JavascriptInterface
    fun ttsSpeak(
        text: String,
        lang: String,
        rate: Float,
        pitch: Float,
        voiceName: String,
        utteranceId: String,
    ) {
        if (!utteranceId.matches(WebSpeechHandler.UTTERANCE_ID_REGEX)) return
        if (text.isBlank() || text.length > MAX_TTS_TEXT_LENGTH) return
        if (!webView.isForeground || !webView.hasUserInteractionOnCurrentPage) {
            Timber.w("ttsSpeak rejected: tab not foreground or no user interaction")
            return
        }
        webSpeechHandler.speak(webView, text, lang, rate, pitch, utteranceId)
    }

    @JavascriptInterface
    fun ttsCancel() = webSpeechHandler.cancel()

    @JavascriptInterface
    fun ttsGetVoices(): String = webSpeechHandler.getVoicesJson()
}
