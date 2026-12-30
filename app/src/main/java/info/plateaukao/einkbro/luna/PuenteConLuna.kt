package info.plateaukao.einkbro.luna

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.delay
import org.json.JSONArray
import java.io.File

/**
 * La conexión con la app de Luna, dentro del mismo celular. El modelo es el que
 * ella ya tiene cargado; aquí solo van y vienen las palabras. También manda su
 * carita y su saludo, para que ninguna imagen suya viva en este repo.
 */
class PuenteConLuna(private val context: Context) {

    enum class Estado { SinApp, AppVieja, Despertando, SinModelo, Dormida, Cargando, Lista }

    var estado by mutableStateOf(Estado.Despertando)
        private set
    var modelo by mutableStateOf("")
        private set

    /** Cuánto texto le cabe, en trozos de palabra (tokens). */
    var contexto = 4096
        private set
    var carita by mutableStateOf(imagen(CARITA))
        private set
    var saludo by mutableStateOf<ImageBitmap?>(null)
        private set

    private class Pregunta(val trozo: (String) -> Unit, val fin: (String) -> Unit, val fallo: (String) -> Unit)

    private val preguntas = HashMap<Int, Pregunta>()
    private var siguiente = 1
    private var alla: Messenger? = null
    private var atado = false

    private val aca = Messenger(Handler(Looper.getMainLooper()) { recibir(it); true })

    private val conexion = object : ServiceConnection {
        override fun onServiceConnected(nombre: ComponentName, binder: IBinder) {
            alla = Messenger(binder)
            hablamos = true
            mandar(HOLA)
        }

        override fun onServiceDisconnected(nombre: ComponentName) = seCerro()

        override fun onBindingDied(nombre: ComponentName) = seCerro()

        // Android también avisa por aquí cuando la app se cierra a media charla.
        override fun onNullBinding(nombre: ComponentName) {
            if (hablamos) return seCerro()
            desconectar()
            estado = Estado.AppVieja
        }
    }

    private var hablamos = false
    private var ultimoCierre = 0L

    /** Android cerró la app de Luna (su modelo es grande): se le avisa a quien esperaba y se la vuelve a llamar. */
    private fun seCerro() {
        if (!atado) return
        soltarPreguntas("Android me cerró a media respuesta. ¿Me lo preguntas otra vez?")
        desconectar()
        estado = Estado.Despertando
        val ahora = System.currentTimeMillis()
        if (ahora - ultimoCierre > 15_000) Handler(Looper.getMainLooper()).postDelayed({ if (!atado) conectar() }, 800)
        ultimoCierre = ahora
    }

    fun conectar() {
        if (saludo == null) saludo = imagen(SALUDO)
        if (atado) {
            if (alla != null) mandar(HOLA)
            return
        }
        estado = Estado.Despertando
        val intent = Intent(ACCION).setPackage(APP)
        val hay = context.packageManager.resolveService(intent, 0) != null
        atado = hay && runCatching {
            context.bindService(intent, conexion, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT)
        }.getOrDefault(false)
        if (!atado) estado = if (abrirApp() == null) Estado.SinApp else Estado.AppVieja
    }

    /** Si está su app y si sabe hablar con el navegador, sin despertarla. */
    fun mirar() {
        if (atado) return
        val hay = context.packageManager.resolveService(Intent(ACCION).setPackage(APP), 0) != null
        estado = if (hay) Estado.Despertando else if (abrirApp() == null) Estado.SinApp else Estado.AppVieja
    }

    /** Su carita también puede llegar antes de hablarle por primera vez. */
    fun releerCarita() { imagen(CARITA)?.let { carita = it } }

    /** Espera a que la app de Luna conteste; la primera vez tarda en abrirse. */
    suspend fun conectado(): Boolean {
        if (!atado) conectar()
        repeat(300) {
            if (alla != null) return true
            if (!atado) return false
            delay(100)
        }
        return false
    }

    fun desconectar() {
        if (atado) runCatching { context.unbindService(conexion) }
        atado = false
        alla = null
        soltarPreguntas("Se cortó la conexión con Luna")
    }

    /** Que vaya cargando el modelo mientras se piensa la pregunta. */
    fun calentar() = mandar(CARGAR)

    fun abrirApp(): Intent? = context.packageManager.getLaunchIntentForPackage(APP)

    fun preguntar(mensajes: JSONArray, trozo: (String) -> Unit, fin: (String) -> Unit, fallo: (String) -> Unit): Int {
        val id = siguiente++
        preguntas[id] = Pregunta(trozo, fin, fallo)
        val fue = mandar(PREGUNTA, Bundle().apply {
            putInt("id", id)
            putString("mensajes", mensajes.toString())
        })
        if (!fue) preguntas.remove(id)?.fallo?.invoke("Luna no está conectada")
        return id
    }

    fun parar(id: Int) {
        preguntas.remove(id)
        mandar(PARAR, Bundle().apply { putInt("id", id) })
    }

    private fun mandar(que: Int, datos: Bundle = Bundle.EMPTY): Boolean = runCatching {
        val m = alla ?: return false
        m.send(Message.obtain(null, que).apply { data = datos; replyTo = aca })
    }.isSuccess

    private fun recibir(m: Message) {
        val d = m.data
        val id = d.getInt("id")
        when (m.what) {
            ESTADO -> {
                modelo = d.getString("modelo").orEmpty()
                contexto = d.getInt("contexto").takeIf { it > 0 } ?: contexto
                estado = when (d.getString("estado")) {
                    "lista" -> Estado.Lista
                    "cargando" -> Estado.Cargando
                    "dormida" -> Estado.Dormida
                    else -> Estado.SinModelo
                }
            }
            IMAGEN -> {
                val datos = d.getByteArray("datos") ?: return
                val cual = if (d.getString("cual") == "saludo") SALUDO else CARITA
                runCatching { File(context.filesDir, cual).writeBytes(datos) }
                if (cual == SALUDO) saludo = imagen(SALUDO) else carita = imagen(CARITA)
            }
            TROZO -> preguntas[id]?.trozo?.invoke(d.getString("texto").orEmpty())
            FIN -> preguntas.remove(id)?.fin?.invoke(d.getString("texto").orEmpty())
            FALLO -> preguntas.remove(id)?.fallo?.invoke(d.getString("motivo").orEmpty())
        }
    }

    private fun soltarPreguntas(motivo: String) {
        val todas = preguntas.values.toList()
        preguntas.clear()
        todas.forEach { it.fallo(motivo) }
    }

    private fun imagen(cual: String): ImageBitmap? =
        runCatching { BitmapFactory.decodeFile(File(context.filesDir, cual).path)?.asImageBitmap() }.getOrNull()

    companion object {
        const val APP = "com.freddzen.luna"
        const val ACCION = "com.freddzen.luna.action.PUENTE"
        private const val CARITA = "luna_carita.webp"
        private const val SALUDO = "luna_saludo.webp"

        // De aquí para allá.
        private const val HOLA = 1
        private const val PREGUNTA = 2
        private const val PARAR = 3
        private const val CARGAR = 4

        // De allá para acá.
        private const val ESTADO = 101
        private const val IMAGEN = 102
        private const val TROZO = 103
        private const val FIN = 104
        private const val FALLO = 105
    }
}
