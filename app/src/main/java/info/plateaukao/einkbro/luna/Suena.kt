package info.plateaukao.einkbro.luna

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Rational
import android.view.View
import android.webkit.JavascriptInterface
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.luna.ui.sitioDe
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.unit.HelperUnit
import info.plateaukao.einkbro.view.EBWebView
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * El video o la música que suena en alguna pestaña: lo que se ve de él en las notificaciones y en la
 * pantalla bloqueada, su ventanita, y que siga sonando cuando el navegador ya no se ve.
 * Quien mira y obedece dentro de la página es assets/luna_suena.js.
 */
object Suena : KoinComponent {
    class Cosa(
        val suena: Boolean, val mudo: Boolean, val espera: Boolean, val esVideo: Boolean, val ancho: Int, val alto: Int,
        val dura: Long, val va: Long, val paso: Float, val titulo: String, val de: String, val foto: String, val siguiente: Boolean, val anterior: Boolean,
    )

    private val config: ConfigManager by inject()
    private val red: OkHttpClient by inject()
    private val contexto: Context by inject()
    private val scope = MainScope()
    private val reloj = Handler(Looper.getMainLooper())

    /** La pestaña de donde sale el sonido, y lo que se sabe de él. */
    var vista by mutableStateOf<EBWebView?>(null)
        private set
    var cosa by mutableStateOf<Cosa?>(null)
        private set

    private var quien = ""
    private var responde: (String) -> Unit = {}
    /** Dónde está el video, en partes de lo que se ve de la página. */
    private var caja: FloatArray? = null
    var portada: Bitmap? = null
        private set
    private var portadaDe = ""

    /** La pantalla completa que la página haya abierto, si hay una. */
    var completa: Marco? = null

    // ── La página cuenta y obedece ───────────────────────────────────────

    private val deCadaCuadro: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    private val guion by lazy { HelperUnit.loadAssetFile("luna_suena.js") }

    /** Antes de que la pestaña cargue nada. */
    fun enganchar(v: EBWebView) {
        if (deCadaCuadro) {
            WebViewCompat.addWebMessageListener(v, "lunaSuena", setOf("*")) { _, mensaje, _, esLaPagina, cuadro ->
                llega(v, mensaje.data, esLaPagina) { cuadro.postMessage(it) }
            }
            WebViewCompat.addDocumentStartJavaScript(v, guion, setOf("*"))
        } else v.addJavascriptInterface(Puente(v), "lunaSuena")
    }

    /** Los WebView viejos no saben lo de arriba: ahí se mira solo la página, no los cuadros que trae adentro. */
    private class Puente(private val v: EBWebView) {
        @JavascriptInterface
        fun dice(t: String) { reloj.post { llega(v, t, true) { v.evaluateJavascript("window.__lunaSuena&&(function(o){__lunaSuena.mandar(o.que,o.dato)})($it)", null) } } }
    }

    fun mirarPagina(v: EBWebView) { if (!deCadaCuadro) v.evaluateJavascript(guion, null) }

    /** Lo que dice la página puede ser cualquier cosa: solo se le cree lo que tiene forma de video o de música. */
    private fun llega(v: EBWebView, dato: String?, esLaPagina: Boolean, responder: (String) -> Unit) {
        if (v.isWebViewDestroyed || dato == null || dato.length > 20_000) return
        val j = runCatching { JSONObject(dato) }.getOrNull() ?: return
        j.optJSONArray("donde")?.let { if (esLaPagina && v === vista && it.partes() != null) { caja = it.partes(); acomodar() }; return }
        val suyo = v === vista && j.optString("quien") == quien
        if (j.optBoolean("nada")) { if (suyo) callar(); return }
        if (!suyo) {
            if (!j.optBoolean("suena") || j.optBoolean("mudo")) return
            vista?.takeIf { it !== v }?.let(::soltar)
            vista = v; quien = j.optString("quien"); caja = null; portada = null; portadaDe = ""
        }
        responde = responder
        j.optJSONArray("caja")?.partes()?.let { if (esLaPagina) caja = it }
        cosa = Cosa(
            j.optBoolean("suena"), j.optBoolean("mudo"), j.optBoolean("espera"), j.optBoolean("video"), j.optInt("ancho"), j.optInt("alto"),
            (j.numero("dura") * 1000).toLong(), (j.numero("va") * 1000).toLong(), j.numero("paso").toFloat().coerceIn(.1f, 16f),
            if (v.incognito) "Pestaña de incógnito" else j.optString("titulo").take(200).ifBlank { sitioDe(v.url.orEmpty()) }, if (v.incognito) "" else j.optString("de").take(120),
            j.optString("foto").takeIf { !v.incognito && it.startsWith("http") }.orEmpty(), j.optBoolean("sig"), j.optBoolean("ant"),
        )
        traerPortada()
        actualizar()
    }

