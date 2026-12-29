package info.plateaukao.einkbro.activity.delegates

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import info.plateaukao.einkbro.activity.BrowserState
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.util.TranslationLanguage
import info.plateaukao.einkbro.view.EBWebView
import info.plateaukao.einkbro.view.dialog.TranslationLanguageDialog
import info.plateaukao.einkbro.view.dialog.compose.TranslateDialogFragment
import info.plateaukao.einkbro.viewmodel.ActionModeMenuViewModel
import info.plateaukao.einkbro.viewmodel.TranslationViewModel
import kotlinx.coroutines.launch

/** Google Translate: the whole page, each paragraph under its original, or only the selected text. */
class TranslationDelegate(
    private val activity: FragmentActivity,
    private val config: ConfigManager,
    private val state: BrowserState,
    private val translationViewModel: TranslationViewModel,
    private val actionModeMenuViewModel: ActionModeMenuViewModel,
) {
    /** [asked]: the person tapped «Translate»; if not, the site is set to be always translated. */
    fun translatePage(webView: EBWebView, asked: Boolean) {
        if (webView.url?.startsWith("http") != true) return
        webView.evaluateJavascript("document.documentElement.lang") { answer ->
            val page = answer.orEmpty().trim('"')
            val chosen = config.translation.language
            val phone = TranslationLanguage.ofPhone()
            val already = webView.translateTo
            val target = already ?: chosen ?: if (phone.isSameAs(page) && phone != TranslationLanguage.EN) TranslationLanguage.EN else phone
            if (already == null && target.isSameAs(page)) {
                if (asked) state.cara?.avisarTraduccion("Esta página ya está en ${target.enEspanol()}") { chooseLanguage(webView) }
                return@evaluateJavascript
            }
            webView.translateByParagraph(target)
            if (asked) state.cara?.avisarTraduccion("Traduciendo al ${target.enEspanol()}") { chooseLanguage(webView) }
        }
    }

    private fun chooseLanguage(webView: EBWebView) {
        activity.lifecycleScope.launch {
            val language = TranslationLanguageDialog(activity).show(webView.translateTo) ?: return@launch
            webView.translateByParagraph(language)
        }
    }

    fun translateSelection() {
        translationViewModel.translate(actionModeMenuViewModel.selectedText.value.replace("\\n", "\n"))
        activity.supportFragmentManager.findFragmentByTag(DIALOG)?.let {
            activity.supportFragmentManager.beginTransaction().remove(it).commitAllowingStateLoss()
        }
        TranslateDialogFragment(translationViewModel, actionModeMenuViewModel.clickedPoint.value)
            .show(activity.supportFragmentManager, DIALOG)
    }

    private companion object { const val DIALOG = "translateDialog" }
}
