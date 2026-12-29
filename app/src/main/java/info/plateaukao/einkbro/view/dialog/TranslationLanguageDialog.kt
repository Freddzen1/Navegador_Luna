package info.plateaukao.einkbro.view.dialog

import android.content.Context
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.util.TranslationLanguage
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.text.Collator
import java.util.Locale

class TranslationLanguageDialog(val context: Context) : KoinComponent {
    private val config: ConfigManager by inject()

    /** Asks for the language to translate to and remembers it; [current] is the one in use, if it is another. */
    suspend fun show(current: TranslationLanguage? = null): TranslationLanguage? {
        val languages = TranslationLanguage.entries.sortedWith(compareBy(Collator.getInstance()) { it.displayName() })
        val selectedIndex = ListSettingWithNameDialog(
            context,
            R.string.translation_language,
            languages.map { it.displayName() },
            languages.indexOf(current ?: config.translation.language ?: TranslationLanguage.ofPhone())
        ).show() ?: return null

        return languages[selectedIndex].also { config.translation.language = it }
    }

    suspend fun showDualCaptionLocale() {
        // add support for "None" option
        val languages = TranslationLanguage.entries.map { it.language }
            .toMutableList().apply { add(0, "None") }

        val selectedIndex = ListSettingWithNameDialog(
            context,
            R.string.setting_dual_caption,
            languages,
            getDualCaptionIndex(config.tts.dualCaptionLocale)
        ).show() ?: return

        if (selectedIndex == 0) {
            config.tts.dualCaptionLocale = ""
        } else {
            config.tts.dualCaptionLocale = TranslationLanguage.entries[selectedIndex - 1].value
        }
    }

    suspend fun showAppLocale() {
        val languages = listOf(
            "af", "ar", "ca", "cs", "da", "de", "el", "en", "es", "fi", "fr",
            "he", "hu", "in", "it", "ja", "ko", "nl", "no", "pl", "pt",
            "ro", "ru", "sat", "sr", "tr", "uk", "vi", "zh-Hant",
            "zh-Hans"
        )

        val selectedIndex = ListSettingWithNameDialog(
            context,
            R.string.setting_app_locale,
            languages.map(Locale::forLanguageTag).map(Locale::getDisplayName),
            languages.indexOf(config.uiLocaleLanguage)
        ).show() ?: return

        config.uiLocaleLanguage = languages[selectedIndex]
    }

    private fun getDualCaptionIndex(locale: String): Int =
        if (locale.isEmpty()) 0
        else TranslationLanguage.values().indexOfFirst { it.value == locale } + 1

}