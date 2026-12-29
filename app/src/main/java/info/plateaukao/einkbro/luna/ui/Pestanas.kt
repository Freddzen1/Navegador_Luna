package info.plateaukao.einkbro.luna.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Immutable
data class Pestana(
    val id: Int,
    val titulo: String,
    val url: String,
    val actual: Boolean = false,
    val incognito: Boolean = false,
    val conLuna: Boolean = false,
    val favicon: ImageBitmap? = null,
    val foto: ImageBitmap? = null,
)

interface AccionesDePestanas {
    fun mostrar(id: Int)
    fun cerrar(id: Int)
    fun cerrarTodas(incognito: Boolean)
    fun nueva(incognito: Boolean)
    fun ir(lugar: Lugar)
}

@Composable
fun PantallaDePestanas(
    pestanas: List<Pestana>, a: AccionesDePestanas, arriba: Dp, abajo: Dp,
    /** La foto de la página de la que se viene, para que se encoja hasta su tarjeta. */
    desde: ImageBitmap? = null,
    /** Al salir se va a una página: su tarjeta crece hasta llenar la pantalla. */
    aPagina: Boolean = false,
) {
    val c = LocalColores.current
    val e = LocalEntrada.current
    val origen = remember { pestanas.firstOrNull { it.actual }?.id }
    var elegida by remember { mutableStateOf(origen) }
    val huecos = remember { mutableMapOf<Int, Rect>() }
    val vuela = elegida != null && if (e.seVa) aPagina else desde != null
    val fotoQueVuela = desde?.takeIf { elegida == origen } ?: pestanas.firstOrNull { it.id == elegida }?.foto
    var lado by remember { mutableStateOf(if (pestanas.any { it.actual && it.incognito }) 1 else 0) }
    var busca by remember { mutableStateOf("") }
    val normales = pestanas.filter { !it.incognito }
    val visibles = pestanas.filter {
        it.incognito == (lado == 1) &&
            (busca.isBlank() || it.titulo.contains(busca, true) || it.url.contains(busca, true))
    }
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().then(if (vuela) Modifier.graphicsLayer { alpha = (e.paso.value * 2.2f).coerceIn(0f, 1f) } else Modifier.aparece())
            .background(c.fondo).clickable(remember { MutableInteractionSource() }, null) {},
    ) {
        Box(Modifier.weight(1f)) {
            Column(Modifier.fillMaxSize().then(if (vuela) Modifier else Modifier.corre()).padding(top = arriba)) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp, 10.dp, 16.dp, 0.dp).height(56.dp)
                        .background(c.tarjeta, CircleShape).padding(start = 18.dp, end = 6.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Icono(Iconos.buscar, 23.dp, c.tenue)
                    Box(Modifier.weight(1f)) {
                        if (busca.isEmpty()) Texto("Buscar en tus pestañas", 17.0, c.tenue, lineas = 1)
                        BasicTextField(
                            busca, { busca = it }, Modifier.fillMaxWidth(), singleLine = true,
                            textStyle = estilo(17.0, c.texto), cursorBrush = SolidColor(c.pri),
                        )
                    }
                    if (busca.isNotEmpty()) BotonRedondo(Iconos.cerrar, "Borrar", color = c.tenue) { busca = "" }
                    else BotonRedondo(Iconos.limpiar, "Cerrar todas", activo = visibles.isNotEmpty()) { a.cerrarTodas(lado == 1) }
                }
                Segmentos(
                    listOf(
                        (if (normales.size == 1) "1 abierta" else "${normales.size} abiertas") to Iconos.pestanas,
                        "Incógnito" to Iconos.antifaz,
                    ),
                    lado, Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp),
                ) { lado = it }
                if (visibles.isEmpty()) {
                    Vacio(
                        if (lado == 1) Iconos.antifaz else Iconos.pestanas,
                        when {
                            busca.isNotBlank() -> "Ninguna pestaña dice eso"
                            lado == 1 -> "Aquí no se guarda historial"
                            else -> "No hay pestañas abiertas"
                        },
                        Modifier.weight(1f),
                    )
                } else {
                    // Abre donde está la pestaña de la que vienes.
                    val rejilla = rememberLazyGridState((visibles.indexOfFirst { it.actual } - 2).coerceAtLeast(0))
                    LazyVerticalGrid(
                        GridCells.Adaptive(160.dp), Modifier.weight(1f), rejilla,
                        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(visibles, key = { _, p -> p.id }) { i, p ->
                            TarjetaDePestana(
                                p,
                                Modifier.animateItem(null, spring(.72f, 380f), null)
                                    .then(if (p.id == origen && desde != null) Modifier else Modifier.entra(1 + i, 30.dp, .86f))
                                    .onGloballyPositioned { huecos[p.id] = it.boundsInRoot() },
                                { a.cerrar(p.id) },
                            ) { elegida = p.id; a.mostrar(p.id) }
                        }
                    }
                }
            }
            val forma = RoundedCornerShape(22.dp)
            Row(
                Modifier.align(Alignment.BottomEnd).padding(16.dp, 14.dp).brota(TransformOrigin(1f, 1f), 160).shadow(6.dp, forma).height(58.dp)
                    .toque(forma, c.pri) { a.nueva(lado == 1) }.padding(start = 18.dp, end = 22.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                Icono(Iconos.mas, 25.dp, c.sobrePri)
                Texto(if (lado == 1) "Nueva de incógnito" else "Nueva pestaña", 16.0, c.sobrePri, peso = 600)
            }
        }
        BarraDeAbajo(Lugar.Pestanas, normales.size, abajo, alIr = a::ir)
    }
    if (vuela && fotoQueVuela != null) Canvas(Modifier.fillMaxSize()) {
        val p = e.paso.value
        val h = huecos[elegida] ?: return@Canvas
        if (p >= .995f && !e.seVa) return@Canvas
        // El hueco de la miniatura dentro de la tarjeta.
        val m = Rect(h.left + 6.dp.toPx(), h.top + 44.dp.toPx(), h.right - 6.dp.toPx(), h.bottom - 6.dp.toPx())
        // La página empieza debajo de la hora y llega hasta donde alcanza su foto.
        val y = arriba.toPx()
        val fin = minOf(size.height, y + size.width * fotoQueVuela.height / fotoQueVuela.width)
        val r = Rect(m.left * p, y + (m.top - y) * p, size.width + (m.right - size.width) * p, fin + (m.bottom - fin) * p)
        val punta = 19.dp.toPx() * p.coerceIn(0f, 1f)
        clipPath(Path().apply { addRoundRect(RoundRect(r, CornerRadius(punta))) }) {
            val alto = r.width * fotoQueVuela.height / fotoQueVuela.width
            drawImage(fotoQueVuela, dstOffset = IntOffset(r.left.roundToInt(), r.top.roundToInt()), dstSize = IntSize(r.width.roundToInt(), maxOf(alto, 1f).roundToInt()), filterQuality = FilterQuality.Medium)
        }
    }
    }
}

