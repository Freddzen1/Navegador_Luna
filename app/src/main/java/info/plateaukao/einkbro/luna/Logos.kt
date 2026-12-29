package info.plateaukao.einkbro.luna

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.asImageBitmap
import info.plateaukao.einkbro.luna.ui.Logo
import info.plateaukao.einkbro.unit.FaviconCandidates
import info.plateaukao.einkbro.unit.FaviconCandidates.Candidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * El logo de cada buscador, tal como lo da su propio sitio: se baja una vez, se
 * guarda en el celular y se renueva cada mes. Mientras no haya, queda la lupa.
 */
class Logos(context: Context, red: OkHttpClient) {
    val listos = mutableStateMapOf<String, Logo>()

    private val red = red.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
    private val carpeta = File(context.filesDir, "logos")
    private val pedidos = mutableSetOf<String>()

    /** Va en el hilo principal. */
    suspend fun traer(nombre: String) {
        val fuente = FUENTES[nombre] ?: return
        if (!pedidos.add(nombre)) return
        val archivo = File(carpeta, "$nombre.png")
        withContext(Dispatchers.IO) { BitmapFactory.decodeFile(archivo.path) }?.let { listos[nombre] = Logo(it.asImageBitmap(), fuente.pintar) }
        if (System.currentTimeMillis() - archivo.lastModified() < MES) return
        val nuevo = withContext(Dispatchers.IO) {
            mejor(fuente)?.let(::recortar)?.also { b ->
                carpeta.mkdirs()
                runCatching { archivo.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            }
        }
        // Sin internet se vuelve a intentar la próxima vez que haga falta.
        if (nuevo == null) pedidos.remove(nombre) else listos[nombre] = Logo(nuevo.asImageBitmap(), fuente.pintar)
    }

    /** El primero que alcance para verse nítido; si ninguno llega, el más grande. */
    private fun mejor(f: Fuente): Bitmap? {
        var mejor: Bitmap? = null
        for (url in sequence { f.directo?.let { yield(it) }; yieldAll(ofrecidos(f.sitio)) }.take(8)) {
            val b = bajar(url, "image/*")?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: continue
            Log.d(TAG, "${b.width}x${b.height} $url")
            if (b.width >= NITIDO) return b
            if (b.width > (mejor?.width ?: 0)) mejor = b
        }
        return mejor
    }

    /** Los íconos que declara el sitio: los nítidos primero, y los que son para otras apps después. */
    private fun ofrecidos(sitio: String): List<String> {
        val html = bajar(sitio, "text/html")?.decodeToString().orEmpty()
        return FaviconCandidates.parseIconLinks(html, sitio)
            .filter { !it.type.contains("svg") && !it.href.substringBefore('?').endsWith(".svg") && it.href.startsWith("https") }
            .sortedWith(compareBy({ "apple" in it.rel }, { medida(it).let { m -> if (m >= NITIDO) m else 10_000 - m } }))
            .map { it.href } + "${sitio.trimEnd('/')}/favicon.ico"
    }

    private fun medida(c: Candidate) = Regex("\\d+").findAll(c.sizes).mapNotNull { it.value.toIntOrNull() }.maxOrNull() ?: 0

    private fun bajar(url: String, que: String): ByteArray? = runCatching {
        red.newCall(Request.Builder().url(url).header("Accept", que).header("User-Agent", NAVEGADOR).build()).execute().use { r ->
            val cuerpo = r.body ?: return null
            if (!r.isSuccessful) return null
            cuerpo.source().run { request(LIMITE); buffer.readByteArray(minOf(buffer.size, LIMITE)) }
        }
    }.getOrNull()

    /** Sin el borde transparente, para que todos salgan del mismo tamaño. */
    private fun recortar(b: Bitmap): Bitmap {
        val p = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        val visibles = p.indices.filter { p[it] ushr 24 > 24 }
        if (visibles.isEmpty()) return b
        val x0 = visibles.minOf { it % b.width }; val x1 = visibles.maxOf { it % b.width }
        val y0 = visibles.first() / b.width; val y1 = visibles.last() / b.width
        val corte = Bitmap.createBitmap(b, x0, y0, x1 - x0 + 1, y1 - y0 + 1)
        val lado = maxOf(corte.width, corte.height)
        return if (lado <= GUARDADO) corte
        else Bitmap.createScaledBitmap(corte, corte.width * GUARDADO / lado, corte.height * GUARDADO / lado, true)
    }

    /** [pintar]: la barra lo muestra con los colores del tema, sin tocar el que se guarda. */
    private class Fuente(val sitio: String, val directo: String? = null, val pintar: Boolean = false)

    private companion object {
        const val TAG = "Logos"
        const val NITIDO = 96
        const val GUARDADO = 192
        const val LIMITE = 1024L * 1024
        const val MES = 30L * 24 * 60 * 60 * 1000
        const val NAVEGADOR = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"
        val FUENTES = mapOf(
            "Google" to Fuente("https://www.google.com/", "https://www.google.com/images/branding/googleg/1x/googleg_standard_color_128dp.png", pintar = true),
            "DuckDuckGo" to Fuente("https://duckduckgo.com/"),
            "Bing" to Fuente("https://www.bing.com/"),
            "Startpage" to Fuente("https://www.startpage.com/"),
            "Ecosia" to Fuente("https://www.ecosia.org/"),
        )
    }
}
