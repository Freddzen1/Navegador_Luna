package info.plateaukao.einkbro.view

import android.graphics.Point
import android.util.Base64
import android.webkit.ValueCallback
import android.webkit.WebView
import info.plateaukao.einkbro.preference.HighlightStyle
import info.plateaukao.einkbro.unit.HelperUnit
import info.plateaukao.einkbro.unit.HelperUnit.loadAssetFile
import java.io.IOException
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * Handles all JavaScript injection, CSS injection, and JS-based interactions for EBWebView.
 * Separates JS bridge concerns from core WebView configuration.
 */
class WebViewJsBridge(private val webView: WebView) {

    //region CSS Injection

    /**
     * Sets the CSS content of a managed, slot-identified <style> element.
     * Calling again with the same slot replaces the previous CSS instead of
     * appending another style tag; an empty [css] removes the slot, which
     * reverts to the page's own styling without a reload.
     */
    fun updateCssSlot(slot: String, css: String) {
        try {
            val encoded = Base64.encodeToString(css.toByteArray(), Base64.NO_WRAP)
            val js = loadAssetFile("update_css_slot.js")
                .replace("__SLOT_ID__", slot)
                .replace("__CSS_B64__", encoded)
            webView.evaluateJavascript(js, null)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun clearCssSlot(slot: String) = updateCssSlot(slot, "")

    //endregion

    //region JS File Evaluation

    fun evaluateJsFile(
        fileName: String,
        withPrefix: Boolean = true,
        callback: ValueCallback<String>? = null,
    ) {
        val jsContent = loadAssetFile(fileName)
        if (withPrefix) {
            webView.evaluateJavascript(jsContent.wrapJsFunction(), callback)
        } else {
            webView.evaluateJavascript(jsContent, callback)
        }
    }

    //endregion

    //region Text Selection

    suspend fun isEditingText(): Boolean = suspendCoroutine { continuation ->
        webView.evaluateJavascript(
            "(function(){var e=document.activeElement;return !!e && (e.tagName==='INPUT' || e.tagName==='TEXTAREA' || e.isContentEditable);})()"
        ) { continuation.resume(it == "true") }
    }

    suspend fun getSelectedText(): String = suspendCoroutine { continuation ->
        val js = "window.getSelection().toString();"
        webView.evaluateJavascript(js) { value ->
            continuation.resume(value.substring(1, value.length - 1))
        }
    }

    fun selectSentence(point: Point) =
        evaluateJsFile("select_sentence.js") {
            webView.postDelayed({ simulateClickAction?.invoke(point) }, 100)
        }

    fun selectParagraph(point: Point) =
        evaluateJsFile("select_paragraph.js") {
            webView.postDelayed({ simulateClickAction?.invoke(point) }, 100)
        }

    var simulateClickAction: ((Point) -> Unit)? = null

    suspend fun getSelectedTextWithContext(contextLength: Int = 10): String =
        suspendCoroutine { continuation ->
            evaluateJsFile("get_selected_text_with_context.js") { value ->
                continuation.resume(value.substring(1, value.length - 1))
            }
        }

    fun addSelectionChangeListener() = evaluateJsFile("text_selection_change.js")

    fun removeTextSelection() {
        webView.evaluateJavascript(
            "javascript:window.getSelection().removeAllRanges()",
            null
        )
    }

    //endregion

    //region Link Extraction

    suspend fun getPageLinks(): String = suspendCoroutine { continuation ->
        evaluateJsFile("extract_links.js", withPrefix = false) { value ->
            continuation.resume(value ?: "[]")
        }
    }

    //endregion

    fun downloadBlobUrl(
        blobUrl: String,
        mimeType: String,
        downloadId: String,
    ) {
        val script = loadAssetFile("blob_url_fetch.js")
            .replace("__BLOB_URL__", JSONObject.quote(blobUrl))
            .replace("__MIME_TYPE__", JSONObject.quote(mimeType))
            .replace("__DOWNLOAD_ID__", JSONObject.quote(downloadId))
        webView.evaluateJavascript(script, null)
    }

    //region Highlights

    fun highlightTextSelection(highlightStyle: HighlightStyle) {
        // Idempotent slot update: safe to call on every highlight, and unlike a
        // one-shot flag it survives navigations to a new document.
        updateCssSlot(CSS_SLOT_HIGHLIGHT, loadAssetFile("highlight.css"))

        val className = when (highlightStyle) {
            HighlightStyle.UNDERLINE -> "highlight_underline"
            HighlightStyle.BACKGROUND_YELLOW -> "highlight_yellow"
            HighlightStyle.BACKGROUND_GREEN -> "highlight_green"
            HighlightStyle.BACKGROUND_BLUE -> "highlight_blue"
            HighlightStyle.BACKGROUND_PINK -> "highlight_pink"
            else -> ""
        }

        webView.evaluateJavascript(
            String.format(loadAssetFile("text_selection_highlight.js"), className).wrapJsFunction(),
            null
        )
    }

    //endregion

    //region Reader Mode JS

    fun evaluateMozReaderModeJs(
        isVertical: Boolean = false,
        postAction: (() -> Unit)? = null,
    ) {
        updateCssSlot(
            CSS_SLOT_READER,
            loadAssetFile(if (isVertical) "verticalReaderview.css" else "readerview.css")
        )
        updateCssSlot(CSS_SLOT_VERTICAL, if (isVertical) loadAssetFile("vertical_layout.css") else "")

        val jsString = HelperUnit.getStringFromAsset("MozReadability.js") +
                "\n" + HelperUnit.getStringFromAsset("jsonld_article.js")
        webView.evaluateJavascript(jsString) {
            postAction?.invoke()
        }
    }

    /**
     * Injects the Readability library + its stylesheet into the live page so a
     * follow-up [getReaderModeBodyHtml] can extract the reader HTML without
     * entering reader mode. Only ever used for horizontal raw-HTML extraction
     * (EPUB export / save), so there is no vertical variant.
     */
    fun injectMozReaderModeJs() {
        try {
            val buffer = (loadAssetFile("MozReadability.js") +
                    "\n" + loadAssetFile("jsonld_article.js")).toByteArray()
            val cssBuffer = loadAssetFile("readerview.css").toByteArray()

            val encodedJs = Base64.encodeToString(buffer, Base64.NO_WRAP)
            val encodedCss = Base64.encodeToString(cssBuffer, Base64.NO_WRAP)
            webView.evaluateJavascript(
                "javascript:(function() {" +
                        "var parent = document.getElementsByTagName('head').item(0);" +
                        "var script = document.createElement('script');" +
                        "script.type = 'text/javascript';" +
                        "script.innerHTML = window.atob('" + encodedJs + "');" +
                        "parent.appendChild(script);" +
                        "var style = document.createElement('style');" +
                        "style.type = 'text/css';" +
                        "style.innerHTML = window.atob('" + encodedCss + "');" +
                        "parent.appendChild(style);" +
                        "window.scrollTo(0, 0);" +
                        "})()", null
            )
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    /**
     * Rewrites the viewport meta tag. Reader mode's two-column layout pins the
     * scale ("initial-scale=1.0, minimum-scale=1.0") because its horizontal
     * column overflow otherwise makes WebView zoom out to fit the whole strip
     * after an orientation change.
     */
    fun setViewportContent(content: String) {
        val js = loadAssetFile("set_viewport_content.js")
            .replace("__VIEWPORT_CONTENT__", content)
        webView.evaluateJavascript(js, null)
    }

    fun disableReaderMode() {
        // Removing the reader style slots restores the page's own layout and
        // writing mode; no counteracting CSS is needed.
        clearCssSlot(CSS_SLOT_READER)
        clearCssSlot(CSS_SLOT_VERTICAL)
        clearCssSlot(CSS_SLOT_READER_SETTINGS)
        // Undo the two-column scale pin (no-op when it was never applied:
        // entering reader mode already set the meta to width=device-width).
        setViewportContent(VIEWPORT_DEFAULT)
        webView.evaluateJavascript(loadAssetFile("disable_reader_mode.js"), null)
    }

    fun replaceWithReaderModeBody(keepExtraContent: Boolean, callback: ValueCallback<String>?) {
        webView.evaluateJavascript(
            "(function() { ${replaceWithReaderModeBodyJs(keepExtraContent)} })();",
            callback
        )
    }

    fun getReaderModeBodyHtml(keepExtraContent: Boolean, url: String?, callback: ValueCallback<String>?) {
        webView.evaluateJavascript(
            String.format(getReaderModeBodyHtmlJs(keepExtraContent), url),
            callback
        )
    }

    fun getReaderModeBodyText(keepExtraContent: Boolean, callback: ValueCallback<String>?) {
        webView.evaluateJavascript(getReaderModeBodyTextJs(keepExtraContent), callback)
    }

    //endregion

    //region Audio Mode

    fun enableAudioOnlyMode() = evaluateJsFile("audio_only_mode.js")

    fun disableAudioOnlyMode() = evaluateJsFile("audio_only_mode_off.js")

    //endregion

    companion object {
        fun String.wrapJsFunction(): String = "javascript:(function() { $this })()"

        //region CSS Slot Ids

        // The main blob recomputed by WebViewReaderHelper.updateCssStyle()
        const val CSS_SLOT_MAIN = "main"
        const val CSS_SLOT_READER = "reader"
        const val CSS_SLOT_READER_SETTINGS = "readerSettings"
        const val CSS_SLOT_VERTICAL = "vertical"

        const val VIEWPORT_DEFAULT = "width=device-width"
        const val VIEWPORT_FIXED_SCALE = "width=device-width, initial-scale=1.0, minimum-scale=1.0"
        const val CSS_SLOT_HIGHLIGHT = "highlight"

        //endregion

        //region Reader Mode JS Templates

        private fun readabilityOptions(keepExtraContent: Boolean): String {
            return if (keepExtraContent) {
                "{classesToPreserve: preservedClasses, overwriteImgSrc: true, keepExtraContent: true}"
            } else {
                "{classesToPreserve: preservedClasses, overwriteImgSrc: true}"
            }
        }

        private fun replaceWithReaderModeBodyJs(keepExtraContent: Boolean) = """
            ${if (keepExtraContent) "inlineCodeStyles();" else ""}
            var scopedDoc = (typeof getReadabilityScopedDocument === 'function') ? getReadabilityScopedDocument() : null;
            var documentClone = scopedDoc || document.cloneNode(true);
            var article = new Readability(documentClone, ${readabilityOptions(keepExtraContent)}).parse();
            document.innerHTMLCache = document.body.innerHTML;

            if (article) {
                article.readingTime = getReadingTime(article.length, document.documentElement.lang.substring(0, 2));

                document.body.outerHTML = createHtmlBodyWithUrl(article, location.href)
                disableSiteStyleSheets();

                var viewport = document.getElementsByName('viewport')[0];
                if (viewport) viewport.setAttribute('content', 'width=device-width');
            }
        """

        private fun getReaderModeBodyHtmlJs(keepExtraContent: Boolean) = """
            javascript:(function() {
                ${if (keepExtraContent) "inlineCodeStyles();" else ""}
                var scopedDoc = (typeof getReadabilityScopedDocument === 'function') ? getReadabilityScopedDocument() : null;
                var documentClone = scopedDoc || document.cloneNode(true);
                var article = new Readability(documentClone, ${readabilityOptions(keepExtraContent)}).parse();
                if (!article) return '';
                article.readingTime = getReadingTime(article.length, document.documentElement.lang.substring(0, 2));
                var bodyOuterHTML = createHtmlBodyWithUrl(article, "%s")
                var headOuterHTML = document.head.outerHTML;
                return ('<html>'+ headOuterHTML + bodyOuterHTML +'</html>');
            })()
        """

        private fun getReaderModeBodyTextJs(keepExtraContent: Boolean) = """
            javascript:(function() {
                var scopedDoc = (typeof getReadabilityScopedDocument === 'function') ? getReadabilityScopedDocument() : null;
                var documentClone = scopedDoc || document.cloneNode(true);
                var article = new Readability(documentClone, ${readabilityOptions(keepExtraContent)}).parse();
                if (!article) return '';
                var text = article.textContent;
                try {
                    // textContent runs paragraphs together: put each block on its own line.
                    var body = new DOMParser().parseFromString(article.content, 'text/html').body;
                    body.querySelectorAll('p,li,h1,h2,h3,h4,h5,h6,tr,dt,dd,blockquote,figure,figcaption,pre,div,section,br').forEach(function(e) { e.before('\n'); });
                    body.querySelectorAll('td,th').forEach(function(e) { e.before(' '); });
                    text = body.textContent.replace(/\s*\n\s*/g, '\n').trim() || text;
                } catch (e) {}
                return (article.title ? article.title + '\n' : '') + text;
            })()
        """

        //endregion

        //region CSS Constants

        const val SERIF_FONT_CSS =
            "* {\n" +
                    "font-family: serif !important;\n" +
                    "}\n"

        const val CUSTOM_FONT_CSS = """
            @font-face {
                 font-family: fontfamily;
                 font-weight: 400;
                 font-display: swap;
                 src: url('mycustomfont');
            }
            html body * {
              font-family: fontfamily, serif, popular-symbols, lite-glyphs-outlined, lite-glyphs-filled, snaptu-symbols !important;
            }
        """

        const val WHITE_BACKGROUND_CSS = """
* {
    color: #000000!important;
    border-color: #555555 !important;
    background-color: #FFFFFF !important;
}
input,select,option,button,textarea {
	border: #FFFFFF !important;
	border-color: #FFFFFF #FFFFFF #FFFFFF #FFFFFF !important;
}
input: focus,select: focus,option: focus,button: focus,textarea: focus,input: hover,select: hover,option: hover,button: hover,textarea: hover {
	border-color: #FFFFFF #FFFFFF #FFFFFF #FFFFFF !important;
}
input[type=button],input[type=submit],input[type=reset],input[type=image] {
	border-color: #FFFFFF #FFFFFF #FFFFFF #FFFFFF !important;
}
input[type=button]: focus,input[type=submit]: focus,input[type=reset]: focus,input[type=image]: focus, input[type=button]: hover,input[type=submit]: hover,input[type=reset]: hover,input[type=image]: hover {
	background: #FFFFFF !important;
	border-color: #FFFFFF #FFFFFF #FFFFFF #FFFFFF !important;
}
        """

        const val MAKE_TEXT_BLACK_CSS = """
            * {
                color: #000000 !important;
            }
            a, a * {
                color: #000000 !important;
            }
            input,select,option,button,textarea {
                color: #000000 !important;
            }
            input: focus,select: focus,option: focus,button: focus,textarea: focus,input: hover,select: hover,option: hover,button: hover,textarea: hover {
                color: #000000 !important;
            }
            input[type=button],input[type=submit],input[type=reset],input[type=image] {
                color: #000000 !important;
            }
        """

        const val BOLD_FONT_CSS = "* {\n" +
                "\tfont-weight:value !important;\n" +
                "}\n" +
                "a,a * {\n" +
                "\tfont-weight:value !important;\n" +
                "}\n" +
                "a: visited,a: visited *,a: active,a: active * {\n" +
                "\tfont-weight:value !important;\n" +
                "}\n" +
                "a: hover,a: hover * {\n" +
                "\tfont-weight:value !important;\n" +
                "}\n" +
                "input,select,option,button,textarea {\n" +
                "\tfont-weight:value !important;\n" +
                "}\n" +
                "input: focus,select: focus,option: focus,button: focus,textarea: focus,input: hover,select: hover,option: hover,button: hover,textarea: hover {\n" +
                "\tfont-weight:value !important;\n" +
                "}\n" +
                "input[type=button]: focus,input[type=submit]: focus,input[type=reset]: focus,input[type=image]: focus, input[type=button]: hover,input[type=submit]: hover,input[type=reset]: hover,input[type=image]: hover {\n" +
                "\tfont-weight:value !important;\n" +
                "}\n"

        //endregion

    }
}
