package info.plateaukao.einkbro.luna.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** [direccion]: a dónde lleva de verdad, sin el rodeo de los buscadores. [esPagina]: no es un correo ni un teléfono. */
@Immutable
data class DatosDeEnlace(val titulo: String, val direccion: String, val icono: ImageBitmap? = null, val esPagina: Boolean = true, val conTexto: Boolean = true)

enum class DeEnlace { Pestana, DeFondo, Incognito, Luna, VistaPrevia, Compartir, Copiar, ParaDespues, Descargar, ElegirTexto, AbrirAfuera }

/** Lo que sale al dejar apretado un enlace. */
@Composable
fun HojaDeEnlace(d: DatosDeEnlace, altoPantalla: Dp, abajo: Dp, alCerrar: () -> Unit, alPedir: (DeEnlace) -> Unit) =
    Hoja(altoPantalla, abajo, alCerrar) {
        val c = LocalColores.current
        Row(Modifier.fillMaxWidth().padding(6.dp, 14.dp, 6.dp, 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(58.dp).background(c.tarjeta, RoundedCornerShape(19.dp)), Alignment.Center) {
                if (d.icono != null) Image(d.icono, null, Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)))
                else Icono(Iconos.mundo, 28.dp, c.tenue)
            }
            Column(Modifier.weight(1f)) {
                Texto(d.titulo, 18.0, c.texto, peso = 600, lineas = 2, alto = 1.2)
                Texto(d.direccion, 13.5, c.tenue, lineas = 1)
            }
        }
        if (d.esPagina) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                val boton: @Composable (String, String, Boolean, DeEnlace) -> Unit = { icono, dice, principal, que ->
                    val color = if (principal) c.sobrePri else c.texto
                    Column(
                        Modifier.weight(1f).height(82.dp).toque(RoundedCornerShape(26.dp), if (principal) c.pri else c.tarjeta) { alPedir(que) },
                        Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                    ) {
                        Icono(icono, 25.dp, color)
                        Texto(dice, 13.5, color, peso = 600, lineas = 1)
                    }
                }
                boton(Iconos.otraPestana, "Otra pestaña", true, DeEnlace.Pestana)
                boton(Iconos.deFondo, "De fondo", false, DeEnlace.DeFondo)
                boton(Iconos.antifaz, "Incógnito", false, DeEnlace.Incognito)
            }
            Row(
                Modifier.padding(top = 8.dp).fillMaxWidth().toque(RoundedCornerShape(26.dp), c.priCaja) { alPedir(DeEnlace.Luna) }.padding(12.dp, 11.dp, 16.dp, 11.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                CaritaDeLuna(48.dp)
                Column(Modifier.weight(1f)) {
                    Texto("Que Luna te la resuma", 17.0, c.sobrePriCaja, peso = 600, lineas = 1)
                    Texto("Sin salir de esta página", 13.0, c.sobrePriCaja.copy(alpha = .8f), lineas = 1)
                }
                Icono(Iconos.derecha, 24.dp, c.sobrePriCaja)
            }
        }
        Column(Modifier.padding(top = 6.dp)) {
            if (d.esPagina) Fila(Iconos.ojo, "Vista previa") { alPedir(DeEnlace.VistaPrevia) }
            Fila(Iconos.compartir, "Compartir") { alPedir(DeEnlace.Compartir) }
            Fila(Iconos.copiar, "Copiar su dirección") { alPedir(DeEnlace.Copiar) }
            if (d.esPagina) {
                Fila(Iconos.luegoLeer, "Guardar para después") { alPedir(DeEnlace.ParaDespues) }
                Fila(Iconos.descargar, "Descargar") { alPedir(DeEnlace.Descargar) }
            }
            if (d.conTexto) Fila(Iconos.elegirTexto, "Seleccionar su texto") { alPedir(DeEnlace.ElegirTexto) }
            Fila(Iconos.abrirAfuera, "Abrir en otra app") { alPedir(DeEnlace.AbrirAfuera) }
        }
    }

/** La página de un enlace, en grande pero sin salir de la que se está leyendo. */
@Composable
fun HojaDeVistaPrevia(
    titulo: String,
    sitio: String,
    altoPantalla: Dp,
    abajo: Dp,
    alCerrar: () -> Unit,
    alAbrir: () -> Unit,
    pagina: @Composable (Modifier) -> Unit,
) {
    val c = LocalColores.current
    val sube = LocalEntrada.current.paso
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = sube.value.coerceIn(0f, 1f) }.background(Color(0x80120C1E))
                .clickable(remember { MutableInteractionSource() }, null, onClick = alCerrar),
        )
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().height(altoPantalla * .86f)
                .graphicsLayer { translationY = (1 - sube.value).coerceAtLeast(0f) * size.height }
                .background(c.bajo, RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))
                .clickable(remember { MutableInteractionSource() }, null) {}.padding(top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Asa()
            Row(Modifier.fillMaxWidth().padding(22.dp, 10.dp, 10.dp, 10.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Texto(titulo, 17.0, c.texto, peso = 600, lineas = 1)
                    Texto(sitio, 13.0, c.tenue, lineas = 1)
                }
                BotonRedondo(Iconos.otraPestana, "Abrir en otra pestaña", alTocar = alAbrir)
                BotonRedondo(Iconos.cerrar, "Cerrar", alTocar = alCerrar)
            }
            pagina(Modifier.weight(1f).fillMaxWidth())
            Box(Modifier.fillMaxWidth().height(abajo).background(c.bajo))
        }
    }
}
