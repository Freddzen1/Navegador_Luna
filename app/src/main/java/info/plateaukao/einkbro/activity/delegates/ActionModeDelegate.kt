package info.plateaukao.einkbro.activity.delegates

import info.plateaukao.einkbro.unit.ShareUtil
import info.plateaukao.einkbro.luna.ui.MenuDelTexto
import info.plateaukao.einkbro.luna.ui.DelTexto
import info.plateaukao.einkbro.luna.ui.DeOtraApp
import info.plateaukao.einkbro.luna.ui.AIRE_DEL_TEXTO
import info.plateaukao.einkbro.luna.TemaDeLuna
import info.plateaukao.einkbro.activity.DictActivity
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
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
    private val translateSelection: () -> Unit,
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

                    Copy -> {
                        ShareUtil.copyToClipboard(activity, actionModeMenuViewModel.selectedText.value)
                        clearSelection()
                    }

                    Search -> openWith(Intent(Intent.ACTION_PROCESS_TEXT).setClass(activity, DictActivity::class.java))
                    is OpenWith -> openWith(state.intent)

                    Translate -> {
                        translateSelection()
                        clearSelection()
                    }

                    is ActionModeMenuState.ReadFromHere -> {
                        readFromThisSentence()
                        actionModeMenuViewModel.finish()
                    }

                    is SplitSearch -> {
                        splitSearchViewModel.state = state
                        val selectedText = actionModeMenuViewModel.selectedText.value
                        toggleSplitScreen(splitSearchViewModel.getUrl(selectedText))
                        clearSelection()
                    }

                    is Tts -> {
                        IntentUnit.tts(activity, state.text)
                        actionModeMenuViewModel.finish()
                    }

                    // The menu stays, so the same one can be asked for again.
                    is SelectSentence -> {
                        getFocusedWebView().selectSentence(browserState.longPressPoint)
                        actionModeMenuViewModel.perform(Idle)
                    }

                    is SelectParagraph -> {
                        getFocusedWebView().selectParagraph(browserState.longPressPoint)
                        actionModeMenuViewModel.perform(Idle)
                    }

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
            val selected = HelperUnit.unescapeJava(ebWebView.getSelectedText())
            ebWebView.removeTextSelection()
            val fullText = ebWebView.getRawText()
            val startIndex = fullText.indexOf(selected.lineSequence().first().trim())
            // What is outside the article (a menu, a caption) is read by itself.
            ttsViewModel.readArticle(if (startIndex < 0) selected else fullText.substring(startIndex), ebWebView.title.orEmpty())
        }
    }

    private fun openWith(intent: Intent) {
        activity.startActivity(
            intent.putExtra(Intent.EXTRA_PROCESS_TEXT, actionModeMenuViewModel.selectedText.value)
                .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        )
        clearSelection()
    }

    private fun clearSelection() {
        getFocusedWebView().removeTextSelection()
        actionModeMenuViewModel.finish()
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
            showActionModeView()
        }
    }

    private fun isInSplitSearchMode(): Boolean =
        splitSearchViewModel.state != null && isTwoPaneSecondPaneDisplayed()

    private var isTwoPaneSecondPaneDisplayed: () -> Boolean = { false }

    fun setTwoPaneChecker(checker: () -> Boolean) {
        isTwoPaneSecondPaneDisplayed = checker
    }

    private fun showActionModeView() {
        actionModeMenuViewModel.updateOtherActions(activity)
        if (actionModeView == null) {
            actionModeView = ComposeView(activity).apply {
                id = View.generateViewId()
                setContent { TemaDeLuna(null, null) { SelectionMenu() } }
                // It grows and shrinks with the list of other apps.
                addOnLayoutChangeListener { view, _, top, _, bottom, _, oldTop, _, oldBottom ->
                    if (bottom - top != oldBottom - oldTop) view.post { placeActionModeView(view, actionModeMenuViewModel.clickedPoint.value) }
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

    @Composable
    private fun SelectionMenu() {
        val visible by actionModeMenuViewModel.shouldShow.collectAsState()
        val others by actionModeMenuViewModel.otherActions.collectAsState()
        MenuDelTexto(
            visible,
            remember(visible) { config.display.highlightStyle.ordinal },
            remember(visible) { config.ui.showActionMenuIcons },
            remember(others) {
                others.map { other ->
                    DeOtraApp(other.title, other.drawable?.toBitmap(96, 96)?.asImageBitmap()) {
                        actionModeMenuViewModel.perform(if (other.splitSearch != null) SplitSearch(other.splitSearch) else OpenWith(other.intent ?: return@DeOtraApp))
                    }
                }
            },
            alResaltar = {
                config.display.highlightStyle = HighlightStyle.entries[it]
                actionModeMenuViewModel.perform(HighlightText(config.display.highlightStyle))
            },
        ) {
            actionModeMenuViewModel.perform(
                when (it) {
                    DelTexto.Copiar -> Copy
                    DelTexto.Traducir -> Translate
                    DelTexto.Buscar -> Search
                    DelTexto.Escuchar -> ReadFromHere
                    DelTexto.Oracion -> SelectSentence
                    DelTexto.Parrafo -> SelectParagraph
                }
            )
        }
    }

    /**
     * Puts the selection menu above the selected text, where the hand dragging
     * the selection handles is not in the way; [belowPoint] (under the
     * selection) is the fallback when there is no room above. The page starts
     * below the clock, and the menu brings some air around it for its shadow.
     */
    private fun placeActionModeView(view: View, belowPoint: Point) {
        val root = browserState.binding.root
        val air = view.resources.displayMetrics.density * AIRE_DEL_TEXTO.value
        val pageTop = IntArray(2).also { getFocusedWebView().getLocationInWindow(it) }[1] -
            IntArray(2).also { root.getLocationInWindow(it) }[1]
        val above = pageTop + selectionTopPx - ViewUnit.dpToPixel(SELECTION_GAP_DP) - view.height + air
        val below = pageTop + belowPoint.y + ViewUnit.dpToPixel(HANDLE_DP) - air
        // The bar floats over the last stretch of the page.
        val lowest = root.height - root.paddingBottom - ViewUnit.dpToPixel(BAR_DP) - view.height + air
        view.x = (root.width - view.width) / 2f
        view.y = if (above + air >= root.paddingTop) above else minOf(below, lowest).coerceAtLeast(root.paddingTop - air)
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
        // The handles, or a whole sentence, changed what is selected.
        if (actionModeMenuViewModel.shouldShow.value) activity.lifecycleScope.launch {
            val text = HelperUnit.unescapeJava(getFocusedWebView().getSelectedText())
            if (text.isNotBlank()) actionModeMenuViewModel.updateSelectedText(text)
        }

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

        /** What the selection handles take under the text. */
        private const val HANDLE_DP = 16

        private const val BAR_DP = 96
    }
}
