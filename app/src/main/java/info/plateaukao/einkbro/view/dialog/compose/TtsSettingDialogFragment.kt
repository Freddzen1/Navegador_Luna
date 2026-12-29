package info.plateaukao.einkbro.view.dialog.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import info.plateaukao.einkbro.view.compose.icons.filled.SkipNext
import info.plateaukao.einkbro.view.compose.icons.filled.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.fragment.app.activityViewModels
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.service.TtsManager
import info.plateaukao.einkbro.unit.IntentUnit
import info.plateaukao.einkbro.unit.ViewUnit
import info.plateaukao.einkbro.view.EBToast
import info.plateaukao.einkbro.view.compose.MyTheme
import info.plateaukao.einkbro.view.compose.SelectableText
import info.plateaukao.einkbro.view.dialog.TtsLanguageDialog
import info.plateaukao.einkbro.viewmodel.TtsReadingState
import info.plateaukao.einkbro.viewmodel.TtsReadingState.IDLE
import info.plateaukao.einkbro.viewmodel.TtsViewModel
import org.koin.core.component.inject
import java.util.Locale

class TtsSettingDialogFragment : ComposeDialogFragment() {
    private val ttsManager: TtsManager by inject()
    private val ttsViewModel: TtsViewModel by activityViewModels()

    @Composable
    override fun Content() {
        val ttsSpeedValue = remember { mutableIntStateOf(config.tts.ttsSpeedValue) }
        val readProgress = ttsViewModel.readProgress.collectAsState()
        val readingState = ttsViewModel.readingState.collectAsState()
        val currentReadingContent = ttsViewModel.currentReadingContent.collectAsState()
        val showReadingContext = ttsViewModel.showCurrentText.collectAsState()

        Column(
            modifier = Modifier
                .padding(top = 8.dp, start = 8.dp, end = 8.dp)
                .width(IntrinsicSize.Max)
        ) {
            if (readingState.value != IDLE && showReadingContext.value) {
                Text(
                    currentReadingContent.value,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 300.dp)
                        .padding(vertical = 6.dp),
                    color = MaterialTheme.colors.onBackground
                )
            } else {
                MainTtsSettingDialog(
                    selectedLocale = config.tts.ttsLocale,
                    selectedSpeedValue = ttsSpeedValue.value,
                    onSpeedValueClick = { config.tts.ttsSpeedValue = it; ttsSpeedValue.value = it },
                    showLocaleDialog = { TtsLanguageDialog(requireContext()).show(ttsManager.getAvailableLanguages()) },
                )
            }
            TtsDialogButtonBar(
                readingState = readingState.value,
                showNextButton = ttsViewModel.hasNextArticle(),
                readProgress = { readProgress.value.toString() },
                nextArticleAction = ttsViewModel::nextArticle,
                gotoSettingAction = { IntentUnit.gotoSystemTtsSettings(requireActivity()) },
                stopAction = ttsViewModel::reset,
                addToReadListAction = this@TtsSettingDialogFragment::readCurrentArticle,
                dismissAction = ::dismiss,
                clickProgressAction = { ttsViewModel.toggleShowCurrentText() }
            )
        }
    }

    private fun readCurrentArticle() {
        IntentUnit.readCurrentArticle(requireActivity())
        EBToast.show(requireContext(), R.string.added_to_read_list)
    }
}

private val speedRateValueList = listOf(
    75,
    100,
    125,
)

private val speedRateValueList2 = listOf(
    150,
    175,
    200
)

@Composable
private fun MainTtsSettingDialog(
    selectedLocale: Locale,
    selectedSpeedValue: Int,
    onSpeedValueClick: (Int) -> Unit,
    showLocaleDialog: () -> Unit,
) {
    Column(
        modifier = Modifier
            .padding(top = 8.dp, start = 8.dp, end = 8.dp)
            .width(IntrinsicSize.Max)
    ) {
        SystemLanguageSelection(selectedLocale, showLocaleDialog)
        ReadingSpeedSelection(selectedSpeedValue, onSpeedValueClick)
        if (!ViewUnit.isTablet(LocalContext.current)) {
            ReadingSpeedSelection2ndRow(selectedSpeedValue, onSpeedValueClick)
        }
    }
}

@Composable
private fun ReadingSpeedSelection2ndRow(selectedSpeedValue: Int, onSpeedValueClick: (Int) -> Unit) {
    Row {
        speedRateValueList2.map { speedRate ->
            val isSelect = selectedSpeedValue == speedRate
            SelectableText(
                modifier = Modifier
                    .padding(horizontal = 1.dp, vertical = 3.dp),
                selected = isSelect,
                text = "$speedRate%",
            ) {
                onSpeedValueClick(speedRate)
            }
        }
    }
}

