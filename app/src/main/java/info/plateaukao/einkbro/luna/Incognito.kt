package info.plateaukao.einkbro.luna

import android.util.Log
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * Las pestañas de incógnito tienen su propio cuarto: sus cookies y lo que las páginas guardan
 * no se mezclan con lo demás, y se borra al cerrar la última. Los WebView viejos no saben
 * hacerlo; ahí van sin cookies.
 */
object Incognito {
    private const val CUARTO = "incognito"
    private var vivas = 0
    private var usado = false

    /** Hay que llamarla antes de que la pestaña haga nada. Cierto si le tocó cuarto aparte. */
    fun apartar(vista: WebView): Boolean {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return false
        return runCatching {
            barrer()
            usado = true
            ProfileStore.getInstance().getOrCreateProfile(CUARTO)
            WebViewCompat.setProfile(vista, CUARTO)
            vivas++
        }.onFailure { Log.w("Incognito", "sin cuarto aparte: $it") }.isSuccess
    }

    /** Se llama justo antes de destruir la pestaña. */
    fun soltar(vista: WebView) {
        if (--vivas > 0) return
        runCatching {
            vista.clearCache(true)
            ProfileStore.getInstance().getProfile(CUARTO)?.run {
                cookieManager.removeAllCookies(null)
                webStorage.deleteAllData()
                geolocationPermissions.clearAll()
            }
        }
    }

    /** Lo que quedó de la vez anterior, si el sistema cerró la app con pestañas de incógnito abiertas. */
    fun barrer() {
        if (usado || !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        runCatching { ProfileStore.getInstance().deleteProfile(CUARTO) }
    }
}
