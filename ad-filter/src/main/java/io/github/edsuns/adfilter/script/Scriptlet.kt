package io.github.edsuns.adfilter.script

import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.edsuns.adfilter.impl.Detector
import timber.log.Timber
import java.util.Collections
import java.util.WeakHashMap

/**
 * Created by Edsuns@qq.com on 2021/4/3.
 */
internal class Scriptlet constructor(
    private val detector: Detector,
    private val isEnabledFor: (String) -> Boolean,
) {
    private val earlyWebViews: MutableSet<WebView> = Collections.newSetFromMap(WeakHashMap())

    /**
     * Video sites read their ad configuration in the very first script of the
     * page, long before onPageStarted can inject anything, so there the
     * scriptlets are registered to run ahead of the document.
     */
    fun runBeforePage(webView: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        if (webView in earlyWebViews) return
        val js = JsAssets.load("scriptlets.min.js") +
            ScriptInjection.parseScript(this, JsAssets.load("scriptlets_inject.js"))
        runCatching { WebViewCompat.addDocumentStartJavaScript(webView, js, EARLY_ORIGINS) }
            .onSuccess { earlyWebViews += webView }
            .onFailure { Timber.w(it, "Can't register early scriptlets") }
    }

    private fun isEarly(webView: WebView, url: String): Boolean {
        val host = Uri.parse(url).host ?: return false
        return webView in earlyWebViews && EARLY_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    private val scriptletsJS: String by lazy(LazyThreadSafetyMode.NONE) {
        var js = JsAssets.load("scriptlets.min.js")
        js += ScriptInjection.parseScript(this, JsAssets.load("scriptlets_inject.js"), true)
        js
    }

    fun perform(webView: WebView?, url: String?) {
        // The scriptlets library is 147 KB of JS; most pages have no scriptlet
        // rules, and the native lookup deciding that costs far less than the
        // renderer parsing the library.
        if (url == null || detector.getScriptlets(url).isEmpty()) return
        if (webView != null && isEarly(webView, url)) return
        webView?.evaluateJavascript(scriptletsJS, null)
        Timber.v("Evaluated Scriptlets Javascript for $url")
    }

    @JavascriptInterface
    fun getScriptlets(documentUrl: String): String {
        val list = if (isEnabledFor(documentUrl)) detector.getScriptlets(documentUrl) else emptyList()
        val json = list.toScriptletsJSON()
        Timber.v("offer scriptlets: $json")
        return json
    }

    private fun Collection<String>.toScriptletsJSON(): String {
        val builder = StringBuilder()
        for (str in this) {
            if (builder.isNotEmpty()) {
                builder.append(',')
            }
            builder.append('[').append(str).append(']')
        }
        builder.insert(0, '[')
        builder.append(']')
        return builder.toString().replace('\'', '"')// only allow double quotes
    }

    private companion object {
        val EARLY_HOSTS = listOf("youtube.com", "youtube-nocookie.com")
        val EARLY_ORIGINS = EARLY_HOSTS.flatMap { listOf("https://$it", "https://*.$it") }.toSet()
    }
}
