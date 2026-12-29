package info.plateaukao.einkbro.activity.delegates

import android.content.Intent
import android.graphics.Point
import android.view.ActionMode
import android.view.View
import android.view.View.INVISIBLE
import android.view.View.VISIBLE
import android.view.ViewGroup
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import info.plateaukao.einkbro.activity.BrowserState
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.preference.HighlightStyle
import info.plateaukao.einkbro.unit.HelperUnit
import info.plateaukao.einkbro.unit.IntentUnit
import info.plateaukao.einkbro.unit.ViewUnit
import info.plateaukao.einkbro.view.EBWebView
import info.plateaukao.einkbro.view.MainActivityLayout
import info.plateaukao.einkbro.view.compose.MyTheme
import info.plateaukao.einkbro.view.dialog.compose.ActionModeMenu
import info.plateaukao.einkbro.viewmodel.ActionModeMenuState
import info.plateaukao.einkbro.viewmodel.ActionModeMenuState.*
import info.plateaukao.einkbro.viewmodel.ActionModeMenuViewModel
import info.plateaukao.einkbro.viewmodel.SplitSearchViewModel
import info.plateaukao.einkbro.viewmodel.TtsViewModel
import info.plateaukao.einkbro.database.Article
import info.plateaukao.einkbro.database.BookmarkManager
import info.plateaukao.einkbro.database.Highlight
import kotlinx.coroutines.launch

