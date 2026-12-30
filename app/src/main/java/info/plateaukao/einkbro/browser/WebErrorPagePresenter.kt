package info.plateaukao.einkbro.browser

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import info.plateaukao.einkbro.luna.Estampas
import info.plateaukao.einkbro.luna.Paleta
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.view.EBWebView
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WebErrorPagePresenter(
    private val ebWebView: EBWebView,
) : KoinComponent {
    private val config: ConfigManager by inject()

    fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?,
    ) {
        Log.e("ebWebViewClient", "onReceivedError:${request?.url} / ${error?.description}")

        if (request?.isForMainFrame != true) return
        val scheme = request.url.scheme
        if (scheme != "http" && scheme != "https") return

        // A site with broken TLS may still serve plain http, but without a padlock anyone on the
        // same network can read or change the page: that is for the person to choose.
        val broken = scheme == "https" && BROKEN_PADLOCK.any { it in error?.description?.toString().orEmpty() }
        showErrorPage(request.url.toString(), error?.description?.toString(), broken)
    }

    private fun showErrorPage(failedUrl: String, rawReason: String?, broken: Boolean) {
        val context = ebWebView.context
        val offline = isOffline(failedUrl, rawReason)
        val friendly = when {
            offline -> offlineReason()
            broken -> "Puedes abrirla sin candado, pero no escribas claves: alguien en tu misma red podría leerlas."
            else -> friendlyReason(rawReason)
        }
        val picture = if (offline) Estampas.SIN_INTERNET else Estampas.NO_ABRE
        // The page is rendered from the error_page.html asset via loadDataWithBaseURL; the
        // base URL carries the query the page's script reads from location.search, while the
        // failed URL is kept as the WebView's logical URL (see EBWebView.showOfflineErrorPage).
        val base = "file:///android_asset/?url=" +
                Uri.encode(failedUrl) +
                "&reason=" + Uri.encode(friendly) +
                (if (offline) "&sinred=1" else if (broken) "&candado=1" else "") +
                colores()
        ebWebView.showOfflineErrorPage(failedUrl, base, Estampas.enTexto(context, picture))
        // Luna's app may be new, or this may be the first time: her picture is on its way.
        Estampas.traer(context) { which ->
            if (which == picture) ebWebView.postDelayed({
                val image = Estampas.enTexto(context, picture)
                if (image != null && ebWebView.errorPageUrl == failedUrl) ebWebView.evaluateJavascript("window.ponerLuna && ponerLuna('$image')", null)
            }, 600)
        }
    }

    private val connectivity get() = ebWebView.context.getSystemService(ConnectivityManager::class.java)

    private fun capabilities() = connectivity?.run { getNetworkCapabilities(activeNetwork) }

    /** No network at all, or one that Android has checked and leads nowhere, like a router without service. */
    private fun isOffline(failedUrl: String, raw: String?): Boolean {
        if (raw != null && "INTERNET_DISCONNECTED" in raw) return true
        val fromTheNetwork = raw == null || NETWORK_ERRORS.any { it in raw }
        if (!fromTheNetwork || isAtHome(Uri.parse(failedUrl).host.orEmpty())) return false
        val caps = runCatching { capabilities() }.getOrNull() ?: return runCatching { connectivity?.activeNetwork == null }.getOrDefault(false)
        return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** The router or a computer on the same network: those open without internet, so the network is not to blame. */
    private fun isAtHome(host: String) = '.' !in host || ':' in host || host.endsWith(".local") || host.all { it.isDigit() || it == '.' }

    private fun offlineReason(): String =
        if (runCatching { capabilities()?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }.getOrNull() == true) "El Wi-Fi está conectado, pero no tiene internet."
        else "Revisa el Wi-Fi o los datos del celular."

    /** Los colores de la app, para que la página de error se vea de la misma casa. */
    private fun colores(): String {
        val dark = config.isAppDarkMode(ebWebView.context)
        val c = Paleta.colores(ebWebView.context, dark)
        return listOf(
            "caja" to lerp(c.fondo, c.priCaja, if (dark) .5f else .6f), "fondo" to c.fondo, "tarjeta" to c.tarjeta, "texto" to c.texto, "tenue" to c.tenue, "pri" to c.pri, "sobre" to c.sobrePri,
        ).joinToString("") { (nombre, color) -> "&$nombre=%06x".format(color.toArgb() and 0xFFFFFF) }
    }

    private fun friendlyReason(raw: String?): String = when {
        raw == null -> "Revisa tu conexión e inténtalo otra vez."
        "NAME_NOT_RESOLVED" in raw -> "No encuentro ese sitio. Mira si la dirección está bien escrita."
        "CONNECTION_REFUSED" in raw -> "El sitio no quiso conectarse."
        "TIMED_OUT" in raw -> "El sitio tardó demasiado en contestar."
        "CONNECTION_RESET" in raw || "CONNECTION_CLOSED" in raw -> "La conexión se cortó a medio camino."
        "ADDRESS_UNREACHABLE" in raw -> "No hay cómo llegar a ese sitio ahora."
        "SSL" in raw || "CERT" in raw -> "El certificado de seguridad del sitio tiene un problema."
        "BLOCKED" in raw -> "El celular o la red no dejan abrir ese sitio."
        else -> "Algo falló al cargar la página."
    }

    private companion object {
        /** The site speaks, but not the language of padlocks. */
        val BROKEN_PADLOCK = listOf("ERR_SSL_PROTOCOL_ERROR", "ERR_SSL_VERSION_OR_CIPHER_MISMATCH")

        /** What a dead connection looks like from here; a bad certificate or a refusal comes from the site. */
        val NETWORK_ERRORS = listOf("NAME_NOT_RESOLVED", "TIMED_OUT", "ADDRESS_UNREACHABLE", "CONNECTION_FAILED", "NETWORK_CHANGED", "NETWORK_IO_SUSPENDED")
    }
}
