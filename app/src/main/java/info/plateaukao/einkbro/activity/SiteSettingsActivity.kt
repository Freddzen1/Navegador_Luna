package info.plateaukao.einkbro.activity

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import info.plateaukao.einkbro.browser.AdBlock
import info.plateaukao.einkbro.browser.Cookie
import info.plateaukao.einkbro.browser.Javascript
import info.plateaukao.einkbro.database.DomainConfigurationData
import info.plateaukao.einkbro.database.SiteRuleKey
import info.plateaukao.einkbro.luna.Preguntas
import info.plateaukao.einkbro.luna.ponerCara
import info.plateaukao.einkbro.luna.ui.AccionesDelSitio
import info.plateaukao.einkbro.luna.ui.DatosDelSitio
import info.plateaukao.einkbro.luna.ui.DeSitio
import info.plateaukao.einkbro.luna.ui.Escena
import info.plateaukao.einkbro.luna.ui.HojaDeOpciones
import info.plateaukao.einkbro.luna.ui.HojaDePregunta
import info.plateaukao.einkbro.luna.ui.HojaDeValor
import info.plateaukao.einkbro.luna.ui.PantallaDeCodigo
import info.plateaukao.einkbro.luna.ui.PantallaDelSitio
import info.plateaukao.einkbro.luna.ui.Prestado
import info.plateaukao.einkbro.luna.ui.Regla
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.preference.FontType
import info.plateaukao.einkbro.unit.LocaleManager
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * The rules of one site, from the page's menu or from the list of rules. What is
 * being edited is one scope: the host, or a path of the current url. Everything is
 * saved on the spot; a field left alone falls through path -> host -> global.
 */
class SiteSettingsActivity : FragmentActivity(), KoinComponent, AccionesDelSitio {
    private val config: ConfigManager by inject()
    private val sp: SharedPreferences by inject()
    private val adBlock: AdBlock by inject()
    private val javascript: Javascript by inject()
    private val cookie: Cookie by inject()

    private sealed interface Sheet {
        data object Font : Sheet
        data object Offset : Sheet
        data class Ask(val question: String, val detail: String, val yes: String, val action: () -> Unit) : Sheet
    }

    private val url by lazy { intent.getStringExtra(KEY_URL).orEmpty() }
    private val host by lazy { SiteRuleKey.hostOfUrl(url).orEmpty() }
    private val candidates by lazy { SiteRuleKey.candidateKeysFor(url) }

    private var key by mutableStateOf("")
    private var lentVersion by mutableStateOf(0)
    private var rule by mutableStateOf(DomainConfigurationData(""))
    private var sheet by mutableStateOf<Sheet?>(null)
    private var editor by mutableStateOf<DeSitio?>(null)

