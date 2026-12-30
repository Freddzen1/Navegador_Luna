package info.plateaukao.einkbro.luna

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Build
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.core.view.children
import info.plateaukao.einkbro.view.EBWebView

/**
 * Donde vive la página. En la ventanita la página sigue midiendo lo mismo, para que no se entere, y se
 * acerca hasta que su video la llena: si la página se achicara, YouTube pararía el video.
 */
class Marco(context: Context) : FrameLayout(context) {
    var chica = false
        private set
    private var ancho = 0
    private var alto = 0
    private var fondo: Drawable? = null

    /** De un momento a otro se achicó de ancho y de alto, pero no era la ventanita. */
    private var noEra = false

    private val enVentanita get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && (context as? Activity)?.isInPictureInPictureMode == true

    override fun onMeasure(aw: Int, ah: Int) {
        val w = MeasureSpec.getSize(aw)
        val h = MeasureSpec.getSize(ah)
        // Android la achica un momento antes de avisar que ya es ventanita.
        val parece = Suena.trabajando && w < ancho * .7f && h < alto * .6f
        if (!parece) noEra = false
        val antes = chica
        chica = ancho > 0 && (enVentanita || parece && !noEra)
        if (chica) {
            super.onMeasure(MeasureSpec.makeMeasureSpec(ancho, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(alto, MeasureSpec.EXACTLY))
            setMeasuredDimension(w, h)
            if (!enVentanita) postDelayed({ if (chica && !enVentanita) { noEra = true; requestLayout() } }, 1500)
        } else {
            super.onMeasure(aw, ah)
            ancho = measuredWidth; alto = measuredHeight
        }
        if (antes != chica) {
            if (chica) { fondo = background; setBackgroundColor(Color.BLACK) } else background = fondo
            // Que tenga pintada también la parte que no se ve: si está en pausa, no se vuelve a pintar sola.
            for (v in children) (v as? WebView)?.takeIf { (it as? EBWebView)?.isWebViewDestroyed != true }?.settings?.offscreenPreRaster = chica
        }
    }

    override fun onLayout(cambio: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(cambio, l, t, if (chica) l + ancho else r, if (chica) t + alto else b)
        acercar(Suena.cajaDe(this))
        if (chica && cambio) for (luego in longArrayOf(150, 600, 1500)) postDelayed({ for (v in children) v.invalidate() }, luego)
    }

    /** [caja]: el video dentro de la página, en partes de ella. */
    fun acercar(caja: FloatArray?) {
        var k = 1f; var x = 0f; var y = 0f
        if (chica && width > 0 && height > 0) {
            val c = caja ?: floatArrayOf(0f, 0f, 1f, 1f)
            k = minOf(width / (c[2] * ancho), height / (c[3] * alto))
            x = (width - c[2] * ancho * k) / 2 - c[0] * ancho * k
            y = (height - c[3] * alto * k) / 2 - c[1] * alto * k
        }
        for (v in children) if (v.scaleX != k || v.translationX != x || v.translationY != y) {
            v.pivotX = 0f; v.pivotY = 0f
            v.scaleX = k; v.scaleY = k; v.translationX = x; v.translationY = y
        }
    }
}
