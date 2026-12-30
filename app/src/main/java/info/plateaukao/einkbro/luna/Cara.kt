package info.plateaukao.einkbro.luna

import androidx.compose.ui.geometry.Offset
import info.plateaukao.einkbro.viewmodel.TtsReadingState
import info.plateaukao.einkbro.preference.PaperSize
import info.plateaukao.einkbro.preference.NewTabBehavior
import androidx.documentfile.provider.DocumentFile
import androidx.compose.runtime.CompositionLocalProvider
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.draw.drawWithContent
import android.app.Activity
import android.app.role.RoleManager
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color as ColorAndroid
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import info.plateaukao.einkbro.BuildConfig
import info.plateaukao.einkbro.activity.BrowserActivity
import info.plateaukao.einkbro.activity.SettingRoute
import info.plateaukao.einkbro.browser.BrowserAction
import info.plateaukao.einkbro.browser.WebViewSslHandler
import info.plateaukao.einkbro.database.Bookmark
import info.plateaukao.einkbro.database.BookmarkManager
import info.plateaukao.einkbro.database.RecordRepository
import info.plateaukao.einkbro.database.SiteRuleKey
import info.plateaukao.einkbro.luna.ui.*
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.preference.DarkMode
import info.plateaukao.einkbro.search.SearchEngine
import info.plateaukao.einkbro.search.suggestion.SearchSuggestionViewModel
import info.plateaukao.einkbro.unit.BrowserUnit
import info.plateaukao.einkbro.unit.DownloadHelper
import info.plateaukao.einkbro.unit.IntentUnit
import info.plateaukao.einkbro.unit.ShareUtil
import info.plateaukao.einkbro.unit.UrlHelper
import info.plateaukao.einkbro.unit.ViewUnit
import info.plateaukao.einkbro.util.Constants
import info.plateaukao.einkbro.view.Album
import info.plateaukao.einkbro.view.EBWebView
import info.plateaukao.einkbro.viewmodel.AlbumViewModel
import io.github.edsuns.adfilter.AdFilter
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * La cara de Luna Web: una sola capa de Compose encima de la página. Dibuja el
 * inicio, el buscador, la barra flotante, las pestañas, las listas, el menú y
 * el panel de Luna; lo demás del navegador sigue siendo el motor de EinkBro.
 * Donde no hay nada dibujado, los toques pasan derecho a la página.
 */
class Cara(private val activity: BrowserActivity, private val albumes: AlbumViewModel) : KoinComponent {
    private val config: ConfigManager by inject()
    private val sp: SharedPreferences by inject()
    private val marcadores: BookmarkManager by inject()
    private val historial: RecordRepository by inject()
    private val sugeridor: SearchSuggestionViewModel by inject()

    private val estado = activity.browserState
    private val scope = activity.lifecycleScope
    private val red: okhttp3.OkHttpClient by inject()
    private val recuerdos = Recuerdos(activity.applicationContext, sp, red)
    private val logos = Logos(activity.applicationContext, red)
    private val imagenes = Imagenes(activity.applicationContext, red)
    private val enlaces = Enlaces(activity, red)
    private val buscador = Buscador(activity, config.browser, sugeridor, marcadores)
    private val puente = PuenteConLuna(activity.applicationContext)

    // ── Lo que se ve ─────────────────────────────────────────────────────

    private enum class Pantalla { Buscar, Pestanas, Guardado, Historial, Descargas, Ajustes, System }

    private sealed interface Abierta {
        data object Menu : Abierta
        data class DeAcceso(val indice: Int?, val nombre: String, val url: String) : Abierta
        data class DeImagen(val url: String, val enlace: String?) : Abierta
        data class DeEnlace(val url: String, val elegirTexto: (() -> Unit)?) : Abierta
        data class VistaPrevia(val url: String, val titulo: String) : Abierta
        data class PorBajar(val datos: DatosPorBajar, val seguir: (String) -> Unit) : Abierta
        data class DeArchivo(val d: Descarga) : Abierta
        data class DeNombre(val d: Descarga) : Abierta
        data object DeDescargas : Abierta
        data object Pdf : Abierta
        data class Pregunta(val que: String, val detalle: String, val si: String, val hacer: () -> Unit) : Abierta
        /** Las que hace un sitio. Se contestan siempre: cerrarla de cualquier modo es no contestar. */
        class DePermiso(val v: EBWebView, val que: Prestado, val sitio: String, responder: (Preguntas.Respuesta?) -> Unit) : DelSitio<Preguntas.Respuesta?>(null, responder)
        class DeSalida(val app: String?, val sitio: String, responder: (Boolean) -> Unit) : DelSitio<Boolean>(false, responder)
        class DeClave(val sitio: String, responder: (Pair<String, String>?) -> Unit) : DelSitio<Pair<String, String>?>(null, responder)
    }

    private sealed class DelSitio<T>(private val sinRespuesta: T, private var responder: ((T) -> Unit)?) : Abierta {
        private val desde = SystemClock.elapsedRealtime()

        /** Falso si la hoja recién sale: ese toque era para la página, que pudo pedirlo justo ahí. */
        fun contestar(r: T): Boolean {
            if (SystemClock.elapsedRealtime() - desde < 450) return false
            responder?.invoke(r)
            responder = null
            return true
        }

        fun seCerro() { responder?.invoke(sinRespuesta); responder = null }
    }

    private var pantalla by mutableStateOf<Pantalla?>(null)
    private var hoja by mutableStateOf<Abierta?>(null)
    private var imagen by mutableStateOf(DatosDeImagen(null, "", ""))
    private var traida: Deferred<Imagenes.Imagen?>? = null
    private var lensDesde = 0L
    private var enlace by mutableStateOf(DatosDeEnlace("", ""))
    private var destino: Deferred<String>? = null
    private val arrastre = Arrastre()
    /** Dónde está el dedo, mientras toque la pantalla. */
    private var dedo: Offset? = null
    /** Dónde estaba al salir el menú del enlace: de ahí se cuenta si lo está arrastrando. */
    private var apretoEn: Offset? = null
    private var pdfs by mutableStateOf(emptyList<PdfHecho>())
    private var fotoDelPdf: ImageBitmap? = null

    /** La página tal como se veía al abrir las pestañas, para que se encoja hasta su tarjeta. */
    private var vuelo: ImageBitmap? = null
    /** Dónde quedó el buscador del inicio: de ahí sale el de la búsqueda. */
    private var cajon: Rect? = null
    private var panel by mutableStateOf<Platica?>(null)
    private var panelGrande by mutableStateOf(false)
    private var barraVisible by mutableStateOf(true)
    private var encontrar by mutableStateOf<String?>(null)
    private var cual by mutableIntStateOf(0)
    private var cuantos by mutableIntStateOf(0)
    private var aviso by mutableStateOf<Aviso?>(null)

    private var leyendo by mutableStateOf(false)

    private class Aviso(val texto: String, val boton: String?, val ancho: Boolean = false, val hacer: () -> Unit)

    private var vista by mutableStateOf<EBWebView?>(null)
    private var url by mutableStateOf("")
    private var titulo by mutableStateOf("")
    private var carga by mutableStateOf<Float?>(null)
    private var colorDePagina by mutableStateOf(ColorAndroid.WHITE)
    private var conPie by mutableStateOf(false)
    private var ultimaMirada = 0L
    private var vestida = ""
    private var version by mutableIntStateOf(0)

    private val enInicio by derivedStateOf { esInicio(url) }

    private var inicio by mutableStateOf(DatosDeInicio(Fase(System.currentTimeMillis())))
    private var texto by mutableStateOf(TextFieldValue(""))
    private var sugerencias by mutableStateOf(emptyList<Sugerencia>())
    private var ladoDeGuardado by mutableIntStateOf(0)
    private var paginas by mutableStateOf(emptyList<Pagina>())
    private var favoritos by mutableStateOf(emptyList<Pagina>())
    private var esFavorita by mutableStateOf(false)
    private var dictado by mutableStateOf("")

    private var descargas by mutableStateOf(DatosDeDescargas(emptyList(), "", ""))
    private var fichas = emptyMap<Long, Bajadas.Ficha>()
    private val fotos = HashMap<String, ImageBitmap?>()
    private var vigia: Job? = null
    private var preguntarAntes by mutableStateOf(sp.getBoolean(K_PREGUNTAR, true))
    var soloConWifi by mutableStateOf(sp.getBoolean(K_SOLO_WIFI, false))
        private set

    private val platicas = mutableStateMapOf<Int, Platica>()
    private val suelta = Platica(puente, scope)

    private var descanso: Job? = null
    private val capa = ComposeView(activity)

