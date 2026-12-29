package info.plateaukao.einkbro.view

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import info.plateaukao.einkbro.browser.AlbumCallback
import info.plateaukao.einkbro.browser.AlbumController
import info.plateaukao.einkbro.browser.LazyAlbumController

data class Album(
    private var albumController: AlbumController,
    private var albumCallback: AlbumCallback?
) {
    /**
     * Retargets this album to a new controller while keeping its identity in
     * the tab list — used when a lazily restored tab gets its real WebView.
     */
    fun attachController(controller: AlbumController) {
        albumController = controller
    }

    // Stable identity for Compose lazy keys (data-class equals only covers
    // constructor params, and the controller is a mutable WebView).
    val id: Int = nextAlbumId++

    var isLoaded = false

    var isTranslatePage = false

    var albumTitle: String by mutableStateOf("")

    var bitmap: Bitmap? by mutableStateOf(null)

    var isActivated = false

    fun showOrJumpToTop() {
        val callback = albumCallback ?: return
        if (callback.isCurrentAlbum(albumController)) {
            if (callback.isAtTop()) {
                callback.refreshAction()
            } else {
                callback.jumpToTop()
            }
        } else {
            callback.showAlbum(albumController)
        }
    }

    fun remove(showHomePage: Boolean = false) {
        albumCallback?.removeAlbum(albumController, showHomePage)
    }

    fun getUrl(): String = albumController.albumUrl

    /** La página, aunque la pestaña todavía no se haya abierto en esta sesión. */
    fun direccion(): String = albumController.albumUrl.ifBlank { albumController.initAlbumUrl }

    val incognito: Boolean
        get() = when (val c = albumController) {
            is EBWebView -> c.incognito
            is LazyAlbumController -> c.incognito
            else -> false
        }

    fun setAlbumCover(bitmap: Bitmap?) {
        this.bitmap = bitmap
    }

    fun activate() {
        isActivated = true
    }

    fun deactivate() {
        isActivated = false
    }

    companion object {
        private var nextAlbumId = 0
    }
}