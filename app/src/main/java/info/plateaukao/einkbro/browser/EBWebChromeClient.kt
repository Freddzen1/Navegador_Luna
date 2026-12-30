package info.plateaukao.einkbro.browser

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Message
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.annotation.RequiresApi
import android.webkit.RenderProcessGoneDetail
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebView.WebViewTransport
import android.webkit.WebViewClient
import info.plateaukao.einkbro.luna.Preguntas
import info.plateaukao.einkbro.luna.ui.Prestado
import info.plateaukao.einkbro.unit.BrowserUnit
import info.plateaukao.einkbro.unit.GithubUtil
import info.plateaukao.einkbro.view.EBWebView

class EBWebChromeClient(
    private val ebWebView: EBWebView,
    private val onReceiveFavicon: (Bitmap) -> Unit,
    private val chromeCallback: WebChromeCallback? = null,
) : WebChromeClient() {
    private val TAG: String = "EBWebChromeClient"

    override fun onCreateWindow(
        view: WebView,
        dialog: Boolean,
        userGesture: Boolean,
        resultMsg: Message,
    ): Boolean {
        if (!userGesture) return watchUnaskedWindow(view, resultMsg)
        val webviewParent = ebWebView.parent as? ViewGroup ?: return false
        val newWebView = WebView(view.context).apply { initWebView(this) }
        var popupClosed = false
        fun closePopup() {
            if (popupClosed) return
            popupClosed = true
            (newWebView.parent as? ViewGroup)?.removeView(newWebView)
            newWebView.destroy()
        }
        newWebView.webViewClient = object : WebViewClient() {
            private var isUrlProcessed = false

            // A dead popup renderer must not take the app down; just drop the popup.
            @RequiresApi(Build.VERSION_CODES.O)
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                closePopup()
                return true
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                if (popupClosed || isUrlProcessed) return true
                val urlString = request?.url?.toString() ?: return false

                if (urlString.startsWith("blob:")) {
                    val activity = ebWebView.context as? Activity ?: return true
                    val githubRawUrl = GithubUtil.rawUrlForBlobPage(ebWebView.url)
                    if (githubRawUrl != null) {
                        val fileName = githubRawUrl.substringAfterLast('/').substringBefore('?')
                        BrowserUnit.download(
                            context = activity,
                            url = githubRawUrl,
                            contentDisposition = "attachment; filename=\"$fileName\"",
                            mimeType = "",
                            webView = ebWebView,
                        )
                    } else {
                        BrowserUnit.download(
                            context = activity,
                            url = urlString,
                            contentDisposition = "",
                            mimeType = "",
                            webView = ebWebView,
                        )
                    }
                    isUrlProcessed = true
                    newWebView.visibility = View.GONE
                    newWebView.post { closePopup() }
                    return true
                }

                // handle login requests
                return if (isGoogleLoginUrl(urlString) || isFacebookLoginUrl(urlString)) {
                    view?.loadUrl(urlString)
                    true
                } else {
                    // This popup only transports the URL to a managed tab. Leaving
                    // it attached loads a duplicate page over the original tab.
                    isUrlProcessed = true
                    newWebView.visibility = View.GONE
                    newWebView.post { closePopup() }
                    handleWebViewLinks(urlString)
                    true
                }
            }
        }
        newWebView.webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView?) {
                closePopup()
            }
        }
        webviewParent.addView(newWebView)

        val transport = resultMsg.obj as WebViewTransport
        transport.webView = newWebView
        resultMsg.sendToTarget()
        return true
    }

    /**
     * Nobody touched anything: the window is not opened. Its address is only known once it starts
     * to load, so something out of sight receives it, just to be able to offer it.
     */
    private fun watchUnaskedWindow(view: WebView, resultMsg: Message): Boolean {
        val callback = chromeCallback
        if (callback == null || !ebWebView.isForeground || unasked != null) return false
        val watcher = WebView(view.context).also { unasked = it }
        // Not watcher.post: it is never attached to a window, so nothing posted on it would run.
        val main = Handler(Looper.getMainLooper())
        val close: () -> Unit = { if (unasked === watcher) { unasked = null; main.post { watcher.destroy() } } }
        watcher.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (unasked === watcher && (url.startsWith("http://") || url.startsWith("https://"))) Preguntas.ventanaSola(ebWebView) { callback.addNewTab(url) }
                close()
                return true
            }

            @RequiresApi(Build.VERSION_CODES.O)
            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean { close(); return true }
        }
        (resultMsg.obj as WebViewTransport).webView = watcher
        resultMsg.sendToTarget()
        // The ones that open empty never say where they were going.
        main.postDelayed(close, 8000)
        return true
    }

    private var unasked: WebView? = null

    private fun isGoogleLoginUrl(url: String): Boolean {
        return isFrom(url, "accounts.google.com")
    }

    private fun isFacebookLoginUrl(url: String): Boolean {
        return isFrom(url, "facebook.com") && !url.contains("story") && !url.contains("l.php")
    }

    // The popup shows no address: only the real site may open there, never one that just carries the name.
    private fun isFrom(url: String, site: String): Boolean {
        val uri = Uri.parse(url)
        val host = uri.host.orEmpty().lowercase()
        return uri.scheme == "https" && (host == site || host.endsWith(".$site"))
    }

    @Suppress("DEPRECATION")
    private fun initWebView(webView: WebView) {
        val webSettings = webView.settings
        val defaultUserAgent = webSettings.userAgentString

        webSettings.userAgentString = defaultUserAgent
            .replace("wv", "")
            .replace(Regex("Version/\\d+\\.\\d+\\s"), "")
        webSettings.cacheMode = WebSettings.LOAD_DEFAULT
        // Popups only ever host web login windows, so a popup that ends up on file://
        // must never be able to read local files or other origins (no opt-in here, unlike
        // the main WebView's "Remote content" setting).
        webSettings.allowFileAccessFromFileURLs = false
        webSettings.allowUniversalAccessFromFileURLs = false
        webSettings.domStorageEnabled = true
        webSettings.databaseEnabled = true
        webSettings.javaScriptEnabled = true
        webSettings.javaScriptCanOpenWindowsAutomatically = true
        webSettings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        val manager = CookieManager.getInstance()
        manager.setAcceptThirdPartyCookies(webView, true)

        webSettings.setRenderPriority(WebSettings.RenderPriority.HIGH)
    }

    override fun onCloseWindow(window: WebView?) {
        (ebWebView.parent as ViewGroup).removeView(window)
    }

    private fun handleWebViewLinks(url: String) = chromeCallback?.addNewTab(url)

    override fun onProgressChanged(view: WebView, progress: Int) {
        super.onProgressChanged(view, progress)
        ebWebView.update(progress)
    }

    override fun onReceivedTitle(view: WebView, title: String) {
        super.onReceivedTitle(view, title)
        // prevent setting title for data: contents
        if (!title.startsWith("data:text")) {
            ebWebView.update(title)
        }
    }

    override fun onShowCustomView(view: View, callback: CustomViewCallback) {
        chromeCallback?.onShowCustomView(view, callback)
        super.onShowCustomView(view, callback)
    }

    override fun onHideCustomView() {
        chromeCallback?.onHideCustomView()
        super.onHideCustomView()
    }

    override fun onShowFileChooser(
        webView: WebView,
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: FileChooserParams,
    ): Boolean {
        chromeCallback?.showFileChooser(filePathCallback)
        return true
    }

    override fun onPermissionRequest(request: PermissionRequest?) {
        val microphone = PermissionRequest.RESOURCE_AUDIO_CAPTURE
        // Only the page on screen, only after a touch on it, and only the microphone.
        if (request?.resources?.contains(microphone) == true && ebWebView.isForeground && ebWebView.hasUserInteractionOnCurrentPage) {
            // Answered once and by hand; the page may be gone by then.
            Preguntas.permiso(ebWebView, Prestado.Micro, request.origin) { yes ->
                runCatching { if (yes) request.grant(arrayOf(microphone)) else request.deny() }
            }
        } else {
            super.onPermissionRequest(request)
        }
    }

    override fun onGeolocationPermissionsShowPrompt(
        origin: String,
        callback: GeolocationPermissions.Callback,
    ) {
        if (!ebWebView.isForeground) return callback.invoke(origin, false, false)
        // The answer comes after Android's own permission is settled: a grant while it is
        // still missing makes the WebView's geolocation stack start permissionless and
        // keep failing until the process restarts (#391).
        Preguntas.permiso(ebWebView, Prestado.Lugar, Uri.parse(origin)) { yes -> callback.invoke(origin, yes, false) }
    }

    override fun onConsoleMessage(message: ConsoleMessage): Boolean {
        Log.d(TAG, message.message())
        return true
    }

    private val posterBitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        .apply { setPixel(0, 0, Color.argb(0, 255, 255, 255)) }

    override fun getDefaultVideoPoster(): Bitmap? = posterBitmap

    override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
        super.onReceivedIcon(view, icon)
        val bitmap = icon ?: return
        onReceiveFavicon(bitmap)
    }
}
