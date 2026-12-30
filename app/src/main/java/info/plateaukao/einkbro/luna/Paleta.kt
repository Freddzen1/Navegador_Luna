package info.plateaukao.einkbro.luna

import androidx.core.content.edit
import android.content.SharedPreferences
import android.content.Context
import android.os.Build
import androidx.annotation.ColorRes
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.luna.ui.Colores
import info.plateaukao.einkbro.luna.ui.LilaClaro
import info.plateaukao.einkbro.luna.ui.LilaOscuro
import info.plateaukao.einkbro.luna.ui.LocalCarita
import info.plateaukao.einkbro.luna.ui.LocalColores
import info.plateaukao.einkbro.luna.ui.LocalLetra
import info.plateaukao.einkbro.luna.ui.LocalLogo
import info.plateaukao.einkbro.luna.ui.Logo
import info.plateaukao.einkbro.view.compose.MyTheme
import info.plateaukao.einkbro.view.compose.isAppInDarkTheme

object Paleta {
    /** Tomar los colores del fondo de pantalla (Android 12 o más); si no, el lila de Luna. */
    val delFondo = mutableStateOf(true)
    private const val K_DEL_FONDO = "luna_colores_del_fondo"
    fun leer(sp: SharedPreferences) { delFondo.value = sp.getBoolean(K_DEL_FONDO, true) }
    fun anotar(sp: SharedPreferences) = sp.edit { putBoolean(K_DEL_FONDO, delFondo.value) }

    val puedeDelFondo get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val letra = FontFamily(
        Font(R.font.google_sans_flex_400, FontWeight.Normal),
        Font(R.font.google_sans_flex_500, FontWeight.Medium),
        Font(R.font.google_sans_flex_600, FontWeight.SemiBold),
        Font(R.font.google_sans_flex_700, FontWeight.Bold),
    )

    fun colores(ctx: Context, oscuro: Boolean): Colores = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && delFondo.value ->
            if (oscuro) oscuros(ctx) else claros(ctx)
        oscuro -> LilaOscuro
        else -> LilaClaro
    }

    /** Android da los tonos de diez en diez; los de en medio se mezclan. */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun oscuros(ctx: Context): Colores {
        fun c(@ColorRes id: Int) = Color(ctx.getColor(id))
        val n30 = c(android.R.color.system_neutral1_700)
        val n20 = c(android.R.color.system_neutral1_800)
        val n10 = c(android.R.color.system_neutral1_900)
        // Con el tema negro de algunos Android los primeros tonos son casi iguales, y las tarjetas se perdían en el fondo.
        val negro = n10.luminance() < .002f
        return Colores(
            oscuro = true,
            fondo = n10,
            bajo = if (negro) lerp(n10, n30, .3f) else lerp(n10, n20, .3f),
            tarjeta = if (negro) lerp(n10, n30, .48f) else lerp(n10, n20, .7f),
            alto = if (negro) lerp(n10, n30, .68f) else lerp(n20, n30, .2f),
            tope = if (negro) lerp(n10, n30, .93f) else lerp(n20, n30, .8f),
            texto = c(android.R.color.system_neutral1_100),
            tenue = lerp(c(android.R.color.system_neutral2_200), c(android.R.color.system_neutral2_300), .4f),
            apagado = c(android.R.color.system_neutral2_400),
            linea = c(android.R.color.system_neutral2_700),
            pri = c(android.R.color.system_accent1_200),
            sobrePri = c(android.R.color.system_accent1_800),
            priCaja = c(android.R.color.system_accent1_700),
            sobrePriCaja = c(android.R.color.system_accent1_100),
            sec = lerp(c(android.R.color.system_accent2_800), c(android.R.color.system_accent2_700), .6f),
            sobreSec = c(android.R.color.system_accent2_100),
            terCaja = c(android.R.color.system_accent3_700),
            sobreTerCaja = c(android.R.color.system_accent3_100),
            brillo = lerp(c(android.R.color.system_accent1_700), c(android.R.color.system_accent1_600), .5f),
        )
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun claros(ctx: Context): Colores {
        fun c(@ColorRes id: Int) = Color(ctx.getColor(id))
        val n95 = c(android.R.color.system_neutral1_50)
        val n90 = c(android.R.color.system_neutral1_100)
        val n80 = c(android.R.color.system_neutral1_200)
        return Colores(
            oscuro = false,
            fondo = lerp(n95, c(android.R.color.system_neutral1_10), .5f),
            bajo = n95,
            tarjeta = lerp(n95, n90, .8f),
            alto = lerp(n90, n80, .2f),
            tope = lerp(n90, n80, .5f),
            texto = c(android.R.color.system_neutral1_900),
            tenue = lerp(c(android.R.color.system_neutral2_700), c(android.R.color.system_neutral2_600), .6f),
            apagado = c(android.R.color.system_neutral2_500),
            linea = c(android.R.color.system_neutral2_200),
            pri = c(android.R.color.system_accent1_600),
            sobrePri = Color.White,
            priCaja = lerp(c(android.R.color.system_accent1_100), c(android.R.color.system_accent1_200), .3f),
            sobrePriCaja = c(android.R.color.system_accent1_900),
            sec = lerp(c(android.R.color.system_accent2_100), c(android.R.color.system_accent2_200), .4f),
            sobreSec = c(android.R.color.system_accent2_900),
            terCaja = c(android.R.color.system_accent3_100),
            sobreTerCaja = c(android.R.color.system_accent3_900),
            brillo = c(android.R.color.system_accent1_200),
        )
    }
}

@Composable
fun coloresDeLuna(oscuro: Boolean = isAppInDarkTheme()): Colores {
    val ctx = LocalContext.current
    val delFondo = Paleta.delFondo.value
    return remember(ctx, LocalConfiguration.current, oscuro, delFondo) { Paleta.colores(ctx, oscuro) }
}

@Composable
fun TemaDeLuna(carita: ImageBitmap?, logo: Logo?, contenido: @Composable () -> Unit) = MyTheme {
    CompositionLocalProvider(
        LocalColores provides coloresDeLuna(),
        LocalLetra provides Paleta.letra,
        LocalCarita provides carita,
        LocalLogo provides logo,
        content = contenido,
    )
}
