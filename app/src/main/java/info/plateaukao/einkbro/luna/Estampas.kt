package info.plateaukao.einkbro.luna

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.util.Base64
import java.io.File
import kotlin.concurrent.thread

/**
 * Las dos imágenes de Luna para cuando una página no abre, y su carita para la barra. Vienen de su app y se
 * guardan aquí: así salen también sin internet y sin haber hablado antes con ella. Se piden una sola vez por cada versión de su app; mientras no estén, la página
 * de error lleva la galleta con la luna.
 */
object Estampas {
    const val SIN_INTERNET = "sin_internet"
    const val NO_ABRE = "no_abre"
    const val CARITA = "carita"

    private const val PEDIDAS = "estampas_de_luna"
    private const val PIDE = 5
    private var enCamino = false
    private val esperan = mutableListOf<(String) -> Unit>()

    private fun archivo(context: Context, cual: String) = File(context.filesDir, "luna_$cual.webp")

    /** Lista para ponerla dentro de una página, o null si no ha llegado. */
    fun enTexto(context: Context, cual: String): String? = runCatching {
        archivo(context, cual).takeIf { it.length() > 0 }?.let { "data:image/webp;base64," + Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }
    }.getOrNull()

    private fun version(context: Context) = runCatching { context.packageManager.getPackageInfo(PuenteConLuna.APP, 0).lastUpdateTime }.getOrNull()

    /** Ya se le pidieron a la app de Luna que está instalada, y no las trae: es de antes de los dibujos. */
    fun noLasTiene(context: Context) =
        version(context).let { it != null && it == context.getSharedPreferences(PEDIDAS, Context.MODE_PRIVATE).getLong(PEDIDAS, 0) } && !archivo(context, SIN_INTERNET).exists()

    /** Las pide si faltan o si la app de Luna es otra. [alLlegar] corre en el hilo principal con cada una. */
    fun traer(context: Context, alLlegar: (String) -> Unit = {}) {
        val app = context.applicationContext
        val version = version(app) ?: return
        val notas = app.getSharedPreferences(PEDIDAS, Context.MODE_PRIVATE)
        if (notas.getLong(PEDIDAS, 0) == version) return
        if (enCamino) { esperan += alLlegar; return }

        val principal = Handler(Looper.getMainLooper())
        val faltan = mutableSetOf(SIN_INTERNET, NO_ABRE, CARITA)
        var conexion: ServiceConnection? = null
        var conectada = false
        fun terminar(preguntada: Boolean) {
            val c = conexion ?: return
            conexion = null
            enCamino = false
            esperan.clear()
            // Una versión anterior de su app no conoce este recado y no contesta: se le vuelve a pedir cuando se actualice.
            if (preguntada) notas.edit().putLong(PEDIDAS, version).apply()
            runCatching { app.unbindService(c) }
        }
        val aca = Messenger(Handler(Looper.getMainLooper()) { m ->
            val cual = m.data.getString("cual")
            val datos = m.data.getByteArray("datos")
            if (cual in faltan && datos != null) thread {
                // Primero aparte: si algo se corta, no queda una a medias.
                val nueva = File(app.filesDir, "luna_$cual.nueva")
                val bien = runCatching { nueva.writeBytes(datos); nueva.renameTo(archivo(app, cual!!)) }.getOrDefault(false)
                principal.post {
                    if (bien) esperan.toList().forEach { it(cual!!) }
                    faltan -= cual!!
                    if (faltan.isEmpty()) terminar(true)
                }
            }
            true
        })
        val nueva = object : ServiceConnection {
            override fun onServiceConnected(nombre: ComponentName, binder: IBinder) {
                conectada = true
                val alla = Messenger(binder)
                for (cual in faltan.toList()) runCatching {
                    alla.send(Message.obtain(null, PIDE).apply { data = Bundle().apply { putString("cual", cual) }; replyTo = aca })
                }
            }

            override fun onServiceDisconnected(nombre: ComponentName) = terminar(false)
            override fun onNullBinding(nombre: ComponentName) = terminar(true)
        }
        val intent = Intent(PuenteConLuna.ACCION).setPackage(PuenteConLuna.APP)
        if (app.packageManager.resolveService(intent, 0) == null) return
        conexion = nueva
        enCamino = runCatching { app.bindService(intent, nueva, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        if (enCamino) {
            esperan += alLlegar
            principal.postDelayed({ terminar(conectada) }, 15_000)
        } else terminar(false)  // aunque no se haya podido, Android pide soltarla
    }
}