class ActionModeDelegate(
    private val activity: FragmentActivity,
    private val config: ConfigManager,
    private val browserState: BrowserState,
    private val actionModeMenuViewModel: ActionModeMenuViewModel,
    private val ttsViewModel: TtsViewModel,
    private val splitSearchViewModel: SplitSearchViewModel,
    private val remoteConnViewModel: info.plateaukao.einkbro.viewmodel.RemoteConnViewModel,
    private val externalSearchViewModel: info.plateaukao.einkbro.viewmodel.ExternalSearchViewModel,
    private val bookmarkManager: BookmarkManager,
    private val getFocusedWebView: () -> EBWebView,
    private val toggleSplitScreen: (url: String?) -> Unit,
) {
    private var actionModeView: View? = null

    /** Top edge of the current text selection, px in the root layout. */
    private var selectionTopPx = 0

    fun initActionModeViewModel() {
        activity.lifecycleScope.launch {
            actionModeMenuViewModel.actionModeMenuState.collect { state ->
                when (state) {
                    is HighlightText -> {
                        activity.lifecycleScope.launch {
                            highlightText(state.highlightStyle)
                            actionModeMenuViewModel.finish()
                        }
                    }

                    Translate -> {
                        // Luna does it, in her panel.
                        browserState.cara?.traducir(actionModeMenuViewModel.selectedText.value.replace("\\n", "\n"))
                        getFocusedWebView().removeTextSelection()
                        actionModeMenuViewModel.finish()
                    }

                    is ActionModeMenuState.ReadFromHere -> readFromThisSentence()

                    is SplitSearch -> {
                        splitSearchViewModel.state = state
                        val selectedText = actionModeMenuViewModel.selectedText.value
                        toggleSplitScreen(splitSearchViewModel.getUrl(selectedText))
                        actionModeMenuViewModel.finish()
                    }

                    is Tts -> {
                        IntentUnit.tts(activity, state.text)
                        actionModeMenuViewModel.finish()
                    }

                    is SelectSentence -> getFocusedWebView().selectSentence(browserState.longPressPoint)
                    is SelectParagraph -> getFocusedWebView().selectParagraph(browserState.longPressPoint)
                    Idle -> Unit
                }
            }
        }

        activity.lifecycleScope.launch {
            actionModeMenuViewModel.clickedPoint.collect { point ->
                val view = actionModeView ?: return@collect
                placeActionModeView(view, point)
            }
        }

        activity.lifecycleScope.launch {
            actionModeMenuViewModel.shouldShow.collect { shouldShow ->
                val view = actionModeView ?: return@collect
                if (shouldShow) {
                    val point = actionModeMenuViewModel.clickedPoint.value
                    if (view.width == 0 || view.height == 0) {
                        view.post {
                            placeActionModeView(view, point)
                            view.visibility = VISIBLE
                        }
                    } else {
                        placeActionModeView(view, point)
                        view.visibility = VISIBLE
                    }
                } else {
                    view.visibility = INVISIBLE
                }
            }
        }
    }

    private fun readFromThisSentence() {
        activity.lifecycleScope.launch {
            val ebWebView = browserState.ebWebView
            val selectedSentence = ebWebView.getSelectedText()
            val fullText = ebWebView.getRawText()
            val startIndex = fullText.indexOf(selectedSentence)
            ttsViewModel.readArticle(fullText.substring(startIndex), ebWebView.title.orEmpty())
        }
    }

    private suspend fun highlightText(highlightStyle: HighlightStyle) {
        val focusedWebView = getFocusedWebView()
        focusedWebView.highlightTextSelection(highlightStyle)

        val url = focusedWebView.url.orEmpty()
        val title = focusedWebView.title.orEmpty()
        val article = Article(title, url, System.currentTimeMillis(), "")

        val articleInDb =
            bookmarkManager.getArticleByUrl(url) ?: bookmarkManager.insertArticle(article)

        val selectedText = actionModeMenuViewModel.selectedText.value
        val highlight = Highlight(articleInDb.id, selectedText)
        bookmarkManager.insertHighlight(highlight)
    }

    fun onActionModeStarted(mode: ActionMode) {
        val isTextEditMode = ViewUnit.isTextEditMode(activity, mode.menu)
        if (isTextEditMode || (config.ui.showDefaultActionMenu && !remoteConnViewModel.isSendingTextSearch)) {
            if (!actionModeMenuViewModel.isInActionMode()) {
                actionModeMenuViewModel.updateActionMode(mode)
            }
            return
        }

        if (!actionModeMenuViewModel.isInActionMode() || remoteConnViewModel.isSendingTextSearch || isInSplitSearchMode()) {
            actionModeMenuViewModel.updateActionMode(mode)
            mode.hide(1000000)
            mode.menu.clear()
            mode.finish()

            activity.lifecycleScope.launch {
                val webView = getFocusedWebView()
                showSelectionActions(webView, webView.getSelectedText())
            }
        }
        mode.menu.clear()
    }

    fun onMouseSelection(webView: EBWebView) {
        if (config.ui.showDefaultActionMenu && !remoteConnViewModel.isSendingTextSearch) return
        activity.lifecycleScope.launch {
            if (webView.isEditingText()) {
                actionModeMenuViewModel.hide()
                return@launch
            }
            val text = webView.getSelectedText()
            if (webView !== getFocusedWebView()) return@launch
            if (text.isBlank()) {
                actionModeMenuViewModel.finish()
            } else {
                showSelectionActions(webView, text)
            }
        }
    }

    private suspend fun showSelectionActions(webView: EBWebView, selectedText: String) {
        if (remoteConnViewModel.isSendingTextSearch) {
            remoteConnViewModel.sendTextSearch(externalSearchViewModel.generateSearchUrl(selectedText))
        } else if (!config.ui.showDefaultActionMenu && isInSplitSearchMode()) {
            toggleSplitScreen(splitSearchViewModel.getUrl(selectedText))
        } else {
            actionModeMenuViewModel.updateSelectedText(HelperUnit.unescapeJava(selectedText))
            showActionModeView { getFocusedWebView().removeTextSelection() }
        }
    }

    private fun isInSplitSearchMode(): Boolean =
        splitSearchViewModel.state != null && isTwoPaneSecondPaneDisplayed()

    private var isTwoPaneSecondPaneDisplayed: () -> Boolean = { false }

    fun setTwoPaneChecker(checker: () -> Boolean) {
        isTwoPaneSecondPaneDisplayed = checker
    }

    private fun showActionModeView(clearSelectionAction: () -> Unit) {
        actionModeMenuViewModel.updateMenuInfos(activity, withLuna = browserState.cara != null)
        if (actionModeView == null) {
            actionModeView = ComposeView(activity).apply {
                id = View.generateViewId()
                setContent {
                    val text by actionModeMenuViewModel.selectedText.collectAsState()
                    MyTheme {
                        ActionModeMenu(
                            actionModeMenuViewModel.menuInfos,
                            actionModeMenuViewModel.showIcons,
                        ) { intent ->
                            if (intent != null) {
                                context.startActivity(intent.apply {
                                    putExtra(Intent.EXTRA_PROCESS_TEXT, text)
                                    putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                                })
                            }
                            clearSelectionAction()
                            actionModeMenuViewModel.updateActionMode(null)
                        }
                    }
                }
            }
            actionModeView?.layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            actionModeView?.visibility = INVISIBLE
            browserState.binding.root.addView(actionModeView)
        }

        actionModeMenuViewModel.show()
    }

    /**
     * Puts the selection menu above the selected text, where the hand dragging
     * the selection handles is not in the way; [belowPoint] (under the
     * selection) is the fallback when there is no room above.
     */
    private fun placeActionModeView(view: View, belowPoint: Point) {
        // updateViewPosition offsets the view by 10dp, so subtract it here to
        // end up SELECTION_GAP_DP above the selection, mirroring the gap below.
        val aboveY = selectionTopPx - view.height -
            ViewUnit.dpToPixel(SELECTION_GAP_DP + 10).toInt()
        val point = if (view.height > 0 && aboveY >= 0) Point(belowPoint.x, aboveY) else belowPoint
        ViewUnit.updateViewPosition(view, point)
    }

    fun updateSelectionRect(left: Float, top: Float, right: Float, bottom: Float) {
        selectionTopPx = ViewUnit.dpToPixel(top.toInt()).toInt()
        val newPoint = Point(
            ViewUnit.dpToPixel(right.toInt()).toInt(),
            ViewUnit.dpToPixel(bottom.toInt() + SELECTION_GAP_DP).toInt()
        )
        if (kotlin.math.abs(newPoint.x - actionModeMenuViewModel.clickedPoint.value.x) > ViewUnit.dpToPixel(15) ||
            kotlin.math.abs(newPoint.y - actionModeMenuViewModel.clickedPoint.value.y) > ViewUnit.dpToPixel(15)
        ) {
            actionModeView?.visibility = INVISIBLE
        }
        actionModeMenuViewModel.updateClickedPoint(newPoint)

        browserState.longPressPoint = Point(
            ViewUnit.dpToPixel(left.toInt() - 1).toInt(),
            ViewUnit.dpToPixel(top.toInt() + 1).toInt()
        )
    }

    fun onActionModeFinished(mode: ActionMode?) {
        mode?.hide(1000000)
        actionModeMenuViewModel.updateActionMode(null)
    }

    fun isActionModeActive(): Boolean = actionModeMenuViewModel.isInActionMode()

    fun dismissActionMode() {
        browserState.ebWebView.removeTextSelection()
        actionModeMenuViewModel.updateActionMode(null)
    }

    fun onPause() {
        actionModeMenuViewModel.finish()
    }

    val actionModeViewRef: View?
        get() = actionModeView

    companion object {
        /** Space between the selection and the menu, above or below it. */
        private const val SELECTION_GAP_DP = 16
    }
}