    private fun JSONObject.numero(k: String) = optDouble(k, 0.0).let { if (it.isNaN() || it.isInfinite()) 0.0 else it.coerceIn(0.0, 1e7) }

    private fun JSONArray.partes(): FloatArray? = FloatArray(4) { optDouble(it, Double.NaN).toFloat() }.takeIf { p -> p.all { it.isFinite() } && p[2] > .01f && p[3] > .01f }

    private fun mandar(que: String, dato: Double = 0.0) {
        val v = vista ?: return
        if (v.isWebViewDestroyed) return callar()
        if (que == "play") { v.resumeTimers(); if (v.windowVisibility != View.VISIBLE) v.creerseVisible(true) }
        runCatching { responde(JSONObject().put("que", que).put("dato", dato).toString()) }
    }

    /** Una orden de los botones de la ventanita o de la notificación. */
    fun ordenar(que: String?) = when (que) {
        SEGUIR -> mandar("play")
        PAUSAR -> mandar("pause")
        ATRAS -> mandar("seekbackward")
        ADELANTE -> mandar("seekforward")
        QUITAR -> { mandar("pause"); callar() }
        else -> Unit
    }

    /** La pestaña empieza otra página, o se cierra. */
    fun paginaNueva(v: EBWebView) { if (v === vista) callar() }

    private fun callar() {
        val v = vista
        cosa = null; vista = null; quien = ""; responde = {}; caja = null; portada = null; portadaDe = ""
        reloj.removeCallbacks(cansarse)
        sesion?.isActive = false
        Sonando.yo?.terminar()
        v?.let(::soltar)
        (v?.context as? Activity)?.let(::ajustarVentanita)
    }

    /** Mientras sonaba creía que se la veía; si ya no se ve, que lo sepa y descanse. */
    private fun soltar(v: EBWebView) {
        val seVe = v.windowVisibility == View.VISIBLE
        if (v.isWebViewDestroyed || seVe && v.isShown) return
        v.creerseVisible(seVe)
        if (!seVe) v.pauseTimers()
    }

    // ── Al salir del navegador ───────────────────────────────────────────

    /** Cierto si esta pestaña tiene que creer que la siguen viendo. */
    fun sigue(v: EBWebView) = v === vista && cosa?.suena == true && config.browser.continueMedia

    val trabajando get() = cosa?.suena == true

    /** El navegador dejó de verse. Cierto si las páginas pueden descansar. */
    fun alEsconderse(a: Activity): Boolean {
        if (vista?.context !== a || cosa?.suena != true) return cosa?.suena != true
        if (config.browser.continueMedia) return false
        mandar("pause")
        return true
    }

    /** La cerró con su X: ya no quiere verlo ni oírlo. */
    fun cerroVentanita() = mandar("pause")

    // ── Los controles de Android ─────────────────────────────────────────

    private var sesion: MediaSession? = null

    val llaveDeSesion get() = laSesion().sessionToken

