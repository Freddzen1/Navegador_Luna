package info.plateaukao.einkbro.luna.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Una de las partes de «Todos los ajustes». */
class Parte(val icono: String, val titulo: String, val detalle: String, val alTocar: () -> Unit)

/** Un ajuste. [si]: lleva interruptor; sin él, una flecha. [antes]: cómo se llamaba en EinkBro, para que buscarlo así también sirva. */
class FilaDeAjuste(val icono: String, val titulo: String, val detalle: String?, val si: Boolean?, val antes: Int, val alTocar: () -> Unit)

class GrupoDeAjustes(val titulo: String, val filas: List<FilaDeAjuste>)

/** Un marco con encabezado para las pantallas de ajustes. */
@Composable
private fun Marco(titulo: String, arriba: Dp, alVolver: () -> Unit, contenido: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().aparece().background(LocalColores.current.fondo).clickable(remember { MutableInteractionSource() }, null) {}.corre().padding(top = arriba),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Encabezado(titulo, alVolver)
    contenido()
}

@Composable
private fun ColumnScope.Lista(abajo: Dp, contenido: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.weight(1f).widthIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(16.dp, 2.dp, 16.dp, 20.dp + abajo),
    Arrangement.spacedBy(8.dp), content = contenido,
)

@Composable
fun PantallaDeTodos(
    partes: List<Pair<String, List<Parte>>>,
    busca: String,
    hallados: List<GrupoDeAjustes>,
    arriba: Dp,
    abajo: Dp,
    alVolver: () -> Unit,
    alBuscar: (String) -> Unit,
) = Marco("Todos los ajustes", arriba, alVolver) {
    val c = LocalColores.current
    val foco = remember { FocusRequester() }
    Row(
        Modifier.widthIn(max = 640.dp).padding(16.dp, 2.dp, 16.dp, 8.dp).fillMaxWidth().height(54.dp).toque(CircleShape, c.tarjeta) { foco.requestFocus() }.padding(start = 18.dp, end = 6.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icono(Iconos.buscar, 23.dp, c.tenue)
        Box(Modifier.weight(1f)) {
            if (busca.isEmpty()) Texto("Buscar un ajuste", 16.5, c.tenue, lineas = 1)
            BasicTextField(
                busca, alBuscar, Modifier.fillMaxWidth().focusRequester(foco).semantics { contentDescription = "Buscar un ajuste" }, singleLine = true,
                textStyle = estilo(16.5, c.texto), cursorBrush = SolidColor(c.pri), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        }
        if (busca.isNotEmpty()) BotonRedondo(Iconos.cerrar, "Dejar de buscar", tam = 42.dp, tamIcono = 21.dp) { alBuscar("") }
    }
    Lista(abajo) {
        if (busca.isNotBlank()) {
            if (hallados.isEmpty()) Texto("No hay ningún ajuste con «${busca.trim()}»", 16.0, c.tenue, Modifier.padding(14.dp, 18.dp))
            Grupos(hallados)
        } else partes.forEachIndexed { i, (titulo, suyas) ->
            val (fondo, color) = when (i) { 0 -> c.priCaja to c.sobrePriCaja; 1 -> c.terCaja to c.sobreTerCaja; else -> c.sec to c.sobreSec }
            Caja(titulo) {
                for (p in suyas) Row(
                    Modifier.fillMaxWidth().toque(RoundedCornerShape(22.dp), alTocar = p.alTocar).padding(6.dp, 8.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp).background(fondo, Galleta(8, .07f)), Alignment.Center) { Icono(p.icono, 22.dp, color) }
                    Column(Modifier.weight(1f)) {
                        Texto(p.titulo, 16.5, c.texto, peso = 500, lineas = 1, alto = 1.25)
                        Texto(p.detalle, 13.0, c.tenue, lineas = 1)
                    }
                    Icono(Iconos.derecha, 22.dp, c.apagado)
                }
            }
        }
    }
}

@Composable
fun PantallaDeParte(titulo: String, grupos: List<GrupoDeAjustes>, arriba: Dp, abajo: Dp, alVolver: () -> Unit) =
    Marco(titulo, arriba, alVolver) { Lista(abajo) { Grupos(grupos) } }

@Composable
private fun Grupos(grupos: List<GrupoDeAjustes>) {
    val c = LocalColores.current
    for (g in grupos) Caja(g.titulo) {
        for (f in g.filas) Row(
            Modifier.fillMaxWidth().toque(RoundedCornerShape(20.dp), alTocar = f.alTocar).padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Box(Modifier.size(42.dp).background(c.tarjeta, CircleShape), Alignment.Center) { Icono(f.icono, 21.dp, c.tenue) }
            Column(Modifier.weight(1f)) {
                Texto(f.titulo, 16.5, c.texto, lineas = 2, alto = 1.25)
                if (!f.detalle.isNullOrBlank()) Texto(f.detalle, 13.0, c.tenue, lineas = 2)
            }
            if (f.si != null) Interruptor(f.si) else Icono(Iconos.derecha, 22.dp, c.apagado)
        }
    }
}

/** Elegir una entre muchas, por grupos. [puesta]: el grupo y la opción. */
@Composable
fun PantallaDeOpciones(titulo: String, grupos: List<Pair<String, List<String>>>, puesta: Pair<Int, Int>, arriba: Dp, abajo: Dp, alVolver: () -> Unit, alElegir: (Int, Int) -> Unit) =
    Marco(titulo, arriba, alVolver) {
        Lista(abajo) {
            grupos.forEachIndexed { i, (nombre, opciones) ->
                Caja(nombre) { opciones.forEachIndexed { j, o -> Opcion(o, puesta == i to j) { alElegir(i, j) } } }
            }
        }
    }
