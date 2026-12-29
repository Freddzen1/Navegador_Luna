package info.plateaukao.einkbro.browser

import android.util.Log
import android.webkit.JavascriptInterface
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.service.WebSpeechHandler
import info.plateaukao.einkbro.unit.DownloadHelper
import info.plateaukao.einkbro.view.EBWebView
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber

private const val MAX_DOWNLOAD_ID_LENGTH = 64
private const val MAX_TTS_TEXT_LENGTH = 4000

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

    @Volatile
    private var blobDownloadToken: String? = null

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
