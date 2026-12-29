package info.plateaukao.einkbro.luna.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

enum class Clase(val icono: String, val varios: String) {
    Imagen(Iconos.imagen, "Imágenes"),
    Video(Iconos.video, "Videos"),
    Musica(Iconos.musica, "Audio"),
    Documento(Iconos.documento, "Documentos"),
    App(Iconos.robot, "Apps"),
    Otro(Iconos.archivo, "Otros"),
}

@Immutable
data class Descarga(
    val id: Long,
    val nombre: String,
    val clase: Clase,
    /** «2,1 MB», o «12 de 31 MB» mientras baja. */
    val peso: String,
    val sitio: String = "",
    val grupo: String = "",
    val foto: ImageBitmap? = null,
    /** De 0 a 1 mientras baja; null cuando ya está. */
    val avance: Float? = null,
    val fallo: Boolean = false,
    /** Se sabe de qué página salió. */
    val conPagina: Boolean = false,
)

@Immutable
data class DatosDeDescargas(val lista: List<Descarga>, val ocupan: String, val total: String)

interface AccionesDeDescargas {
    fun volver()
    fun ajustes()
    fun abrir(d: Descarga)
    fun opciones(d: Descarga)
    fun parar(d: Descarga)
}

@Composable
fun PantallaDeDescargas(d: DatosDeDescargas, a: AccionesDeDescargas, arriba: Dp, abajo: Dp) {
    val c = LocalColores.current
    Column(Modifier.fillMaxSize().aparece().background(c.fondo).clickable(remember { MutableInteractionSource() }, null) {}.corre().padding(top = arriba)) {
        Encabezado("Descargas", a::volver) { BotonRedondo(Iconos.ajustes, "Ajustes de descargas", color = c.tenue, alTocar = a::ajustes) }
        Texto("${d.ocupan} de ${d.total} en uso", 14.5, c.tenue, Modifier.padding(start = 24.dp, bottom = 12.dp), lineas = 1)
        if (d.lista.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.linea))
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(36.dp, 0.dp, 36.dp, 60.dp + abajo),
                Arrangement.Center, Alignment.CenterHorizontally,
            ) {
                Box(Modifier.brota(espera = 60).size(124.dp).background(c.priCaja, Galleta(8, .07f)), Alignment.Center) { Icono(Iconos.descargar, 62.dp, c.pri) }
                Texto("Aquí van a estar tus descargas", 21.0, c.texto, Modifier.entra(2).padding(top = 28.dp), 500, alinea = TextAlign.Center)
                Texto(
                    "Guarda imágenes y archivos para verlos sin internet o mandarlos a otra app", 15.5, c.tenue,
                    Modifier.entra(3).padding(top = 8.dp), alinea = TextAlign.Center,
                )
            }
        } else ConArchivos(d, a, abajo, Modifier.weight(1f))
    }
}

@Composable
private fun ConArchivos(d: DatosDeDescargas, a: AccionesDeDescargas, abajo: Dp, modifier: Modifier) {
    var clase by remember { mutableStateOf<Clase?>(null) }
    val c = LocalColores.current
    Column(modifier) {
        val hay = Clase.values().filter { k -> d.lista.any { it.clase == k } }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 8.dp), Arrangement.spacedBy(8.dp)) {
            Filtro("Todo", null, clase == null) { clase = null }
            for (k in hay) Filtro(k.varios, k.icono, clase == k) { clase = if (clase == k) null else k }
        }
        val visibles = clase?.takeIf { it in hay }?.let { k -> d.lista.filter { it.clase == k } } ?: d.lista
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(10.dp, 0.dp, 10.dp, 20.dp + abajo)) {
            items(visibles.filter { it.avance != null }, key = { it.id }) { Bajando(it) { a.parar(it) } }
            for ((grupo, deEste) in visibles.filter { it.avance == null }.groupBy { it.grupo }) {
                item(key = "g$grupo") { Texto(grupo, 14.0, c.pri, Modifier.padding(10.dp, 14.dp, 10.dp, 4.dp), 600) }
                items(deEste, key = { it.id }) { x -> FilaDeDescarga(x, { a.opciones(x) }) { a.abrir(x) } }
            }
        }
    }
}

@Composable
private fun Filtro(nombre: String, icono: String?, elegido: Boolean, alTocar: () -> Unit) {
    val c = LocalColores.current
    val color = if (elegido) c.sobrePri else c.tenue
    Row(
        Modifier.height(38.dp).toque(if (elegido) CircleShape else RoundedCornerShape(13.dp), if (elegido) c.pri else c.tarjeta, alTocar = alTocar).padding(horizontal = 14.dp),
        Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
    ) {
        (if (elegido) Iconos.listo else icono)?.let { Icono(it, 18.dp, color) }
        Texto(nombre, 14.5, color, peso = 600, lineas = 1)
    }
}