@Composable
fun Vacio(icono: String, texto: String, modifier: Modifier = Modifier) {
    val c = LocalColores.current
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.brota(espera = 60).size(84.dp).background(c.tarjeta, Galleta(8, .07f)), Alignment.Center) { Icono(icono, 36.dp, c.pri) }
        Texto(texto, 16.5, c.tenue, alinea = TextAlign.Center)
    }
}

@Composable
private fun TarjetaDePestana(p: Pestana, modifier: Modifier, alCerrar: () -> Unit, alMostrar: () -> Unit) {
    val c = LocalColores.current
    val scope = rememberCoroutineScope()
    val queda = remember { Animatable(1f) }
    val forma = RoundedCornerShape(26.dp)
    val color = if (p.actual) c.sobrePriCaja else c.texto
    Box(
        modifier.fillMaxWidth().height(272.dp).graphicsLayer {
            alpha = (queda.value * 1.6f).coerceIn(0f, 1f)
            val k = .7f + .3f * queda.value
            scaleX = k; scaleY = k
        }.toque(forma, if (p.actual) c.priCaja else c.tarjeta, alTocar = alMostrar)
            .border(2.5.dp, if (p.actual) c.pri else Color.Transparent, forma).padding(6.dp),
    ) {
        Column {
            Row(Modifier.fillMaxWidth().height(38.dp).padding(start = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                if (p.favicon != null) Image(p.favicon, null, Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)))
                else Icono(if (p.incognito) Iconos.antifaz else if (p.url.isEmpty()) Iconos.casa else Iconos.mundo, 18.dp, color)
                Texto(p.titulo.ifBlank { "Inicio" }, 14.0, color, Modifier.weight(1f), 600, 1)
                BotonRedondo(Iconos.cerrar, "Cerrar pestaña", tam = 34.dp, tamIcono = 19.dp, color = color) { scope.launch { queda.animateTo(0f, tween(170)); alCerrar() } }
            }
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(19.dp)).background(c.alto), Alignment.Center) {
                if (p.foto != null) Image(p.foto, null, Modifier.fillMaxSize(), Alignment.TopCenter, ContentScale.Crop)
                else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (p.url.isEmpty()) Lunita(44.dp, c.pri) else Icono(Iconos.mundo, 38.dp, c.apagado)
                    Texto(sitioDe(p.url).ifEmpty { "Luna Web" }, 13.0, c.tenue, Modifier.padding(horizontal = 10.dp), lineas = 1)
                }
            }
        }
        if (p.conLuna) CaritaDeLuna(44.dp, Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 6.dp))
    }
}

/** «https://www.ejemplo.com/algo» queda «ejemplo.com». */
fun sitioDe(url: String): String =
    url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#')
        .substringAfterLast('@').removePrefix("www.").removePrefix("m.")
