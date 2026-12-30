package info.plateaukao.einkbro.luna

import info.plateaukao.einkbro.util.TranslationLanguage
import android.content.Intent
import android.content.res.Configuration
import androidx.annotation.StringRes
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.activity.AdBlockSettingActivity
import info.plateaukao.einkbro.activity.DataListActivity
import info.plateaukao.einkbro.activity.SettingActivity
import info.plateaukao.einkbro.activity.SettingRoute
import info.plateaukao.einkbro.activity.SiteRuleListActivity
import info.plateaukao.einkbro.activity.UserScriptListActivity
import info.plateaukao.einkbro.activity.WhiteListType
import info.plateaukao.einkbro.browser.BrowserAction
import info.plateaukao.einkbro.browser.BrowserActionCatalog
import info.plateaukao.einkbro.luna.ui.FilaDeAjuste
import info.plateaukao.einkbro.luna.ui.GrupoDeAjustes
import info.plateaukao.einkbro.luna.ui.Iconos
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.util.Constants
import info.plateaukao.einkbro.view.dialog.compose.FontBrowserDialogFragment
import info.plateaukao.einkbro.view.dialog.compose.ReaderFontDialogFragment
import info.plateaukao.einkbro.view.dialog.compose.ReaderSettingsDialogFragment
import info.plateaukao.einkbro.view.dialog.compose.ThemeColorDialogFragment
import java.text.Normalizer
import java.util.Locale
import kotlin.reflect.KMutableProperty0

/** Lo que un ajuste abre para dejarse cambiar. */
sealed interface Ventana {
    class Lista(val titulo: String, val detalle: String?, val opciones: List<String>, val puesta: Int, val poner: (Int) -> Unit) : Ventana
    class Valor(val titulo: String, val detalle: String?, val nombre: String, val valor: String, val poner: (String) -> Unit) : Ventana
    class Pregunta(val que: String, val detalle: String, val si: String, val hacer: () -> Unit) : Ventana
    class Gesto(val titulo: String, val donde: KMutableProperty0<BrowserAction>) : Ventana
    data object Tinta : Ventana
}

/**
 * Todo lo que se puede ajustar, con el nombre que lleva en la pantalla. Cada lista se arma de nuevo cuando algo cambia
 * ([cambio]), así las filas siempre dicen lo que está puesto.
 */
