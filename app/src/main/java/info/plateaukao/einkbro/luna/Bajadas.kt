package info.plateaukao.einkbro.luna

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.util.Size
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import info.plateaukao.einkbro.luna.ui.Clase
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Todo lo que el navegador ha bajado. De casi todo lleva la cuenta el propio Android
 * (DownloadManager); aquí se anota lo que él no sabe: de qué página salió cada cosa,
 * los nombres cambiados y lo que el navegador guardó por su cuenta.
 */
object Bajadas {
    enum class Estado { PorEmpezar, Bajando, Esperando, Lista, Fallo }

    class Ficha(
        val id: Long,
        val nombre: String,
        val tipo: String,
        val peso: Long,
        val llegaron: Long,
        val estado: Estado,
        val hora: Long,
        val url: String,
        val pagina: String?,
        /** Por dónde se abre, cuando ya está. */
        val uri: Uri?,
    ) {
        val clase get() = claseDe(nombre, tipo)
        internal val deAndroid get() = id > 0
    }

    // ── Lo que se anota ──────────────────────────────────────────────────

    private class Nota(val dm: Long, val uri: String, val nombre: String, val tipo: String, val url: String, val pagina: String, val hora: Long) {
        fun json(): JSONObject = JSONObject().put("dm", dm).put("uri", uri).put("nombre", nombre).put("tipo", tipo).put("url", url).put("pagina", pagina).put("hora", hora)
    }

    private fun archivo(context: Context) = File(context.filesDir, "descargas.json")

    private fun notas(context: Context): List<Nota> = runCatching {
        val a = JSONArray(archivo(context).readText())
        List(a.length()) { i ->
            a.getJSONObject(i).run { Nota(getLong("dm"), getString("uri"), getString("nombre"), getString("tipo"), getString("url"), getString("pagina"), getLong("hora")) }
        }
    }.getOrDefault(emptyList())

    private fun guardar(context: Context, notas: List<Nota>) {
        val nuevo = File(context.filesDir, "descargas.tmp")
        nuevo.writeText(JSONArray().apply { notas.takeLast(500).forEach { put(it.json()) } }.toString())
        nuevo.renameTo(archivo(context))
    }

    /** [dm]: su número en el DownloadManager; si no pasó por ahí, [uri] dice dónde quedó. */
    @Synchronized
    fun anotar(context: Context, dm: Long, uri: Uri?, nombre: String, tipo: String, url: String, pagina: String?) {
        // Una dirección data: es el archivo entero; no hace falta guardarla dos veces.
        val de = url.takeIf { it.startsWith("http") }.orEmpty()
        guardar(context, notas(context) + Nota(dm, uri?.toString().orEmpty(), nombre, tipo, de, pagina?.takeIf { it.startsWith("http") }.orEmpty(), System.currentTimeMillis()))
    }

    // ── La lista ─────────────────────────────────────────────────────────

    private fun android(context: Context) = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    @Synchronized
    fun lista(context: Context): List<Ficha> {
        val notas = notas(context)
        val porDm = notas.filter { it.dm > 0 }.associateBy { it.dm }
        val fichas = ArrayList<Ficha>()
        runCatching {
            android(context).query(DownloadManager.Query())?.use { c ->
                while (c.moveToNext()) deAndroid(context, c, porDm)?.let(fichas::add)
            }
        }
        val perdidas = HashSet<Nota>()
        for (n in notas) if (n.dm <= 0) {
            val uri = Uri.parse(n.uri)
            val (nombre, peso) = mirar(context, uri) ?: run { perdidas += n; null } ?: continue
            fichas += Ficha(-n.hora, nombre, n.tipo, peso, peso, Estado.Lista, n.hora, n.url, n.pagina.ifEmpty { null }, uri)
        }
        if (perdidas.isNotEmpty()) guardar(context, notas - perdidas)
        return fichas.sortedByDescending { it.hora }
    }

    fun una(context: Context, id: Long): Ficha? = lista(context).firstOrNull { it.id == id }

    fun cuantas(context: Context) = lista(context).count { it.estado == Estado.Lista }

    private fun Cursor.texto(columna: String) = getColumnIndex(columna).let { if (it < 0) null else getString(it) }
    private fun Cursor.numero(columna: String) = getColumnIndex(columna).let { if (it < 0) 0L else getLong(it) }

