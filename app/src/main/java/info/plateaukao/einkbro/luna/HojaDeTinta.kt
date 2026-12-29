package info.plateaukao.einkbro.luna

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.luna.ui.Hoja
import info.plateaukao.einkbro.luna.ui.LocalColores
import info.plateaukao.einkbro.luna.ui.Pasos
import info.plateaukao.einkbro.luna.ui.Segmentos
import info.plateaukao.einkbro.luna.ui.Texto
import info.plateaukao.einkbro.luna.ui.Titulo
import info.plateaukao.einkbro.preference.EinkImageAdjustment
import info.plateaukao.einkbro.preference.EinkImageMode
import info.plateaukao.einkbro.unit.EinkImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Cuánto se retocan las fotos para una pantalla de tinta electrónica, con una de muestra. */
@Composable
fun HojaDeTinta(fuerza: EinkImageAdjustment, modo: EinkImageMode, altoPantalla: Dp, abajo: Dp, alCerrar: () -> Unit, alPoner: (EinkImageAdjustment, EinkImageMode) -> Unit) =
    Hoja(altoPantalla, abajo, alCerrar) {
        val c = LocalColores.current
        val ctx = LocalContext.current
        val original = remember { BitmapFactory.decodeResource(ctx.resources, R.drawable.eink_image_preview) }
        var muestra by remember { mutableStateOf(original) }
        val conFiltro = modo == EinkImageMode.FAST && fuerza.strength > 0
        LaunchedEffect(fuerza, modo) {
            muestra = if (fuerza.strength <= 0 || conFiltro) original
            else withContext(Dispatchers.Default) { EinkImageProcessor.process(original.copy(Bitmap.Config.ARGB_8888, true), fuerza.strength) }
        }
        Titulo("Imágenes para tinta electrónica", "Así se verán las fotos de las páginas")
        Image(
            muestra.asImageBitmap(), null, Modifier.size(220.dp).clip(RoundedCornerShape(28.dp)), contentScale = ContentScale.Crop,
            colorFilter = if (conFiltro) ColorFilter.colorMatrix(filtro(fuerza.strength)) else null,
        )
        Row(Modifier.fillMaxWidth().padding(10.dp, 16.dp, 10.dp, 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Texto("Cuánto se retocan", 16.5, c.texto)
            val todas = EinkImageAdjustment.entries
            Pasos(if (fuerza.strength <= 0) "Nada" else "${fuerza.strength} %") { mas ->
                alPoner(todas[(fuerza.ordinal + if (mas) 1 else -1).coerceIn(todas.indices)], modo)
            }
        }
        Segmentos(listOf("Con puntitos" to null, "Rápido" to null), modo.ordinal) { alPoner(fuerza, EinkImageMode.entries[it]) }
        Texto(
            if (modo == EinkImageMode.DEEP) "Mejor resultado, pero rehace cada foto al bajarla" else "Un filtro sobre la página, sin esperar", 13.5, c.tenue,
            Modifier.fillMaxWidth().padding(10.dp, 10.dp, 10.dp, 4.dp),
        )
    }

/** Lo mismo que el filtro que WebViewReaderHelper.einkImageFilterCss() pone en la página. */
private fun filtro(fuerza: Int): ColorMatrix {
    val t = fuerza / 100f
    val brillo = 1f + .15f * t
    val contraste = 1f + .2f * t
    val corre = 127.5f * (1f - contraste)
    val m = android.graphics.ColorMatrix().apply { setScale(brillo, brillo, brillo, 1f) }
    m.postConcat(android.graphics.ColorMatrix(floatArrayOf(contraste, 0f, 0f, 0f, corre, 0f, contraste, 0f, 0f, corre, 0f, 0f, contraste, 0f, corre, 0f, 0f, 0f, 1f, 0f)))
    m.postConcat(android.graphics.ColorMatrix().apply { setSaturation(1f + .8f * t) })
    return ColorMatrix(m.array)
}
