package info.plateaukao.einkbro.luna.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

enum class DelTexto { Copiar, Traducir, Buscar, Escuchar, Oracion, Parrafo }

/** Lo que otra app ofrece hacer con el texto. Sin [icono], va el de abrir afuera. */
class DeOtraApp(val nombre: String, val icono: ImageBitmap?, val alTocar: () -> Unit)

/** Los colores de resaltar, en el orden en que EinkBro los guarda. El primero subraya. */
private val RESALTADORES = listOf("Subrayar" to null, "Amarillo" to Color(0xFFFFE066), "Verde" to Color(0xFF9BE59B), "Azul" to Color(0xFF9CC7FF), "Rosado" to Color(0xFFFFB3C7))

/** Lo que deja de aire a su alrededor, para que la sombra no salga cortada. */
val AIRE_DEL_TEXTO = 14.dp

/** Lo que sale al elegir un texto de la página. [resaltado]: el último color que usó. */
@Composable
fun MenuDelTexto(
    aLaVista: Boolean,
    resaltado: Int,
    conIconos: Boolean,
    otras: List<DeOtraApp>,
    alResaltar: (Int) -> Unit,
    alPedir: (DelTexto) -> Unit,
) {
    val c = LocalColores.current
    val abre = remember { Animatable(0f) }
    var mas by remember { mutableStateOf(false) }
    LaunchedEffect(aLaVista) { if (aLaVista) { abre.snapTo(0f); abre.animateTo(1f, Resorte.vivo()) } else mas = false }
    Column(
        Modifier.padding(AIRE_DEL_TEXTO).widthIn(max = 364.dp).fillMaxWidth()
            .graphicsLayer { alpha = (abre.value * 2.5f).coerceIn(0f, 1f); val k = .86f + .14f * abre.value; scaleX = k; scaleY = k }
            .shadow(12.dp, RoundedCornerShape(32.dp)).background(c.bajo, RoundedCornerShape(32.dp)).padding(10.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        if (mas) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                BotonRedondo(Iconos.atras, "Volver", tam = 40.dp, tamIcono = 21.dp) { mas = false }
                Texto("Con otra app", 16.0, c.texto, peso = 600, lineas = 1)
            }
            Column(Modifier.heightIn(max = 236.dp).verticalScroll(rememberScrollState())) {
                for (o in otras) Row(
                    Modifier.fillMaxWidth().height(50.dp).toque(RoundedCornerShape(18.dp), alTocar = o.alTocar).padding(horizontal = 10.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    if (o.icono != null) Image(o.icono, null, Modifier.size(26.dp)) else Icono(Iconos.dividir, 23.dp, c.tenue)
                    Texto(o.nombre, 16.0, c.texto, Modifier.weight(1f), lineas = 1)
                }
            }
            return@Column
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            val boton: @Composable (String, String, DelTexto, Boolean) -> Unit = { icono, dice, que, principal ->
                val color = if (principal) c.sobrePri else c.texto
                Column(
                    Modifier.weight(1f).height(if (conIconos) 68.dp else 48.dp).toque(RoundedCornerShape(22.dp), if (principal) c.pri else c.tarjeta) { alPedir(que) },
                    Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    if (conIconos) Icono(icono, 23.dp, color)
                    Texto(dice, 13.0, color, peso = 600, lineas = 1)
                }
            }
            boton(Iconos.copiar, "Copiar", DelTexto.Copiar, true)
            boton(Iconos.traducir, "Traducir", DelTexto.Traducir, false)
            boton(Iconos.buscar, "Buscar", DelTexto.Buscar, false)
            boton(Iconos.escuchar, "Escuchar", DelTexto.Escuchar, false)
        }
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(c.tarjeta, RoundedCornerShape(22.dp)).padding(start = 14.dp, end = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (conIconos) Icono(Iconos.resaltador, 22.dp, c.tenue, Modifier.padding(end = 10.dp))
            Texto("Resaltar", 15.0, c.texto, Modifier.weight(1f), peso = 600, lineas = 1)
            RESALTADORES.forEachIndexed { i, (nombre, color) ->
                val este = i == resaltado
                Box(Modifier.size(42.dp).toque(CircleShape) { alResaltar(i) }.semantics { contentDescription = nombre }, Alignment.Center) {
                    Box(
                        Modifier.size(32.dp).then(if (este) Modifier.border(2.dp, c.pri, CircleShape).padding(4.dp) else Modifier).background(color ?: c.tope, CircleShape),
                        Alignment.Center,
                    ) {
                        if (color == null) Icono(Iconos.subraya, if (este) 16.dp else 19.dp, c.texto)
                        else if (este) Icono(Iconos.listo, 16.dp, Color(0xFF3A2F00))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            val boton: @Composable (String, String, DelTexto, RoundedCornerShape) -> Unit = { icono, dice, que, forma ->
                Row(
                    Modifier.weight(1f).height(44.dp).toque(forma, c.tarjeta) { alPedir(que) },
                    Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
                ) {
                    if (conIconos) Icono(icono, 19.dp, c.tenue)
                    Texto(dice, 13.5, c.tenue, peso = 600, lineas = 1)
                }
            }
            val fin = RoundedCornerShape(8.dp, 22.dp, 22.dp, 8.dp)
            boton(Iconos.oracion, "Toda la oración", DelTexto.Oracion, RoundedCornerShape(22.dp, 8.dp, 8.dp, 22.dp))
            boton(Iconos.leyendo, "Todo el párrafo", DelTexto.Parrafo, if (otras.isEmpty()) fin else RoundedCornerShape(8.dp))
            if (otras.isNotEmpty()) Box(Modifier.size(48.dp, 44.dp).toque(fin, c.tarjeta) { mas = true }, Alignment.Center) {
                Icono(Iconos.puntos, 21.dp, c.tenue, dice = "Con otra app")
            }
        }
    }
}
