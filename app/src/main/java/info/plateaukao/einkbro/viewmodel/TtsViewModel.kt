package info.plateaukao.einkbro.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.preference.toggle
import info.plateaukao.einkbro.service.TtsManager
import info.plateaukao.einkbro.service.TtsNotificationAction
import info.plateaukao.einkbro.service.TtsNotificationManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale


class TtsViewModel(
    private val config: ConfigManager,
    private val ttsManager: TtsManager,
    private val ttsNotificationManager: TtsNotificationManager,
) : ViewModel() {

    private var pageTitle: String = ""

    private val _readProgress = MutableStateFlow(ReadProgress(0, 0, 0))
    val readProgress: StateFlow<ReadProgress> get() = _readProgress

    private val _readingState = MutableStateFlow(TtsReadingState.IDLE)
    val readingState: StateFlow<TtsReadingState> get() = _readingState

    private val _showCurrentText = MutableStateFlow(config.tts.ttsShowCurrentText)
    val showCurrentText: StateFlow<Boolean> get() = _showCurrentText

    private val articlesToBeRead: MutableList<String> = mutableListOf()

    private val _currentReadingContent = MutableStateFlow("")
    val currentReadingContent: StateFlow<String> get() = _currentReadingContent

    init {
        viewModelScope.launch {
            ttsNotificationManager.actionFlow.collect { action ->
                when (action) {
                    TtsNotificationAction.PLAY_PAUSE -> Unit // the phone's voice can't pause
                    TtsNotificationAction.STOP -> stop()
                    TtsNotificationAction.CLOSE -> reset()
                }
            }
        }
    }

    fun readArticle(text: String, title: String = "") {
        if (title.isNotEmpty()) {
            pageTitle = title
        }

        articlesToBeRead.add(text)
        if (isReading()) {
            updateReadProgress()
            return
        } else {
            _readingState.value = TtsReadingState.PREPARING
            updateNotification()
        }

        viewModelScope.launch {
            while (articlesToBeRead.isNotEmpty()) {
                val article = articlesToBeRead.removeAt(0)
                if (article.isEmpty()) continue

                Log.d("TtsViewModel", "readArticle: $article")
                updateReadProgress()
                readBySystemTts(article)
            }

            _currentReadingContent.value = ""
            _readProgress.value = ReadProgress(0, 0, 0)
            _readingState.value = TtsReadingState.IDLE
            updateNotification()
        }
    }

    private suspend fun readBySystemTts(text: String) {
        _readingState.value = TtsReadingState.PLAYING
        updateNotification()
        ttsManager.readText(
            text,
            onProgress = { index, total, currentContent ->
                updateReadProgress(index, total, currentContent)
            },
        )
    }

    private fun updateReadProgress(
        index: Int = _readProgress.value.index,
        total: Int = _readProgress.value.total,
        text: String? = null,
        articleLeftCount: Int = articlesToBeRead.size,
    ) {
        _readProgress.value = ReadProgress(index, total, articleLeftCount)
        text?.let {
            _currentReadingContent.value = it
        }
        updateNotification()
    }

    fun setSpeechRate(rate: Float) = ttsManager.setSpeechRate(rate)

    fun hasNextArticle(): Boolean = articlesToBeRead.isNotEmpty()

    fun nextArticle() {
        stop()
    }

    fun reset() {
        articlesToBeRead.clear()
        stop()
        _currentReadingContent.value = ""
        _readingState.value = TtsReadingState.IDLE
        pageTitle = ""
        ttsNotificationManager.dismissNotification()
    }

    fun stop() {
        ttsManager.stopReading()
    }

    fun isReading(): Boolean = _readingState.value != TtsReadingState.IDLE

    private fun updateNotification() {
        ttsNotificationManager.updateNotification(
            title = pageTitle,
            readingState = _readingState.value,
            progress = _readProgress.value.toString(),
            currentText = _currentReadingContent.value,
        )
    }

    fun toggleShowCurrentText() {
        config.tts::ttsShowCurrentText.toggle()
        _showCurrentText.value = config.tts.ttsShowCurrentText
    }

    fun getAvailableLanguages(): List<Locale> = ttsManager.getAvailableLanguages()

}

enum class TtsReadingState {
    PREPARING, PLAYING, PAUSED, IDLE
}

data class ReadProgress(val index: Int, val total: Int, val articleLeftCount: Int) {
    override fun toString(): String {
        if (total == 0) return "($articleLeftCount)"

        return "$index/$total " +
                if (articleLeftCount > 0) {
                    "($articleLeftCount)"
                } else {
                    ""
                }
    }
}
