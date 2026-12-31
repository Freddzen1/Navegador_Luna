package info.plateaukao.einkbro.luna

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import info.plateaukao.einkbro.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cuando el navegador se cierra solo, deja escrito por qué en un archivo de Descargas, para poder
 * mandarlo. Lo escribe al abrirse otra vez, antes de cargar nada: así sale aunque se cierre siempre
 * al abrir. Lleva nombres del código y del celular; ni direcciones ni nada de lo que se leía.
 */
object Rastro {
    private const val NOTAS = "rastro"
    private const val K_VISTO = "visto"
    private const val K_NACIO = "nacio"
    private const val NOMBRE = "Luna Web se cerró.txt"
    /** Si no llegó a vivir esto, se cerró al abrir. */
    private const val AL_ABRIR = 25_000L
    /** Los de 4 GB dicen tener un poco menos. */
    private const val POCA_MEMORIA = 4_200_000_000L

    /** La vez pasada se cerró sola apenas la abriste. */
    private var vieneDeCaerse = false

    /** Un celular con poca memoria, o que acaba de no poder: solo se carga lo que hace falta. */
    var deAPoco = false
        private set

    private fun cierre(context: Context) = File(context.filesDir, "cierre.txt")

    fun empezar(context: Context) {
        runCatching { contar(context) }
        val memoria = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)?.run {
            getMemoryInfo(memoria)
            deAPoco = vieneDeCaerse || isLowRamDevice || memoria.totalMem < POCA_MEMORIA
        }
        val antes = Thread.getDefaultUncaughtExceptionHandler()
        val nacio = SystemClock.elapsedRealtime()
        Thread.setDefaultUncaughtExceptionHandler { hilo, fallo ->
            runCatching {
                cierre(context).writeText("${hilo.name}, a los ${(SystemClock.elapsedRealtime() - nacio) / 1000} segundos\n${sinNadaPrivado(fallo)}")
            }
            antes?.uncaughtException(hilo, fallo)
        }
    }

    private fun contar(context: Context) {
        val notas = context.getSharedPreferences(NOTAS, Context.MODE_PRIVATE)
        val visto = notas.getLong(K_VISTO, 0)
        val nacio = notas.getLong(K_NACIO, 0)
        val ahora = System.currentTimeMillis()
        val java = cierre(context).takeIf { it.exists() }?.readText()
        // La primera vez no mira para atrás: esos cierres son de una versión que ya no está.
        val otros = if (visto > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) segunAndroid(context, visto) else emptyList()
        notas.edit(commit = true) { putLong(K_VISTO, ahora); putLong(K_NACIO, ahora) }
        if (java == null && otros.isEmpty()) return

        val murio = otros.maxOfOrNull { it.first } ?: cierre(context).lastModified()
        vieneDeCaerse = nacio > 0 && murio - nacio in 0..AL_ABRIR
        guardar(context, buildString {
            append("Luna Web ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL} (${Build.HARDWARE}, ${Build.SUPPORTED_ABIS.firstOrNull()})\n")
            append("Página: ${motor()}\n")
            if (java != null) append("\nFallo del código, en $java\n")
            otros.forEach { append("\n").append(it.second).append("\n") }
        })
        cierre(context).delete()
    }

    private fun motor() = runCatching { android.webkit.WebView.getCurrentWebViewPackage()?.run { "$packageName $versionName" } }.getOrNull() ?: "no hay"

    // ── Lo que Android sabe ──────────────────────────────────────────────

    @RequiresApi(Build.VERSION_CODES.R)
    private fun segunAndroid(context: Context, desde: Long): List<Pair<Long, String>> {
        val am = context.getSystemService(ActivityManager::class.java) ?: return emptyList()
        return am.getHistoricalProcessExitReasons(null, 0, 8).filter { it.timestamp > desde && it.processName == context.packageName }.mapNotNull { x ->
            val que = when (x.reason) {
                ApplicationExitInfo.REASON_ANR -> "Dejó de contestar"
                ApplicationExitInfo.REASON_CRASH -> "Fallo del código"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "Fallo en el motor"
                ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "No pudo ni arrancar"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Android la cerró por gastar demasiado"
                // En segundo plano es lo normal: Android hace lugar.
                ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_SIGNALED ->
                    if (x.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) "Android la cerró, le faltaba memoria (${x.status})" else null
                else -> null
            } ?: return@mapNotNull null
            val donde = runCatching {
                when (x.reason) {
                    ApplicationExitInfo.REASON_ANR -> x.traceInputStream?.bufferedReader()?.useLines(::hiloPrincipal)
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) x.traceInputStream?.use { Lapida.leer(it.readBytes()) } else null
                    else -> null
                }
            }.getOrNull()
            val hora = SimpleDateFormat("d MMM, HH:mm:ss", Locale("es")).format(Date(x.timestamp))
            x.timestamp to "$que el $hora, con ${x.pss / 1024} MB (${x.rss / 1024} en total)${donde?.let { "\n$it" }.orEmpty()}"
        }
    }

    /** De todo lo que Android anota cuando una app no contesta, lo que hacía el hilo que dibuja. */
    private fun hiloPrincipal(renglones: Sequence<String>): String =
        renglones.dropWhile { !it.startsWith("\"main\"") }.takeWhile { it.isNotBlank() }
            .filter { it.startsWith("\"main\"") || it.trimStart().let { r -> r.startsWith("at ") || r.startsWith("native:") || r.startsWith("- ") } }
            .take(70).joinToString("\n")

    // ── Lo que se puede contar ───────────────────────────────────────────

    /** Los mensajes de un fallo pueden traer una dirección o un pedazo de la página: se tapan. */
    private fun sinNadaPrivado(fallo: Throwable): String {
        val mensajes = generateSequence(fallo) { it.cause }.take(6).mapNotNull { it.message }.toList()
        var texto = fallo.stackTraceToString()
        for (m in mensajes.sortedByDescending { it.length }) texto = texto.replace(m, tapar(m))
        return texto.take(12_000)
    }

    private fun tapar(m: String) = m
        .replace(Regex("""[a-zA-Z][\w+.-]*://\S+|\bdata:\S+|\bwww\.\S+"""), "«…»")
        .replace(Regex("""(["'«]).*?(["'»])""", RegexOption.DOT_MATCHES_ALL), "«…»")
        .replace(Regex("""\s+"""), " ").take(200)

    private fun guardar(context: Context, texto: String) {
        File(context.filesDir, "ultimo_cierre.txt").writeText(texto)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val r = context.contentResolver
        val todas = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        // Siempre el mismo archivo: solo hace falta el último.
        r.delete(todas, "${MediaStore.MediaColumns.DISPLAY_NAME} = ?", arrayOf(NOMBRE))
        val uri = r.insert(todas, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, NOMBRE)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }) ?: return
        r.openOutputStream(uri)?.use { it.write(texto.toByteArray()) }
    }
}

