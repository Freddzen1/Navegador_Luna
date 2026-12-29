package info.plateaukao.einkbro.luna.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class Acceso(val nombre: String, val url: String, val icono: String?, val imagen: ImageBitmap? = null)

@Immutable
data class Sigue(val titulo: String, val url: String, val sitio: String, val avance: Float, val imagen: ImageBitmap?)

@Immutable
data class DatosDeInicio(
    val fase: Fase,
    val paraDespues: Int = 0,
    val descargas: Int = 0,
    val accesos: List<Acceso> = emptyList(),
    val sigue: Sigue? = null,
    val pestanas: Int = 0,
    val incognito: Boolean = false,
)

interface AccionesDeInicio {
    fun ajustes()
    fun incognito()
    fun buscar()
    fun dictar()
    fun lens()
    fun hablarConLuna()
    fun paraDespues()
    fun descargas()
    fun abrir(url: String)
    fun editarAcceso(indice: Int?)
    fun ir(lugar: Lugar)
}

@Composable
fun PantallaDeInicio(
    d: DatosDeInicio, a: AccionesDeInicio, arriba: Dp, abajo: Dp,
    /** Dónde quedó el buscador, para que la búsqueda salga de ahí. */
    alMedir: (Rect) -> Unit = {},
    /** Ya salió hacia la búsqueda: aquí deja su lugar vacío. */
    buscando: Boolean = false,
) {
    val c = LocalColores.current
    Column(Modifier.fillMaxSize().aparece().background(c.fondo)) {
        Column(Modifier.weight(1f).corre(-1).verticalScroll(rememberScrollState()).padding(top = arriba)) {
            Row(Modifier.entra(0, (-14).dp).fillMaxWidth().padding(16.dp, 10.dp, 16.dp, 0.dp), Arrangement.SpaceBetween) {
                BotonRedondo(Iconos.ajustes, "Ajustes", fondo = c.tarjeta, alTocar = a::ajustes)
                BotonRedondo(Iconos.antifaz, "Pestaña de incógnito", fondo = c.tarjeta, alTocar = a::incognito)
            }
            Row(
                Modifier.entra(1).fillMaxWidth().padding(top = 14.dp, bottom = 22.dp),
                Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
            ) {
                if (d.incognito) Icono(Iconos.antifaz, 40.dp, c.pri) else Lunita(37.dp, c.pri, llega = true)
                Texto(if (d.incognito) "Incógnito" else "Luna Web", 42.0, c.texto, peso = 500, alto = 1.2, espacio = (-1.2).sp)
            }
            Row(
                Modifier.entra(2).graphicsLayer { alpha = if (buscando) 0f else 1f }.fillMaxWidth().padding(horizontal = 16.dp).height(74.dp).onGloballyPositioned { alMedir(it.boundsInRoot()) }
                    .toque(CircleShape, c.tarjeta, alTocar = a::buscar)
                    .padding(start = 22.dp, end = 12.dp),
                Arrangement.spacedBy(0.dp), Alignment.CenterVertically,
            ) {
                LogoDelBuscador(27.dp)
                Texto("Busca o escribe una web", 18.0, c.tenue, Modifier.weight(1f).padding(start = 12.dp), lineas = 1)
                BotonFundido(Iconos.microfonoLleno, "Dictar", alTocar = a::dictar)
                BotonFundido(Iconos.lens, "Google Lens", alTocar = a::lens)
            }
            Row(Modifier.entra(3).fillMaxWidth().padding(16.dp, 10.dp, 16.dp, 0.dp).height(62.dp), Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.weight(1f).fillMaxHeight()
                        .toque(CircleShape, c.priCaja, alTocar = a::hablarConLuna).padding(horizontal = 9.dp),
                    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
                ) {
                    CaritaDeLuna(48.dp, saluda = true)
                    Texto("Pregúntale a Luna", 17.0, c.sobrePriCaja, peso = 600, lineas = 1)
                }
                Pastilla(Iconos.libro, "Para después", a::paraDespues)
                Pastilla(Iconos.descargar, "Descargas", a::descargas)
            }
            Row(
                Modifier.entra(4).padding(top = 20.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                Arrangement.spacedBy(8.dp),
            ) {
                Vistazo({ a.abrir("fase de la luna hoy") }) {
                    LunaDeHoy(d.fase, 46.dp)
                    Column {
                        Texto("Luna de hoy", 13.0, c.tenue, peso = 500, lineas = 1)
                        Texto("${d.fase.iluminada} %", 21.0, c.texto, peso = 600, alto = 1.15)
                        Texto(d.fase.nombre, 12.5, c.tenue, lineas = 1)
                    }
                }
                Vistazo(a::paraDespues) {
                    Column(Modifier.weight(1f)) {
                        Texto("Para después", 13.0, c.tenue, peso = 500, lineas = 1)
                        Texto(cuenta(d.paraDespues, "página", "páginas"), 20.0, c.texto, peso = 600, lineas = 1)
                    }
                    Medalla(Iconos.guardadoListo, c.terCaja, c.sobreTerCaja)
                }
                Vistazo(a::descargas) {
                    Column(Modifier.weight(1f)) {
                        Texto("Descargas", 13.0, c.tenue, peso = 500, lineas = 1)
                        Texto(cuenta(d.descargas, "lista", "listas"), 20.0, c.texto, peso = 600, lineas = 1)
                    }
                    Medalla(Iconos.descargar, c.sec, c.sobreSec)
                }
            }
            Row(
                Modifier.entra(5).fillMaxWidth().padding(top = 20.dp).horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                Arrangement.spacedBy(8.dp),
            ) {
                val tonos = listOf(c.terCaja to c.sobreTerCaja, c.sec to c.sobreSec, c.priCaja to c.sobrePriCaja)
                d.accesos.forEachIndexed { i, x ->
                    val (fondo, color) = tonos[(if (i == 3) 0 else i) % 3]
                    CirculoDeAcceso(x, fondo, color, { a.editarAcceso(i) }) { a.abrir(x.url) }
                }
                CirculoDeAcceso(Acceso("Agregar", "", Iconos.mas), c.tarjeta, c.texto, null) { a.editarAcceso(null) }
            }
            when {
                d.incognito -> Texto(
                    "Aquí no guardo historial ni sesiones. Tu proveedor de internet sí puede ver qué visitas.",
                    15.0, c.tenue, Modifier.fillMaxWidth().padding(32.dp, 26.dp), alinea = TextAlign.Center,
                )
                d.sigue != null -> SigueDondeIbas(d.sigue, a)
                else -> Spacer(Modifier.height(28.dp))
            }
        }
        BarraDeAbajo(Lugar.Inicio, d.pestanas, abajo, alIr = a::ir)
    }
}

