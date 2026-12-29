package info.plateaukao.einkbro.browser

import android.net.Uri
import android.util.Log
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.ui.graphics.toArgb
import info.plateaukao.einkbro.luna.Paleta
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.view.EBWebView
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WebErrorPagePresenter(
    private val ebWebView: EBWebView,
) : KoinComponent {
    private val config: ConfigManager by inject()

    /**
     * Scheme-less form of the URL last auto-downgraded from https to http, so each
     * address is retried at most once per visit. Cleared by [onPageStarted] as soon
     * as the user moves somewhere else. See [onReceivedError].
     */
    private var downgradedKey: String? = null

    /** Release the one-shot downgrade once a different page starts loading. */
    fun onPageStarted(url: String?) {
        if (url == null) return
        if (schemeless(url) != downgradedKey) downgradedKey = null
    }

    fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?,
    ) {
        Log.e("ebWebViewClient", "onReceivedError:${request?.url} / ${error?.description}")

        if (request?.isForMainFrame != true) return
        val scheme = request.url.scheme
        if (scheme != "http" && scheme != "https") return

        // A site with broken TLS may still serve plain http, so retry the address
        // once over http. All three guards matter, because loadUrl() here is a
        // *top-level* navigation: onReceivedError fires for every subresource since
        // API 23, so without isForMainFrame a single third-party script with a bad
        // certificate navigates the whole tab away from the page the user is
        // reading. And hosts that 308-redirect http straight back to https would
        // otherwise bounce between the two schemes until the WebView gives up,
        // burying the real page under a stack of error entries the back button
        // can't escape.
        if (error?.description == "net::ERR_SSL_PROTOCOL_ERROR" && scheme == "https") {
            val key = schemeless(request.url.toString())
            if (key != downgradedKey) {
                downgradedKey = key
                ebWebView.loadUrl(request.url.buildUpon().scheme("http").build().toString())
                return
            }
        }

        showErrorPage(request.url.toString(), error?.description?.toString())
    }

    private fun schemeless(url: String): String = url.substringAfter("://")

    private fun showErrorPage(failedUrl: String, rawReason: String?) {
        val friendly = friendlyReason(rawReason)
        // The page is rendered from the error_page.html asset via loadDataWithBaseURL; the
        // base URL carries the query the page's script reads from location.search, while the
        // failed URL is kept as the WebView's logical URL (see EBWebView.showOfflineErrorPage).
        val base = "file:///android_asset/?url=" +
                Uri.encode(failedUrl) +
                "&reason=" + Uri.encode(friendly) +
                (if (rawReason?.contains("INTERNET_DISCONNECTED") == true) "&sinred=1" else "") +
                colores()
        ebWebView.showOfflineErrorPage(failedUrl, base)
    }

    /** Los colores de la app, para que la página de error se vea de la misma casa. */
    private fun colores(): String {
        val c = Paleta.colores(ebWebView.context, config.isAppDarkMode(ebWebView.context))
        return listOf(
            "fondo" to c.fondo, "tarjeta" to c.tarjeta, "texto" to c.texto, "tenue" to c.tenue, "pri" to c.pri, "sobre" to c.sobrePri,
        ).joinToString("") { (nombre, color) -> "&$nombre=%06x".format(color.toArgb() and 0xFFFFFF) }
    }

    private fun friendlyReason(raw: String?): String = when {
        raw == null -> "Revisa tu conexión e inténtalo otra vez."
        "INTERNET_DISCONNECTED" in raw -> "Revisa el Wi-Fi o los datos del celular."
        "NAME_NOT_RESOLVED" in raw -> "No encuentro ese sitio. Mira si la dirección está bien escrita."
        "CONNECTION_REFUSED" in raw -> "El sitio no quiso conectarse."
        "TIMED_OUT" in raw -> "El sitio tardó demasiado en contestar."
        "CONNECTION_RESET" in raw || "CONNECTION_CLOSED" in raw -> "La conexión se cortó a medio camino."
        "ADDRESS_UNREACHABLE" in raw -> "No hay cómo llegar a ese sitio ahora."
        "SSL" in raw || "CERT" in raw -> "El certificado de seguridad del sitio tiene un problema."
        "BLOCKED" in raw -> "El celular o la red no dejan abrir ese sitio."
        else -> "Algo falló al cargar la página."
    }
}
