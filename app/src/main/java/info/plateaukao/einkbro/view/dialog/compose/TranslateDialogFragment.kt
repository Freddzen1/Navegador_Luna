package info.plateaukao.einkbro.view.dialog.compose

import android.content.DialogInterface
import android.graphics.Point
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.unit.ShareUtil
import info.plateaukao.einkbro.unit.ViewUnit
import info.plateaukao.einkbro.view.compose.icons.filled.ContentCopy
import info.plateaukao.einkbro.view.dialog.TranslationLanguageDialog
import info.plateaukao.einkbro.viewmodel.TranslationViewModel
import info.plateaukao.einkbro.viewmodel.TranslationViewModel.Result
import kotlinx.coroutines.launch

/** The translation of the selected text, next to it; it can be dragged out of the way. */
class TranslateDialogFragment(
    private val translationViewModel: TranslationViewModel,
    private val anchorPoint: Point,
) : DraggableComposeDialogFragment() {

    @Composable
    override fun Content() = TranslateResponse(translationViewModel, this::chooseLanguage) { dismiss() }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        translationViewModel.cancel()
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            if (ViewUnit.isWideLayout(requireContext())) {
                setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            } else {
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                attributes = attributes.also { it.x = 0 }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        super.onCreateView(inflater, container, savedInstanceState).also { setupDialogPosition(anchorPoint) }

    private fun chooseLanguage() {
        lifecycleScope.launch {
            if (TranslationLanguageDialog(requireActivity()).show() != null) translationViewModel.translate()
        }
    }
}

@Composable
private fun TranslateResponse(viewModel: TranslationViewModel, onLanguageClick: () -> Unit, onClose: () -> Unit) {
    val original by viewModel.original.collectAsState()
    val result by viewModel.result.collectAsState()
    var showOriginal by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val answer = when (val r = result) {
        Result.Waiting -> "…"
        Result.Failed -> stringResource(R.string.translation_failed)
        is Result.Done -> r.text
    }

    Column(
        Modifier
            .padding(top = 6.dp, start = 6.dp, end = 6.dp)
            .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.8).dp)
    ) {
        Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            PanelIcon(Icons.Default.ContentCopy, stringResource(android.R.string.copy)) { ShareUtil.copyToClipboard(context, answer) }
            PanelIcon(ImageVector.vectorResource(R.drawable.ic_translate_google), stringResource(R.string.translation_language), onClick = onLanguageClick)
            PanelIcon(if (showOriginal) Icons.Default.KeyboardArrowUp else Icons.Outlined.Info, "Info", 10.dp) { showOriginal = !showOriginal }
            PanelIcon(Icons.Default.Close, "Close", onClick = onClose)
        }
        Column(
            Modifier
                .defaultMinSize(minWidth = 300.dp)
                .width(IntrinsicSize.Max)
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            if (showOriginal) {
                Text(original, Modifier.padding(10.dp).fillMaxWidth(), color = MaterialTheme.colors.onBackground)
                HorizontalSeparator()
            }
            Text(answer, Modifier.padding(10.dp).fillMaxWidth(), color = MaterialTheme.colors.onBackground)
        }
        Box(Modifier.padding(10.dp).fillMaxWidth(), Alignment.Center) {
            Box(Modifier.width(100.dp).height(4.dp).background(Color.Gray, RoundedCornerShape(50)))
        }
    }
}

@Composable
private fun PanelIcon(icon: ImageVector, description: String, inset: Dp = 5.dp, onClick: () -> Unit) = Icon(
    icon, description, Modifier.size(40.dp).padding(inset).clickable(onClick = onClick), MaterialTheme.colors.onBackground,
)