    override fun attachBaseContext(newBase: Context) {
        if (config.uiLocaleLanguage.isNotEmpty()) {
            super.attachBaseContext(LocaleManager.setLocale(newBase, config.uiLocaleLanguage))
        } else {
            super.attachBaseContext(newBase)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (host.isEmpty()) return finish()
        // Open on the rule that is actually in effect for this page.
        open(savedInstanceState?.getString(KEY_SCOPE) ?: config.domain.matchingKeys(url).firstOrNull() ?: candidates.first())

        ponerCara(sp) { top, bottom, height ->
            BackHandler(sheet != null || editor != null) { if (sheet != null) sheet = null else editor = null }
            PantallaDelSitio(state(), this, top, bottom)
            Escena(editor) {
                PantallaDeCodigo(it.titulo, codeOf(it), top, bottom, { editor = null }) { code -> saveCode(it, code); editor = null }
            }
            Escena(sheet, clave = { it::class }) {
                val close = { sheet = null }
                when (it) {
                    Sheet.Font -> HojaDeOpciones(
                        DeSitio.Letra.titulo, null, FontType.choices.map { font -> getString(font.resId) },
                        FontType.choices.indexOf(rule.fontType ?: inherited.fontType ?: config.display.fontType), height, bottom, close,
                    ) { i -> save(rule.copy(fontType = FontType.choices[i].takeIf { font -> font != (inherited.fontType ?: config.display.fontType) })); close() }

                    Sheet.Offset -> HojaDeValor(
                        DeSitio.Reserva.titulo, "Lo que queda a la vista de la página anterior, como 80 o 10%", "Altura", rule.pageReservedOffset ?: inheritedOffset, height, bottom, close,
                    ) { v -> save(rule.copy(pageReservedOffset = v.takeIf { v.isNotBlank() && v != inheritedOffset })); close() }

                    is Sheet.Ask -> HojaDePregunta(it.question, it.detail, it.yes, height, bottom, close) { close(); it.action() }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SCOPE, key)
    }

    private fun open(newKey: String) {
        key = newKey
        // A copy: the stored rule changes only through save().
        rule = config.domain.getRuleOrNew(newKey).copy()
    }

    private fun save(new: DomainConfigurationData) {
        rule = new
        config.updateDomainConfig(new)
        setResult(RESULT_OK)
    }

    // region what each field shows

    /** What this rule would resolve to without its own values. */
    private val inherited get() = config.domain.getInheritedConfig("https://$key", key)

    private val inheritedOffset get() = inherited.pageReservedOffset ?: config.touch.pageReservedOffsetInString

    /** Every scope worth offering: the paths of this url, then other rules of the same host. */
    private fun scopes() = (candidates + config.domain.rulesForHost(host).map { it.domain } + key).distinct()

    private fun scopeName(key: String) = when {
        SiteRuleKey.pathOf(key).isEmpty() -> "Todo el sitio"
        key == candidates.last() -> "Esta página"
        else -> SiteRuleKey.pathOf(key)
    }

    private fun yes(que: DeSitio, own: Boolean?, inherited: Boolean?, global: Boolean) =
        que to Regla(own ?: inherited ?: global, propia = own != null)

    private fun state(r: DomainConfigurationData = rule): DatosDelSitio {
        lentVersion
        val up = inherited
        val keys = scopes()
        val lent = LENT.filterValues { SiteRuleKey.pathOf(key).isEmpty() && Preguntas.tieneSiempre(host, it) }.keys
        return DatosDelSitio(
            host, r.copy(shouldFixScroll = null).overrideCount + lent.size, keys.map(::scopeName), keys.indexOf(key),
            lent.associateWith { Regla(si = true, propia = true) } + mapOf(
                // What happens without a rule, whitelists included, so it doesn't lie about the site.
                yes(DeSitio.Anuncios, r.enableAdBlock, up.enableAdBlock, config.browser.adBlock && !adBlock.isWhite(url)),
                yes(DeSitio.Cookies, r.enableCookies, up.enableCookies, config.browser.cookies || cookie.isWhite(url)),
                yes(DeSitio.JavaScript, r.enableJavascript, up.enableJavascript, config.browser.enableJavascript || javascript.isWhite(url)),
                yes(DeSitio.Imagenes, r.enableImages, up.enableImages, config.browser.enableImages),
                DeSitio.Tam to Regla(valor = "${fontSize(r)} %", propia = r.fontSize != null),
                DeSitio.Letra to Regla(valor = getString((r.fontType ?: up.fontType ?: config.display.fontType).resId), propia = r.fontType != null),
                yes(DeSitio.Negrita, r.boldFontStyle, up.boldFontStyle, config.display.boldFontStyle),
                DeSitio.Grosor to Regla(valor = "${boldness(r)}", propia = r.fontBoldness != null),
                yes(DeSitio.Negra, r.blackFontStyle, up.blackFontStyle, config.display.blackFontStyle),
                yes(DeSitio.Blanco, r.shouldUseWhiteBackground, up.shouldUseWhiteBackground, false),
                yes(DeSitio.Invertir, r.shouldInvertColor, up.shouldInvertColor, false),
                yes(DeSitio.Oscura, r.webViewDarkMode, up.webViewDarkMode, false),
                yes(DeSitio.Escritorio, r.desktopMode, up.desktopMode, config.browser.desktop),
                DeSitio.Ancho to Regla(valor = width(r)?.toString() ?: "Auto", propia = r.desktopViewportWidth != null),
                yes(DeSitio.Traducir, r.shouldTranslateSite, up.shouldTranslateSite, false),
                DeSitio.Reserva to Regla(valor = r.pageReservedOffset ?: inheritedOffset, propia = r.pageReservedOffset != null),
                DeSitio.Css to Regla(r.customCssEnabled, propia = !r.customCss.isNullOrBlank()),
                DeSitio.Guion to Regla(r.postLoadJavascriptEnabled, propia = !r.postLoadJavascript.isNullOrBlank()),
            ),
        )
    }

    private fun fontSize(r: DomainConfigurationData) = r.fontSize ?: inherited.fontSize ?: config.display.fontSize
    private fun boldness(r: DomainConfigurationData) = r.fontBoldness ?: inherited.fontBoldness ?: config.display.fontBoldness
    private fun width(r: DomainConfigurationData) = r.desktopViewportWidth ?: inherited.desktopViewportWidth
    private fun codeOf(que: DeSitio) = (if (que == DeSitio.Css) rule.customCss else rule.postLoadJavascript).orEmpty()

    // endregion

    // region AccionesDelSitio

    override fun volver() = finish()

    override fun alcance(cual: Int) = open(scopes()[cual])

    /** A switch that goes back to what the site would do anyway is no longer a rule of its own. */
    override fun tocar(que: DeSitio) {
        LENT[que]?.let { return takeBack(que) }
        val r = rule
        val new = !state().reglas.getValue(que).si
        val own = new.takeIf { it != state(r.without(que)).reglas.getValue(que).si }
        when (que) {
            DeSitio.Anuncios -> save(r.copy(enableAdBlock = own))
            DeSitio.Cookies -> save(r.copy(enableCookies = own))
            DeSitio.JavaScript -> save(r.copy(enableJavascript = own))
            DeSitio.Imagenes -> save(r.copy(enableImages = own))
            DeSitio.Negrita -> save(r.copy(boldFontStyle = own))
            DeSitio.Negra -> save(r.copy(blackFontStyle = own))
            DeSitio.Blanco -> save(r.copy(shouldUseWhiteBackground = own))
            DeSitio.Invertir -> save(r.copy(shouldInvertColor = own))
            DeSitio.Oscura -> save(r.copy(webViewDarkMode = own))
            DeSitio.Escritorio -> save(r.copy(desktopMode = own))
            DeSitio.Traducir -> save(r.copy(shouldTranslateSite = own))
            DeSitio.Letra -> sheet = Sheet.Font
            DeSitio.Reserva -> sheet = Sheet.Offset
            DeSitio.Css, DeSitio.Guion -> editor = que
            DeSitio.Tam, DeSitio.Grosor, DeSitio.Ancho, DeSitio.Micro, DeSitio.Lugar -> Unit
        }
    }

    /** The microphone and the location are not part of the rules of a site: they are lent to it. */
    private fun takeBack(vararg que: DeSitio) {
        for (q in que) LENT[q]?.let { Preguntas.quitarSiempre(host, it) }
        rule = rule.copy()
        lentVersion++
        setResult(RESULT_OK)
    }

    override fun paso(que: DeSitio, mas: Boolean) {
        val r = rule
        fun next(now: Int, step: Int, range: IntRange) = (now + if (mas) step else -step).coerceIn(range)
        when (que) {
            DeSitio.Tam -> save(r.copy(fontSize = next(fontSize(r), 10, 50..250).takeIf { it != (inherited.fontSize ?: config.display.fontSize) }))
            DeSitio.Grosor -> save(r.copy(fontBoldness = next(boldness(r), 100, 500..900).takeIf { it != (inherited.fontBoldness ?: config.display.fontBoldness) }))
            DeSitio.Ancho -> save(r.copy(desktopViewportWidth = (width(r)?.let { next(it, 80, 800..2400) } ?: DEFAULT_DESKTOP_VIEWPORT_WIDTH).takeIf { it != inherited.desktopViewportWidth }))
            DeSitio.Css -> save(r.copy(customCssEnabled = mas))
            DeSitio.Guion -> save(r.copy(postLoadJavascriptEnabled = mas))
            else -> Unit
        }
    }

    override fun deshacer(que: DeSitio) {
        if (que in LENT) return takeBack(que)
        if (que == DeSitio.Css || que == DeSitio.Guion) {
            sheet = Sheet.Ask("¿Borro ese código?", "El de «${que.titulo}» de $host no se puede recuperar.", "Borrar") { save(rule.without(que)) }
        } else save(rule.without(que))
    }

    override fun todoALoGeneral() {
        val reset = { takeBack(DeSitio.Micro, DeSitio.Lugar); save(DomainConfigurationData(key, shouldFixScroll = rule.shouldFixScroll)) }
        if (codeOf(DeSitio.Css).isBlank() && codeOf(DeSitio.Guion).isBlank()) reset()
        else sheet = Sheet.Ask("¿Lo dejo como los demás?", "También se borra el código que guardaste para $host.", "Sí, todo", reset)
    }

    // endregion

    private fun DomainConfigurationData.without(que: DeSitio) = when (que) {
        DeSitio.Anuncios -> copy(enableAdBlock = null)
        DeSitio.Cookies -> copy(enableCookies = null)
        DeSitio.JavaScript -> copy(enableJavascript = null)
        DeSitio.Imagenes -> copy(enableImages = null)
        DeSitio.Tam -> copy(fontSize = null)
        DeSitio.Letra -> copy(fontType = null)
        DeSitio.Negrita -> copy(boldFontStyle = null)
        DeSitio.Grosor -> copy(fontBoldness = null)
        DeSitio.Negra -> copy(blackFontStyle = null)
        DeSitio.Blanco -> copy(shouldUseWhiteBackground = null)
        DeSitio.Invertir -> copy(shouldInvertColor = null)
        DeSitio.Oscura -> copy(webViewDarkMode = null)
        DeSitio.Escritorio -> copy(desktopMode = null)
        DeSitio.Ancho -> copy(desktopViewportWidth = null)
        DeSitio.Traducir -> copy(shouldTranslateSite = null)
        DeSitio.Reserva -> copy(pageReservedOffset = null)
        DeSitio.Css -> copy(customCss = null, customCssEnabled = true)
        DeSitio.Guion -> copy(postLoadJavascript = null, postLoadJavascriptEnabled = true)
        DeSitio.Micro, DeSitio.Lugar -> this
    }

    private fun saveCode(que: DeSitio, code: String) {
        // Newly written code is meant to take effect; saving it unchanged must not switch it back on.
        val changed = code != codeOf(que)
        if (!changed) return
        val text = code.ifBlank { null }
        save(if (que == DeSitio.Css) rule.copy(customCss = text, customCssEnabled = true) else rule.copy(postLoadJavascript = text, postLoadJavascriptEnabled = true))
    }

    companion object {
        private val LENT = mapOf(DeSitio.Micro to Prestado.Micro, DeSitio.Lugar to Prestado.Lugar)
        private const val KEY_URL = "url"
        private const val KEY_SCOPE = "scope"
        private const val DEFAULT_DESKTOP_VIEWPORT_WIDTH = 1280

        fun createIntent(context: Context, url: String) =
            Intent(context, SiteSettingsActivity::class.java).apply {
                putExtra(KEY_URL, url)
            }
    }
}