@Composable
private fun ReadingSpeedSelection(selectedSpeedValue: Int, onSpeedValueClick: (Int) -> Unit) {
    Text(
        stringResource(id = R.string.read_speed),
        modifier = Modifier.padding(vertical = 6.dp),
        color = MaterialTheme.colors.onBackground,
        style = MaterialTheme.typography.h6,
        fontWeight = FontWeight.Bold,
    )
    Row {
        speedRateValueList.map { speedRate ->
            val isSelect = selectedSpeedValue == speedRate
            SelectableText(
                modifier = Modifier
                    .padding(horizontal = 1.dp, vertical = 3.dp),
                selected = isSelect,
                text = "$speedRate%",
            ) {
                onSpeedValueClick(speedRate)
            }
        }
        if (ViewUnit.isTablet(LocalContext.current)) {
            speedRateValueList2.map { speedRate ->
                val isSelect = selectedSpeedValue == speedRate
                SelectableText(
                    modifier = Modifier
                        .padding(horizontal = 1.dp, vertical = 3.dp),
                    selected = isSelect,
                    text = "$speedRate%",
                ) {
                    onSpeedValueClick(speedRate)
                }
            }
        }
    }
}

@Composable
private fun SystemLanguageSelection(selectedLocale: Locale, showLocaleDialog: () -> Unit) {
    Text(
        stringResource(id = R.string.setting_tts_locale),
        modifier = Modifier.padding(vertical = 6.dp),
        color = MaterialTheme.colors.onBackground,
        style = MaterialTheme.typography.h6,
        fontWeight = FontWeight.Bold,
    )
    SelectableText(
        modifier = Modifier.padding(horizontal = 1.dp, vertical = 3.dp),
        selected = true, text = selectedLocale.displayName
    ) {
        showLocaleDialog()
    }
}

@Composable
fun TtsDialogButtonBar(
    readingState: TtsReadingState,
    showNextButton: Boolean = false,
    // Lambda so the per-tick progress state is read only in this scope; the
    // whole dialog (which re-reads config, incl. a JSON parse) must not
    // recompose on every TTS progress tick.
    readProgress: () -> String,
    nextArticleAction: () -> Unit,
    stopAction: () -> Unit,
    addToReadListAction: () -> Unit,
    gotoSettingAction: () -> Unit,
    dismissAction: () -> Unit,
    clickProgressAction: () -> Unit,
) {
    Column {
        HorizontalSeparator()
        Row(
            modifier = Modifier
                .wrapContentHeight()
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            if (readingState != IDLE) {
                Text(
                    readProgress(),
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .clickable { clickProgressAction() },
                    color = MaterialTheme.colors.primary
                )
                VerticalSeparator()
                IconButton(
                    onClick = addToReadListAction,
                    modifier = Modifier.wrapContentWidth()
                ) {
                    Icon(
                        Icons.Default.Add,
                        "Add to read list",
                        tint = MaterialTheme.colors.primary
                    )
                }
                if (showNextButton) {
                    IconButton(
                        onClick = nextArticleAction,
                        modifier = Modifier.wrapContentWidth()
                    ) {
                        Icon(
                            Icons.Filled.SkipNext,
                            "Next Article",
                            tint = MaterialTheme.colors.primary
                        )
                    }
                }
                IconButton(
                    onClick = stopAction,
                    modifier = Modifier.wrapContentWidth()
                ) {
                    Icon(
                        Icons.Default.Stop,
                        "Stop",
                        tint = MaterialTheme.colors.primary
                    )
                }
            }
            TextButton(
                modifier = Modifier.wrapContentWidth(),
                onClick = gotoSettingAction
            ) {
                Text(
                    stringResource(id = R.string.system_settings),
                    color = MaterialTheme.colors.primary
                )
            }
            if (readingState == IDLE) {
                IconButton(
                    onClick = addToReadListAction,
                    modifier = Modifier.wrapContentWidth()
                ) {
                    Icon(
                        Icons.Default.PlayArrow,
                        "pause or resume",
                        tint = MaterialTheme.colors.primary
                    )
                }
            }
            TextButton(
                modifier = Modifier.wrapContentWidth(),
                onClick = dismissAction
            ) {
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    "Stop",
                    tint = MaterialTheme.colors.primary
                )
            }
        }
    }
}

@Preview(widthDp = 600, showBackground = true)
@Composable
fun PreviewMainTtsDialog() {
    MyTheme {
        MainTtsSettingDialog(
            selectedLocale = Locale.US,
            selectedSpeedValue = 100,
            onSpeedValueClick = {},
            showLocaleDialog = {},
        )
    }
}
