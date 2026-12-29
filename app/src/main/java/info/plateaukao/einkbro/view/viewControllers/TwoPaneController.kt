package info.plateaukao.einkbro.view.viewControllers

import android.app.Activity
import android.view.View.INVISIBLE
import android.view.View.VISIBLE
import android.widget.RelativeLayout
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.view.TranslationPanelView
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.preference.toggle
import info.plateaukao.einkbro.unit.BrowserUnit
import info.plateaukao.einkbro.view.EBWebView
import info.plateaukao.einkbro.view.EBWebView.OnScrollChangeListener
import info.plateaukao.einkbro.view.Orientation
import info.plateaukao.einkbro.view.TwoPaneLayout
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import info.plateaukao.einkbro.view.ThemedBorders

class TwoPaneController(
    private val activity: Activity,
    private val translationPanel: TranslationPanelView,
    private val twoPaneLayout: TwoPaneLayout,
    private val onTranslationClosed: () -> Unit,
) : KoinComponent {
    private val config: ConfigManager by inject()
    private var isWebViewCreated = false
    private val webView: EBWebView by lazy {
        isWebViewCreated = true
        EBWebView(activity, null).apply {
            setScrollChangeListener(object : OnScrollChangeListener {
                override fun onScrollChange(scrollY: Int, oldScrollY: Int) {
                    if (kotlin.math.abs(scrollY - oldScrollY) > 10) {
                        hideControlButtons()
                    }
                }
            })
        }
    }

    private var isWebViewAdded: Boolean = false

    init {
        twoPaneLayout.setOrientation(config.translation.translationOrientation)
        if (config.translation.translationPanelSwitched) twoPaneLayout.post {
            twoPaneLayout.switchPanels()
        }


        translationPanel.translationFontPlus.setOnClickListener { increaseFontSize() }
        translationPanel.translationFontMinus.setOnClickListener { decreaseFontSize() }

        translationPanel.translationClose.setOnClickListener {
            toggleTranslationWindow(
                false, onTranslationClosed
            )
        }
        translationPanel.translationClose.setOnLongClickListener {
            hideControlButtons()
            true
        }

        translationPanel.translationOrientation.setImageResource(
            if (twoPaneLayout.getOrientation() == Orientation.Vertical) R.drawable.ic_split_screen
            else R.drawable.ic_split_screen_vertical
        )

        translationPanel.translationOrientation.setOnClickListener {
            val orientation =
                if (twoPaneLayout.getOrientation() == Orientation.Vertical) Orientation.Horizontal else Orientation.Vertical
            setOrientation(orientation)
        }

        translationPanel.translationOrientation.setOnLongClickListener {
            config.translation::translationPanelSwitched.toggle()
            twoPaneLayout.switchPanels()
            true
        }

        translationPanel.linkHere.setOnClickListener {
            config.translation::twoPanelLinkHere.toggle()
            updateLinkHereView(config.translation.twoPanelLinkHere)
        }
        updateLinkHereView(config.translation.twoPanelLinkHere)

        translationPanel.syncScroll.setOnClickListener {
            config.translation::translationScrollSync.toggle()
            updateSyncScrollView(config.translation.translationScrollSync)
        }
        updateSyncScrollView(config.translation.translationScrollSync)

        translationPanel.expandedButton.setOnClickListener { showControlButtons() }
    }

    fun getSecondWebView(): EBWebView = webView

    private fun hideControlButtons() {
        translationPanel.controlsContainer.visibility = INVISIBLE
        translationPanel.expandedButton.visibility = VISIBLE
    }

    private fun showControlButtons() {
        translationPanel.controlsContainer.visibility = VISIBLE
        translationPanel.expandedButton.visibility = INVISIBLE
    }

    private fun showSecondPane() {
        if (!isWebViewAdded) {
            addWebView()
            isWebViewAdded = true
        }

        translationPanel.linkHere.visibility = VISIBLE
        twoPaneLayout.shouldShowSecondPane = true
    }

    fun showSecondPaneWithUrl(url: String) {
        showSecondPane()
        webView.loadUrl(url)
    }

    fun hideSecondPane() {
        toggleTranslationWindow(false)
    }

    fun isSecondPaneDisplayed(): Boolean = twoPaneLayout.shouldShowSecondPane

    fun scrollChange(offset: Int) {
        if (config.translation.translationScrollSync) {
            webView.scrollBy(0, offset)
            webView.scrollY = kotlin.math.max(0, webView.scrollY)
        }
    }

    private fun setOrientation(orientation: Orientation) {
        config.translation.translationOrientation = orientation
        twoPaneLayout.setOrientation(orientation)
        translationPanel.translationOrientation.setImageResource(
            if (twoPaneLayout.getOrientation() == Orientation.Vertical) R.drawable.ic_split_screen
            else R.drawable.ic_split_screen_vertical
        )
    }

    private fun updateSyncScrollView(shouldSyncScroll: Boolean = false) {
        val view = translationPanel.syncScroll
        view.background =
            if (shouldSyncScroll) ThemedBorders.selectedPanel(view.context)
            else ThemedBorders.panel(view.context)
    }

    private fun updateLinkHereView(shouldLinkHere: Boolean = false) {
        val view = translationPanel.linkHere
        view.background =
            if (shouldLinkHere) ThemedBorders.selectedPanel(view.context)
            else ThemedBorders.panel(view.context)
    }

    private fun addWebView(): EBWebView {
        val params: RelativeLayout.LayoutParams = RelativeLayout.LayoutParams(
            RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT
        )
        translationPanel.addView(webView, 0, params)

        return webView
    }

    // The second-pane WebView holds the activity; without this it leaks the
    // whole activity across recreate() (e.g. dark-mode toggle).
    fun destroy() {
        if (!isWebViewCreated) return
        translationPanel.removeView(webView)
        webView.destroy()
    }

    private fun toggleTranslationWindow(
        isEnabled: Boolean, onTranslationClosed: () -> Unit = {},
    ) {
        if (!isEnabled) {
            webView.loadUrl(BrowserUnit.URL_ABOUT_BLANK)
            twoPaneLayout.shouldShowSecondPane = false
            onTranslationClosed()
        }
    }

    private fun increaseFontSize() {
        webView.settings.textZoom += 20
    }

    private fun decreaseFontSize() {
        if (webView.settings.textZoom > 20) webView.settings.textZoom -= 20
    }
}
