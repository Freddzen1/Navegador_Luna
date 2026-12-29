package info.plateaukao.einkbro.luna

import android.net.Uri
import android.util.Base64
import android.view.View.MeasureSpec
import android.webkit.CookieManager
import info.plateaukao.einkbro.activity.BrowserActivity
import info.plateaukao.einkbro.view.EBWebView
import io.github.edsuns.adfilter.AdFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** Los enlaces de una página sin abrirlos: a dónde llevan de verdad, qué archivo son y qué dicen. */
class Enlaces(private val activity: BrowserActivity, red: OkHttpClient) {
    private val red = red.newBuilder().callTimeout(8, TimeUnit.SECONDS).build()
    private val sinSeguir = this.red.newBuilder().callTimeout(5, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()

    class Archivo(val url: String, val tipo: String, val disposicion: String, val largo: Long)

    /** Los buscadores y las redes envuelven sus enlaces: muchas veces el de verdad viene adentro. */
    fun directo(url: String): String? = runCatching {
        val u = Uri.parse(url)
        val sitio = u.host.orEmpty()
        val ruta = u.path.orEmpty()
        val adentro = when {
            GOOGLE.containsMatchIn(sitio) && ruta == "/url" -> u.getQueryParameter("q") ?: u.getQueryParameter("url")
            sitio.endsWith("duckduckgo.com") && ruta.startsWith("/l/") -> u.getQueryParameter("uddg")
            sitio.endsWith("youtube.com") && ruta == "/redirect" -> u.getQueryParameter("q")
            sitio.endsWith("bing.com") && ruta.startsWith("/ck/a") -> u.getQueryParameter("u")?.takeIf { it.startsWith("a1") }?.let { String(Base64.decode(it.drop(2), Base64.URL_SAFE)) }
            sitio in REDES -> u.getQueryParameter("u")
            else -> null
        }
        adentro?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }.getOrNull()

    /** Los de Google Búsqueda traen el destino en clave: solo Google sabe a dónde van. */
    fun esRodeo(url: String) = Uri.parse(url).let { GOOGLE.containsMatchIn(it.host.orEmpty()) && (it.path == "/goto" || it.path == "/url" && directo(url) == null) }

    /** Google ofrece algunas páginas ya traducidas: la dirección que se lee es la de la página. */
    fun sinTraductor(url: String): String =
        url.takeIf { Uri.parse(it).host == TRADUCTOR }?.let { Uri.parse(it).getQueryParameter("u") } ?: url

    /** Le pregunta a Google por el destino y ahí se queda: la página de llegada no se toca. */
    suspend fun averiguar(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            // Al dejarlo apretado, Google le cambia la puerta al enlace: con /goto contesta sin rodeos.
            val clave = Uri.parse(url).takeIf { it.path == "/url" }?.getQueryParameter("url")
            val puerta = if (clave == null) url else "https://www.google.com/goto?url=" + Uri.encode(clave)
            sinSeguir.newCall(Request.Builder().url(puerta).build()).execute().use { r ->
                val va = r.header("Location")?.takeIf { r.isRedirect }?.let { r.request.url.resolve(it) }?.toString() ?: return@use null
                directo(va) ?: va.takeUnless { GOOGLE.containsMatchIn(Uri.parse(it).host.orEmpty()) && Uri.parse(it).host != TRADUCTOR }
            }
        }.getOrNull()
    }

    /** Qué hay al otro lado, sin bajarlo. */
    suspend fun queEs(url: String, pagina: String, navegador: String): Archivo = withContext(Dispatchers.IO) {
        runCatching {
            val pedido = Request.Builder().url(url).head().header("User-Agent", navegador)
            if (pagina.startsWith("https") || url.startsWith("http:")) pedido.header("Referer", pagina)
            CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }?.let { pedido.header("Cookie", it) }
            red.newCall(pedido.build()).execute().use { r ->
                if (!r.isSuccessful) return@use null
                Archivo(r.request.url.toString(), r.header("Content-Type").orEmpty().substringBefore(';').trim(), r.header("Content-Disposition").orEmpty(), r.header("Content-Length")?.toLongOrNull() ?: -1)
            }
        }.getOrNull() ?: Archivo(url, "", "", -1)
    }

    /** Una pestaña que no está en la lista: con su bloqueador, pero sin historial ni avisos. */
    fun aparte(incognito: Boolean) = EBWebView(activity, null).also {
        if (incognito) it.incognito = true
        AdFilter.get().setupWebView(it)
    }

    /** Abre la página sin mostrarla. Nulo si no cargó; quien la pide la cierra con destroy(). */
    suspend fun abrirEscondida(url: String, incognito: Boolean): EBWebView? {
        val v = aparte(incognito)
        // Sin medidas, muchas páginas creen que no hay pantalla y no escriben nada.
        val m = activity.resources.displayMetrics
        v.measure(MeasureSpec.makeMeasureSpec(m.widthPixels, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(m.heightPixels, MeasureSpec.EXACTLY))
        v.layout(0, 0, m.widthPixels, m.heightPixels)
        val listo = try {
            withTimeoutOrNull(25_000) {
                suspendCancellableCoroutine<Boolean> { sigue ->
                    v.setOnPageFinishedAction { if (sigue.isActive) sigue.resume(true) }
                    v.loadUrl(url)
                }
            }
        } catch (e: Throwable) {
            v.destroy()
            throw e
        }
        delay(700)
        // Aunque no haya terminado de cargar, puede que ya tenga qué leer.
        if (v.errorPageUrl == null && (listo == true || v.progress > 60)) return v
        v.destroy()
        return null
    }

    private companion object {
        val GOOGLE = Regex("""(^|\.)google\.(com|[a-z]{2,3})(\.[a-z]{2})?$""")
        const val TRADUCTOR = "translate.google.com"
        val REDES = setOf("l.facebook.com", "lm.facebook.com", "l.instagram.com")
    }
}
