package info.plateaukao.einkbro.luna

import android.content.SharedPreferences
import android.graphics.Color as ColorAndroid
import android.graphics.drawable.ColorDrawable
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import info.plateaukao.einkbro.luna.ui.LocalColores

/** Una pantalla aparte del navegador con su misma cara: hasta los bordes y con los colores del tema. */
fun ComponentActivity.ponerCara(sp: SharedPreferences, contenido: @Composable (arriba: Dp, abajo: Dp, alto: Dp) -> Unit) {
    Paleta.leer(sp)
    hastaLosBordes()
    setContent {
        TemaDeLuna(null, null) {
            val c = LocalColores.current
            SideEffect {
                window.setBackgroundDrawable(ColorDrawable(c.fondo.toArgb()))
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !c.oscuro
                    isAppearanceLightNavigationBars = !c.oscuro
                }
            }
            BoxWithConstraints(Modifier.fillMaxSize().background(c.fondo)) {
                contenido(
                    WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                    WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding(),
                    maxHeight,
                )
            }
        }
    }
}

/** La ventana llega hasta los bordes; cada pantalla deja su espacio. */
fun ComponentActivity.hastaLosBordes() {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    @Suppress("DEPRECATION")
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        window.statusBarColor = ColorAndroid.TRANSPARENT
        window.navigationBarColor = ColorAndroid.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
    }
}