    private fun deAndroid(context: Context, c: Cursor, notas: Map<Long, Nota>): Ficha? {
        val id = c.numero(DownloadManager.COLUMN_ID)
        val nota = notas[id]
        val estado = when (c.numero(DownloadManager.COLUMN_STATUS).toInt()) {
            DownloadManager.STATUS_SUCCESSFUL -> Estado.Lista
            DownloadManager.STATUS_FAILED -> Estado.Fallo
            DownloadManager.STATUS_RUNNING -> Estado.Bajando
            DownloadManager.STATUS_PENDING -> Estado.PorEmpezar
            else -> Estado.Esperando
        }
        val lugar = c.texto(DownloadManager.COLUMN_LOCAL_URI)
        var nombre = c.texto(DownloadManager.COLUMN_TITLE).orEmpty()
        var peso = c.numero(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
        var uri: Uri? = null
        if (estado == Estado.Lista) {
            // Con el nombre cambiado, Android sigue buscando el de antes: vale el que se anotó.
            val propia = nota?.uri?.takeIf { it.isNotEmpty() }?.let(Uri::parse) ?: c.texto(MEDIA)?.let(Uri::parse)
            val visto = propia?.let { mirar(context, it) }
            if (visto != null) {
                nombre = visto.first; peso = visto.second; uri = propia
            } else {
                val f = lugar?.let(Uri::parse)?.path?.let(::File)
                // Borrado desde otra app. En Android 10 no se puede mirar por la ruta, así que ahí se confía.
                if (Build.VERSION.SDK_INT != Build.VERSION_CODES.Q && f != null && !f.exists()) return null
                if (f != null) nombre = f.name
                uri = runCatching { android(context).getUriForDownloadedFile(id) }.getOrNull() ?: return null
            }
        }
        return Ficha(
            id, nombre.ifBlank { "archivo" }, tipoDe(nombre, c.texto(DownloadManager.COLUMN_MEDIA_TYPE)), peso, c.numero(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),
            estado, nota?.hora ?: c.numero(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP), c.texto(DownloadManager.COLUMN_URI).orEmpty(), nota?.pagina?.ifEmpty { null }, uri,
        )
    }

    /** Nombre y peso de lo que hay en esa dirección, o nada si ya no está. */
    private fun mirar(context: Context, uri: Uri): Pair<String, Long>? = runCatching {
        if (uri.scheme == "file") return@runCatching File(uri.path!!).takeIf { it.exists() }?.let { it.name to it.length() }
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0).orEmpty() to it.getLong(1) else null
        }
    }.getOrNull()

    // ── Lo que se hace con cada una ──────────────────────────────────────

    private fun paraOtraApp(context: Context, uri: Uri) =
        if (uri.scheme == "file") FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(uri.path!!)) else uri

    fun abrir(context: Context, f: Ficha): Intent? {
        val uri = paraOtraApp(context, f.uri ?: return null)
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, f.tipo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun compartir(context: Context, f: Ficha): Intent? {
        val uri = paraOtraApp(context, f.uri ?: return null)
        return Intent(Intent.ACTION_SEND).setType(f.tipo).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = android.content.ClipData.newRawUri(null, uri) }
    }

    /** Quita el archivo del celular, o detiene el que está bajando. */
    @Synchronized
    fun borrar(context: Context, f: Ficha) {
        if (f.uri != null && !esDeAndroid(f.uri)) runCatching {
            if (f.uri.scheme == "file") File(f.uri.path!!).delete() else context.contentResolver.delete(f.uri, null, null)
        }
        if (f.deAndroid) runCatching { android(context).remove(f.id) }
        guardar(context, notas(context).filter { if (f.deAndroid) it.dm != f.id else -it.hora != f.id })
    }

    private fun esDeAndroid(uri: Uri) = uri.authority == "downloads"

    @Synchronized
    fun renombrar(context: Context, f: Ficha, nombre: String): Boolean {
        val uri = f.uri ?: return false
        val limpio = nombre.replace(Regex("[/\\\\\\x00-\\x1f]"), "_").trim()
        if (limpio == f.nombre) return true
        // En Android 10 lo que bajó Android no se puede renombrar: se guarda otra vez con el nombre nuevo.
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && f.deAndroid) return guardarComo(context, f, uri, limpio)
        val nueva = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !esDeAndroid(uri) && uri.scheme == "content") {
                val r = context.contentResolver
                uri.takeIf { r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, limpio) }, null, null) > 0 }
            } else {
                val viejo = if (uri.scheme == "file") File(uri.path!!) else rutaDe(context, f.id) ?: return false
                val destino = File(viejo.parentFile, limpio)
                Uri.fromFile(destino).takeIf { !destino.exists() && viejo.renameTo(destino) }
            }
        }.getOrNull() ?: return false
        val notas = notas(context)
        val suya = notas.firstOrNull { if (f.deAndroid) it.dm == f.id else -it.hora == f.id }
        val cambiada = Nota(suya?.dm ?: f.id, nueva.toString(), limpio, f.tipo, f.url, f.pagina.orEmpty(), suya?.hora ?: f.hora)
        guardar(context, notas.filter { it !== suya } + cambiada)
        return true
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun guardarComo(context: Context, f: Ficha, uri: Uri, nombre: String): Boolean {
        val r = context.contentResolver
        val nueva = r.insert(
            MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, nombre)
                put(MediaStore.MediaColumns.MIME_TYPE, f.tipo)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            },
        ) ?: return false
        val suyas = listOfNotNull(uri, runCatching { android(context).getUriForDownloadedFile(f.id) }.getOrNull())
        val copiado = suyas.firstNotNullOfOrNull { de ->
            runCatching { r.openInputStream(de)!!.use { e -> r.openOutputStream(nueva, "wt")!!.use { a -> e.copyTo(a) } } }.getOrNull()
        } ?: -1L
        if (copiado < 0 || copiado < f.peso) { r.delete(nueva, null, null); return false }
        runCatching { android(context).remove(f.id) }
        guardar(context, notas(context).filter { it.dm != f.id } + Nota(-1, nueva.toString(), nombre, f.tipo, f.url, f.pagina.orEmpty(), f.hora))
        return true
    }

    private fun rutaDe(context: Context, id: Long): File? =
        android(context).query(DownloadManager.Query().setFilterById(id))?.use { c -> if (c.moveToFirst()) c.texto(DownloadManager.COLUMN_LOCAL_URI)?.let(Uri::parse)?.path?.let(::File) else null }

    /** En chiquito, si es una foto o un video. */
    fun foto(context: Context, f: Ficha): Bitmap? {
        val uri = f.uri ?: return null
        if (f.clase != Clase.Imagen && f.clase != Clase.Video) return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.authority == MediaStore.AUTHORITY) return@runCatching context.contentResolver.loadThumbnail(uri, Size(200, 200), null)
            if (f.clase == Clase.Video) return@runCatching null
            val m = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, m) }
            var salto = 1
            while (minOf(m.outWidth, m.outHeight) / (salto * 2) >= 150) salto *= 2
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = salto }) }
        }.getOrNull()
    }

    // ── Palabras ─────────────────────────────────────────────────────────

    fun tipoDe(nombre: String, tipo: String?): String {
        val deNombre = MimeTypeMap.getSingleton().getMimeTypeFromExtension(nombre.substringAfterLast('.', "").lowercase())
        // Muchos sitios mandan todo como «octet-stream»: el nombre dice más.
        return if (tipo.isNullOrBlank() || tipo == "application/octet-stream" || tipo.endsWith("/*")) deNombre ?: "application/octet-stream" else tipo
    }

    fun claseDe(nombre: String, tipo: String): Clase = when {
        tipo.startsWith("image/") -> Clase.Imagen
        tipo.startsWith("video/") -> Clase.Video
        tipo.startsWith("audio/") -> Clase.Musica
        tipo == "application/vnd.android.package-archive" || nombre.endsWith(".apk", true) -> Clase.App
        tipo.startsWith("text/") || DOCUMENTO.containsMatchIn(tipo) -> Clase.Documento
        else -> Clase.Otro
    }

    /** «2,1 MB», «840 kB»: un decimal solo cuando el número es corto o si se pide [fino]. */
    fun peso(bytes: Long, fino: Boolean = false): String {
        var n = bytes.coerceAtLeast(0).toDouble()
        var i = 0
        while (n >= 1000 && i < 4) { n /= 1000; i++ }
        val corto = i > 0 && (fino || n < 10)
        return "%.${if (corto) 1 else 0}f %s".format(Locale("es", "EC"), n, listOf("B", "kB", "MB", "GB", "TB")[i]).replace(",0 ", " ")
    }

    fun espacioTotal(): Long = runCatching { StatFs(Environment.getExternalStorageDirectory().path).totalBytes }.getOrDefault(0)

    private const val MEDIA = "mediaprovider_uri"
    private val DOCUMENTO = Regex("pdf|msword|officedocument|opendocument|epub|rtf|ms-(excel|powerpoint)|json|xml")
}
