package info.plateaukao.einkbro.activity.delegates

import android.graphics.Point
import android.os.Message
import android.view.MotionEvent
import android.webkit.WebView
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.activity.BrowserState
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.unit.BrowserUnit
import info.plateaukao.einkbro.unit.HelperUnit
import info.plateaukao.einkbro.unit.IntentUnit
import info.plateaukao.einkbro.unit.ShareUtil
import info.plateaukao.einkbro.view.EBWebView
import info.plateaukao.einkbro.view.dialog.DialogManager
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Decides what a long press (or a right click) on the page was about; the sheets themselves live in Cara. */
class ContextMenuDelegate(
    private val activity: FragmentActivity,
    private val config: ConfigManager,
    private val state: BrowserState,
) {
    private val dialogManager: DialogManager by lazy { DialogManager(activity) }

    var longPressPoint: Point = Point(0, 0)

    fun onLongPress(message: Message, event: MotionEvent?) {
        val ebWebView = state.ebWebView
        if (ebWebView.isSelectingText) return

        longPressPoint = Point(event?.x?.toInt() ?: 0, event?.y?.toInt() ?: 0)

        val url = BrowserUnit.getWebViewLinkUrl(ebWebView, message)
        val tipo = ebWebView.hitTestResult.type
        if (tipo == WebView.HitTestResult.IMAGE_TYPE || tipo == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
            val imagen = BrowserUnit.getWebViewLinkImageUrl(ebWebView, message)
            val enlace = message.data.getString("url")?.takeIf { tipo == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE && it.isNotBlank() && it != imagen }
            val cara = state.cara
            if (cara != null && imagen.isNotBlank()) return cara.verImagen(imagen, enlace, longPressPoint.x / ebWebView.width.toFloat(), longPressPoint.y / ebWebView.height.toFloat())
        }
        val extra = ebWebView.hitTestResult.extra.orEmpty()
        val otro = when (tipo) {
            WebView.HitTestResult.EMAIL_TYPE -> "mailto:$extra"
            WebView.HitTestResult.PHONE_TYPE -> "tel:$extra"
            WebView.HitTestResult.GEO_TYPE -> "geo:0,0?q=$extra"
            else -> ""
        }
        if (extra.isNotBlank() && otro.isNotEmpty()) showLink(ebWebView, otro)
        else if (url.isNotBlank()) showLink(ebWebView, url)
        else if (config.touch.isEbookModeActive) ebWebView.clickLinkElement(longPressPoint)
    }

    private val mouseContextTargetJs by lazy {
        activity.assets.open("mouse_context_target.js").bufferedReader().use { it.readText() }
    }

    fun onMouseContextClick(webView: EBWebView, event: MotionEvent, selectText: Boolean, onTextSelected: () -> Unit) {
        val point = Point(event.x.toInt(), event.y.toInt())
        val pageUrl = webView.url
        // Fractions of the view map to CSS coordinates even when pinch-zoomed.
        webView.evaluateJavascript(
            "$mouseContextTargetJs(${event.x / webView.width}, ${event.y / webView.height}, $selectText)",
        ) { result ->
            if (webView.isWebViewDestroyed || webView.url != pageUrl || result == "null") return@evaluateJavascript
            val target = runCatching { JSONObject(result) }.getOrNull() ?: return@evaluateJavascript
            if (target.optBoolean("selected")) {
                onTextSelected()
                return@evaluateJavascript
            }
            longPressPoint = point
            showLink(webView, target.optString("url").ifBlank { return@evaluateJavascript })
        }
    }

    private fun showLink(webView: EBWebView, url: String) {
        val point = longPressPoint
        val cara = state.cara
        if (cara != null) return cara.verEnlace(url) { webView.post { webView.selectLinkText(point) } }
        // Las páginas instaladas como app no tienen la cara de Luna: les basta una lista corta.
        activity.lifecycleScope.launch {
            val opciones = listOf(R.string.menu_open_with, R.string.menu_share_link, R.string.share_long_press_copy_link)
            when (dialogManager.getSelectedOptionWithString(R.string.menu_open_with, opciones.map(activity::getString), -1)) {
                0 -> HelperUnit.showBrowserChooser(activity, url, activity.getString(R.string.menu_open_with))
                1 -> IntentUnit.share(activity, "", url)
                2 -> ShareUtil.copyToClipboard(activity, url)
            }
        }
    }
}
