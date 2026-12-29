package info.plateaukao.einkbro.luna.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class Pagina(
    val id: Long,
    val titulo: String,
    val url: String,
    val cuando: String = "",
    val imagen: ImageBitmap? = null,
    /** Bajo qué título va en la lista: «Hoy», «Ayer», el nombre de una carpeta. */
    val grupo: String = "",
)

interface AccionesDeListas {
    fun abrir(p: Pagina)
    fun borrar(p: Pagina)
    fun borrarTodo()
    fun ir(lugar: Lugar)
}

@Composable
fun PantallaDeHistorial(paginas: List<Pagina>, a: AccionesDeListas, pestanas: Int, arriba: Dp, abajo: Dp) =
    Lista(Lugar.Historial, "Historial", "Buscar en tu historial", paginas, "Todavía no has visitado nada", a, pestanas, arriba, abajo)

@Composable
fun PantallaDeGuardado(
    favoritos: List<Pagina>,
    paraDespues: List<Pagina>,
    lado: Int,
    alElegir: (Int) -> Unit,
    a: AccionesDeListas,
    pestanas: Int,
    arriba: Dp,
    abajo: Dp,
) = Lista(
    Lugar.Guardado, "Guardado", "Buscar en lo guardado",
    if (lado == 0) paraDespues else favoritos,
    if (lado == 0) "Guarda una página para leerla después, también sin internet" else "Aquí van tus páginas favoritas",
    a, pestanas, arriba, abajo,
) {
    Segmentos(listOf("Para después" to Iconos.luegoLeer, "Favoritos" to Iconos.marcador), lado, Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp), alElegir)
}

@Composable
private fun Lista(
    lugar: Lugar,
    titulo: String,
    pista: String,
    paginas: List<Pagina>,
    vacio: String,
    a: AccionesDeListas,
    pestanas: Int,
    arriba: Dp,
    abajo: Dp,
    cabeza: @Composable () -> Unit = {},
) {
    val c = LocalColores.current
    var busca by remember { mutableStateOf("") }
    val visibles = if (busca.isBlank()) paginas else paginas.filter { it.titulo.contains(busca, true) || it.url.contains(busca, true) }
    Column(Modifier.fillMaxSize().aparece().background(c.fondo).clickable(remember { MutableInteractionSource() }, null) {}) {
        Column(Modifier.weight(1f).corre().padding(top = arriba)) {
            Row(
                Modifier.fillMaxWidth().padding(24.dp, 12.dp, 16.dp, 8.dp).height(44.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically,
            ) {
                Texto(titulo, 28.0, c.texto, peso = 500, lineas = 1)
                if (lugar == Lugar.Historial) {
                    BotonRedondo(Iconos.borrar, "Borrar el historial", fondo = c.tarjeta, activo = paginas.isNotEmpty(), alTocar = a::borrarTodo)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(54.dp).background(c.tarjeta, CircleShape)
                    .padding(start = 18.dp, end = 6.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Icono(Iconos.buscar, 23.dp, c.tenue)
                Box(Modifier.weight(1f)) {
                    if (busca.isEmpty()) Texto(pista, 17.0, c.tenue, lineas = 1)
                    BasicTextField(
                        busca, { busca = it }, Modifier.fillMaxWidth(), singleLine = true,
                        textStyle = estilo(17.0, c.texto), cursorBrush = SolidColor(c.pri),
                    )
                }
                if (busca.isNotEmpty()) BotonRedondo(Iconos.cerrar, "Borrar", color = c.tenue) { busca = "" }
            }
            cabeza()
            if (visibles.isEmpty()) {
                Vacio(lugar.icono, if (busca.isNotBlank()) "Nada dice eso" else vacio, Modifier.weight(1f))
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(10.dp, 8.dp, 10.dp, 16.dp)) {
                    var antes: String? = null
                    for ((grupo, deEste) in visibles.groupBy { it.grupo }) {
                        if (grupo.isNotEmpty() && grupo != antes) item(key = "g$grupo") {
                            Texto(grupo, 14.0, c.pri, Modifier.padding(10.dp, 14.dp, 10.dp, 4.dp), 600)
                        }
                        antes = grupo
                        items(deEste, key = { it.id }) { p ->
                            Fila(
                                Iconos.mundo, p.titulo.ifBlank { sitioDe(p.url) },
                                listOf(sitioDe(p.url), p.cuando).filter { it.isNotEmpty() }.joinToString(" · "),
                                imagen = p.imagen,
                                derecha = {
                                    BotonRedondo(Iconos.cerrar, "Quitar", tam = 40.dp, tamIcono = 19.dp, color = c.apagado) { a.borrar(p) }
                                },
                            ) { a.abrir(p) }
                        }
                    }
                }
            }
        }
        BarraDeAbajo(lugar, pestanas, abajo, alIr = a::ir)
    }
}