private fun cuenta(n: Int, una: String, varias: String) = when (n) {
    0 -> "Nada aún"
    1 -> "1 $una"
    else -> "$n $varias"
}

@Composable
private fun Pastilla(icono: String, dice: String, alTocar: () -> Unit) {
    val c = LocalColores.current
    Box(
        Modifier.size(68.dp, 62.dp).toque(CircleShape, c.tarjeta, alTocar = alTocar),
        Alignment.Center,
    ) { Icono(icono, 25.dp, c.texto, dice = dice) }
}

@Composable
private fun Vistazo(alTocar: () -> Unit, contenido: @Composable RowScope.() -> Unit) {
    val forma = RoundedCornerShape(24.dp)
    Row(
        Modifier.size(172.dp, 84.dp).borde(forma, LocalColores.current.linea).toque(forma, alTocar = alTocar)
            .padding(start = 14.dp, end = 13.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically, contenido,
    )
}

@Composable
private fun Medalla(icono: String, fondo: Color, color: Color) =
    Box(Modifier.size(36.dp).background(fondo, CircleShape), Alignment.Center) { Icono(icono, 20.dp, color) }

@Composable
private fun CirculoDeAcceso(x: Acceso, fondo: Color, color: Color, largo: (() -> Unit)?, alTocar: () -> Unit) {
    val c = LocalColores.current
    Column(
        Modifier.width(70.dp).toque(RoundedCornerShape(24.dp), largo = largo, alTocar = alTocar).padding(vertical = 2.dp),
        Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(56.dp).background(fondo, CircleShape), Alignment.Center) {
            when {
                x.icono != null -> Icono(x.icono, 27.dp, color)
                x.imagen != null -> Image(x.imagen, null, Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)))
                else -> Texto(x.nombre.take(1).uppercase(), 23.0, color, peso = 600)
            }
        }
        Texto(x.nombre, 13.0, c.texto, peso = 500, lineas = 1, alinea = TextAlign.Center)
    }
}

@Composable
private fun SigueDondeIbas(s: Sigue, a: AccionesDeInicio) {
    val c = LocalColores.current
    Row(
        Modifier.entra(6).fillMaxWidth().padding(16.dp, 18.dp, 16.dp, 8.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Texto("Sigue donde ibas", 17.0, c.texto, peso = 600)
        Texto(
            "Ver todo", 14.0, c.pri,
            Modifier.toque(CircleShape) { a.ir(Lugar.Historial) }.padding(8.dp, 4.dp), 600,
        )
    }
    val forma = RoundedCornerShape(28.dp)
    Column(
        Modifier.entra(7).fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 20.dp).toque(forma, c.tarjeta) { a.abrir(s.url) },
    ) {
        Box(Modifier.fillMaxWidth().height(170.dp).background(c.priCaja), Alignment.BottomStart) {
            if (s.imagen != null) {
                Image(s.imagen, null, Modifier.fillMaxSize(), Alignment.TopCenter, ContentScale.Crop)
            } else {
                Lunita(56.dp, c.sobrePriCaja.copy(alpha = .5f), Modifier.align(Alignment.Center))
            }
            Box(Modifier.fillMaxWidth().height(5.dp).background(Color(0x66000000)))
            val e = LocalEntrada.current
            val avanza = remember { Animatable(if (e.paso.value >= 1f) 1f else 0f) }
            LaunchedEffect(Unit) { esperar(420); avanza.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
            Box(Modifier.fillMaxWidth(s.avance.coerceIn(.02f, 1f) * avanza.value).height(5.dp).background(c.pri))
        }
        Column(Modifier.padding(18.dp, 11.dp, 18.dp, 15.dp)) {
            Texto(s.titulo, 17.0, c.texto, peso = 600, lineas = 2, alto = 1.25)
            Texto("${s.sitio} · ${avance(s.avance)}", 13.0, c.tenue, lineas = 1)
        }
    }
}

private fun avance(a: Float) = when {
    a < .05f -> "recién la empiezas"
    a in 0.45f..0.55f -> "vas por la mitad"
    a > .95f -> "ya la terminaste"
    else -> "vas por el ${(a * 100).toInt()} %"
}
