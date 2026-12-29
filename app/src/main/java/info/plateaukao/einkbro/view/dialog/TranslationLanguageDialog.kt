package info.plateaukao.einkbro.view.dialog

import android.content.Context
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.util.TranslationLanguage
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.text.Collator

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
}
