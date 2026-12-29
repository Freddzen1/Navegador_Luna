package info.plateaukao.einkbro.preference

import android.content.SharedPreferences
import androidx.core.content.edit
import info.plateaukao.einkbro.util.TranslationLanguage
import info.plateaukao.einkbro.view.Orientation

/** Google Translate, and the second pane (split screen), which was born for translations. */
class TranslationConfig(private val sp: SharedPreferences) {

    /** The language to translate to, once somebody chooses one. Until then it is the phone's. */
    var language: TranslationLanguage?
        get() = TranslationLanguage.entries.getOrNull(sp.getInt(K_TRANSLATE_LANGUAGE, -1))
        set(value) = sp.edit { if (value == null) remove(K_TRANSLATE_LANGUAGE) else putInt(K_TRANSLATE_LANGUAGE, value.ordinal) }

    /** How each translated paragraph looks under its original. */
    var textStyle: TranslationTextStyle
        get() = TranslationTextStyle.entries.getOrElse(sp.getInt(K_TRANSLATION_TEXT_STYLE, 1)) { TranslationTextStyle.DASHED_BORDER }
        set(value) = sp.edit { putInt(K_TRANSLATION_TEXT_STYLE, value.ordinal) }

    var translationOrientation: Orientation
        get() = Orientation.entries[sp.getInt(
            K_TRANSLATE_ORIENTATION,
            Orientation.Horizontal.ordinal
        )]
        set(value) {
            sp.edit { putInt(K_TRANSLATE_ORIENTATION, value.ordinal) }
        }

    var translationPanelSwitched by BooleanPreference(sp, K_TRANSLATE_PANEL_SWITCHED, false)
    var translationScrollSync by BooleanPreference(sp, K_TRANSLATE_SCROLL_SYNC, false)
    var twoPanelLinkHere by BooleanPreference(sp, K_TWO_PANE_LINK_HERE, false)

    companion object {
        const val K_TRANSLATE_LANGUAGE = "sp_translate_language"
        const val K_TRANSLATION_TEXT_STYLE = "K_TRANSLATION_TEXT_STYLE"
        const val K_TRANSLATE_ORIENTATION = "sp_translate_orientation"
        const val K_TRANSLATE_PANEL_SWITCHED = "sp_translate_panel_switched"
        const val K_TRANSLATE_SCROLL_SYNC = "sp_translate_scroll_sync"
        const val K_TWO_PANE_LINK_HERE = "sp_two_pane_link_here"
    }
}