    private fun laSesion() = sesion ?: MediaSession(contexto, "LunaWeb").also {
        sesion = it
        it.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = mandar("play")
            override fun onPause() = mandar("pause")
            override fun onStop() = mandar("pause")
            override fun onSeekTo(a: Long) = mandar("seekto", a / 1000.0)
            override fun onSkipToNext() = mandar("nexttrack")
            override fun onSkipToPrevious() = mandar("previoustrack")
            override fun onRewind() = mandar("seekbackward")
            override fun onFastForward() = mandar("seekforward")
            override fun onCustomAction(que: String, x: Bundle?) { ordenar(que) }
        }, reloj)
        it.setSessionActivity(abrirNavegador())
    }

    fun abrirNavegador(): PendingIntent = PendingIntent.getActivity(
        contexto, 71, Intent(contexto, vista?.context?.javaClass ?: info.plateaukao.einkbro.activity.BrowserActivity::class.java)
            .setAction(Intent.ACTION_MAIN).putExtra(Cara.VER_LO_QUE_SUENA, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun boton(que: String): PendingIntent =
        PendingIntent.getBroadcast(contexto, que.hashCode(), Intent(contexto, Ordenes::class.java).setAction(que), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** «Páramo Vivo · youtube.com», debajo del título. */
    val abajo: String
        get() {
            val v = vista ?: return ""
            if (v.incognito) return "Luna Web"
            return listOf(cosa?.de.orEmpty(), sitioDe(v.url.orEmpty())).filter { it.isNotBlank() }.joinToString(" · ")
        }

    private fun actualizar() {
        val c = cosa ?: return
        val s = laSesion()
        var puede = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE
        if (c.dura > 0) puede = puede or PlaybackState.ACTION_SEEK_TO
        if (c.siguiente) puede = puede or PlaybackState.ACTION_SKIP_TO_NEXT
        if (c.anterior) puede = puede or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        s.setPlaybackState(
            PlaybackState.Builder().setActions(puede)
                .setState(
                    when { !c.suena -> PlaybackState.STATE_PAUSED; c.espera -> PlaybackState.STATE_BUFFERING; else -> PlaybackState.STATE_PLAYING },
                    c.va, if (c.suena && !c.espera) c.paso else 0f,
                )
                // En este orden: Android pone el primero a la izquierda.
                .addCustomAction(ATRAS, "Regresar 10 segundos", R.drawable.luna_atras10)
                .addCustomAction(ADELANTE, "Adelantar 10 segundos", R.drawable.luna_adelante10)
                .build(),
        )
        ficha()
        s.isActive = true
        servicio(c)
        acomodar()
    }

    private fun ficha() {
        val c = cosa ?: return
        val m = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, c.titulo).putString(MediaMetadata.METADATA_KEY_ARTIST, abajo)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, if (c.dura > 0) c.dura else -1)
        portada?.let { m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) }
        sesion?.setMetadata(m.build())
    }

    /** Sin este servicio, desde Android 17 el celular calla a la app en cuanto deja de verse. */
    private fun servicio(c: Cosa) {
        val s = Sonando.yo
        reloj.removeCallbacks(cansarse)
        when {
            !config.browser.continueMedia -> s?.terminar()
            c.suena -> if (s == null || !s.adelante()) runCatching { ContextCompat.startForegroundService(contexto, Intent(contexto, Sonando::class.java)) }
            // En pausa, los Android nuevos congelan lo que no está adelante y el botón de seguir no llegaría.
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> { s?.avisar(); reloj.postDelayed(cansarse, 10 * 60_000L) }
            else -> s?.atras()
        }
    }

    /** Diez minutos en pausa: si está en el navegador, el aviso ya se deja quitar; si no, se cierra todo. */
    private val cansarse = Runnable {
        if (cosa?.suena == true) return@Runnable
        if (vista?.windowVisibility == View.VISIBLE) Sonando.yo?.atras() else callar()
    }

    private fun traerPortada() {
        val u = cosa?.foto.orEmpty()
        if (u == portadaDe) return
        portadaDe = u
        if (u.isEmpty()) { portada = null; return }
        scope.launch {
            val b = withContext(Dispatchers.IO) { runCatching { bajar(u) }.getOrNull() }
            if (portadaDe != u) return@launch
            portada = b
            ficha(); Sonando.yo?.avisar()
        }
    }

    private fun bajar(u: String): Bitmap? {
        val b = red.newCall(Request.Builder().url(u).build()).execute().use { r -> if (r.isSuccessful) r.body?.byteStream()?.hasta(6_000_000) else null } ?: return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        val mitades = Integer.highestOneBit((maxOf(o.outWidth, o.outHeight) / 480).coerceAtLeast(1))
        return BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = mitades })
    }

    private fun InputStream.hasta(tope: Int): ByteArray? {
        val sale = ByteArrayOutputStream()
        val trozo = ByteArray(16_384)
        while (true) { val n = read(trozo); if (n < 0) return sale.toByteArray(); sale.write(trozo, 0, n); if (sale.size() > tope) return null }
    }

    // ── La ventanita ─────────────────────────────────────────────────────

    val hayVentanita by lazy { Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && contexto.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }

    /** Cuándo se abrió por última vez otra pantalla desde el navegador: eso no es irse. */
    var fueAOtra = 0L

    private fun cabe(a: Activity) = cosa?.let { it.suena && it.esVideo && it.ancho > 0 } == true && vista?.let { it.context === a && it.isForeground } == true

    /** Cierto si se pudo. */
    fun irAVentanita(a: Activity): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hayVentanita && cabe(a) &&
        runCatching { mandar("contar"); a.enterPictureInPictureMode(medidas(a, sola = false)) }.getOrDefault(false)

    /** Al irse con el botón de inicio. Desde Android 12 lo hace el sistema solo, con [ajustarVentanita]. */
    fun alIrse(a: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || !config.browser.enableVideoPip || SystemClock.elapsedRealtime() - fueAOtra < 1200) return
        irAVentanita(a)
    }

    fun cambioElAjuste() { if (cosa != null) actualizar() }

    fun ajustarVentanita(a: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hayVentanita && !a.isFinishing) runCatching { a.setPictureInPictureParams(medidas(a, sola = config.browser.enableVideoPip && cabe(a))) }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun medidas(a: Activity, sola: Boolean): PictureInPictureParams {
        val p = PictureInPictureParams.Builder()
        val c = cosa
        if (c != null && c.ancho > 0 && c.alto > 0) p.setAspectRatio(Rational(((c.ancho / c.alto.toFloat()).coerceIn(1 / 2.3f, 2.3f) * 1000).toInt(), 1000))
        val donde = completa ?: vista?.parent as? Marco
        val k = caja
        if (donde != null && k != null && !donde.chica) {
            val o = IntArray(2).also(donde::getLocationInWindow)
            val r = Rect(o[0] + (k[0] * donde.width).toInt(), o[1] + (k[1] * donde.height).toInt(), o[0] + ((k[0] + k[2]) * donde.width).toInt(), o[1] + ((k[1] + k[3]) * donde.height).toInt())
            if (r.intersect(o[0], o[1], o[0] + donde.width, o[1] + donde.height)) p.setSourceRectHint(r)
        }
        p.setActions(listOf(
            accion(ATRAS, "Regresar 10 segundos", R.drawable.luna_atras10),
            if (c?.suena == true) accion(PAUSAR, "Pausar", R.drawable.luna_pausa) else accion(SEGUIR, "Seguir", R.drawable.luna_seguir),
            accion(ADELANTE, "Adelantar 10 segundos", R.drawable.luna_adelante10),
        ))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) p.setAutoEnterEnabled(sola).setSeamlessResizeEnabled(true)
        return p.build()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun accion(que: String, dice: String, dibujo: Int) = RemoteAction(Icon.createWithResource(contexto, dibujo), dice, dice, boton(que))

    private fun acomodar() {
        val v = vista ?: return
        (v.context as? Activity)?.let(::ajustarVentanita)
        (completa ?: v.parent as? Marco)?.let { if (it.chica) it.acercar(caja) }
    }

    /** Ya está en la ventanita: la página dice otra vez dónde quedó su video. */
    fun entroEnVentanita() { mandar("contar"); acomodar() }

    fun cajaDe(marco: Marco): FloatArray? = caja.takeIf { marco === completa || vista?.parent === marco }

    const val SEGUIR = "luna.seguir"
    const val PAUSAR = "luna.pausar"
    const val ATRAS = "luna.atras"
    const val ADELANTE = "luna.adelante"
    const val QUITAR = "luna.quitar"
}

/** Los botones de la ventanita y de la notificación llegan aquí. Ninguna otra app puede llamarlo. */
class Ordenes : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { Suena.ordenar(i.action) }
}