    fun poner() {
        Paleta.leer(sp)
        SystemDeLuna.leer(sp)
        activity.findViewById<ViewGroup>(android.R.id.content).addView(
            capa, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        capa.setContent { version; TemaDeLuna(puente.carita, logos.listos[elegido()]) { Todo() } }
        scope.launch { logos.traer(elegido()) }
        bordes()
        refrescar()
        if (estado.isWebViewInitialized) activity.engancharDeslizar()
        cargarInicio()
        scope.launch { activity.ttsViewModel.readingState.collect { leyendo = it != TtsReadingState.IDLE } }
        scope.launch { delay(3_000); Incognito.barrer() }
    }

    fun bordes() = activity.hastaLosBordes()

    /** La página empieza debajo de la hora; esa franja toma su color. */
    fun acomodar(insets: WindowInsetsCompat?) {
        val raiz = estado.binding.root
        if (enVentanita) { raiz.setBackgroundColor(ColorAndroid.BLACK); raiz.setPadding(0, 0, 0, 0); return }
        val i = insets ?: raiz.rootWindowInsets?.let { WindowInsetsCompat.toWindowInsetsCompat(it, raiz) } ?: return
        val arriba = i.getInsets(WindowInsetsCompat.Type.statusBars()).top
        val teclado = if (activity.currentFocus is EBWebView) i.getInsets(WindowInsetsCompat.Type.ime()).bottom else 0
        val barra = if (conPie && !enInicio) i.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom + activity.resources.displayMetrics.density.times(88).toInt() else 0
        val abajo = maxOf(botones(i), teclado, barra)
        raiz.setBackgroundColor(colorDePagina)
        if (raiz.paddingTop != arriba || raiz.paddingBottom != abajo) raiz.setPadding(0, arriba, 0, abajo)
    }

    /** Lo que ocupan los tres botones de Android, si los hay. El 10, al volver de la ventanita, a veces dice que ya no están. */
    private fun botones(i: WindowInsetsCompat): Int {
        val alto = i.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom
        val conGestos = Build.VERSION.SDK_INT != Build.VERSION_CODES.Q || Settings.Secure.getInt(activity.contentResolver, "navigation_mode", 0) == 2
        return if (alto > 0 || conGestos) alto else i.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
    }

    // ── La ventanita ─────────────────────────────────────────────────────

    private var enVentanita = false

    /** En la ventanita solo cabe el video. */
    fun enVentanita(si: Boolean) {
        enVentanita = si
        if (si) { hoja = null; esconderTeclado() }
        verCapa()
        acomodar(null)
    }

    /** Encima de un video no va nada. */
    fun verCapa() { capa.visibility = if (enVentanita || Suena.completa != null) View.GONE else View.VISIBLE }

    private fun irAVentanita() {
        if (!Suena.irAVentanita(activity)) decir("Android tiene apagada la ventanita", "Prender") {
            lanzar(Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS", Uri.fromParts("package", activity.packageName, null)))
        }
    }

    /** Desde los controles del celular: la pestaña que suena. */
    fun verLoQueSuena() {
        val suya = Suena.vista?.album ?: return
        despejar()
        if (suya !== vista?.album) mostrarPestana(suya.id)
    }

    // ── Lo que preguntan los sitios ──────────────────────────────────────

    /** Desde un video en pantalla completa hay que salir de él para que la pregunta se vea. */
    private fun sePuedePreguntar(): Boolean {
        if (pantalla != null || enVentanita || hoja is DelSitio<*>) return false
        if (Suena.completa != null) activity.onHideCustomView()
        return true
    }

    /** Falso si ahora no se le puede preguntar. */
    fun pedirPermiso(v: EBWebView, que: Prestado, sitio: String, responder: (Preguntas.Respuesta?) -> Unit): Boolean {
        if (v !== estado.ebWebView || !sePuedePreguntar()) return false
        esconderTeclado()
        hoja = Abierta.DePermiso(v, que, sitio, responder)
        return true
    }

    /** La página que lo pedía ya no está. */
    fun olvidarPermiso(v: EBWebView) { if ((hoja as? Abierta.DePermiso)?.v === v) hoja = null }

    fun preguntarSalida(app: String?, sitio: String, responder: (Boolean) -> Unit) {
        if (!sePuedePreguntar()) return
        esconderTeclado()
        hoja = Abierta.DeSalida(app, sitio, responder)
    }

    fun pedirClave(sitio: String, responder: (Pair<String, String>?) -> Unit): Boolean {
        if (!sePuedePreguntar()) return false
        hoja = Abierta.DeClave(sitio, responder)
        return true
    }

    fun detuveVentana(abrir: () -> Unit) {
        if (aviso?.ancho == true || pantalla != null) return
        val este = Aviso("Detuve una ventana que se abrió sola", "Abrir", true, abrir)
        aviso = este
        scope.launch { delay(7000); if (aviso === este) aviso = null }
    }

    fun avisar(que: String, boton: String? = null, hacer: () -> Unit = {}) = decir(que, boton, hacer)

    // ── Avisos del navegador ─────────────────────────────────────────────

    /** Vuelve a leer qué pestaña y qué página hay delante. */
    fun refrescar() {
        if (!estado.isWebViewInitialized) return
        val v = estado.ebWebView
        val cambio = v !== vista
        if (cambio) {
            vista = v
            cerrarEncontrar()
            activity.engancharDeslizar()
        }
        val nueva = v.errorPageUrl ?: v.currentPageUrl ?: v.url ?: v.initAlbumUrl
        if (nueva != url || cambio) {
            val eraInicio = enInicio
            url = nueva
            barraVisible = true
            conPie = false
            acomodar(null)
            val p = platicas[v.album.id]
            if (!cambio) p?.soltarMarcas()
            if (panel != null && panel !== suelta && panel?.aparte == null) panel = p
            if (enInicio && !eraInicio) cargarInicio()
            if (enInicio) colorDePagina = Paleta.colores(activity, config.isAppDarkMode(activity)).fondo.toArgb()
            if (cambio && !enInicio) { leerColor(v); mirarPie() }
            scope.launch { esFavorita = marcadores.findBy(nueva).isNotEmpty() }
        }
        titulo = v.albumTitle.takeIf { it != EBWebView.LOADING_TITLE }.orEmpty()
        version++
    }

    fun progreso(p: Int) {
        refrescar()
        carga = if (p >= 100 || enInicio) null else p / 100f
        if (p >= 100) vista?.let(::terminoDeCargar)
        // Con anuncios de por medio, una página puede tardar mucho en llegar al 100.
        else if (p >= 40 && vestida != url && !enInicio) { vestida = url; vista?.let(::leerColor); mirarPie() }
    }

    private fun leerColor(v: EBWebView) {
        v.evaluateJavascript(COLOR) { r ->
            val n = Regex("""[\d.]+""").findAll(r.orEmpty()).mapNotNull { it.value.toFloatOrNull()?.toInt() }.toList()
            if (n.size >= 3 && v === vista && !enInicio) {
                colorDePagina = ColorAndroid.rgb(n[0], n[1], n[2])
                acomodar(null)
            }
        }
    }

    private fun terminoDeCargar(v: EBWebView) {
        if (enInicio) return
        vestida = url
        leerColor(v)
        val u = url
        v.postDelayed({ if (v === vista && u == url && pantalla == null) fotografiar(v) }, 900)
        // Los avisos de cookies suelen salir un rato después de cargar.
        for (t in longArrayOf(0, 1200, 3500, 7000)) v.postDelayed({ if (v === vista && u == url) mirarPie() }, t)
    }

    /** Si la página tiene botones pegados abajo, la barra se pone debajo de ellos en vez de taparlos. */
    private fun mirarPie() {
        val v = vista ?: return
        if (enInicio || panel != null || v.isWebViewDestroyed) return
        ultimaMirada = System.currentTimeMillis()
        // Con la barra debajo la página es más bajita: sin esa holgura estaría cambiando de idea.
        v.evaluateJavascript(PIE.replace("HOLGURA", if (conPie) "100" else "8")) { r ->
            val hay = r == "true"
            if (v !== vista || enInicio || hay == conPie) return@evaluateJavascript
            conPie = hay
            if (hay) barraVisible = true
            acomodar(null)
        }
    }

    fun alDeslizar(ahora: Int, antes: Int) {
        val d = ahora - antes
        if (encontrar != null) return
        if (abs(d) > 6 && System.currentTimeMillis() - ultimaMirada > 1500) mirarPie()
        if (d > 6 && ahora > 60 && !conPie) barraVisible = false else if (d < -10 || ahora <= 0) barraVisible = true
    }

    fun mostrarBarra() { barraVisible = true }
    fun alternarBarra() { barraVisible = !barraVisible }

    fun alVolverALaApp() {
        descanso?.cancel()
        bordes()
        // Hay celulares donde la app de Google abre Lens y lo cierra al instante: ahí sirve el de la web.
        if (SystemClock.elapsedRealtime() - lensDesde < 2500) lensEnLaWeb()
        lensDesde = 0
        // Puede venir de «Todos los ajustes» con otro buscador o con otros colores.
        version++
        scope.launch { logos.traer(elegido()) }
        if (enInicio) cargarInicio()
        if (panel != null) puente.conectar() else Estampas.traer(activity) { if (it == Estampas.CARITA) puente.releerCarita() }
    }

    fun alSalir() {
        vista?.let(::recordar)
        // Si no vuelves en un rato, la app de Luna queda libre para que Android la cierre.
        descanso = scope.launch {
            do delay(120_000) while (panel?.ocupada == true)
            puente.desconectar()
        }
    }

    fun alCerrar() {
        puente.desconectar()
        voz?.shutdown()
    }

    /** Antes de pasar a otra pestaña: su foto y por dónde iba. */
    fun antesDeCambiar(v: EBWebView) {
        if (v !== vista || v.isWebViewDestroyed) return
        fotografiar(v)
        recordar(v)
    }

    /** Atrás cierra lo de encima, de a uno. Falso si ya no hay nada encima. */
    fun atras(): Boolean {
        when {
            hoja != null -> hoja = null
            panel != null -> cerrarPanel()
            encontrar != null -> cerrarEncontrar()
            pantalla == Pantalla.System -> cerrarSystem()
            pantalla != null -> cerrarPantalla()
            else -> return false
        }
        return true
    }

    /** Llega un enlace de otra app: se quita todo lo de encima para que se vea la página. */
    fun despejar() { while (atras()) Unit }

    // ── Ir a cada lugar ──────────────────────────────────────────────────

    fun verMenu() { esconderTeclado(); hoja = Abierta.Menu }

    fun buscar(con: String? = null) {
        val de = con ?: if (enInicio) "" else UrlHelper.getQueryFromSearchUrl(url) ?: url
        texto = TextFieldValue(de, TextRange(0, de.length))
        sugerencias = emptyList()
        pantalla = Pantalla.Buscar
        scope.launch { runCatching { buscador.empezar() }; sugerir(if (con == null) "" else de) }
    }

    fun verPestanas() {
        val v = vista
        val grande = if (v == null || enInicio || v.isWebViewDestroyed) null else recuerdos.capturar(v, 720)
        if (v != null && grande != null) guardarFoto(v, recuerdos.achicar(grande))
        vuelo = grande?.takeIf { pantalla == null }?.asImageBitmap()
        esconderTeclado()
        pantalla = Pantalla.Pestanas
    }

    fun verGuardado(lado: Int = ladoDeGuardado) {
        ladoDeGuardado = lado
        pantalla = Pantalla.Guardado
        cargarListas()
    }

    fun verHistorial() {
        pantalla = Pantalla.Historial
        cargarListas()
    }

    fun buscarEnPagina() { encontrar = ""; cuantos = 0; barraVisible = true }

    private fun cerrarPantalla() {
        esconderTeclado()
        pantalla = null
    }

    private fun esconderTeclado() {
        capa.clearFocus()
        ViewUnit.hideKeyboard(activity)
    }

    private fun ir(lugar: Lugar) = when (lugar) {
        Lugar.Inicio -> { cerrarPantalla(); if (!enInicio) irAlInicio() else Unit }
        Lugar.Pestanas -> verPestanas()
        Lugar.Guardado -> verGuardado()
        Lugar.Historial -> verHistorial()
    }

    private fun irAlInicio() {
        vista?.let(::antesDeCambiar)
        activity.tabManager.updateAlbum(Constants.START_PAGE_URL)
        refrescar()
    }

    private fun abrir(que: String) {
        cerrarPantalla()
        cerrarPanel()
        if (que.isBlank()) return
        activity.tabManager.updateAlbum(que.trim())
        refrescar()
    }

    fun nuevaPestana(incognito: Boolean = false) {
        cerrarPantalla()
        val con = config.tab.newTabBehavior
        val suya = config.favoriteUrl.takeIf { con == NewTabBehavior.SHOW_HOME && it.startsWith("http") }
        activity.tabManager.addAlbum("", suya ?: Constants.START_PAGE_URL, incognito = incognito)
        refrescar()
        if (con == NewTabBehavior.START_INPUT) buscar()
        if (con == NewTabBehavior.SHOW_RECENT_BOOKMARKS) verGuardado(1)
    }

    private fun decir(que: String, boton: String? = null, hacer: () -> Unit = {}) {
        val este = Aviso(que, boton, hacer = hacer)
        aviso = este
        scope.launch { delay(if (boton == null) 2600 else 6000); if (aviso === este) aviso = null }
    }

    private fun lanzar(i: Intent) = runCatching { activity.startActivity(i) }
        .onFailure { decir("No hay una app para eso") }

    // ── Google Lens y las imágenes ───────────────────────────────────────

    /** La cámara de Lens, en la app de Google. */
    private fun abrirLens() {
        esconderTeclado()
        // La primera es la que usa la cámara de google.com; la otra, la de las versiones viejas de su app.
        val abrio = listOf("googleapp://lens?lens_data=KAw", "google://lens").any { runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).setPackage(GOOGLE)) }.isSuccess }
        if (abrio) lensDesde = SystemClock.elapsedRealtime() else lensEnLaWeb()
    }

    private fun lensEnLaWeb() {
        abrir("https://www.google.com/")
        decir("Toca la cámara para buscar con una imagen")
    }

    /**
     * Al dejar apretada una imagen de la página, en [x] e [y] (de 0 a 1, dentro de la página).
     * Un iconito de un enlace, como los que Google pone junto a cada título, es el enlace.
     */
    fun verImagen(url: String, enlace: String?, x: Float, y: Float) {
        val v = vista ?: return
        v.evaluateJavascript(ENLACE_DEL_ICONITO.replace("DATOS", "${JSONObject.quote(url)}, $x, $y")) { r ->
            if (v !== vista) return@evaluateJavascript
            val chico = runCatching { JSONTokener(r).nextValue() as? String }.getOrNull()
            val suyo = enlace ?: chico
            if (chico != null && !suyo.isNullOrBlank()) verEnlace(suyo) else verImagenGrande(v, url, enlace)
        }
    }

    private fun verImagenGrande(v: EBWebView, url: String, enlace: String?) {
        val pagina = this.url
        val rodeo = enlace != null && enlaces.directo(enlace) == null && enlaces.esRodeo(enlace)
        imagen = DatosDeImagen(null, titulo.ifBlank { "Imagen" }, sitioDe(pagina), enlace?.let { if (rodeo) "Viendo a dónde lleva…" else enCorto(enlaces.directo(it) ?: it) })
        val esta = Abierta.DeImagen(url, enlace)
        hoja = esta
        v.evaluateJavascript(QUE_ES.replace("DIRECCION", JSONObject.quote(url))) { r ->
            val dice = runCatching { JSONTokener(r).nextValue() as? String }.getOrNull()
            if (hoja === esta && !dice.isNullOrBlank()) imagen = imagen.copy(titulo = dice)
        }
        if (rodeo) scope.launch { val u = enlaces.averiguar(enlace.orEmpty()); if (hoja === esta) imagen = imagen.copy(enlace = u?.let(::enCorto) ?: "google.com") }
        val navegador = v.settings.userAgentString.orEmpty()
        traida = scope.async { imagenes.traer(url, pagina, navegador, v.incognito) }.also { t ->
            scope.launch {
                val foto = t.await()?.let { imagenes.miniatura(it) } ?: return@launch
                if (hoja === esta) imagen = imagen.copy(foto = foto.asImageBitmap())
            }
        }
    }

    private fun pedirDeImagen(h: Abierta.DeImagen, que: DeImagen) {
        hoja = null
        when (que) {
            DeImagen.Lens -> scope.launch {
                decir("Mandando la imagen a Lens")
                val respuesta = traida?.await()?.let { imagenes.lens(it, vista?.settings?.userAgentString.orEmpty()) }
                // Si no la recibió, que la busque Google por su dirección.
                    ?: h.url.takeIf { it.startsWith("http") }?.let { "https://lens.google.com/uploadbyurl?url=${Uri.encode(it)}" }
                aviso = null
                if (respuesta == null) decir("No pude mandar esa imagen a Lens") else otraPestana(respuesta)
            }
            DeImagen.Guardar -> if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) DownloadHelper.download(activity, h.url, "", "image/*", vista)
            else conLaImagen { if (imagenes.guardar(it, h.url, paginaDeDescarga())) decir("Guardada en tu galería", "Ver", ::verDescargas) else decir("No pude guardarla") }
            DeImagen.Compartir -> conLaImagen { lanzar(Intent.createChooser(imagenes.paraMandar(it), "Compartir imagen")) }
            DeImagen.Abrir -> otraPestana(h.url)
            DeImagen.Copiar -> ShareUtil.copyToClipboard(activity, h.url)
            DeImagen.AbrirEnlace -> h.enlace?.let(::otraPestana)
            DeImagen.MasDelEnlace -> h.enlace?.let { verEnlace(it) }
        }
    }

    private fun conLaImagen(hacer: suspend (Imagenes.Imagen) -> Unit) = scope.launch {
        val i = traida?.await()
        if (i == null) decir("No pude traer esa imagen") else hacer(i)
    }

    private fun otraPestana(direccion: String) {
        activity.tabManager.addAlbum("", direccion, incognito = vista?.incognito == true)
        refrescar()
    }

    // ── Los enlaces ──────────────────────────────────────────────────────

    /** Todo toque pasa por aquí antes de llegar a la página. Cierto si se lo queda el menú del enlace. */
    fun toque(ev: MotionEvent): Boolean {
        val aqui = Offset(ev.x, ev.y)
        val sigue = ev.actionMasked != MotionEvent.ACTION_UP && ev.actionMasked != MotionEvent.ACTION_CANCEL
        dedo = aqui.takeIf { sigue }
        val desde = apretoEn ?: return false
        if (ev.actionMasked == MotionEvent.ACTION_DOWN || hoja !is Abierta.DeEnlace) { apretoEn = null; arrastre.punto = null; return false }
        // Un temblor no es arrastrar: mientras no se aleje, soltarlo solo deja el menú abierto.
        if (arrastre.punto == null && (aqui - desde).getDistance() < 32 * activity.resources.displayMetrics.density) return false
        if (sigue) arrastre.punto = aqui
        else {
            apretoEn = null
            if (ev.actionMasked == MotionEvent.ACTION_UP) arrastre.soltar() else arrastre.punto = null
        }
        return true
    }

    /** Al dejar apretado un enlace de la página. */
    fun verEnlace(url: String, elegirTexto: (() -> Unit)? = null) {
        val v = vista ?: return
        esconderTeclado()
        val adentro = enlaces.directo(url)
        val rodeo = adentro == null && enlaces.esRodeo(url)
        val deEntrada = adentro ?: url
        val esPagina = deEntrada.startsWith("http")
        enlace = DatosDeEnlace(
            if (rodeo) "Enlace" else sitioDe(deEntrada).ifBlank { deEntrada }, if (rodeo) "Viendo a dónde lleva…" else enCorto(deEntrada),
            marcadores.getCachedFaviconBitmapBy(deEntrada)?.takeUnless { rodeo }?.asImageBitmap(), esPagina, elegirTexto != null,
        )
        val esta = Abierta.DeEnlace(url, elegirTexto)
        hoja = esta
        apretoEn = dedo.takeIf { config.touch.enableDragUrlToAction }
        v.evaluateJavascript(QUE_DICE.replace("DIRECCION", JSONObject.quote(url))) { r ->
            val dice = runCatching { JSONTokener(r).nextValue() as? String }.getOrNull()
            if (hoja === esta && !dice.isNullOrBlank()) enlace = enlace.copy(titulo = dice)
        }
        destino = scope.async { if (rodeo) enlaces.averiguar(url) ?: url else deEntrada }.also { t ->
            scope.launch {
                val u = t.await()
                val icono = if (esPagina) marcadores.findFaviconBitmapByAsync(u)?.asImageBitmap() else null
                if (hoja === esta) enlace = enlace.copy(direccion = enCorto(u), icono = icono, titulo = if (enlace.titulo == "Enlace") sitioDe(u) else enlace.titulo)
            }
        }
    }

    /** «paramovivo.ec/aves/condor», como se lee mejor. */
    private fun enCorto(u: String): String =
        if (u.startsWith("http")) enlaces.sinTraductor(u).let { sitioDe(it) + Uri.decode(Uri.parse(it).encodedPath.orEmpty()).trimEnd('/') } else Uri.decode(u)

    private fun pedirDeEnlace(h: Abierta.DeEnlace, que: DeEnlace) {
        hoja = null
        val dice = enlace.titulo
        val incognito = vista?.incognito == true
        if (que == DeEnlace.ElegirTexto) { h.elegirTexto?.invoke(); return }
        scope.launch {
            val u = destino?.await() ?: h.url
            when (que) {
                DeEnlace.Pestana -> otraPestana(u)
                DeEnlace.DeFondo -> {
                    activity.tabManager.addAlbum(dice, u, foreground = false, incognito = incognito)
                    refrescar()
                    val nueva = albumes.albums.value.lastOrNull { it !== vista?.album }?.id
                    decir("Se abrió de fondo", "Ver") { nueva?.let(::mostrarPestana) }
                }
                DeEnlace.Incognito -> { activity.tabManager.addAlbum("", u, incognito = true); refrescar() }
                DeEnlace.Luna -> resumir(u, dice)
                DeEnlace.VistaPrevia -> hoja = Abierta.VistaPrevia(u, dice)
                DeEnlace.Compartir -> IntentUnit.share(activity, dice, u)
                DeEnlace.Copiar -> ShareUtil.copyToClipboard(activity, u)
                DeEnlace.ParaDespues -> {
                    decir("Guardando la página")
                    val escondida = enlaces.abrirEscondida(u, incognito)
                    if (escondida == null) decir("No pude abrir esa página")
                    else activity.fileHandlingDelegate.savePageForLater(escondida, dice, u) { bien ->
                        escondida.destroy()
                        if (bien) decir("Guardada para después", "Ver") { verGuardado(0) } else decir("No pude guardarla")
                    }
                }
                DeEnlace.Descargar -> {
                    val v = vista
                    val a = enlaces.queEs(u, url, v?.settings?.userAgentString.orEmpty(), incognito)
                    DownloadHelper.download(activity, a.url, a.disposicion, a.tipo, null, a.largo)
                }
                DeEnlace.AbrirAfuera -> lanzar(Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse(u)), "Abrir con"))
                DeEnlace.ElegirTexto -> Unit
            }
        }
    }

    /** Luna lee la página de un enlace y la resume aquí mismo. La charla de esta pestaña queda como estaba. */
    private fun resumir(u: String, dice: String) {
        val incognito = vista?.incognito == true
        val p = Platica(puente, scope, Platica.Aparte(dice, u) { enlaces.abrirEscondida(u, incognito) })
        encontrar = null
        panel = p
        puente.conectar()
        p.enviar("Resúmeme «$dice»", null)
    }

    // ── Descargas ────────────────────────────────────────────────────────

    fun verDescargas() {
        if (panel != null) cerrarPanel() else esconderTeclado()
        hoja = null
        scope.launch {
            mirarDescargas()
            pantalla = Pantalla.Descargas
            vigilarDescargas()
        }
    }

    private suspend fun mirarDescargas(): Boolean {
        val lista = withContext(Dispatchers.IO) { Bajadas.lista(activity.applicationContext) }
        fichas = lista.associateBy { it.id }
        val total = withContext(Dispatchers.IO) { Bajadas.espacioTotal() }
        val listas = lista.filter { it.estado == Bajadas.Estado.Lista }
        fun pintar() { descargas = DatosDeDescargas(lista.map(::comoDescarga), Bajadas.peso(listas.sumOf { it.peso }), Bajadas.peso(total, fino = true)) }
        pintar()
        val sinFoto = listas.filter { (it.clase == Clase.Imagen || it.clase == Clase.Video) && it.uri.toString() !in fotos }.take(60)
        if (sinFoto.isNotEmpty()) scope.launch {
            for (f in sinFoto) fotos[f.uri.toString()] = withContext(Dispatchers.IO) { Bajadas.foto(activity.applicationContext, f) }?.asImageBitmap()
            if (fichas.values.any { it in lista }) pintar()
        }
        return lista.any { it.estado != Bajadas.Estado.Lista && it.estado != Bajadas.Estado.Fallo }
    }

    /** Mientras algo baja y se está mirando, la lista se pone al día sola. */
    private fun vigilarDescargas() {
        vigia?.cancel()
        vigia = scope.launch { while (pantalla == Pantalla.Descargas && mirarDescargas()) delay(700) }
    }

    private fun comoDescarga(f: Bajadas.Ficha): Descarga {
        val baja = f.estado != Bajadas.Estado.Lista && f.estado != Bajadas.Estado.Fallo
        val total = Bajadas.peso(f.peso)
        val va = Bajadas.peso(f.llegaron, fino = true).let { if (it.substringAfter(' ') == total.substringAfter(' ')) it.substringBefore(' ') else it }
        return Descarga(
            f.id, f.nombre, f.clase,
            when (f.estado) {
                Bajadas.Estado.PorEmpezar -> "Por empezar"
                Bajadas.Estado.Esperando -> if (soloConWifi) "Esperando wifi" else "Esperando internet"
                Bajadas.Estado.Bajando -> if (f.peso > 0) "$va de $total" else Bajadas.peso(f.llegaron, fino = true)
                Bajadas.Estado.Fallo -> ""
                Bajadas.Estado.Lista -> total
            },
            sitioDe(f.pagina ?: f.url), grupoDe(f.hora, DIA), fotos[f.uri.toString()],
            if (baja) (if (f.peso > 0) f.llegaron.toFloat() / f.peso else 0f) else null, f.estado == Bajadas.Estado.Fallo, f.pagina != null,
        )
    }

    /** De qué página sale lo que se está bajando. Las de incógnito no se anotan. */
    fun paginaDeDescarga(): String? = url.takeIf { it.startsWith("http") && vista?.incognito != true }

    /** Antes de bajar algo, la hoja que dice qué es y deja cambiarle el nombre. */
    fun antesDeBajar(nombre: String, tipo: String, de: String, largo: Long, seguir: (String) -> Unit) {
        if (!preguntarAntes) return seguir(nombre)
        esconderTeclado()
        val clase = Bajadas.claseDe(nombre, Bajadas.tipoDe(nombre, tipo))
        hoja = Abierta.PorBajar(DatosPorBajar(nombre, clase, if (largo > 0) Bajadas.peso(largo) else "", sitioDe(de).ifBlank { sitioDe(url) }), seguir)
    }

    fun empezoDescarga(nombre: String) {
        if (pantalla == Pantalla.Descargas) vigilarDescargas() else decir("Bajando $nombre", "Ver", ::verDescargas)
    }

    fun terminoDescarga(nombre: String, bien: Boolean = true) {
        when {
            pantalla == Pantalla.Descargas -> vigilarDescargas()
            bien -> decir("$nombre ya está", "Ver", ::verDescargas)
            else -> decir("No se pudo bajar $nombre", "Ver", ::verDescargas)
        }
        if (enInicio) cargarInicio()
    }

    private val deDescargas = object : AccionesDeDescargas {
        override fun volver() { cerrarPantalla(); if (enInicio) cargarInicio() }
        override fun ajustes() { hoja = Abierta.DeDescargas }
        override fun opciones(d: Descarga) { hoja = Abierta.DeArchivo(d) }
        override fun parar(d: Descarga) = quitarDescarga(d)
        override fun abrir(d: Descarga) {
            val f = fichas[d.id] ?: return
            if (!d.fallo) { Bajadas.abrir(activity, f)?.let { lanzar(it) }; return }
            quitarDescarga(d)
            DownloadHelper.retry(activity, f.url, f.tipo, f.nombre)
        }
    }

    private fun quitarDescarga(d: Descarga) {
        val f = fichas[d.id] ?: return
        scope.launch { withContext(Dispatchers.IO) { Bajadas.borrar(activity.applicationContext, f) }; vigilarDescargas() }
    }

    private fun pedirDeArchivo(d: Descarga, que: ConArchivo) {
        hoja = null
        val f = fichas[d.id] ?: return
        when (que) {
            ConArchivo.Abrir -> deDescargas.abrir(d)
            ConArchivo.Compartir -> Bajadas.compartir(activity, f)?.let { lanzar(Intent.createChooser(it, "Compartir archivo")) }
            ConArchivo.Nombre -> hoja = Abierta.DeNombre(d)
            ConArchivo.Pagina -> f.pagina?.let(::otraPagina)
            ConArchivo.Borrar -> if (d.fallo) quitarDescarga(d) else hoja = Abierta.Pregunta("¿Borro ${d.nombre}?", "Se borra del celular, no solo de esta lista.", "Borrar") { quitarDescarga(d) }
        }
    }

    private fun otraPagina(direccion: String) { cerrarPantalla(); otraPestana(direccion) }

    private fun cambiarNombre(d: Descarga, nombre: String) {
        val f = fichas[d.id] ?: return
        scope.launch {
            val bien = withContext(Dispatchers.IO) { Bajadas.renombrar(activity.applicationContext, f, nombre) }
            if (!bien) decir("No pude cambiarle el nombre")
            vigilarDescargas()
        }
    }

    // ── Datos ────────────────────────────────────────────────────────────

    private fun cargarInicio() = scope.launch {
        val accesos = recuerdos.accesos()
        inicio = withContext(Dispatchers.IO) {
            DatosDeInicio(
                fase = Fase(System.currentTimeMillis()),
                paraDespues = runCatching { marcadores.database.savedPageDao().getAllSavedPagesAsync().size }.getOrDefault(0),
                descargas = Bajadas.cuantas(activity.applicationContext),
                accesos = accesos.map { if (it.icono != null) it else it.copy(imagen = marcadores.findFaviconBitmapBy(it.url)?.asImageBitmap()) },
                sigue = recuerdos.sigue(),
            )
        }
    }

    private fun cargarListas() = scope.launch {
        val dia = SimpleDateFormat("EEEE d 'de' MMMM", Locale("es"))
        val hora = SimpleDateFormat("HH:mm", Locale.US)
        withContext(Dispatchers.IO) {
            val deHistorial = historial.listAllHistory().sortedByDescending { it.time }.distinctBy { it.url }.take(400).map {
                Pagina(it.time, it.title.orEmpty(), it.url, hora.format(Date(it.time)), marcadores.getCachedFaviconBitmapBy(it.url)?.asImageBitmap(), grupoDe(it.time, dia))
            }
            val guardadas = marcadores.database.savedPageDao().getAllSavedPagesAsync().map {
                Pagina(it.id.toLong(), it.title, it.url, grupoDe(it.savedAt, dia).lowercase(), marcadores.getCachedFaviconBitmapBy(it.url)?.asImageBitmap())
            }
            val carpetas = marcadores.getBookmarkFolders().associate { it.id to it.title }
            val favoritas = marcadores.getAllBookmarksOnly().map {
                Pagina(it.id.toLong(), it.title, it.url, "", marcadores.findFaviconBitmapBy(it.url)?.asImageBitmap(), carpetas[it.parent].orEmpty())
            }.sortedBy { it.grupo }
            withContext(Dispatchers.Main) {
                paginas = if (pantalla == Pantalla.Guardado) guardadas else deHistorial
                favoritos = favoritas
            }
        }
    }

    private fun grupoDe(t: Long, dia: SimpleDateFormat): String {
        val hoy = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        return when {
            t >= hoy -> "Hoy"
            t >= hoy - 86_400_000L -> "Ayer"
            else -> dia.format(Date(t)).replaceFirstChar { it.uppercase() }
        }
    }

    private fun fotografiar(v: EBWebView) {
        if (enInicio || v.isWebViewDestroyed) return
        guardarFoto(v, recuerdos.capturar(v) ?: return)
    }

    private fun guardarFoto(v: EBWebView, foto: Bitmap) {
        val u = url
        scope.launch { recuerdos.guardarMiniatura(u, foto, enDisco = !v.incognito); version++ }
    }

    /** «Sigue donde ibas»: la página, por dónde vas y su portada. */
    private fun recordar(v: EBWebView) {
        val u = url
        if (v.incognito || !u.startsWith("http") || v.errorPageUrl != null || UrlHelper.getQueryFromSearchUrl(u) != null) return
        val largo = (v.verticalScrollRange() - v.height).coerceAtLeast(1)
        val avance = (v.scrollY.toFloat() / largo).coerceIn(0f, 1f)
        val nombre = titulo.ifBlank { sitioDe(u) }
        val captura = recuerdos.capturar(v)
        v.evaluateJavascript(PORTADA) { r ->
            val portada = runCatching { JSONTokener(r).nextValue() as? String }.getOrNull()?.takeIf { it.startsWith("http") }
            scope.launch {
                recuerdos.guardarSigue(u, nombre, avance, portada, captura)
                if (enInicio) cargarInicio()
            }
        }
    }

    private var tarea: Job? = null
    private fun sugerir(q: String) {
        tarea?.cancel()
        tarea = scope.launch {
            if (q.isNotBlank()) delay(140)
            val portapapeles = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            // Solo se mira si parece un enlace; se lee recién al tocarlo.
            val enlace = q.isBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && runCatching {
                val d = portapapeles.primaryClipDescription
                d?.classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE && d.getConfidenceScore("url") > .5f
            }.getOrDefault(false)
            sugerencias = buscador.lista(q, albumes.albums.value, vista?.album, enlace, vista?.incognito == true)
        }
    }

    // ── Luna ─────────────────────────────────────────────────────────────

    private fun abrirLuna(pregunta: String? = null) {
        esconderTeclado()
        pantalla = null
        encontrar = null
        val v = vista
        val p = if (enInicio || v == null) suelta else platicas.getOrPut(v.album.id) { Platica(puente, scope) }
        panel = p
        puente.conectar()
        scope.launch { if (puente.conectado()) puente.calentar() }
        if (!pregunta.isNullOrBlank()) p.enviar(pregunta, v.takeIf { !enInicio })
    }

    // Desde qué charla se abrió el system; ninguna si fue desde Ajustes.
    private var charlaDelSystem: Platica? = null

    private fun verSystem(desde: Platica? = null) {
        if (desde != null) cerrarPanel()
        charlaDelSystem = desde
        pantalla = Pantalla.System
    }

    private fun cerrarSystem() {
        esconderTeclado()
        pantalla = if (charlaDelSystem == null) Pantalla.Ajustes else null
        panel = charlaDelSystem
        charlaDelSystem = null
    }

    /** Vuelve a la página y le hace otra vez la última pregunta, ya con el system de ahora. */
    private fun probarSystem() {
        val aparte = charlaDelSystem?.takeIf { it.aparte != null }
        if (aparte == null && (enInicio || vista == null)) return decir("Abre una página, y ahí lo probamos")
        charlaDelSystem = null
        abrirLuna()
        if (aparte != null) panel = aparte
        panel?.probar(vista.takeIf { aparte == null })
    }

    /** Lo que dice el traductor de Google, con cómo cambiar el idioma. */
    fun avisarTraduccion(que: String, alCambiar: () -> Unit) = decir(que, "Cambiar", alCambiar)

    private fun cerrarPanel() {
        esconderTeclado()
        callar()
        // La charla sobre un enlace se va con su panel; las de las pestañas siguen por debajo.
        panel?.takeIf { it.aparte != null && it.ocupada }?.parar()
        panel = null
        barraVisible = true
        panelGrande = false
    }

    private var voz: TextToSpeech? = null
    private var hablando by mutableStateOf(false)

    private fun callar() { voz?.stop(); hablando = false }

    private fun leerEnVoz(t: String) {
        if (hablando) return callar()
        val decirlo = {
            hablando = true
            voz?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit
                override fun onDone(id: String?) { hablando = false }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) { hablando = false }
            })
            voz?.speak(t.replace(Regex("[*#`]"), "").take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_FLUSH, null, "luna")
        }
        if (voz != null) { decirlo(); return }
        voz = TextToSpeech(activity.applicationContext) { listo ->
            if (listo != TextToSpeech.SUCCESS) { voz = null; decir("Este celular no tiene voz instalada"); return@TextToSpeech }
            voz?.language = Locale("es", "US")
            decirlo()
        }
    }

    // ── Dictado ──────────────────────────────────────────────────────────

    private val escucha = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val dicho = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
        if (r.resultCode != Activity.RESULT_OK || dicho.isBlank()) return@registerForActivityResult
        if (panel != null) dictado = dicho else abrir(dicho)
    }

    private fun dictar() {
        dictado = ""
        runCatching {
            escucha.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Te escucho"),
            )
        }.onFailure { decir("Este celular no tiene dictado; usa el micrófono del teclado") }
    }

    // ── Buscar en la página ──────────────────────────────────────────────

    private fun encontrarTexto(t: String) {
        encontrar = t
        val v = vista ?: return
        v.setFindListener { i, n, listo -> if (listo) { cual = i; cuantos = n } }
        if (t.isEmpty()) { v.clearMatches(); cuantos = 0 } else v.findAllAsync(t)
    }

    private fun cerrarEncontrar() {
        if (encontrar == null) return
        vista?.clearMatches()
        encontrar = null
        esconderTeclado()
    }

    // ── El menú y los ajustes de cada sitio ──────────────────────────────

    private fun reglaDelSitio(cambio: (info.plateaukao.einkbro.database.DomainConfigurationData) -> Unit) {
        val sitio = SiteRuleKey.hostOfUrl(url) ?: return
        val regla = config.domain.getRuleOrNew(sitio)
        cambio(regla)
        config.domain.updateDomainConfig(regla)
    }

    private val bloqueaAqui: Boolean
        get() = config.browser.adBlock && config.getEffectiveConfig(url).enableAdBlock != false

    private fun alternarBloqueador() {
        val v = vista ?: return
        when {
            !config.browser.adBlock -> bloquearEnTodos(true)
            else -> { val no = bloqueaAqui; reglaDelSitio { it.enableAdBlock = if (no) false else null } }
        }
        version++
        v.reload()
    }

    private fun bloquearEnTodos(si: Boolean) {
        config.browser.adBlock = si
        version++
        scope.launch(Dispatchers.IO) { AdFilter.get().setEnabled(si) }
    }

    private fun pedir(o: Orden) {
        val v = vista ?: return
        val queda = o == Orden.Bloqueador || o == Orden.Favorita
        if (!queda) hoja = null
        when (o) {
            Orden.Volver -> if (v.canGoBack()) v.goBack()
            Orden.Avanzar -> if (v.canGoForward()) v.goForward()
            Orden.Recargar -> activity.refreshAction()
            Orden.Favorita -> scope.launch {
                val ya = marcadores.findBy(url)
                if (ya.isEmpty()) marcadores.insert(Bookmark(titulo.ifBlank { sitioDe(url) }, url)) else ya.forEach { marcadores.delete(it) }
                esFavorita = ya.isEmpty()
            }
            Orden.Compartir -> IntentUnit.share(activity, titulo, url)
            Orden.Bloqueador -> alternarBloqueador()
            Orden.ParaDespues -> activity.fileHandlingDelegate.savePageForLater(v, titulo.ifBlank { sitioDe(url) }, url) { bien ->
                if (bien) decir("Guardada para después", "Ver") { verGuardado(0) } else decir("No pude guardarla")
            }
            Orden.Encontrar -> buscarEnPagina()
            Orden.Lectura -> activity.toggleReaderMode()
            Orden.Escritorio -> {
                val no = config.getDesktopMode(url)
                reglaDelSitio { it.desktopMode = if (no) null else true }
                v.loadUrl(url)
            }
            Orden.Oscura -> {
                val no = config.getWebViewDarkMode(url) == true
                reglaDelSitio { it.webViewDarkMode = if (no) null else true }
                v.initPreferences()
                v.reload()
            }
            Orden.Traducir -> activity.showTranslation()
            Orden.Pdf -> verPdf()
            Orden.AgregarAlInicio -> hoja = Abierta.DeAcceso(null, titulo.take(14).trim().ifBlank { sitioDe(url) }, url)
            Orden.AbrirAfuera -> lanzar(Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "Abrir con"))
            Orden.Sitio -> if (SiteRuleKey.hostOfUrl(url) != null) activity.dispatch(BrowserAction.ShowSiteSettingsDialog) else decir("Esta página no es de ningún sitio")
            Orden.Descargas -> verDescargas()
            Orden.Ajustes -> pantalla = Pantalla.Ajustes
        }
    }

    private fun borrarDatos() = scope.launch {
        historial.clearHistory()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        vista?.clearCache(true)
        recuerdos.olvidar()
        cargarInicio()
        decir("Listo, quedó limpio")
    }

    // ── Guardar como PDF ─────────────────────────────────────────────────

    fun verPdf() {
        val v = vista ?: return
        esconderTeclado()
        fotoDelPdf = if (enInicio) null else recuerdos.capturar(v, 240)?.asImageBitmap()
        hoja = Abierta.Pdf
        verPdfs()
    }

    private fun verPdfs() = scope.launch {
        pdfs = withContext(Dispatchers.IO) {
            config.savedPdfFileInfos.reversed().map {
                val f = runCatching { DocumentFile.fromSingleUri(activity, Uri.parse(it.uri)) }.getOrNull()
                PdfHecho(it.title, if (f?.exists() == true) Bajadas.peso(f.length()) else "Ya no está en tu celular", it.uri)
            }
        }
    }

    private val dePdf = object : AccionesDePdf {
        override fun medida(cual: Int) { config.display.pdfPaperSize = HOJAS[cual].second; version++ }
        override fun nuevo() { hoja = null; activity.fileHandlingDelegate.showPdfFilePicker() }
        override fun sumar(a: PdfHecho) { hoja = null; activity.fileHandlingDelegate.savePdfToUri(Uri.parse(a.uri)) }
        override fun quitar(cual: PdfHecho) {
            config.savedPdfFileInfos.firstOrNull { it.uri == cual.uri }?.let(config::removeSavedPdfFile)
            pdfs = pdfs - cual
        }
    }

    fun empezoPdf() = decir("Haciendo tu PDF…")

    fun terminoPdf(nombre: String, sumada: Boolean, abrir: () -> Unit) = decir(if (sumada) "Sumada a $nombre" else "$nombre ya está", "Abrir", abrir)

    fun falloPdf() = decir("No pude hacer el PDF")

    // ── Dibujar ──────────────────────────────────────────────────────────

    @Composable
    private fun Todo() {
        val c = LocalColores.current
        val arriba = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val barras = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val conTeclado = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
        val tapado = enInicio || pantalla != null

        // La hora se lee sobre lo que tenga detrás.
        val fondo = if (tapado) c.fondo.toArgb() else colorDePagina
        val claro = ColorUtils.calculateLuminance(fondo) > .5
        SideEffect {
            WindowCompat.getInsetsController(activity.window, capa).apply {
                isAppearanceLightStatusBars = claro
                isAppearanceLightNavigationBars = claro
            }
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val alto = maxHeight
            val v = vista
            if (enInicio) Box(Modifier.fillMaxSize().background(c.fondo))
            // Con otra pantalla encima, el inicio no se dibuja: es trabajo de sobra, y en Android 10 su barra se colaba por delante.
            val cubierto = remember { mutableStateOf<Entrada?>(null) }
            Escena(Unit.takeIf { enInicio }) {
                Box(Modifier.drawWithContent { if (cubierto.value == null) drawContent() }) {
                    PantallaDeInicio(
                        inicio.copy(pestanas = albumes.albums.value.size, incognito = v?.incognito == true), deInicio, arriba, barras,
                        alMedir = { cajon = it }, buscando = pantalla == Pantalla.Buscar,
                    )
                }
            }

            val enPagina = !enInicio && pantalla == null && panel == null
            val sinTeclado = conTeclado <= barras
            if (enPagina && conPie && sinTeclado) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(barras + 88.dp).background(c.fondo))
            Escena(encontrar.takeIf { enPagina }, clave = { 1 }) {
                BarraDeEncontrar(
                    it, cual, cuantos, ::encontrarTexto, { mas -> v?.findNext(mas) }, ::cerrarEncontrar,
                    Modifier.align(Alignment.BottomCenter).padding(14.dp, 0.dp, 14.dp, conTeclado + 14.dp),
                )
            }
            // La que se está yendo se queda con lo último que decía.
            val barra = DatosDeBarra(sitioDe(url).ifBlank { titulo }, esSegura(v, url), v?.incognito == true, albumes.albums.value.size, carga)
            Escena(barra.takeIf { enPagina && encontrar == null && sinTeclado && barraVisible }, clave = { 1 }) {
                BarraFlotante(
                    it, deBarra, Modifier.align(Alignment.BottomCenter).padding(14.dp, 14.dp, 14.dp, barras + if (conPie) 10.dp else 14.dp),
                )
            }

            val sale = remember(pantalla) { cajon.takeIf { enInicio } }
            val foto = remember(pantalla == Pantalla.Pestanas) { vuelo }
            Escena(pantalla) {
                Cubre(cubierto)
                when (it) {
                    Pantalla.Buscar -> PantallaDeBuscar(texto, sugerencias, deBuscar, arriba, conTeclado, v?.incognito == true, desde = sale)
                    Pantalla.Pestanas -> PantallaDePestanas(pestanas(), dePestanas, arriba, barras, foto, aPagina = enPagina)
                    Pantalla.Guardado -> PantallaDeGuardado(favoritos, paginas, ladoDeGuardado, { l -> ladoDeGuardado = l }, deListas, albumes.albums.value.size, arriba, barras)
                    Pantalla.Historial -> PantallaDeHistorial(paginas, deListas, albumes.albums.value.size, arriba, barras)
                    Pantalla.Descargas -> PantallaDeDescargas(descargas, deDescargas, arriba, barras)
                    Pantalla.Ajustes -> Ajustes(arriba, barras)
                    Pantalla.System -> PantallaDelSystem(
                        DatosDelSystem(SystemDeLuna.ORIGINAL, SystemDeLuna.mio, SystemDeLuna.esMio, SystemDeLuna.CUIDA, SystemDeLuna.TOPE), delSystem, arriba, conTeclado,
                    )
                }
            }
            Escena(panel, clave = { 1 }) { PanelDeLuna(datosDelPanel(it), dePanel, alto, arriba, conTeclado, dictado) }
            Escena(hoja, clave = { it::class }) { Hojas(it, alto, conTeclado) }
            val dice = aviso ?: ESCUCHANDO.takeIf { leyendo && enPagina && barraVisible }
            val c1 = Suena.cosa
            val video = v.takeIf { enPagina && encontrar == null && sinTeclado && barraVisible && dice == null && Suena.vista === it && c1 != null && c1.suena && c1.esVideo && !c1.mudo && Suena.hayVentanita }
            Escena(video, clave = { 1 }) {
                BotonVentanita(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = barras + (if (conPie) 10 else 14).dp + 80.dp), ::irAVentanita)
            }
            Escena(dice, clave = { it.ancho }) {
                if (it.ancho) return@Escena AvisoAncho(
                    it.texto, it.boton.orEmpty(), Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = barras + (if (conPie) 10 else 14).dp + 82.dp),
                ) { aviso = null; it.hacer() }
                Row(
                    Modifier.align(Alignment.BottomCenter).padding(24.dp, 0.dp, 24.dp, conTeclado + 110.dp)
                        .despide().entra(0, 20.dp, .8f).background(c.texto, CircleShape).padding(20.dp, 0.dp, if (it.boton == null) 20.dp else 6.dp, 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Texto(it.texto, 15.0, c.fondo, Modifier.weight(1f, false).padding(vertical = 12.dp), 500, 2, alinea = TextAlign.Center)
                    if (it.boton != null) Texto(
                        it.boton, 15.0, c.priCaja, Modifier.toque(CircleShape) { if (it === ESCUCHANDO) activity.ttsViewModel.reset() else { aviso = null; it.hacer() } }.padding(14.dp, 12.dp), 700, 1,
                    )
                }
            }
        }
    }

    @Composable
    private fun Hojas(h: Abierta, alto: Dp, abajo: Dp) {
        val cerrar = { esconderTeclado(); hoja = null }
        when (h) {
            Abierta.Menu -> {
                val v = vista ?: return
                version
                HojaDelMenu(
                    DatosDelMenu(
                        titulo, sitioDe(url).ifBlank { "Página del celular" }, v.canGoBack(), v.canGoForward(), carga != null, esFavorita,
                        bloqueaAqui, v.bloqueados.value, config.getDesktopMode(url), v.isReaderModeOn, config.getWebViewDarkMode(url) == true,
                    ),
                    alto, abajo, cerrar, { hoja = null; activity.handleShareLongPress() }, ::pedir,
                )
            }
            is Abierta.DeAcceso -> HojaDeAcceso(
                h.nombre, h.url, h.indice == null, alto, abajo, cerrar,
                alBorrar = {
                    recuerdos.guardarAccesos(recuerdos.accesos().filterIndexed { i, _ -> i != h.indice })
                    cerrar(); cargarInicio()
                },
            ) { nombre, direccion ->
                val u = if (direccion.contains("://")) direccion else "https://$direccion"
                val lista = recuerdos.accesos().toMutableList()
                val nuevo = Acceso(nombre.ifBlank { sitioDe(u) }, u, null)
                if (h.indice == null) lista += nuevo else if (h.indice in lista.indices) lista[h.indice] = nuevo
                recuerdos.guardarAccesos(lista)
                cerrar(); cargarInicio()
                if (h.indice == null && !enInicio) decir("Ya está en tu inicio")
            }
            is Abierta.DeImagen -> HojaDeImagen(imagen, alto, abajo, alCerrar = cerrar) { pedirDeImagen(h, it) }
            is Abierta.DeEnlace -> CompositionLocalProvider(LocalArrastre provides arrastre) {
                HojaDeEnlace(enlace, alto, abajo, alCerrar = cerrar) { pedirDeEnlace(h, it) }
            }
            is Abierta.VistaPrevia -> HojaDeVistaPrevia(h.titulo, sitioDe(h.url), alto, abajo, cerrar, { hoja = null; otraPestana(h.url) }) { donde ->
                val incognito = remember { vista?.incognito == true }
                AndroidView({ enlaces.aparte(incognito).apply { loadUrl(h.url) } }, donde, onRelease = { it.destroy() })
            }
            is Abierta.PorBajar -> HojaDeNombre(h.datos, "¿Descargar este archivo?", "Ahora no", "Descargar", alto, abajo, cerrar) { cerrar(); h.seguir(it) }
            is Abierta.DeArchivo -> HojaDeArchivo(h.d, alto, abajo, cerrar) { pedirDeArchivo(h.d, it) }
            is Abierta.DeNombre -> HojaDeNombre(DatosPorBajar(h.d.nombre, h.d.clase, h.d.peso, h.d.sitio, h.d.foto), "Cambiar el nombre", "Cancelar", "Listo", alto, abajo, cerrar) { cerrar(); cambiarNombre(h.d, it) }
            Abierta.DeDescargas -> HojaDeAjustesDeDescargas(
                preguntarAntes, soloConWifi, alto, abajo, cerrar,
                { preguntarAntes = !preguntarAntes; sp.edit { putBoolean(K_PREGUNTAR, preguntarAntes) } },
                { soloConWifi = !soloConWifi; sp.edit { putBoolean(K_SOLO_WIFI, soloConWifi) } },
            )
            Abierta.Pdf -> {
                version
                HojaDePdf(
                    fotoDelPdf, titulo.ifBlank { sitioDe(url) }, HOJAS.map { it.first },
                    HOJAS.indexOfFirst { it.second == config.display.pdfPaperSize }, pdfs, dePdf, alto, abajo, cerrar,
                )
            }
            is Abierta.Pregunta -> HojaDePregunta(h.que, h.detalle, h.si, alto, abajo, cerrar) { cerrar(); h.hacer() }
            is DelSitio<*> -> {
                DisposableEffect(h) { onDispose { h.seCerro() } }
                when (h) {
                    is Abierta.DePermiso -> {
                        val di = { r: Preguntas.Respuesta -> if (h.contestar(r)) cerrar() }
                        HojaDePermiso(h.que, h.sitio, alto, abajo, cerrar, { di(Preguntas.Respuesta.UnaVez) }, { di(Preguntas.Respuesta.Siempre) }) { di(Preguntas.Respuesta.No) }
                    }
                    is Abierta.DeSalida -> HojaDeSalida(Preguntas.tituloDeSalida(h.app), Preguntas.detalleDeSalida(h.sitio), alto, abajo, cerrar) { if (h.contestar(true)) cerrar() }
                    // Si el sitio la vuelve a pedir, los campos salen vacíos.
                    is Abierta.DeClave -> key(h) { HojaDeClave(h.sitio, alto, abajo, cerrar) { usuario, clave -> if (h.contestar(usuario to clave)) cerrar() } }
                }
            }
        }
    }

    private fun esSegura(v: EBWebView?, url: String) =
        url.startsWith("https") && v?.errorPageUrl == null && Uri.parse(url).host !in WebViewSslHandler.sinGarantia

    private fun datosDelPanel(p: Platica): DatosDelPanel {
        val (falta, boton) = when (puente.estado) {
            PuenteConLuna.Estado.SinApp -> "Luna vive en su propia app, y en este celular no la encuentro. Instálala y vuelve a tocarme." to "Ya está"
            PuenteConLuna.Estado.AppVieja -> "Tu app Luna todavía no sabe hablar con el navegador. Compílala otra vez, instálala encima y vuelve." to "Ya está"
            PuenteConLuna.Estado.SinModelo -> "Luna no tiene un modelo elegido. Escoge uno en su app y vuelve." to "Abrir Luna"
            else -> null to null
        }
        return DatosDelPanel(
            conPagina = p !== suelta,
            mensajes = p.mensajes,
            subtitulo = when (puente.estado) {
                PuenteConLuna.Estado.Despertando -> "Despertándose…"
                PuenteConLuna.Estado.Cargando -> "Cargando su modelo…"
                else -> if (p !== suelta && SystemDeLuna.esMio) "${puente.modelo.takeIf { it.isNotBlank() && it.length <= 16 } ?: "Tu modelo"}, con tu system"
                else puente.modelo.ifBlank { "En tu celular" }.let { if (it.length > 26) "Tu modelo, en el celular" else "$it, en el celular" }
            },
            aviso = falta, botonDelAviso = boton,
            grande = panelGrande, hablando = hablando,
            figura = puente.saludo.takeIf { falta == null },
            conSuSystem = p !== suelta && SystemDeLuna.esMio,
        )
    }

    /** El nombre del buscador puesto, o nada si es uno propio. */
    private fun elegido() = BUSCADORES.entries.firstOrNull { "${it.value.ordinal}" == config.browser.searchEngine }?.key.orEmpty()

    private fun pestanas(): List<Pestana> {
        version
        return albumes.albums.value.map { a ->
            val u = a.direccion().let { if (esInicio(it)) "" else it }
            Pestana(
                a.id, if (u.isEmpty()) "Inicio" else a.albumTitle.ifBlank { sitioDe(u) }, u, a === vista?.album, a.incognito,
                platicas[a.id]?.mensajes?.isNotEmpty() == true, if (u.isEmpty()) null else a.bitmap?.asImageBitmap(), recuerdos.miniatura(u),
            )
        }
    }

    @Composable
    private fun Ajustes(arriba: Dp, abajo: Dp) {
        version
        LaunchedEffect(Unit) { puente.mirar(); BUSCADORES.keys.forEach { launch { logos.traer(it) } } }
        val filtros = AdFilter.get().viewModel.filters.value.values.filter { it.isEnabled }
        val fecha = filtros.maxOfOrNull { it.updateTime } ?: 0L
        PantallaDeAjustes(
            DatosDeAjustes(
                elegido(),
                BUSCADORES.keys.toList(),
                logos.listos.toMap(),
                config.browser.adBlock,
                if (fecha <= 0) "Todavía sin listas, toca para bajarlas"
                else "%,d reglas, del %s".format(Locale("es"), filtros.sumOf { it.filtersCount }, SimpleDateFormat("d 'de' MMMM", Locale("es")).format(Date(fecha))),
                config.browser.enableVideoPip, config.browser.continueMedia,
                when (config.display.darkMode) { DarkMode.SYSTEM -> 0; DarkMode.DISABLED -> 1; DarkMode.FORCE_ON -> 2 },
                Paleta.delFondo.value, Paleta.puedeDelFondo,
                if (puente.estado in SE_HABLAN && Estampas.noLasTiene(activity)) "Le faltan sus dibujos nuevos, compílala otra vez"
                else when (puente.estado) {
                    PuenteConLuna.Estado.Lista -> "Conectada, con ${puente.modelo}"
                    PuenteConLuna.Estado.Dormida -> "Conectada, despierta cuando le hablas"
                    PuenteConLuna.Estado.Cargando -> "Conectada, cargando su modelo"
                    PuenteConLuna.Estado.SinModelo -> "Conectada, le falta elegir un modelo"
                    PuenteConLuna.Estado.SinApp -> "No la encuentro en este celular"
                    PuenteConLuna.Estado.AppVieja -> "Falta la versión que habla con el navegador"
                    PuenteConLuna.Estado.Despertando -> "Toca para conectarla"
                },
                if (SystemDeLuna.esMio) "Ahora usa el tuyo" else "Ahora usa el original",
                BuildConfig.VERSION_NAME,
            ),
            deAjustes, arriba, abajo,
        )
    }

    // ── Lo que hace cada botón ───────────────────────────────────────────

    private val deInicio = object : AccionesDeInicio {
        override fun ajustes() { pantalla = Pantalla.Ajustes }
        override fun incognito() = nuevaPestana(true)
        override fun buscar() = this@Cara.buscar()
        override fun dictar() = this@Cara.dictar()
        override fun lens() = abrirLens()
        override fun hablarConLuna() = abrirLuna()
        override fun paraDespues() = verGuardado(0)
        override fun descargas() { verDescargas() }
        override fun abrir(url: String) = this@Cara.abrir(url)
        override fun ir(lugar: Lugar) = this@Cara.ir(lugar)
        override fun editarAcceso(indice: Int?) {
            val x = indice?.let { recuerdos.accesos().getOrNull(it) }
            hoja = Abierta.DeAcceso(indice, x?.nombre.orEmpty(), x?.url.orEmpty())
        }
    }

    private val deBarra = object : AccionesDeBarra {
        override fun inicio() = irAlInicio()
        override fun direccion() = buscar()
        override fun luna() = abrirLuna()
        override fun pestanas() = verPestanas()
        override fun nuevaPestana() = this@Cara.nuevaPestana(vista?.incognito == true)
        override fun menu() = verMenu()
    }

    private val deBuscar = object : AccionesDeBuscar {
        override fun cambia(texto: TextFieldValue) {
            val otro = texto.text != this@Cara.texto.text
            this@Cara.texto = texto
            if (otro) sugerir(texto.text)
        }
        override fun volver() = cerrarPantalla()
        override fun dictar() = this@Cara.dictar()
        override fun lens() = abrirLens()
        override fun preguntarALuna() = abrirLuna(texto.text.takeIf { it != url })
        override fun ir() { if (texto.text.isNotBlank()) this@Cara.abrir(texto.text) }
        override fun rellenar(s: Sugerencia) = cambia(TextFieldValue(s.texto, TextRange(s.texto.length)))
        override fun abrir(s: Sugerencia) {
            when (s.tipo) {
                Tipo.Abierta -> { cerrarPantalla(); mostrarPestana(s.valor.toInt()) }
                Tipo.Copiado -> {
                    val portapapeles = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    this@Cara.abrir(portapapeles.primaryClip?.getItemAt(0)?.coerceToText(activity)?.toString().orEmpty())
                }
                else -> this@Cara.abrir(s.valor)
            }
        }
    }

    private fun albumDe(id: Int): Album? = albumes.albums.value.firstOrNull { it.id == id }

    private fun mostrarPestana(id: Int) {
        val a = albumDe(id) ?: return
        if (a !== vista?.album) a.showOrJumpToTop()
        refrescar()
    }

    private fun cerrarPestana(a: Album) {
        platicas.remove(a.id)
        a.remove(showHomePage = true)
        refrescar()
    }

    private val dePestanas = object : AccionesDePestanas {
        override fun mostrar(id: Int) { cerrarPantalla(); mostrarPestana(id) }
        override fun cerrar(id: Int) { albumDe(id)?.let(::cerrarPestana) }
        override fun nueva(incognito: Boolean) = nuevaPestana(incognito)
        override fun ir(lugar: Lugar) = this@Cara.ir(lugar)
        override fun cerrarTodas(incognito: Boolean) {
            val estas = albumes.albums.value.filter { it.incognito == incognito }
            hoja = Abierta.Pregunta(
                if (estas.size == 1) "¿Cierro esta pestaña?" else "¿Cierro las ${estas.size} pestañas?",
                "Las encuentras después en el historial.".takeIf { !incognito } ?: "De estas no queda rastro.", "Cerrar",
            ) { estas.forEach(::cerrarPestana) }
        }
    }

    private val deListas = object : AccionesDeListas {
        override fun ir(lugar: Lugar) = this@Cara.ir(lugar)
        override fun abrir(p: Pagina) {
            if (pantalla == Pantalla.Guardado && ladoDeGuardado == 0) scope.launch {
                val archivo = marcadores.database.savedPageDao().getAllSavedPagesAsync().firstOrNull { it.id.toLong() == p.id }?.filePath
                this@Cara.abrir(if (archivo != null && File(archivo).exists()) "file://$archivo" else p.url)
            } else this@Cara.abrir(p.url)
        }
        override fun borrar(p: Pagina) {
            scope.launch {
                when {
                    pantalla == Pantalla.Historial -> {
                        historial.listAllHistory().filter { it.url == p.url }.forEach { historial.deleteHistoryItem(it) }
                    }
                    ladoDeGuardado == 0 -> {
                        val dao = marcadores.database.savedPageDao()
                        dao.getAllSavedPagesAsync().firstOrNull { it.id.toLong() == p.id }?.let { File(it.filePath).delete(); dao.delete(it) }
                    }
                    else -> marcadores.getAllBookmarksOnly().firstOrNull { it.id.toLong() == p.id }?.let { marcadores.delete(it) }
                }
                cargarListas()
            }
        }
        override fun borrarTodo() {
            hoja = Abierta.Pregunta("¿Borro todo tu historial?", "Tus favoritos y lo guardado para después se quedan.", "Borrar") {
                scope.launch { historial.clearHistory(); recuerdos.olvidar(); cargarListas(); cargarInicio() }
            }
        }
    }

    private val dePanel = object : AccionesDelPanel {
        override fun enviar(texto: String) { dictado = ""; esconderTeclado(); panel?.enviar(texto, vista.takeIf { panel !== suelta }) }
        override fun parar() { panel?.parar() }
        override fun cerrar() = cerrarPanel()
        override fun agrandar() { panelGrande = !panelGrande }
        override fun dictar() = this@Cara.dictar()
        override fun copiar(m: Mensaje) { ShareUtil.copyToClipboard(activity, m.texto) }
        override fun leerEnVoz(m: Mensaje) = this@Cara.leerEnVoz(m.texto)
        override fun repetir() { panel?.repetir(vista.takeIf { panel !== suelta }) }
        override fun guardarNota(m: Mensaje) {
            val pie = panel?.aparte?.let { "\n\n${it.titulo}\n${it.url}" } ?: if (panel === suelta) "" else "\n\n$titulo\n$url"
            lanzar(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, m.texto + pie), "Guardar como nota"))
        }
        override fun irAlPunto(n: Int) {
            if (panelGrande) panelGrande = false
            vista?.evaluateJavascript("window.__lunaIr && window.__lunaIr($n)", null)
        }
        override fun masCosas() {
            hoja = Abierta.Pregunta("¿Empezamos de nuevo?", "Se borra esta charla con Luna.", "Empezar") {
                panel?.vaciar()
                vista?.evaluateJavascript(Platica.marcas("[]"), null)
            }
        }
        override fun resolverAviso() {
            if (puente.estado == PuenteConLuna.Estado.SinModelo) puente.abrirApp()?.let { lanzar(it) } else puente.conectar()
        }
        override fun system() = verSystem(panel)
    }

    private val delSystem = object : AccionesDelSystem {
        override fun volver() = cerrarSystem()
        override fun usar(elMio: Boolean) { esconderTeclado(); SystemDeLuna.usar(elMio, sp) }
        override fun escribir(texto: String) = SystemDeLuna.escribir(texto, sp)
        override fun copiado(deshacer: () -> Unit) = decir("Copié el original encima", "Deshacer", deshacer)
        override fun probar() = probarSystem()
    }

    private val deAjustes = object : AccionesDeAjustes {
        override fun volver() = cerrarPantalla()
        override fun buscador(nombre: String) { BUSCADORES[nombre]?.let { config.browser.searchEngine = "${it.ordinal}"; version++ } }
        override fun bloqueador() = bloquearEnTodos(!config.browser.adBlock)
        override fun listas() {
            val f = AdFilter.get().viewModel
            f.filters.value.keys.forEach(f::download)
            decir("Poniendo las listas al día")
            scope.launch { delay(1500); f.activeDownloads.collect { version++ } }
        }
        override fun ventanita() { config.browser.enableVideoPip = !config.browser.enableVideoPip; Suena.cambioElAjuste(); version++ }
        override fun seguir() { config.browser.continueMedia = !config.browser.continueMedia; Suena.cambioElAjuste(); version++ }
        override fun tema(cual: Int) {
            config.display.darkMode = listOf(DarkMode.SYSTEM, DarkMode.DISABLED, DarkMode.FORCE_ON)[cual]
            version++
        }
        override fun delFondo() {
            Paleta.delFondo.value = !Paleta.delFondo.value
            Paleta.anotar(sp)
        }
        override fun luna() {
            puente.conectar()
            if (puente.estado == PuenteConLuna.Estado.SinModelo) puente.abrirApp()?.let { lanzar(it) }
        }
        override fun system() = verSystem()
        override fun borrarDatos() {
            hoja = Abierta.Pregunta("¿Borro los datos de navegación?", "Historial, cookies y archivos de las páginas. Se cierran tus sesiones.", "Borrar") { this@Cara.borrarDatos() }
        }
        override fun navegadorPrincipal() {
            val rol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) activity.getSystemService(RoleManager::class.java) else null
            if (rol != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && rol.isRoleAvailable(RoleManager.ROLE_BROWSER) && !rol.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                runCatching { escucha.launch(rol.createRequestRoleIntent(RoleManager.ROLE_BROWSER)) }
            } else lanzar(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        }
        override fun todos() = IntentUnit.gotoSettings(activity)
        override fun acerca() = IntentUnit.gotoSettings(activity, SettingRoute.About)
    }

    companion object {
        /** Con esto en el intent, el navegador se abre en Descargas. */
        const val VER_DESCARGAS = "luna_ver_descargas"
        /** Y con este, en la pestaña que suena. */
        const val VER_LO_QUE_SUENA = "luna_ver_lo_que_suena"

        private val DIA get() = SimpleDateFormat("EEEE d 'de' MMMM", Locale("es"))
        private const val K_PREGUNTAR = "luna_descargas_preguntar"
        private const val K_SOLO_WIFI = "luna_descargas_solo_wifi"

        private val HOJAS by lazy { listOf("A4" to PaperSize.ISO_13, "A5" to PaperSize.SIZE_10, "C6" to PaperSize.SIZE_8, "6,7″" to PaperSize.ISO_67) }

        /** Se queda mientras el celular lee la página en voz alta. */
        private val ESCUCHANDO = Aviso("Leyendo en voz alta", "Parar", hacer = {})

        private const val GOOGLE = "com.google.android.googlequicksearchbox"

        /** Cómo llama la página a una imagen: su descripción o su pie de foto. */
        private val QUE_ES = """
            (function (u) {
              var i = Array.from(document.images).find(function (e) { return e.currentSrc === u || e.src === u; });
              if (!i) return '';
              var f = i.closest('figure'), p = f && f.querySelector('figcaption');
              return (i.alt || i.title || (p ? p.innerText : '')).trim().replace(/\s+/g, ' ').slice(0, 140);
            })(DIRECCION)
        """.trimIndent()
        /** Si la imagen es un iconito, el enlace que tiene debajo del dedo o al lado (vacío si no hay); null si es una imagen de verdad. */
        private val ENLACE_DEL_ICONITO = """
            (function (u, fx, fy) {
              var i = Array.from(document.images).filter(function (e) { return e.currentSrc === u || e.src === u; });
              if (!i.length || i.some(function (e) { return Math.min(e.offsetWidth, e.offsetHeight) >= 56; })) return null;
              var v = window.visualViewport, e = document.elementFromPoint(v.offsetLeft + fx * v.width, v.offsetTop + fy * v.height);
              var a = e && e.closest('a[href]');
              for (var p = e; p && !a && p !== document.body && p.offsetHeight < 160; p = p.parentElement) a = p.querySelector('a[href]');
              return a ? a.href : '';
            })(DATOS)
        """.trimIndent()
        /** El título de un enlace: su encabezado si trae uno, o su línea más larga (las otras suelen ser el sitio o la fecha). */
        private val QUE_DICE = """
            (function (u) {
              function clave(h) { var m = /^https:\/\/www\.google\.[^?]*\?(?:.*&)?url=(CAES[^&]+)/.exec(h); return m ? m[1] : h; }
              var a = Array.from(document.querySelectorAll('a[href]')).filter(function (e) { return e.href === u || clave(e.href) === clave(u); }), dice = '';
              for (var i = 0; i < a.length && !dice; i++) {
                var h = a[i].querySelector('h1,h2,h3,h4,[role=heading]');
                dice = h && h.innerText.trim() || '';
              }
              for (i = 0; i < a.length && !dice; i++) {
                dice = a[i].innerText.split('\n').map(function (l) { return l.trim(); }).sort(function (x, y) { return y.length - x.length; })[0] || a[i].getAttribute('aria-label') || a[i].title || '';
              }
              return dice.replace(/\s+/g, ' ').slice(0, 140);
            })(DIRECCION)
        """.trimIndent()
        private val SE_HABLAN = PuenteConLuna.Estado.entries - setOf(PuenteConLuna.Estado.SinApp, PuenteConLuna.Estado.AppVieja)
        private val BUSCADORES = linkedMapOf(
            "Google" to SearchEngine.GOOGLE, "DuckDuckGo" to SearchEngine.DUCKDUCKGO, "Bing" to SearchEngine.BING,
            "Startpage" to SearchEngine.STARTPAGE, "Ecosia" to SearchEngine.ECOSIA,
        )

        private fun esInicio(u: String) = u.isBlank() || u == BrowserUnit.URL_ABOUT_BLANK || u.startsWith(Constants.START_PAGE_URL)

        /** El color de arriba de la página: el que ella pide, o el de su fondo. */
        private val COLOR = """
            (function () {
              var t = document.createElement('i'), m = Array.from(document.querySelectorAll('meta[name="theme-color"]'))
                .find(function (e) { return !e.media || matchMedia(e.media).matches; });
              if (m && m.content) {
                t.style.color = m.content;
                if (t.style.color) { document.documentElement.appendChild(t); var c = getComputedStyle(t).color; t.remove(); return c; }
              }
              for (var e = document.elementFromPoint(innerWidth / 2, 3); e; e = e.parentElement) {
                var f = getComputedStyle(e).backgroundColor;
                if (f && !/^rgba\(.*, 0\)$|^transparent$/.test(f)) return f;
              }
              return 'rgb(255, 255, 255)';
            })()
        """.trimIndent()

        /** ¿Hay algo fijo al pie de la página, o la página entera cabe en la pantalla? */
        private val PIE = """
            (function () {
              var d = document.scrollingElement || document.documentElement;
              if (d.scrollHeight <= innerHeight + HOLGURA) return true;
              return [.15, .5, .85].some(function (x) {
                return [8, 40].some(function (y) {
                  for (var e = document.elementFromPoint(innerWidth * x, innerHeight - y); e; e = e.parentElement) {
                    var p = getComputedStyle(e).position;
                    if (p === 'fixed' || (p === 'sticky' && e.getBoundingClientRect().height < innerHeight / 2)) return true;
                  }
                  return false;
                });
              });
            })()
        """.trimIndent()

        private val PORTADA = """
            (function () {
              var m = document.querySelector('meta[property="og:image"],meta[name="og:image"],meta[name="twitter:image"]');
              return m && m.content ? new URL(m.content, location.href).href : '';
            })()
        """.trimIndent()
    }
}