class TodosLosAjustes(
    private val activity: SettingActivity,
    private val config: ConfigManager,
    private val abrir: (Ventana) -> Unit,
    private val cambio: () -> Unit,
) {
    fun de(parte: SettingRoute): List<GrupoDeAjustes> = when (parte) {
        SettingRoute.Main -> emptyList()
        SettingRoute.Ui -> apariencia()
        SettingRoute.Behavior -> comportamiento()
        SettingRoute.Gesture -> gestos()
        SettingRoute.Search -> buscador()
        SettingRoute.StartControl -> sitios()
        SettingRoute.DataControl -> borrar()
        SettingRoute.Backup -> copia()
        SettingRoute.Misc -> varios()
        SettingRoute.About -> acerca()
    }

    /** Los que tienen esas palabras, con el nombre de ahora o con el que les puso EinkBro, en español o en inglés. */
    fun buscar(que: String): List<GrupoDeAjustes> {
        val palabras = liso(que).split(' ').filter { it.isNotBlank() }
        if (palabras.isEmpty()) return emptyList()
        return SettingRoute.entries.mapNotNull { parte ->
            val suyos = de(parte).flatMap { g ->
                g.filas.filter { f ->
                    val todo = liso(listOf(parte.titulo, g.titulo, f.titulo, f.detalle.orEmpty(), activity.getString(f.antes), enIngles.getString(f.antes)).joinToString(" "))
                    palabras.all { it in todo }
                }
            }
            GrupoDeAjustes(parte.titulo, suyos).takeIf { suyos.isNotEmpty() }
        }
    }

    private val enIngles by lazy { activity.createConfigurationContext(Configuration(activity.resources.configuration).apply { setLocale(Locale.ENGLISH) }) }

    private fun liso(t: String) = Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

    // ── Las clases de fila ───────────────────────────────────────────────

    private fun si(icono: String, titulo: String, detalle: String?, donde: KMutableProperty0<Boolean>, @StringRes antes: Int) =
        FilaDeAjuste(icono, titulo, detalle, donde.get(), antes) { donde.set(!donde.get()); cambio() }

    private fun lista(icono: String, titulo: String, detalle: String?, opciones: List<String>, puesta: Int, @StringRes antes: Int, poner: (Int) -> Unit) =
        FilaDeAjuste(icono, titulo, opciones.getOrNull(puesta), null, antes) { abrir(Ventana.Lista(titulo, detalle, opciones, puesta) { poner(it); cambio() }) }

    private inline fun <reified T : Enum<T>> lista(icono: String, titulo: String, detalle: String?, donde: KMutableProperty0<T>, opciones: List<String>, @StringRes antes: Int) =
        lista(icono, titulo, detalle, opciones, donde.get().ordinal, antes) { donde.set(enumValues<T>()[it]) }

    private fun valor(icono: String, titulo: String, detalle: String, nombre: String, donde: KMutableProperty0<String>, @StringRes antes: Int, siVacio: String = detalle) =
        FilaDeAjuste(icono, titulo, donde.get().ifBlank { siVacio }.let { if (it == Constants.START_PAGE_URL) "El inicio de Luna Web" else it }, null, antes) { abrir(Ventana.Valor(titulo, detalle, nombre, donde.get()) { donde.set(it); cambio() }) }

    private fun gesto(icono: String, titulo: String, donde: KMutableProperty0<BrowserAction>, @StringRes antes: Int) =
        FilaDeAjuste(icono, titulo, enUnaLinea(BrowserActionCatalog.entryOf(donde.get()).labelResId), null, antes) { abrir(Ventana.Gesto(titulo, donde)) }

    private fun hacer(icono: String, titulo: String, detalle: String?, @StringRes antes: Int, hacer: () -> Unit) = FilaDeAjuste(icono, titulo, detalle, null, antes, hacer)

    private fun ir(clase: Class<*>) = activity.startActivity(Intent(activity, clase))

    private fun permitidos(cuales: WhiteListType) = activity.startActivity(DataListActivity.createIntent(activity, cuales))

    fun enUnaLinea(@StringRes texto: Int) = activity.getString(texto).replace('\n', ' ')

    // ── El navegador ─────────────────────────────────────────────────────

    private fun apariencia() = listOf(
        GrupoDeAjustes("Idioma y colores", listOf(
            lista(Iconos.idioma, "Idioma", "El de las pantallas que todavía son de EinkBro", listOf("El de tu celular") + IDIOMAS.map(::nombreDe), IDIOMAS.indexOf(config.uiLocaleLanguage) + 1, R.string.setting_app_locale) {
                config.uiLocaleLanguage = if (it == 0) "" else IDIOMAS[it - 1]
                activity.recreate()
            },
            lista(Iconos.oscuro, "Modo oscuro", null, config.display::darkMode, listOf("Igual que Android", "Siempre", "Nunca"), R.string.dark_mode),
            hacer(Iconos.paleta, "Color de las ventanas de EinkBro", "Las que todavía llevan su diseño", R.string.setting_title_ui_theme) {
                ThemeColorDialogFragment().show(activity.supportFragmentManager, "theme_color_dialog")
            },
        )),
        GrupoDeAjustes("La pantalla", listOf(
            si(Iconos.completa, "Esconder la hora y la batería", "La franja de arriba de Android", config.ui::hideStatusbar, R.string.hide_statusbar),
            si(Iconos.escritorio, "Sitios como en computadora", "Todos salen en su versión grande", config.browser::desktop, R.string.desktop_mode),
            si(Iconos.acercar, "Poder acercar siempre", "Aunque la página no te deje", config.display::enableZoom, R.string.always_enable_zoom),
        )),
        GrupoDeAjustes("Menús y pestañas", listOf(
            si(Iconos.elegirTexto, "El menú de Android al elegir texto", "En lugar del de Luna Web", config.ui::showDefaultActionMenu, R.string.show_default_text_menu),
            si(Iconos.figuras, "Dibujos en el menú del texto", "Apagado, quedan solo las palabras", config.ui::showActionMenuIcons, R.string.show_context_menu_icons),
            si(Iconos.historial, "Un enlace por sitio", "Al tocar la dirección, sin repetir el mismo", config.ui::showHistoryThumbnailGrid, R.string.show_history_thumbnail_grid),
            lista(Iconos.otraPestana, "Al abrir una pestaña", null, config.tab::newTabBehavior, listOf("Escribir de una vez", "Ir a tu página", "Ver tus favoritos", "Ver el inicio"), R.string.setting_title_plus_behavior),
        )),
        GrupoDeAjustes("Para leer", listOf(
            valor(Iconos.reserva, "Reserva al pasar de página", "Lo que queda a la vista de la anterior, como 80 o 10%", "Altura", config.touch::pageReservedOffsetInString, R.string.setting_title_page_left_value),
            hacer(Iconos.lectura, "Modo lectura", "Su letra, su tamaño y sus márgenes", R.string.reader_settings) {
                ReaderSettingsDialogFragment(
                    onFontConfigClick = {
                        ReaderFontDialogFragment { FontBrowserDialogFragment(isReaderMode = true).show(activity.supportFragmentManager, "font_browser_dialog") }
                            .show(activity.supportFragmentManager, "font_dialog")
                    },
                ).show(activity.supportFragmentManager, "ReaderSettingsDialog")
            },
            hacer(
                Iconos.imagen, "Imágenes para tinta electrónica", config.display.einkImageAdjustment.strength.let { if (it <= 0) "Apagado" else "Retocadas al $it %" }, R.string.eink_image_adjustment,
            ) { abrir(Ventana.Tinta) },
        )),
    )

    private fun comportamiento() = listOf(
        GrupoDeAjustes("Pestañas", listOf(
            si(Iconos.guardadoListo, "Guardarlas", "Siguen ahí cuando vuelves a abrir", config.tab::shouldSaveTabs, R.string.setting_title_saveTabs),
            si(Iconos.deFondo, "Cargar las de fondo", "Aunque no las estés viendo", config.tab::enableWebBkgndLoad, R.string.setting_title_background_loading),
            si(Iconos.adelante, "Pasar a la siguiente", "Al cerrar una; si no, a la de antes", config.tab::shouldShowNextAfterRemoveTab, R.string.setting_title_next_tab),
            si(Iconos.atras, "Cerrar con «Atrás»", "Cuando ya no hay página anterior", config.tab::closeTabWhenNoMoreBackHistory, R.string.settings_title_back_key_behavior),
            si(Iconos.preguntas, "Preguntar al cerrar", null, config.tab::confirmTabClose, R.string.setting_title_confirm_tab_close),
        )),
        GrupoDeAjustes("Direcciones", listOf(
            si(Iconos.trapeador, "Limpiar lo que pegas", "Quita lo que viene antes del http", config.browser::shouldTrimInputUrl, R.string.setting_title_trim_input_url),
            si(Iconos.sinRastro, "Quitar rastreadores", "Como utm_source, en los enlaces", config.browser::shouldPruneQueryParameters, R.string.setting_title_prune_query_parameter),
            si(Iconos.arrastra, "Arrastrar un enlace", "Lo llevas a la opción sin soltar", config.touch::enableDragUrlToAction, R.string.setting_title_enable_url_drag_to_action),
            si(Iconos.marcador, "Favoritos al escribir", "Salen entre las sugerencias", config.browser::showBookmarksInInputBar, R.string.setting_title_show_bookmarks_input_bar),
            lista(Iconos.compartir, "Apretar largo en Compartir", null, config.browser::shareLongPressAction, listOf("Copia el enlace", "Lo manda a la última app"), R.string.setting_title_share_long_press),
        )),
        GrupoDeAjustes("Video y música", listOf(
            si(Iconos.solo, "Empiezan solos", null, config.browser::enableVideoAutoplay, R.string.setting_title_video_autoplay),
            si(Iconos.completa, "Siempre en pantalla completa", null, config.browser::enableVideoAutoFullscreen, R.string.setting_title_video_auto_fullscreen),
            si(Iconos.ventanita, "Ventanita al salir", "El video se achica y te sigue", config.browser::enableVideoPip, R.string.setting_title_video_pip),
            si(Iconos.audifonos, "Seguir sonando", "Con otra app o la pantalla apagada", config.browser::continueMedia, R.string.media_continue),
        )),
        GrupoDeAjustes("Teclas y toques", listOf(
            si(Iconos.teclado, "Atajos de teclado Vi", "Con un teclado conectado", config.browser::enableViBinding, R.string.setting_title_vi_binding),
            si(Iconos.noTocar, "Sin toques largos al pasar página", "Dejar apretada una zona de toque no hace nada", config.touch::disableLongPressTouchArea, R.string.setting_title_disable_long_press_toucharea),
            si(Iconos.arribaAbajo, "Pasar página con ↑ y ↓", "Sirve con un control Bluetooth", config.touch::useUpDownPageTurn, R.string.setting_title_useUpDown),
            si(Iconos.repetir, "Deslizar para recargar", "Desde lo más alto de la página", config.browser::enablePullToRefresh, R.string.setting_title_enable_pull_to_refresh),
        )),
        GrupoDeAjustes("La pantalla", listOf(
            si(Iconos.sol, "No dejar que se apague", "Mientras tienes abierto el navegador", config.ui::keepAwake, R.string.setting_title_screen_awake),
            si(Iconos.renglones, "Acomodar el texto al acercar", "Los renglones caben en la pantalla", config.display::enableZoomTextWrapReflow, R.string.setting_title_text_wrap_reflow),
            si(Iconos.pellizco, "Acercar en pantalla completa", "Con dos dedos, también los videos", config.display::zoomInCustomView, R.string.setting_title_zoom_in_custom_view),
        )),
        GrupoDeAjustes("Seguridad y carga", listOf(
            si(Iconos.alerta, "Avisar si un sitio no es seguro", "Cuando falla su certificado", config.browser::enableCertificateErrorDialog, R.string.setting_title_enable_ssl_error_dialog),
            si(Iconos.rapido, "Usar primero lo ya bajado", "Las páginas abren más rápido", config.browser::webLoadCacheFirst, R.string.setting_title_enable_web_cache),
        )),
    )

    private fun gestos() = listOf(
        GrupoDeAjustes("Pasar página tocando", listOf(
            si(Iconos.tocar, "Zonas de toque", "Tocas la pantalla y sube o baja la página", config.touch::enableTouchTurn, R.string.toggle_touch_turn_page),
            gesto(Iconos.subir, "Tocar la de subir", config.touch::upClickGesture, R.string.setting_touch_up_click),
            gesto(Iconos.subeMas, "Dejar apretada la de subir", config.touch::upLongClickGesture, R.string.setting_touch_up_long_click),
            gesto(Iconos.baja, "Tocar la de bajar", config.touch::downClickGesture, R.string.setting_touch_down_click),
            gesto(Iconos.bajaMas, "Dejar apretada la de bajar", config.touch::downLongClickGesture, R.string.setting_touch_down_long_click),
            si(Iconos.marco, "Ver sus bordes", null, config.touch::touchAreaHint, R.string.show_touch_area_hint),
            si(Iconos.tecladoAbajo, "Esconderlas al escribir", null, config.touch::hideTouchAreaWhenInput, R.string.hie_touch_area_when_input),
            si(Iconos.arribaAbajo, "Al revés", "La de subir baja, y la de bajar sube", config.touch::switchTouchAreaAction, R.string.switch_touch_area_action),
            si(Iconos.ladoALado, "Dejar apretado como ← y →", null, config.touch::longClickAsArrowKey, R.string.enable_touch_area_as_arrow_key),
        )),
        GrupoDeAjustes("Teclas de volumen", listOf(
            si(Iconos.voz, "Pasar página con el volumen", null, config.touch::volumePageTurn, R.string.volume_page_turn),
            si(Iconos.atras, "Dos veces para volver", "Una sola pasa la página", config.touch::volumeDoubleClickBack, R.string.volume_double_click_back),
        )),
        GrupoDeAjustes("Deslizar con dos dedos", listOf(
            si(Iconos.arrastra, "Usar dos dedos", "Cada lado hace lo que elijas", config.touch::isMultitouchEnabled, R.string.setting_multitouch_use_title),
            gesto(Iconos.deslizaArriba, "Hacia arriba", config.touch::multitouchUp, R.string.setting_gesture_up),
            gesto(Iconos.deslizaAbajo, "Hacia abajo", config.touch::multitouchDown, R.string.setting_gesture_down),
            gesto(Iconos.deslizaIzquierda, "Hacia la izquierda", config.touch::multitouchLeft, R.string.setting_gesture_left),
            gesto(Iconos.deslizaDerecha, "Hacia la derecha", config.touch::multitouchRight, R.string.setting_gesture_right),
        )),
    )

    private fun buscador() = listOf(
        GrupoDeAjustes("Al buscar", listOf(
            lista(Iconos.buscar, "Tu buscador", null, MOTORES.map(activity::getString) + "Otro, el que tú pongas", ORDEN.indexOf(config.browser.searchEngine.toIntOrNull() ?: 0), R.string.setting_title_search_engine) {
                config.browser.searchEngine = "${ORDEN[it]}"
            },
            valor(Iconos.editar, "Otro buscador", "Su dirección, hasta donde va lo que buscas", "Dirección", config.browser::searchEngineUrl, R.string.setting_title_searchEngine),
            si(Iconos.foco, "Sugerencias", "Mientras escribes", config.browser::enableSearchSuggestion, R.string.setting_title_search_suggestion),
        )),
        GrupoDeAjustes("Desde otras apps", listOf(
            valor(Iconos.cadena, "Con qué se busca lo que mandan", "Una dirección; vacía, usa tu buscador", "Dirección", config.browser::processTextUrl, R.string.setting_title_process_text, "Con tu buscador"),
            si(Iconos.pestanas, "En la misma pestaña", "En vez de abrir otra cada vez", config.browser::isExternalSearchInSameTab, R.string.setting_title_search_in_same_tab),
        )),
        GrupoDeAjustes("Pantalla dividida", listOf(
            hacer(Iconos.dividir, "Búsquedas divididas", "Abren al lado de la página, desde el menú del texto", R.string.setting_title_split_search_setting) { permitidos(WhiteListType.SplitSearch) },
        )),
    )

    // ── Sitios y datos ───────────────────────────────────────────────────

    private fun sitios() = listOf(
        GrupoDeAjustes("Uno por uno", listOf(
            hacer(Iconos.lista, "Sitios con permisos propios", "Los ves, los cambias o los quitas", R.string.setting_title_site_rules) { ir(SiteRuleListActivity::class.java) },
        )),
        GrupoDeAjustes("En todos los sitios", listOf(
            si(Iconos.imagen, "Imágenes", "Sin ellas gastas menos datos", config.browser::enableImages, R.string.setting_title_images),
            si(Iconos.nube, "Contenido de otros sitios", "Lo que una página trae de otra parte", config.browser::enableRemoteAccess, R.string.setting_title_remote),
            si(Iconos.lugar, "Tu ubicación", "Los sitios la piden, y tú dices si sí", config.browser::shareLocation, R.string.setting_title_location),
            si(Iconos.nota, "Rellenar formularios", "Con lo que ya escribiste antes", config.browser::autoFillForm, R.string.setting_title_auto_fill_form),
            si(Iconos.ahorro, "Pedir páginas livianas", "Los sitios que pueden mandan menos datos", config.browser::enableSaveData, R.string.setting_title_save_data),
            lista(Iconos.historial, "Guardar el historial", null, config.tab::saveHistoryMode, listOf("Al abrir la página", "Al cerrar la pestaña", "Nunca"), R.string.setting_title_history),
            si(Iconos.bicho, "Revisar páginas desde una computadora", "Para quien hace páginas web", config.browser::debugWebView, R.string.setting_title_debug),
        )),
        GrupoDeAjustes("Anuncios", listOf(
            si(Iconos.escudoLleno, "Bloquear anuncios", "Y a los rastreadores", config.browser::adBlock, R.string.setting_title_adblock),
            hacer(Iconos.repetir, "Listas del bloqueador", "Las actualizas o agregas otras", R.string.setting_title_update_adblock) { ir(AdBlockSettingActivity::class.java) },
            hacer(Iconos.permitido, "Sitios con anuncios", "Donde sí los dejas salir", R.string.setting_title_whitelist) { permitidos(WhiteListType.Adblock) },
        )),
        GrupoDeAjustes("JavaScript", listOf(
            si(Iconos.js, "JavaScript", "Sin él, muchas páginas no funcionan", config.browser::enableJavascript, R.string.setting_title_javascript),
            hacer(Iconos.permitido, "Sitios que sí pueden usarlo", "Cuando está apagado para todos", R.string.setting_title_whitelistJS) { permitidos(WhiteListType.Javascript) },
            hacer(Iconos.codigo, "Guiones", "Código tuyo en las páginas, como en Tampermonkey", R.string.setting_title_userscripts) { ir(UserScriptListActivity::class.java) },
        )),
        GrupoDeAjustes("Cookies", listOf(
            si(Iconos.galletaIcono, "Cookies", "Con ellas los sitios se acuerdan de ti", config.browser::cookies, R.string.setting_title_cookie),
            hacer(Iconos.permitido, "Sitios que sí pueden guardarlas", "Cuando están apagadas para todos", R.string.setting_title_whitelistCookie) { permitidos(WhiteListType.Cookie) },
        )),
    )

    private fun borrar() = listOf(
        GrupoDeAjustes("Al salir", listOf(
            si(Iconos.salir, "Borrar cada vez que sales", "Se va todo lo que marques aquí abajo", config::clearWhenQuit, R.string.clear_title_quit),
            si(Iconos.guardadoRapido, "Lo ya bajado", "La caché de las páginas", config::clearCache, R.string.clear_title_cache),
            si(Iconos.historial, "El historial", null, config::clearHistory, R.string.clear_title_history),
            si(Iconos.galletaIcono, "Las cookies", "Todas: tendrás que volver a iniciar sesión", config::clearCookies, R.string.clear_title_cookie),
            si(Iconos.base, "Lo que guardan los sitios", "Como borradores o partidas de juegos", config::clearIndexedDB, R.string.clear_title_indexedDB),
        )),
        GrupoDeAjustes("Empezar de cero", listOf(
            hacer(Iconos.borrar, "Borrar toda la base de datos", "Favoritos, historial, páginas guardadas y listas", R.string.clear_title_deleteDatabase) {
                abrir(Ventana.Pregunta(
                    "¿Borro toda la base de datos?",
                    "Se van tus favoritos, el historial, las páginas guardadas y los permisos de cada sitio. No se puede deshacer. Tus ajustes se quedan.",
                    "Borrar", activity::deleteAllData,
                ))
            },
        )),
    )

    private fun copia() = listOf(
        GrupoDeAjustes("Todo lo tuyo", listOf(
            hacer(Iconos.exportar, "Exportar", "Historial, favoritos y ajustes, en un archivo", R.string.setting_title_export_appData, activity::exportAppData),
            hacer(Iconos.descargar, "Importar", "Desde un archivo que ya exportaste", R.string.setting_title_import_appData, activity::importAppData),
            hacer(Iconos.ondas, "Mandar a otro celular", "Por el mismo wifi", R.string.setting_title_share_appData, activity::shareAppData),
            hacer(Iconos.respaldo, "Recibir de otro celular", "Por el mismo wifi", R.string.setting_title_receive_appData, activity::receiveAppData),
        )),
        GrupoDeAjustes("Solo una parte", listOf(
            hacer(Iconos.marcador, "Exportar favoritos", null, R.string.setting_title_export_bookmarks, activity::exportBookmarks),
            hacer(Iconos.marcadorLleno, "Importar favoritos", null, R.string.setting_title_import_bookmarks, activity::importBookmarks),
            hacer(Iconos.codigo, "Exportar guiones", null, R.string.setting_title_export_userscripts, activity::exportUserscripts),
            hacer(Iconos.codigo, "Importar guiones", null, R.string.setting_title_import_userscripts, activity::importUserscripts),
        )),
    )

    // ── Lo demás ─────────────────────────────────────────────────────────

    private fun varios() = listOf(
        GrupoDeAjustes("Al leer", listOf(
            lista(Iconos.resaltador, "Color para resaltar", null, config.display::highlightStyle, listOf("Subrayado", "Amarillo", "Verde", "Azul", "Rosado"), R.string.setting_title_highlight_style),
            lista(Iconos.traducir, "Cómo se ve la traducción", null, config.translation::textStyle, listOf("Igual que el texto", "Con borde de rayitas", "Con una línea al lado", "En gris", "En negrita"), R.string.setting_title_translation_style),
            lista(
                Iconos.subtitulos, "Segundo subtítulo de YouTube", "Sale debajo del que ya tiene el video", listOf("Ninguno") + TranslationLanguage.entries.map { it.enEspanol().mayuscula() },
                TranslationLanguage.entries.indexOfFirst { it.value == config.tts.dualCaptionLocale } + 1, R.string.setting_dual_caption,
            ) { config.tts.dualCaptionLocale = if (it == 0) "" else TranslationLanguage.entries[it - 1].value },
        )),
        GrupoDeAjustes("Tu página", listOf(
            valor(Iconos.casa, "Dirección de tu página", "La que se abre al empezar", "Dirección", config::favoriteUrl, R.string.setting_title_edit_homepage),
        )),
        GrupoDeAjustes("Cómo te presentas a los sitios", listOf(
            si(Iconos.insignia, "Usar otro nombre de navegador", "Lo que se conoce como agente de usuario", config.browser::enableCustomUserAgent, R.string.setting_title_userAgent_toggle),
            valor(Iconos.editar, "Ese nombre", "El agente de usuario completo", "Agente de usuario", config.browser::customUserAgent, R.string.setting_title_userAgent),
        )),
    )

    private fun acerca() = listOf(
        GrupoDeAjustes("EinkBro, la base de Luna Web", listOf(
            hacer(Iconos.historial, "Sus cambios", "Lo nuevo de cada versión", R.string.changelogs) { activity.openLink(activity.getString(R.string.changelog_url)) },
            hacer(Iconos.gente, "Quiénes lo hicieron", "La gente detrás de EinkBro", R.string.contributors) { activity.openLink("https://github.com/plateaukao/einkbro/blob/main/CONTRIBUTORS.md") },
        )),
    )

    private fun nombreDe(codigo: String) = Locale.forLanguageTag(codigo).getDisplayName(Locale("es")).mayuscula()

    private fun String.mayuscula() = replaceFirstChar { it.uppercase() }

    companion object {
        const val MANUAL = "https://plateaukao.github.io/einkbro/guide.html#overview"

        private val IDIOMAS = listOf(
            "af", "ar", "ca", "cs", "da", "de", "el", "en", "es", "fi", "fr", "he", "hu", "in", "it", "ja", "ko", "nl", "no", "pl", "pt",
            "ro", "ru", "sat", "sr", "tr", "uk", "vi", "zh-Hant", "zh-Hans",
        )

        /** Los buscadores en el orden de SearchEngine, menos el propio, que va al final. */
        private val MOTORES = listOf(
            R.string.setting_summary_search_engine_startpage, R.string.setting_summary_search_engine_startpage_de, R.string.setting_summary_search_engine_baidu,
            R.string.setting_summary_search_engine_bing, R.string.setting_summary_search_engine_duckduckgo, R.string.setting_summary_search_engine_google,
            R.string.setting_summary_search_engine_searx, R.string.setting_summary_search_engine_qwant, R.string.setting_summary_search_engine_ecosia,
            R.string.setting_summary_search_engine_yandex,
        )
        private const val PROPIO = 9
        private val ORDEN = (0..8) + 10 + PROPIO
    }
}
