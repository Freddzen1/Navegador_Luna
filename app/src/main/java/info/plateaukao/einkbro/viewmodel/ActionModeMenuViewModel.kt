package info.plateaukao.einkbro.viewmodel

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Point
import android.view.ActionMode
import androidx.compose.material.icons.Icons
import info.plateaukao.einkbro.view.compose.icons.outlined.EditNote
import info.plateaukao.einkbro.view.compose.icons.outlined.RecordVoiceOver
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.preference.HighlightStyle
import info.plateaukao.einkbro.unit.ShareUtil
import info.plateaukao.einkbro.view.data.MenuInfo
import info.plateaukao.einkbro.view.data.toMenuInfo
import info.plateaukao.einkbro.view.dialog.compose.HighlightStyleDialogFragment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
class ActionModeMenuViewModel(
    private val configManager: ConfigManager,
) : ViewModel() {

    private var actionMode: ActionMode? = null
    private val _clickedPoint = MutableStateFlow(Point(100, 100))
    val clickedPoint: StateFlow<Point> = _clickedPoint.asStateFlow()

    private val _selectedText = MutableStateFlow("")
    val selectedText: StateFlow<String> = _selectedText.asStateFlow()

    private val _actionModeMenuState =
        MutableStateFlow(ActionModeMenuState.Idle as ActionModeMenuState)
    val actionModeMenuState: StateFlow<ActionModeMenuState> = _actionModeMenuState.asStateFlow()

    val showIcons: Boolean
        get() = configManager.ui.showActionMenuIcons

    var menuInfos: MutableState<List<MenuInfo>> = mutableStateOf(emptyList())

    private val _shouldShow = MutableStateFlow(false)
    val shouldShow: StateFlow<Boolean> = _shouldShow.asStateFlow()

    fun isInActionMode(): Boolean = actionMode != null || _shouldShow.value

    fun updateActionMode(actionMode: ActionMode?) {
        this.actionMode = actionMode
        if (actionMode == null) {
            finish()
        }
    }

    fun updateMenuInfos(
        context: Context,
        withLuna: Boolean,
    ) {
        menuInfos.value = getAllProcessTextMenuInfos(
            context,
            context.packageManager,
            withLuna,
        )
    }

    fun finish() {
        actionMode?.finish()
        actionMode = null
        _shouldShow.value = false
        _actionModeMenuState.value = ActionModeMenuState.Idle
    }

    fun updateSelectedText(text: String) {
        _selectedText.value = text
    }

    fun updateClickedPoint(point: Point) {
        _clickedPoint.value = point
    }

    fun hide() {
        _shouldShow.value = false
    }

    fun show() {
        _shouldShow.value = true
    }

    private fun getAllProcessTextMenuInfos(
        context: Context,
        packageManager: PackageManager,
        withLuna: Boolean,
    ): List<MenuInfo> {
        val intent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val resolveInfos = packageManager.queryIntentActivities(intent, 0)

        val menuInfos = resolveInfos.map { it.toMenuInfo(packageManager) }.toMutableList()

        menuInfos.add(
            0,
            MenuInfo(
                context.getString(R.string.read_from_here),
                imageVector = Icons.Outlined.RecordVoiceOver,
                action = { _actionModeMenuState.value = ActionModeMenuState.ReadFromHere }
            )
        )
        if (withLuna) {
            menuInfos.add(
                0,
                MenuInfo(
                    context.getString(R.string.translate),
                    drawable = ContextCompat.getDrawable(context, R.drawable.ic_translate),
                    action = { _actionModeMenuState.value = ActionModeMenuState.Translate }
                )
            )
        }
        menuInfos.add(
            0,
            MenuInfo(
                context.getString(R.string.select_paragraph),
                drawable = ContextCompat.getDrawable(context, R.drawable.ic_paragraph),
                closeMenu = false,
                action = {
                    _actionModeMenuState.value = ActionModeMenuState.SelectParagraph
                }
            )
        )
        menuInfos.add(
            0,
            MenuInfo(
                context.getString(R.string.select_sentence),
                drawable = ContextCompat.getDrawable(context, R.drawable.ic_reselect),
                closeMenu = false,
                action = {
                    _actionModeMenuState.value = ActionModeMenuState.SelectSentence
                }
            )
        )
        menuInfos.add(
            0,
            MenuInfo(
                context.getString(android.R.string.copy),
                drawable = ContextCompat.getDrawable(context, R.drawable.ic_copy),
                action = {
                    val processedText = selectedText.value.replace("\\n", "\n")
                    ShareUtil.copyToClipboard(context, processedText)
                    finish()
                }
            )
        )
        if (configManager.splitSearchItemInfoList.isNotEmpty()) {
            configManager.splitSearchItemInfoList.forEach { itemInfo ->
                menuInfos.add(
                    MenuInfo(
                        itemInfo.title,
                        drawable = ContextCompat.getDrawable(context, R.drawable.ic_split_screen),
                        action = {
                            _actionModeMenuState.value =
                                ActionModeMenuState.SplitSearch(itemInfo.stringPattern)
                        }
                    )
                )
            }
        }
        menuInfos.add(
            MenuInfo(
                context.getString(R.string.highlight),
                imageVector = Icons.Outlined.EditNote,
                action = {
                    _actionModeMenuState.value =
                        ActionModeMenuState.HighlightText(configManager.display.highlightStyle)
                },
                longClickAction = {
                    hide()
                    HighlightStyleDialogFragment(
                        clickedPoint.value,
                        okAction = { style ->
                            _actionModeMenuState.value = ActionModeMenuState.Idle
                            configManager.display.highlightStyle = style
                            _actionModeMenuState.value = ActionModeMenuState.HighlightText(style)
                        },
                        onDismissAction = {
                            finish()
                        }
                    ).show((context as FragmentActivity).supportFragmentManager, "highlight")
                }
            )
        )

        return menuInfos
    }
}

sealed class ActionModeMenuState {
    data object Idle : ActionModeMenuState()
    data object Translate : ActionModeMenuState()
    data object ReadFromHere: ActionModeMenuState()
    class SplitSearch(val stringFormat: String) : ActionModeMenuState()
    class Tts(val text: String) : ActionModeMenuState()
    class HighlightText(val highlightStyle: HighlightStyle) : ActionModeMenuState()
    data object SelectSentence : ActionModeMenuState()
    data object SelectParagraph : ActionModeMenuState()
}
