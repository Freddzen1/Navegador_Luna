package info.plateaukao.einkbro.activity.delegates

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.activity.BrowserState
import info.plateaukao.einkbro.activity.isSameOriginAs
import info.plateaukao.einkbro.browser.AlbumCallback
import info.plateaukao.einkbro.browser.AlbumController
import info.plateaukao.einkbro.browser.BrowserContainer
import info.plateaukao.einkbro.browser.LazyAlbumController
import info.plateaukao.einkbro.database.BookmarkManager
import info.plateaukao.einkbro.luna.Rastro
import info.plateaukao.einkbro.preference.AlbumInfo
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.unit.BrowserUnit
import info.plateaukao.einkbro.util.Constants
import info.plateaukao.einkbro.unit.ViewUnit
import info.plateaukao.einkbro.view.EBWebView
import info.plateaukao.einkbro.view.EBToast
import info.plateaukao.einkbro.view.dialog.DialogManager
import info.plateaukao.einkbro.viewmodel.AlbumViewModel
import info.plateaukao.einkbro.viewmodel.ExternalSearchViewModel
import info.plateaukao.einkbro.view.viewControllers.ComposeToolbarViewController
import info.plateaukao.einkbro.view.viewControllers.FabImageViewController
import io.github.edsuns.adfilter.AdFilter
import kotlin.math.max
import kotlin.math.min