/** El cuadrito de un archivo: su foto si es una imagen, o el dibujo de su clase. */
@Composable
fun CuadroDeArchivo(clase: Clase, foto: ImageBitmap?, tam: Dp) {
    val c = LocalColores.current
    val (fondo, color) = when (clase) {
        Clase.Documento -> c.priCaja to c.sobrePriCaja
        Clase.Video, Clase.Imagen -> c.terCaja to c.sobreTerCaja
        Clase.Musica, Clase.App -> c.sec to c.sobreSec
        Clase.Otro -> c.alto to c.tenue
    }
    Box(Modifier.size(tam).clip(RoundedCornerShape(tam * .3f)).background(fondo), Alignment.Center) {
        if (foto != null) Image(foto, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icono(clase.icono, tam * .5f, color)
    }
}

@Composable
private fun FilaDeDescarga(d: Descarga, alPedirMas: () -> Unit, alTocar: () -> Unit) {
    val c = LocalColores.current
    Row(
        Modifier.fillMaxWidth().toque(RoundedCornerShape(20.dp), largo = alPedirMas, alTocar = alTocar).padding(start = 6.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        CuadroDeArchivo(d.clase, d.foto, 50.dp)
        Column(Modifier.weight(1f)) {
            Texto(d.nombre, 16.5, c.texto, lineas = 1, alto = 1.25)
            Texto(if (d.fallo) "No se pudo bajar. Toca para intentar otra vez" else listOf(d.peso, d.sitio).filter { it.isNotEmpty() }.joinToString(" · "), 13.0, c.tenue, lineas = 1)
        }
        BotonRedondo(Iconos.puntos, "Más opciones", tam = 42.dp, tamIcono = 21.dp, color = c.tenue, alTocar = alPedirMas)
    }
}

/** Lo que está bajando va arriba, con su avance en una línea que ondula. */
@Composable
private fun Bajando(d: Descarga, alParar: () -> Unit) {
    val c = LocalColores.current
    val x by animateFloatAsState(d.avance ?: 0f, tween(500, easing = LinearEasing))
    val fase = remember { Animatable(0f) }
    LaunchedEffect(Unit) { if (!sinAnimaciones()) while (true) { fase.animateTo(-1f, tween(1500, easing = LinearEasing)); fase.snapTo(0f) } }
    Column(Modifier.padding(6.dp, 6.dp).fillMaxWidth().background(c.bajo, RoundedCornerShape(28.dp)).padding(14.dp, 14.dp, 8.dp, 16.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            CuadroDeArchivo(d.clase, d.foto, 50.dp)
            Column(Modifier.weight(1f)) {
                Texto(d.nombre, 16.5, c.texto, lineas = 1, alto = 1.25)
                Texto(listOf(d.peso, d.sitio).filter { it.isNotEmpty() }.joinToString(" · "), 13.0, c.tenue, lineas = 1)
            }
            BotonRedondo(Iconos.cerrar, "Parar", tam = 42.dp, tamIcono = 21.dp, color = c.tenue, alTocar = alParar)
        }
        LineaViva({ x }, { fase.value }, Modifier.fillMaxWidth().padding(4.dp, 12.dp, 10.dp, 0.dp))
    }
}

@Composable
private fun LineaViva(avance: () -> Float, fase: () -> Float, modifier: Modifier) {
    val c = LocalColores.current
    Canvas(modifier.height(12.dp)) {
        val g = 4.dp.toPx(); val medio = size.height / 2; val hasta = (size.width - g) * avance().coerceIn(0f, 1f)
        val onda = 26.dp.toPx(); val alto = 3.2.dp.toPx()
        val p = Path(); val corre = fase()
        var x = 0f
        while (x <= hasta) {
            val y = medio + sin((x / onda + corre) * 2 * PI).toFloat() * alto
            if (x == 0f) p.moveTo(g / 2 + x, y) else p.lineTo(g / 2 + x, y)
            x += 5f
        }
        drawPath(p, c.pri, style = Stroke(g, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val sigue = g / 2 + hasta + 10.dp.toPx()
        if (sigue < size.width - g) drawLine(c.tope, Offset(sigue, medio), Offset(size.width - g / 2, medio), g, StrokeCap.Round)
        drawCircle(c.pri, g / 2, Offset(size.width - g / 2, medio))
    }
}

@Immutable
data class DatosPorBajar(val nombre: String, val clase: Clase, val peso: String, val sitio: String, val foto: ImageBitmap? = null)

/** Antes de bajar algo, qué es y cómo se va a llamar; también sirve para cambiarle el nombre después. */
@Composable
fun HojaDeNombre(d: DatosPorBajar, pregunta: String, no: String, si: String, altoPantalla: Dp, abajo: Dp, alCerrar: () -> Unit, alAceptar: (String) -> Unit) =
    Hoja(altoPantalla, abajo, alCerrar) {
        val c = LocalColores.current
        val punto = d.nombre.lastIndexOf('.').takeIf { it > 0 && d.nombre.length - it <= 9 } ?: d.nombre.length
        val final = d.nombre.substring(punto)
        var nombre by remember { mutableStateOf(d.nombre.substring(0, punto)) }
        val foco = remember { FocusRequester() }
        Row(Modifier.fillMaxWidth().padding(6.dp, 14.dp, 6.dp, 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            CuadroDeArchivo(d.clase, d.foto, 58.dp)
            Column(Modifier.weight(1f)) {
                Texto(pregunta, 20.0, c.texto, peso = 500, lineas = 1)
                Texto(listOf(d.peso, d.sitio).filter { it.isNotEmpty() }.joinToString(" · "), 14.0, c.tenue, lineas = 1)
            }
        }
        Column(
            Modifier.fillMaxWidth().background(c.tarjeta, RoundedCornerShape(22.dp))
                .clickable(remember { MutableInteractionSource() }, null) { foco.requestFocus() }.padding(18.dp, 10.dp),
        ) {
            Texto("Nombre", 12.5, c.pri, peso = 600)
            Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                BasicTextField(
                    nombre, { nombre = it }, Modifier.weight(1f, false).focusRequester(foco), singleLine = true,
                    textStyle = estilo(17.0, c.texto), cursorBrush = SolidColor(c.pri),
                )
                Texto(final, 17.0, c.tenue, lineas = 1)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(8.dp)) {
            BotonAncho(no, c.tarjeta, c.texto, Modifier.weight(1f), alTocar = alCerrar)
            BotonAncho(si, c.pri, c.sobrePri, Modifier.weight(1f), nombre.isNotBlank()) { alAceptar(nombre.trim() + final) }
        }
    }

/** El engranaje de Descargas. */
@Composable
fun HojaDeAjustesDeDescargas(
    preguntar: Boolean,
    soloWifi: Boolean,
    altoPantalla: Dp,
    abajo: Dp,
    alCerrar: () -> Unit,
    alPreguntar: () -> Unit,
    alSoloWifi: () -> Unit,
) = Hoja(altoPantalla, abajo, alCerrar) {
    val c = LocalColores.current
    Texto("Ajustes de descargas", 22.0, c.texto, Modifier.fillMaxWidth().padding(8.dp, 14.dp), 500)
    Fila(Iconos.editar, "Preguntar antes de bajar", "Para ver qué es y cambiarle el nombre", derecha = { Interruptor(preguntar) }, alTocar = alPreguntar)
    Fila(Iconos.wifi, "Solo con wifi", "Con datos, espera a que haya wifi", derecha = { Interruptor(soloWifi) }, alTocar = alSoloWifi)
}

enum class ConArchivo { Abrir, Compartir, Nombre, Pagina, Borrar }

/** Lo que se puede hacer con un archivo ya bajado. */
@Composable
fun HojaDeArchivo(d: Descarga, altoPantalla: Dp, abajo: Dp, alCerrar: () -> Unit, alPedir: (ConArchivo) -> Unit) =
    Hoja(altoPantalla, abajo, alCerrar) {
        val c = LocalColores.current
        Row(Modifier.fillMaxWidth().padding(6.dp, 14.dp, 6.dp, 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            CuadroDeArchivo(d.clase, d.foto, 58.dp)
            Column(Modifier.weight(1f)) {
                Texto(d.nombre, 18.0, c.texto, peso = 600, lineas = 2, alto = 1.2)
                Texto(listOf(d.peso, d.sitio).filter { it.isNotEmpty() }.joinToString(" · "), 13.5, c.tenue, lineas = 1)
            }
        }
        if (d.fallo) Fila(Iconos.repetir, "Intentar otra vez") { alPedir(ConArchivo.Abrir) }
        else {
            Fila(Iconos.abrirAfuera, "Abrir") { alPedir(ConArchivo.Abrir) }
            Fila(Iconos.compartir, "Compartir") { alPedir(ConArchivo.Compartir) }
            Fila(Iconos.editar, "Cambiar el nombre") { alPedir(ConArchivo.Nombre) }
        }
        if (d.conPagina) Fila(Iconos.mundo, "Ir a la página de donde salió") { alPedir(ConArchivo.Pagina) }
        Fila(Iconos.borrar, if (d.fallo) "Quitar de la lista" else "Borrar del celular") { alPedir(ConArchivo.Borrar) }
    }
