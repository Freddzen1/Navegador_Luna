package info.plateaukao.einkbro.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import info.plateaukao.einkbro.data.remote.GoogleTranslator
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.util.TranslationLanguage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The selected text and its translation. */
class TranslationViewModel(private val config: ConfigManager) : ViewModel() {
    private val translator = GoogleTranslator()
    private var job: Job? = null

    sealed interface Result {
        data object Waiting : Result
        data object Failed : Result
        data class Done(val text: String) : Result
    }

    private val _original = MutableStateFlow("")
    val original: StateFlow<String> = _original.asStateFlow()

    private val _result = MutableStateFlow<Result>(Result.Waiting)
    val result: StateFlow<Result> = _result.asStateFlow()

    fun translate(text: String = _original.value) {
        _original.value = text
        _result.value = Result.Waiting
        job?.cancel()
        job = viewModelScope.launch {
            val chosen = config.translation.language
            val phone = TranslationLanguage.ofPhone()
            var done = translator.translate(text, chosen ?: phone)
            // Nobody asked for a language and the text is already in the phone's: the other way round.
            if (chosen == null && done != null && phone.isSameAs(done.from) && phone != TranslationLanguage.EN) {
                done = translator.translate(text, TranslationLanguage.EN)
            }
            _result.value = done?.text?.takeIf { it.isNotBlank() }?.let { Result.Done(it) } ?: Result.Failed
        }
    }

    fun cancel() { job?.cancel() }
}