class TabManager(
    private val activity: FragmentActivity,
    private val config: ConfigManager,
    private val state: BrowserState,
    private val browserContainer: BrowserContainer,
    private val albumViewModel: AlbumViewModel,
    private val bookmarkManager: BookmarkManager,
    private val externalSearchViewModel: ExternalSearchViewModel,
    private val createWebView: (incognito: Boolean) -> EBWebView,
    private val createTouchListener: (EBWebView) -> View.OnTouchListener,
    private val keyHandlerSetWebView: (EBWebView) -> Unit,
    private val addHistoryAction: (String, String) -> Unit,
    private val adFilterProvider: () -> AdFilter,
    private val isActivityForeground: () -> Boolean = {
        activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val uiHandler: Handler = Handler(Looper.getMainLooper()),
) {
    private var preloadedWebView: EBWebView? = null
    private val dialogManager: DialogManager by lazy { DialogManager(activity) }

    private val saveAlbumInfoRunnable = Runnable { updateSavedAlbumInfo() }

    fun destroyPreloadedWebView() {
        preloadedWebView?.destroy()
        preloadedWebView = null
    }

    fun newATab(
        searchOnSite: Boolean,
        hideSearchPanel: () -> Unit,
        focusOnInput: () -> Unit,
    ) {
        if (searchOnSite) {
            hideSearchPanel()
        }

        when (config.tab.newTabBehavior) {
            info.plateaukao.einkbro.preference.NewTabBehavior.START_INPUT -> {
                addAlbum(activity.getString(R.string.app_name), "")
                focusOnInput()
            }

            info.plateaukao.einkbro.preference.NewTabBehavior.SHOW_HOME -> addAlbum("", config.favoriteUrl)
            info.plateaukao.einkbro.preference.NewTabBehavior.SHOW_RECENT_BOOKMARKS -> {
                addAlbum("", "")
                BrowserUnit.loadRecentlyUsedBookmarks(state.ebWebView)
            }

            info.plateaukao.einkbro.preference.NewTabBehavior.SHOW_START_PAGE ->
                addAlbum("", Constants.START_PAGE_URL)
        }
    }

    fun duplicateTab() {
        val webView = state.currentAlbumController as EBWebView
        val title = webView.title.orEmpty()
        val url = webView.url ?: return
        addAlbum(title, url)
    }

    fun addNewTab(url: String) = addAlbum(url = url)

    fun isCurrentAlbum(albumController: AlbumController): Boolean =
        state.currentAlbumController == albumController

    @SuppressLint("ClickableViewAccessibility")
    fun addAlbum(
        title: String = "",
        url: String = config.favoriteUrl,
        foreground: Boolean = true,
        incognito: Boolean = false,
        enablePreloadWebView: Boolean = true,
        lazyLoad: Boolean = false,
    ) {
        // the preloaded webview snapshots settings at creation time; desktop
        // mode may have been toggled since, so refresh the user agent
        val newWebView = takeWebView(incognito).apply {
            this.albumTitle = title
            this.incognito = incognito
            setOnTouchListener(createTouchListener(this))
        }

        if (!incognito) maybeCreateNewPreloadWebView(enablePreloadWebView, newWebView)

        updateTabPreview(newWebView, url)
        updateWebViewCount()

        loadUrlInWebView(foreground, newWebView, url, lazyLoad)

        updateSavedAlbumInfo()

        adFilterProvider().setupWebView(newWebView)
    }

    /** An incognito tab is born apart; the one kept ready already belongs to the normal side. */
    private fun takeWebView(incognito: Boolean): EBWebView =
        if (incognito) createWebView(true)
        else preloadedWebView?.also { it.updateUserAgentString() } ?: createWebView(false)

    private fun maybeCreateNewPreloadWebView(
        enablePreloadWebView: Boolean,
        newWebView: EBWebView,
    ) {
        preloadedWebView = null
        // Tener una página de repuesto abre más rápido la siguiente, pero en un celular modesto pesa más de lo que ayuda.
        if (enablePreloadWebView && !Rastro.deAPoco) {
            newWebView.postDelayed({
                if (preloadedWebView == null) {
                    preloadedWebView = createWebView(false)
                }
            }, 500)
        }
    }

    private fun updateTabPreview(newWebView: EBWebView, url: String) {
        val cached = bookmarkManager.getCachedFaviconBitmapBy(url)
        if (cached != null) {
            newWebView.setAlbumCover(cached)
        } else if (bookmarkManager.hasFaviconFor(url)) {
            activity.lifecycleScope.launch {
                val bitmap = bookmarkManager.findFaviconBitmapByAsync(url) ?: return@launch
                if (!newWebView.isWebViewDestroyed) {
                    newWebView.setAlbumCover(bitmap)
                }
            }
        }

        val album = newWebView.album
        val currentAlbumController = state.currentAlbumController
        if (currentAlbumController != null) {
            val index = browserContainer.indexOf(currentAlbumController) + 1
            browserContainer.add(newWebView, index)
            albumViewModel.addAlbum(album, index)
        } else {
            browserContainer.add(newWebView)
            albumViewModel.addAlbum(album, browserContainer.size() - 1)
        }
    }

    private fun loadUrlInWebView(
        foreground: Boolean,
        webView: EBWebView,
        url: String,
        lazyLoad: Boolean = false,
    ) {
        if (!foreground) {
            webView.deactivate()
            if (!lazyLoad && config.tab.enableWebBkgndLoad) {
                webView.loadUrl(url)
            } else {
                webView.initAlbumUrl = url
            }
        } else {
            showAlbum(webView)
            if (url.isNotEmpty() && url != BrowserUnit.URL_ABOUT_BLANK) {
                webView.loadUrl(url)
            } else if (url == BrowserUnit.URL_ABOUT_BLANK) {
            }
        }
    }

    /**
     * Adds a restored background tab without creating its WebView: the saved
     * title/url shows in the tab list, and the real EBWebView is built on
     * first activation (see [materializeIfNeeded]).
     */
    fun addRestoredTab(title: String, url: String) {
        val controller = LazyAlbumController(title, url, activity as? AlbumCallback)
        browserContainer.add(controller)
        albumViewModel.addAlbum(controller.album, browserContainer.size() - 1)
        updateWebViewCount()
        // The foreground tab's addAlbum saves mid-restore with a partial list;
        // one debounced save after the loop settles makes the list whole again.
        updateSavedAlbumInfoDebounced()
    }

    /** Swaps a [LazyAlbumController] for a real EBWebView, keeping its Album. */
    private fun materializeIfNeeded(controller: AlbumController): AlbumController {
        val lazy = controller as? LazyAlbumController ?: return controller
        val webView = takeWebView(lazy.incognito).apply {
            if (lazy.incognito) incognito = true
            setOnTouchListener(createTouchListener(this))
        }
        if (!lazy.incognito) maybeCreateNewPreloadWebView(true, webView)

        lazy.album.attachController(webView)
        webView.album = lazy.album
        webView.albumTitle = lazy.albumTitle
        webView.initAlbumUrl = lazy.initAlbumUrl
        browserContainer.replace(lazy, webView)

        adFilterProvider().setupWebView(webView)
        return webView
    }

    fun showAlbum(controller: AlbumController) {
        // A tab-list callback can outlive the tab it refers to.
        if (browserContainer.indexOf(controller) < 0) return
        @Suppress("NAME_SHADOWING")
        val controller = materializeIfNeeded(controller)
        val currentAlbumController = state.currentAlbumController
        if (currentAlbumController != null) {
            if (currentAlbumController == controller) {
                val ebWebView = state.ebWebView
                if (ebWebView.isAtTop()) {
                    ebWebView.reload()
                } else {
                    ebWebView.jumpToTop()
                }
                return
            }
            (currentAlbumController as? EBWebView)?.let { state.cara?.antesDeCambiar(it) }
            currentAlbumController.deactivate()
            // GONE views skip measure/layout/draw; a VISIBLE background tab is
            // still fully drawn on every layout pass (FrameLayout doesn't cull).
            (currentAlbumController as? View)?.visibility = View.GONE
        }

        val mainContentLayout = state.mainContentLayout
        val controllerView = controller as View
        // Keep attached tabs attached, but restore their stacking order below:
        // website popup WebViews can also be children of this layout.
        if (controllerView.parent !== mainContentLayout) {
            (controllerView.parent as? ViewGroup)?.removeView(controllerView)
            mainContentLayout.addView(
                controllerView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
        controllerView.visibility = View.VISIBLE
        controllerView.bringToFront()

        state.currentAlbumController = (controller)
        // Activation can load a restored URL and trigger callbacks immediately.
        // Publish the navigation target before any of those callbacks run.
        val newEbWebView = controller as EBWebView
        state.ebWebView = newEbWebView
        keyHandlerSetWebView(newEbWebView)
        controller.activate()

        updateSavedAlbumInfo()
        updateWebViewCount()

        state.progressBar.visibility = View.GONE
        state.progressBarVertical.visibility = View.GONE
        updateTitle()
        newEbWebView.updatePageInfo()
        // Re-apply the current style config: font/style changes made while this
        // tab was in the background only touched the foreground tab. The slot
        // update is idempotent and skips the DOM write when nothing changed.
        newEbWebView.updateCssStyle()

        externalSearchViewModel.setButtonVisibility(false)
        activity.runOnUiThread {
            syncFocusIndexToCurrentAlbum()
        }
        state.cara?.refrescar()
    }

    fun removeAlbum(albumController: AlbumController, showHome: Boolean) {
        closeTabConfirmation {
            val removeIndex = browserContainer.indexOf(albumController)
            if (removeIndex < 0) return@closeTabConfirmation
            val wasCurrent = state.currentAlbumController === albumController
            if (config.tab.isSaveHistoryWhenClose()) {
                addHistoryAction(albumController.albumTitle, albumController.albumUrl)
            }

            albumViewModel.removeAlbum(albumController.album)
            // showAlbum must never deactivate an already destroyed WebView.
            if (wasCurrent) {
                albumController.deactivate()
                state.currentAlbumController = null
            }
            browserContainer.remove(albumController)

            updateSavedAlbumInfo()
            updateWebViewCount()

            if (browserContainer.isEmpty()) {
                if (!showHome) {
                    activity.finish()
                } else {
                    addAlbum(url = config.favoriteUrl)
                }
            } else {
                if (wasCurrent) {
                    showAlbum(browserContainer[getNextAlbumIndexAfterRemoval(removeIndex)])
                } else {
                    syncFocusIndexToCurrentAlbum()
                }
            }
        }
    }

    /**
     * Handles a tab whose WebView lost its renderer (see
     * EBWebViewClient.onRenderProcessGone).
     *
     * - When the tab is active and the activity is in the foreground, swaps in a
     *   fresh EBWebView under the same Album, reloads its URL (with a crash-loop
     *   guard), and shows the reload toast.
     * - When the activity is backgrounded or the tab is in the background, parks
     *   the tab as a [LazyAlbumController] without creating a new WebView or
     *   showing a toast; the active tab is materialized on the next onResume via
     *   [recoverDeferredCurrentTab], and background tabs on next activation.
     *
     * Returns false when [crashed] is not a tab of this container.
     */
    // Album id -> time of its last renderer-crash recovery. Per tab, because one
    // renderer serves every tab, so a single kill legitimately lands here once per
    // affected tab in quick succession.
    private val crashRecoveryTimes = mutableMapOf<Int, Long>()

    fun recoverCrashedTab(crashed: EBWebView): Boolean {
        if (crashed === preloadedWebView) {
            preloadedWebView = null
            crashed.destroy()
            return true
        }
        if (browserContainer.indexOf(crashed) < 0) return false

        val album = crashed.album
        val wasCurrent = state.currentAlbumController === crashed
        val isForeground = isActivityForeground()
        val savedUrl = crashed.albumUrl.ifBlank { crashed.initAlbumUrl }

        if (!wasCurrent || !isForeground) {
            val lazy = LazyAlbumController(
                title = crashed.albumTitle,
                url = savedUrl,
                albumCallback = activity as? AlbumCallback,
                existingAlbum = album,
                incognito = crashed.incognito,
            )
            browserContainer.replace(crashed, lazy)
            if (wasCurrent) {
                state.currentAlbumController = lazy
            }
            (crashed.parent as? ViewGroup)?.removeView(crashed)
            crashed.destroy()
            updateSavedAlbumInfo()
            return true
        }

        // A page that kills its renderer on every load (chrome://crash, or one that
        // reliably exhausts memory) would otherwise reload itself forever; after a
        // quick second death the tab comes back empty instead.
        val now = clock()
        val lastRecovery = crashRecoveryTimes[album.id] ?: 0L
        val reloadUrl = if (now - lastRecovery > CRASH_LOOP_WINDOW_MS) savedUrl else ""
        crashRecoveryTimes[album.id] = now

        val replacement = takeWebView(crashed.incognito).apply {
            incognito = crashed.incognito
            setOnTouchListener(createTouchListener(this))
        }
        if (!crashed.incognito) maybeCreateNewPreloadWebView(true, replacement)

        album.attachController(replacement)
        replacement.album = album
        browserContainer.replace(crashed, replacement)
        (crashed.parent as? ViewGroup)?.removeView(crashed)
        crashed.destroy()

        adFilterProvider().setupWebView(replacement)

        // The dead tab must not be deactivated or compared against by showAlbum.
        state.currentAlbumController = null
        showAlbum(replacement)
        if (reloadUrl.isNotEmpty()) {
            replacement.loadUrl(reloadUrl)
            EBToast.show(activity, R.string.page_crashed_reloading)
        }
        return true
    }

    /**
     * Materializes the active tab if its renderer died while the activity was
     * backgrounded (see [recoverCrashedTab]). When [loadUrl] is true, the saved
     * URL is loaded (subject to the crash-loop guard); pass false when the caller
     * is about to load a different URL immediately.
     */
    fun recoverDeferredCurrentTab(loadUrl: Boolean = true): EBWebView? {
        val lazy = state.currentAlbumController as? LazyAlbumController ?: return null
        if (browserContainer.indexOf(lazy) < 0) return null

        val album = lazy.album
        val reloadUrl = if (loadUrl) {
            val now = clock()
            val lastRecovery = crashRecoveryTimes[album.id] ?: 0L
            crashRecoveryTimes[album.id] = now
            if (now - lastRecovery > CRASH_LOOP_WINDOW_MS) lazy.initAlbumUrl else ""
        } else ""

        lazy.initAlbumUrl = reloadUrl
        val replacement = materializeIfNeeded(lazy) as EBWebView
        replacement.resumeTimers()
        state.currentAlbumController = null
        showAlbum(replacement)
        return replacement
    }

    fun removeCurrentAlbum() {
        state.currentAlbumController?.let { removeAlbum(it, showHome = false) }
    }

    // Batch close: one confirmation for all tabs. Going through removeAlbum
    // per tab popped one dialog per tab and ended with loadUrl on a
    // just-destroyed WebView.
    fun closeAllTabs(onAllClosed: () -> Unit) {
        closeTabConfirmation {
            if (config.tab.isSaveHistoryWhenClose()) {
                browserContainer.list().forEach {
                    addHistoryAction(it.albumTitle, it.albumUrl)
                }
            }
            albumViewModel.clearAlbums()
            browserContainer.clear()
            state.currentAlbumController = null
            updateSavedAlbumInfo()
            updateWebViewCount()
            onAllClosed()
        }
    }

    fun updateSavedAlbumInfoDebounced() {
        uiHandler.removeCallbacks(saveAlbumInfoRunnable)
        uiHandler.postDelayed(saveAlbumInfoRunnable, SAVE_ALBUM_INFO_DEBOUNCE_MS)
    }

    fun updateSavedAlbumInfo() {
        uiHandler.removeCallbacks(saveAlbumInfoRunnable)
        if (state.isWebApp) return
        // Fall back to the last saved title while a page is still loading, so a kill
        // mid-load doesn't replace a resolved title with the "..." placeholder
        val previousTitles = config.tab.savedAlbumInfoList.associate { it.url to it.title }
        val albumControllers = browserContainer.list()
        // Incognito tabs are never written down: they would come back as normal ones.
        val savedControllers = albumControllers
            .filter { !it.isIncognito() }
            .filter { !it.albumUrl.startsWith("data") }
            .filter {
                (it.albumUrl.isNotBlank() && it.albumUrl != BrowserUnit.URL_ABOUT_BLANK) ||
                        it.initAlbumUrl.isNotBlank()
            }
        val albumInfoList = savedControllers
            .map { controller ->
                val url = controller.albumUrl.ifBlank { controller.initAlbumUrl }
                val title = controller.albumTitle
                    .takeUnless { it.isBlank() || it == EBWebView.LOADING_TITLE }
                    ?: previousTitles[url].orEmpty()
                AlbumInfo(title, url)
            }
        config.tab.savedAlbumInfoList = albumInfoList
        val current = state.currentAlbumController
        config.tab.currentAlbumIndex =
            if (current?.isIncognito() == true) {
                // The closest one to its left that is written down.
                albumControllers.take(browserContainer.indexOf(current).coerceAtLeast(0)).count { it in savedControllers }.minus(1).coerceAtLeast(0)
            } else {
                savedControllers.indexOf(current)
            }
        if (albumInfoList.isNotEmpty() && config.tab.currentAlbumIndex >= albumInfoList.size) {
            config.tab.currentAlbumIndex = albumInfoList.size - 1
        }
    }

    private fun AlbumController.isIncognito(): Boolean =
        (this as? EBWebView)?.incognito ?: (this as? LazyAlbumController)?.incognito ?: false

    fun updateWebViewCount() {
        val subScript = browserContainer.size()
        val superScript = browserContainer.indexOf(state.currentAlbumController) + 1
        val countString = ViewUnit.createCountString(superScript, subScript)
        state.composeToolbarViewController.updateTabCount(countString)
        state.fabImageViewController.updateTabCount(countString)
    }

    fun updateAlbum(url: String?) {
        if (url == null) return
        val webView = if (state.currentAlbumController is LazyAlbumController) {
            recoverDeferredCurrentTab(loadUrl = false) ?: return
        } else {
            state.currentAlbumController as? EBWebView ?: return
        }
        webView.loadUrl(url)
        updateTitle()
        updateSavedAlbumInfo()
    }

    fun updateTitle() {
        val ebWebView = state.ebWebView
        if (ebWebView === state.currentAlbumController) {
            state.composeToolbarViewController.updateTitle(ebWebView.title.orEmpty())
            if (state.isWebApp) {
                val startUri = activity.intent.data ?: return
                val uri = ebWebView.url?.let(Uri::parse)?.takeUnless { it.isSameOriginAs(startUri) }
                val port = uri?.port?.takeUnless { it == -1 }?.let { ":$it" }.orEmpty()
                // Keep external destinations visible even with the browser controls hidden.
                state.statusbarViewController.showWebAppOrigin(uri?.let { "${it.scheme}://${it.host.orEmpty()}$port" })
            }
        }
    }

    fun updateTitle(title: String?) {
        state.composeToolbarViewController.updateTitle(title.orEmpty())
    }

    fun gotoLeftTab() {
        nextAlbumController(false)?.let { showAlbum(it) }
    }

    fun gotoRightTab() {
        nextAlbumController(true)?.let { showAlbum(it) }
    }

    fun getUrlMatchedBrowser(url: String): EBWebView? {
        val matched = browserContainer.list().firstOrNull {
            it.albumUrl == url || (it.albumUrl.isBlank() && it.initAlbumUrl == url)
        } ?: return null
        return materializeIfNeeded(matched) as EBWebView
    }

    private fun getNextAlbumIndexAfterRemoval(removeIndex: Int): Int =
        if (config.tab.shouldShowNextAfterRemoveTab) min(browserContainer.size() - 1, removeIndex)
        else max(0, removeIndex - 1)

    private fun nextAlbumController(next: Boolean): AlbumController? {
        if (browserContainer.size() <= 1) {
            return state.currentAlbumController
        }

        val list = browserContainer.list()
        var index = list.indexOf(state.currentAlbumController)
        if (next) {
            index++
            if (index >= list.size) {
                return list.first()
            }
        } else {
            index--
            if (index < 0) {
                return list.last()
            }
        }
        return list[index]
    }

    private fun closeTabConfirmation(okAction: () -> Unit) {
        if (!config.tab.confirmTabClose) {
            okAction()
        } else {
            dialogManager.showOkCancelDialog(
                messageResId = R.string.toast_close_tab,
                okAction = okAction,
            )
        }
    }

    private fun syncFocusIndexToCurrentAlbum() {
        val index = browserContainer.indexOf(state.currentAlbumController)
        state.composeToolbarViewController.updateFocusIndex(index)
        albumViewModel.focusIndex.intValue = index
    }

    companion object {
        private const val CRASH_LOOP_WINDOW_MS = 10_000L
        private const val SAVE_ALBUM_INFO_DEBOUNCE_MS = 500L
    }
}
