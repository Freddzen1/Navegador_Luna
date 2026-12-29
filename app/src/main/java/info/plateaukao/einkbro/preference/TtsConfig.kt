package info.plateaukao.einkbro.preference

import android.content.SharedPreferences
import androidx.core.content.edit
import java.util.Locale

class TtsConfig(private val sp: SharedPreferences) {

    private val K_TTS_LOCALE = "sp_tts_locale"
    var ttsLocale: Locale
        get() = Locale(
            sp.getString(K_TTS_LOCALE, Locale.getDefault().language) ?: Locale.getDefault().language
        )
        set(value) {
            sp.edit { putString(K_TTS_LOCALE, value.language) }
        }

    var ttsSpeedValue: Int
        get() = sp.getString(K_TTS_SPEED_VALUE, "100")?.toInt() ?: 100
        set(value) {
            sp.edit { putString(K_TTS_SPEED_VALUE, value.toString()) }
        }

    var ttsShowCurrentText by BooleanPreference(sp, "K_TTS_SHOW_CURRENT_TEXT", false)

    var dualCaptionLocale by StringPreference(sp, K_DUAL_CAPTION_LOCALE, "")

    companion object {
        const val K_TTS_SPEED_VALUE = "sp_tts_speed"
        const val K_DUAL_CAPTION_LOCALE = "sp_dual_caption_locale"
    }
}
