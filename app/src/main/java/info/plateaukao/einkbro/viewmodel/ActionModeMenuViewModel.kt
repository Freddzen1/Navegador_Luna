package info.plateaukao.einkbro.viewmodel

import android.content.Context
import android.content.Intent
import android.graphics.Point
import android.view.ActionMode
import androidx.lifecycle.ViewModel
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.preference.HighlightStyle
import info.plateaukao.einkbro.view.data.MenuInfo
import info.plateaukao.einkbro.view.data.toMenuInfo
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

    /** What the other apps can do with the text, and the split searches. */
    private val _otherActions = MutableStateFlow(emptyList<MenuInfo>())
    val otherActions: StateFlow<List<MenuInfo>> = _otherActions.asStateFlow()

    private val _shouldShow = MutableStateFlow(false)
    val shouldShow: StateFlow<Boolean> = _shouldShow.asStateFlow()

    fun isInActionMode(): Boolean = actionMode != null || _shouldShow.value

    fun updateActionMode(actionMode: ActionMode?) {
        this.actionMode = actionMode
        if (actionMode == null) {
            finish()
        }
    }

    fun updateOtherActions(context: Context) {
        val intent = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
        _otherActions.value = context.packageManager.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map { it.toMenuInfo(context.packageManager) } +
            configManager.splitSearchItemInfoList.map { MenuInfo(it.title, splitSearch = it.stringPattern) }
    }

    fun perform(action: ActionModeMenuState) {
        _actionModeMenuState.value = action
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

}

sealed class ActionModeMenuState {
    data object Idle : ActionModeMenuState()
    data object Copy : ActionModeMenuState()
    data object Translate : ActionModeMenuState()
    data object Search : ActionModeMenuState()
    class OpenWith(val intent: Intent) : ActionModeMenuState()
    data object ReadFromHere: ActionModeMenuState()
    class SplitSearch(val stringFormat: String) : ActionModeMenuState()
    class Tts(val text: String) : ActionModeMenuState()
    class HighlightText(val highlightStyle: HighlightStyle) : ActionModeMenuState()
    data object SelectSentence : ActionModeMenuState()
    data object SelectParagraph : ActionModeMenuState()
}
