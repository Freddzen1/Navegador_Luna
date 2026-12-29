package info.plateaukao.einkbro.luna

import android.app.DownloadManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.webkit.WebView
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.edit
import info.plateaukao.einkbro.luna.ui.Acceso
import info.plateaukao.einkbro.luna.ui.Iconos
import info.plateaukao.einkbro.luna.ui.Sigue
import info.plateaukao.einkbro.luna.ui.sitioDe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Lo que el inicio recuerda: los círculos, por dónde ibas y las miniaturas. */
class Recuerdos(private val context: Context, private val sp: SharedPreferences, private val red: OkHttpClient) {

    // ── Los círculos del inicio ──────────────────────────────────────────

    fun accesos(): List<Acceso> = runCatching {
        val lista = JSONArray(sp.getString(K_ACCESOS, null) ?: return DE_FABRICA)
        List(lista.length()) { i ->
            val x = lista.getJSONObject(i)
            val url = x.getString("url")
            Acceso(x.getString("nombre"), url, DE_FABRICA.firstOrNull { it.url == url }?.icono)
        }
    }.getOrDefault(DE_FABRICA)

    fun guardarAccesos(lista: List<Acceso>) {
        val json = JSONArray()
        lista.forEach { json.put(JSONObject().put("nombre", it.nombre).put("url", it.url)) }
        sp.edit { putString(K_ACCESOS, json.toString()) }
    }

    // ── Sigue donde ibas ─────────────────────────────────────────────────

    private val fotoDeSigue get() = File(context.filesDir, "sigue.webp")

    fun sigue(): Sigue? {
        val url = sp.getString(K_SIGUE_URL, null) ?: return null
        return Sigue(
            sp.getString(K_SIGUE_TITULO, "").orEmpty().ifBlank { sitioDe(url) }, url, sitioDe(url),
            sp.getFloat(K_SIGUE_AVANCE, 0f), abrir(fotoDeSigue)?.asImageBitmap(),
        )
    }

    /** Guarda la página y su foto: la que la propia página ofrece, o una captura. */
    suspend fun guardarSigue(url: String, titulo: String, avance: Float, portada: String?, captura: Bitmap?) = withContext(Dispatchers.IO) {
        val otra = sp.getString(K_SIGUE_URL, null) != url
        sp.edit {
            putString(K_SIGUE_URL, url)
            putString(K_SIGUE_TITULO, titulo)
            putFloat(K_SIGUE_AVANCE, avance)
        }
        if (otra || !fotoDeSigue.exists()) {
            val foto = portada?.let(::bajar) ?: captura
            if (foto == null) fotoDeSigue.delete() else guardar(foto, fotoDeSigue)
        }
    }

    fun olvidar() {
        sp.edit { remove(K_SIGUE_URL) }
        fotoDeSigue.delete()
        carpeta.listFiles()?.forEach { it.delete() }
    }

    private fun bajar(url: String): Bitmap? = runCatching {
        red.newCall(Request.Builder().url(url).build()).execute().use { r ->
            val cuerpo = r.body ?: return null
            if (!r.isSuccessful || cuerpo.contentLength() > LIMITE) return null
            val datos = cuerpo.source().run { request(LIMITE + 1); buffer.readByteArray() }
            val medida = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(datos, 0, datos.size, medida)
            if (medida.outWidth < 200) return null
            var salto = 1
            while (medida.outWidth / (salto * 2) >= 900) salto *= 2
            BitmapFactory.decodeByteArray(datos, 0, datos.size, BitmapFactory.Options().apply { inSampleSize = salto })
        }
    }.getOrNull()

    // ── Miniaturas de las pestañas ───────────────────────────────────────

    private val carpeta get() = File(context.cacheDir, "miniaturas").apply { mkdirs() }
    private val enMemoria = object : android.util.LruCache<String, ImageBitmap>(24) {}

    fun miniatura(url: String): ImageBitmap? {
        if (url.isBlank()) return null
        enMemoria[url]?.let { return it }
        return abrir(archivoDe(url))?.asImageBitmap()?.also { enMemoria.put(url, it) }
    }

    /** Dibuja lo que se ve ahora de la página, en chiquito. Va en el hilo principal. */
    fun capturar(v: WebView, ancho: Int = CHICA): Bitmap? = runCatching {
        if (v.width == 0 || v.height == 0) return null
        val escala = ancho.toFloat() / v.width
        val alto = (v.height * escala).toInt().coerceIn(1, ancho * 5 / 2)
        Bitmap.createBitmap(ancho, alto, if (ancho > CHICA) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565).also {
            Canvas(it).apply {
                drawColor(android.graphics.Color.WHITE)
                scale(escala, escala)
                translate(-v.scrollX.toFloat(), -v.scrollY.toFloat())
                v.draw(this)
            }
        }
    }.getOrNull()

    fun achicar(foto: Bitmap): Bitmap = Bitmap.createScaledBitmap(foto, CHICA, (foto.height * CHICA / foto.width).coerceAtLeast(1), true)

    suspend fun guardarMiniatura(url: String, foto: Bitmap, enDisco: Boolean) {
        enMemoria.put(url, foto.asImageBitmap())
        if (!enDisco) return
        withContext(Dispatchers.IO) {
            guardar(foto, archivoDe(url))
            carpeta.listFiles()?.sortedByDescending { it.lastModified() }?.drop(60)?.forEach { it.delete() }
        }
    }

    private fun archivoDe(url: String) = File(carpeta, Integer.toHexString(url.hashCode()) + ".webp")

    private fun abrir(f: File): Bitmap? = if (f.exists()) BitmapFactory.decodeFile(f.path) else null

    @Suppress("DEPRECATION")
    private fun guardar(foto: Bitmap, f: File) {
        runCatching { f.outputStream().use { foto.compress(Bitmap.CompressFormat.WEBP, 82, it) } }
    }

    // ── Descargas ────────────────────────────────────────────────────────

    fun descargasListas(): Int = runCatching {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.query(DownloadManager.Query().setFilterByStatus(DownloadManager.STATUS_SUCCESSFUL)).use { it.count }
    }.getOrDefault(0)

    companion object {
        private const val K_ACCESOS = "luna_accesos"
        private const val K_SIGUE_URL = "luna_sigue_url"
        private const val K_SIGUE_TITULO = "luna_sigue_titulo"
        private const val K_SIGUE_AVANCE = "luna_sigue_avance"
        /** El ancho de una miniatura. */
        private const val CHICA = 420
        private const val LIMITE = 4L * 1024 * 1024

        private val DE_FABRICA = listOf(
            Acceso("Aves", "https://ebird.org/", Iconos.cuervo),
            Acceso("Wiki", "https://es.wikipedia.org/", Iconos.birrete),
            Acceso("Código", "https://github.com/", Iconos.codigo),
            Acceso("Videos", "https://m.youtube.com/", Iconos.reproducir),
        )
    }
}