/**
 * El informe que Android guarda de un fallo del motor (tombstone.proto). Trae también memoria y
 * registros, que pueden llevar algo de la página: de ahí solo se sacan la señal y los pasos del hilo que falló.
 */
internal object Lapida {
    private class Campo(val numero: Int, val valor: Long, val datos: ByteArray?)

    private fun campos(b: ByteArray): List<Campo> {
        val salen = ArrayList<Campo>()
        var i = 0
        fun numero(): Long { var v = 0L; var s = 0; while (true) { val x = b[i++].toLong(); v = v or ((x and 0x7f) shl s); if (x >= 0) return v; s += 7 } }
        while (i < b.size) {
            val llave = numero()
            val n = (llave ushr 3).toInt()
            when ((llave and 7).toInt()) {
                0 -> salen += Campo(n, numero(), null)
                1 -> i += 8
                2 -> { val largo = numero().toInt(); salen += Campo(n, 0, b.copyOfRange(i, i + largo)); i += largo }
                5 -> i += 4
                else -> return salen
            }
        }
        return salen
    }

    private fun List<Campo>.texto(n: Int) = firstOrNull { it.numero == n }?.datos?.decodeToString().orEmpty()

    fun leer(b: ByteArray): String {
        val todo = campos(b)
        val cual = todo.firstOrNull { it.numero == 6 }?.valor ?: 0
        val senal = todo.firstOrNull { it.numero == 10 }?.datos?.let(::campos).orEmpty()
        val hilo = todo.filter { it.numero == 16 }.mapNotNull { it.datos?.let(::campos) }
            .firstOrNull { h -> h.firstOrNull { it.numero == 1 }?.valor == cual }?.firstOrNull { it.numero == 2 }?.datos?.let(::campos).orEmpty()
        val pasos = hilo.filter { it.numero == 4 }.take(40).mapNotNull { it.datos?.let(::campos) }
            .joinToString("\n") { p -> "  ${p.texto(6).substringAfterLast('/')} ${p.texto(4)}+${p.firstOrNull { it.numero == 5 }?.valor ?: 0} (${java.lang.Long.toHexString(p.firstOrNull { it.numero == 1 }?.valor ?: 0)})" }
        return "${senal.texto(2)} ${senal.texto(4)}, hilo ${hilo.texto(2)}\n$pasos"
    }
}
