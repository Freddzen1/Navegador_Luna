package info.plateaukao.einkbro.luna

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** Las imágenes de una página: traerlas, guardarlas en la galería y pasárselas a otra app. */
class Imagenes(private val context: Context, red: OkHttpClient) {
    private val red = red.newBuilder().callTimeout(40, TimeUnit.SECONDS).build()

    class Imagen(val datos: ByteArray, val tipo: String, val nombre: String)

    /** Se pide como la pide la página: con sus cookies y diciendo desde dónde. */
    suspend fun traer(url: String, pagina: String, navegador: String): Imagen? = withContext(Dispatchers.IO) {
        runCatching {
            if (url.startsWith("data:")) return@runCatching deDatos(url)
            if (!url.startsWith("http")) return@runCatching null
            val pedido = Request.Builder().url(url).header("User-Agent", navegador).header("Accept", "image/*")
            if (pagina.startsWith("https") || url.startsWith("http:")) pedido.header("Referer", pagina)
            CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }?.let { pedido.header("Cookie", it) }
            red.newCall(pedido.build()).execute().use { r ->
                val cuerpo = r.body ?: return@use null
                if (!r.isSuccessful || cuerpo.contentLength() > LIMITE) return@use null
                val fuente = cuerpo.source()
                if (fuente.request(LIMITE)) return@use null
                val tipo = cuerpo.contentType()?.let { "${it.type}/${it.subtype}" }?.takeIf { it.startsWith("image/") }
                val datos = fuente.buffer.readByteArray()
                Imagen(datos, tipo ?: medir(datos).outMimeType ?: return@use null, Uri.parse(url).lastPathSegment.orEmpty())
            }
        }.getOrNull()
    }

    private fun deDatos(url: String): Imagen? {
        val coma = url.indexOf(',')
        val cabeza = url.substring(5, coma.coerceAtLeast(5))
        val tipo = cabeza.substringBefore(';')
        if (coma < 0 || !tipo.startsWith("image/")) return null
        val resto = url.substring(coma + 1)
        return Imagen(if (";base64" in cabeza) Base64.decode(Uri.decode(resto), Base64.DEFAULT) else Uri.decode(resto).toByteArray(), tipo, "")
    }

    private fun medir(datos: ByteArray) =
        BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(datos, 0, datos.size, it) }

    /** En chiquito, para la hoja. Nulo si es un dibujo que Android no abre, como los SVG. */
    suspend fun miniatura(i: Imagen): Bitmap? = withContext(Dispatchers.Default) {
        val m = medir(i.datos)
        var salto = 1
        while (minOf(m.outWidth, m.outHeight) / (salto * 2) >= 220) salto *= 2
        BitmapFactory.decodeByteArray(i.datos, 0, i.datos.size, BitmapFactory.Options().apply { inSampleSize = salto })
    }

    private fun nombreDe(i: Imagen): String {
        val final = MimeTypeMap.getSingleton().getExtensionFromMimeType(i.tipo) ?: i.tipo.substringAfter('/').substringBefore('+')
        val base = i.nombre.substringBeforeLast('.').replace(Regex("[^\\p{L}\\p{N} _-]+"), "_").trim('_', ' ').take(60)
        return "${base.ifBlank { "imagen_${System.currentTimeMillis()}" }}.$final"
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    suspend fun guardar(i: Imagen): Boolean = withContext(Dispatchers.IO) {
        val r = context.contentResolver
        val ficha = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, nombreDe(i))
            put(MediaStore.Images.Media.MIME_TYPE, i.tipo)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Luna Web")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val sitio = runCatching { r.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ficha) }.getOrNull() ?: return@withContext false
        runCatching {
            r.openOutputStream(sitio)!!.use { it.write(i.datos) }
            r.update(sitio, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        }.onFailure { runCatching { r.delete(sitio, null, null) } }.isSuccess
    }

    /** Lo que hay que mandar para que otra app reciba la imagen. */
    suspend fun paraMandar(i: Imagen): Intent = withContext(Dispatchers.IO) {
        val carpeta = File(context.cacheDir, "mandar").apply { mkdirs() }
        carpeta.listFiles()?.forEach { it.delete() }
        val archivo = File(carpeta, nombreDe(i)).apply { writeBytes(i.datos) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", archivo)
        Intent(Intent.ACTION_SEND).setType(i.tipo).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri(null, uri) }
    }

    private companion object {
        const val LIMITE = 30L * 1024 * 1024
    }
}
