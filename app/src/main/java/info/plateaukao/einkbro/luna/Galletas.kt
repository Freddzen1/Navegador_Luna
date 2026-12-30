package info.plateaukao.einkbro.luna

import android.webkit.CookieManager
import okhttp3.OkHttpClient
import java.net.HttpURLConnection
import java.net.URL

/**
 * Pide las cosas con las cookies del sitio, y las busca otra vez en cada salto: si una
 * dirección rebota a otro sitio, las del primero no viajan con ella.
 */
fun OkHttpClient.Builder.conGalletas(): OkHttpClient.Builder = addNetworkInterceptor { cadena ->
    val pedido = cadena.request()
    val suyas = galletasDe(pedido.url.toString())
    cadena.proceed(pedido.newBuilder().removeHeader("Cookie").apply { if (suyas != null) header("Cookie", suyas) }.build())
}

private fun galletasDe(url: String): String? =
    runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()?.takeIf { it.isNotBlank() }

/** Lo mismo para HttpURLConnection, que también se lleva las cookies de un sitio a otro. */
fun conectarConGalletas(url: String, preparar: HttpURLConnection.() -> Unit): HttpURLConnection {
    var aqui = URL(url)
    repeat(8) {
        val c = aqui.openConnection() as HttpURLConnection
        c.preparar()
        c.instanceFollowRedirects = false
        galletasDe(aqui.toString())?.let { c.setRequestProperty("Cookie", it) }
        c.connect()
        val va = c.getHeaderField("Location").takeIf { c.responseCode in 300..399 && c.responseCode != 304 } ?: return c
        c.disconnect()
        aqui = URL(aqui, va).also { require(it.protocol == "http" || it.protocol == "https") }
    }
    error("Demasiados saltos")
}
