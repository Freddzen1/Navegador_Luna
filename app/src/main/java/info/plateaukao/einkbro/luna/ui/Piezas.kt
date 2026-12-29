package info.plateaukao.einkbro.luna.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Los colores de toda la cara del navegador. En Android 12 o más salen del fondo de pantalla. */
@Immutable
data class Colores(
    val oscuro: Boolean,
    val fondo: Color,
    val bajo: Color,
    val tarjeta: Color,
    val alto: Color,
    val tope: Color,
    val texto: Color,
    val tenue: Color,
    val apagado: Color,
    val linea: Color,
    val pri: Color,
    val sobrePri: Color,
    val priCaja: Color,
    val sobrePriCaja: Color,
    val sec: Color,
    val sobreSec: Color,
    val terCaja: Color,
    val sobreTerCaja: Color,
    val brillo: Color,
)

val LilaOscuro = Colores(
    true, Color(0xFF1D1B1E), Color(0xFF232124), Color(0xFF2B292D), Color(0xFF363438), Color(0xFF444145),
    Color(0xFFE9E4E8), Color(0xFFC0B9C4), Color(0xFF948F99), Color(0xFF49454E),
    Color(0xFFD3BBFF), Color(0xFF3A2169), Color(0xFF513982), Color(0xFFEFE3FF),
    Color(0xFF423A51), Color(0xFFEADDFB), Color(0xFF1D4B68), Color(0xFFD5EBFF), Color(0xFF604791),
)

val LilaClaro = Colores(
    false, Color(0xFFFBF7FC), Color(0xFFF5F1F6), Color(0xFFEAE5EA), Color(0xFFE1DCE2), Color(0xFFD8D3D9),
    Color(0xFF211F22), Color(0xFF57515C), Color(0xFF766F7B), Color(0xFFCAC4CF),
    Color(0xFF6A519C), Color.White, Color(0xFFE3D3FF), Color(0xFF301560),
    Color(0xFFDCD2EC), Color(0xFF2A2338), Color(0xFFC3E4FF), Color(0xFF0B3049), Color(0xFFD3BBFF),
)

val LocalColores = staticCompositionLocalOf { LilaOscuro }
val LocalLetra = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

/** La carita de Luna la manda su app; mientras no llegue se ve una lunita. */
val LocalCarita = staticCompositionLocalOf<ImageBitmap?> { null }

/** El logo de un buscador, como lo da su propia página. [pintar]: con los colores del tema, como la G. */
@Immutable
class Logo(val imagen: ImageBitmap, val pintar: Boolean)

/** El del buscador elegido. Sin él, la lupa. */
val LocalLogo = staticCompositionLocalOf<Logo?> { null }

@Composable
fun LogoDelBuscador(tam: Dp, logo: Logo? = LocalLogo.current) {
    if (logo == null) return Icono(Iconos.buscar, tam, LocalColores.current.tenue)
    val t = Tonos(LocalColores.current)
    val m = Modifier.size(tam)
    Image(
        logo.imagen, null,
        if (logo.pintar) m.fundido(Zona(Rect(0f, 0f, 1f, 1f), .5f, .5f, t.vuelta), Zona(Rect(.5f, .4f, 1f, .604f), listOf(t.uno, t.uno)))
        else m.clip(RoundedCornerShape(tam * .25f)),
        filterQuality = FilterQuality.High,
    )
}

/** Los cuatro tonos del tema que se funden en la G, el micrófono y Lens. */
private class Tonos(c: Colores) {
    val uno = if (c.oscuro) c.sobreTerCaja else vivo(lerp(c.terCaja, c.sobreTerCaja, .5f))
    val dos = if (c.oscuro) lerp(c.pri, c.priCaja, .5f) else lerp(c.pri, c.sobrePriCaja, .45f)
    val tres = if (c.oscuro) lerp(c.texto, Color.White, .8f) else lerp(c.pri, c.priCaja, .45f)
    val cuatro = c.pri
    val medio = lerp(dos, cuatro, .25f)

    val vuelta = arrayOf(0f to uno, 52f to uno, 80f to medio, 104f to dos, 122f to dos, 133f to medio, 163f to tres, 206f to tres, 243f to cuatro, 330f to cuatro, 330.1f to uno, 360f to uno)
    val deArco = arrayOf(0f to cuatro, 40f to cuatro, 74f to medio, 92f to dos, 104f to dos, 118f to medio, 160f to tres, 269.9f to tres, 270f to cuatro, 360f to cuatro)
    val deMarco = arrayOf(0f to tres, 11.9f to tres, 12f to medio, 24f to medio, 36f to dos, 56f to dos, 88f to medio, 118f to cuatro, 160f to cuatro, 200f to uno, 286f to uno, 322f to tres, 360f to tres)
    val centro = listOf(uno, uno, lerp(uno, cuatro, .35f), lerp(uno, cuatro, .8f))
}

/** El mismo color con más fuerza: en claro, el tono del medio sale apagado. */
private fun vivo(c: Color): Color {
    val gris = c.red * .299f + c.green * .587f + c.blue * .114f
    fun mas(x: Float) = (gris + (x - gris) * 1.9f).coerceIn(0f, 1f)
    return Color(mas(c.red), mas(c.green), mas(c.blue))
}

/** Un pedazo del dibujo, de 0 a 1, y con qué se pinta: una vuelta alrededor de un punto o un degradado de arriba abajo. */
private class Zona private constructor(val caja: Rect, val brocha: (Size) -> Brush) {
    constructor(caja: Rect, x: Float, y: Float, vuelta: Array<Pair<Float, Color>>) :
        this(caja, { s -> Brush.sweepGradient(*vuelta.map { it.first / 360 to it.second }.toTypedArray(), center = Offset(s.width * x, s.height * y)) })
    constructor(caja: Rect, tonos: List<Color>) :
        this(caja, { s -> Brush.verticalGradient(tonos, s.height * caja.top, s.height * caja.bottom) })
}

/** Cambia los colores de lo que haya dibujado, sin tocar su forma. */
private fun Modifier.fundido(vararg zonas: Zona) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    for (z in zonas) drawRect(
        z.brocha(size), Offset(size.width * z.caja.left, size.height * z.caja.top),
        Size(size.width * z.caja.width, size.height * z.caja.height), blendMode = BlendMode.SrcAtop,
    )
}

@Composable
fun Texto(
    texto: String,
    tam: Double,
    color: Color,
    modifier: Modifier = Modifier,
    peso: Int = 400,
    lineas: Int = Int.MAX_VALUE,
    alto: Double = 1.3,
    espacio: TextUnit = TextUnit.Unspecified,
    alinea: TextAlign = TextAlign.Start,
) = BasicText(
    text = texto,
    modifier = modifier,
    maxLines = lineas,
    overflow = TextOverflow.Ellipsis,
    style = estilo(tam, color, peso, alto, espacio, alinea),
)

@Composable
fun estilo(
    tam: Double,
    color: Color,
    peso: Int = 400,
    alto: Double = 1.3,
    espacio: TextUnit = TextUnit.Unspecified,
    alinea: TextAlign = TextAlign.Start,
) = TextStyle(
    color = color,
    fontSize = tam.sp,
    fontFamily = LocalLetra.current,
    fontWeight = FontWeight(peso),
    lineHeight = alto.em,
    letterSpacing = espacio,
    textAlign = alinea,
)

@Composable
fun Icono(dibujo: String, tam: Dp, color: Color, modifier: Modifier = Modifier, dice: String? = null) {
    val vector = remember(dibujo) {
        ImageVector.Builder("luna", 24.dp, 24.dp, 960f, 960f).apply {
            addGroup(translationY = 960f)
            addPath(PathParser().parsePathString(dibujo).toNodes(), fill = SolidColor(Color.Black))
            clearGroup()
        }.build()
    }
    Image(
        painter = rememberVectorPainter(vector),
        contentDescription = dice,
        modifier = modifier.size(tam),
        colorFilter = ColorFilter.tint(color),
    )
}

/** El micrófono y Lens, pintados igual que la G. */
@Composable
fun BotonFundido(icono: String, dice: String, tam: Dp = 46.dp, tamIcono: Dp = 31.dp, alTocar: () -> Unit) {
    val t = Tonos(LocalColores.current)
    val todo = Rect(0f, 0f, 1f, 1f)
    val zonas = if (icono == Iconos.lens) arrayOf(Zona(todo, .5f, .54f, t.deMarco), Zona(Rect(.36f, .4f, .64f, .68f), t.centro))
    else arrayOf(Zona(todo, .5f, .45f, t.deArco), Zona(Rect(.38f, .05f, .62f, .565f), t.centro))
    Box(Modifier.size(tam).toque(CircleShape, alTocar = alTocar), Alignment.Center) {
        Icono(icono, tamIcono, Color.Black, Modifier.fundido(*zonas), dice)
    }
}

/** Recorta y hace que se pueda tocar, en ese orden, para que la onda no se salga de la forma. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.toque(forma: Shape, largo: (() -> Unit)? = null, alTocar: () -> Unit): Modifier = composed {
    if (largo == null) clip(forma).clickable(role = Role.Button, onClick = alTocar)
    else clip(forma).combinedClickable(role = Role.Button, onLongClick = largo, onClick = alTocar)
}

@Composable
fun BotonRedondo(
    icono: String,
    dice: String,
    modifier: Modifier = Modifier,
    tam: Dp = 44.dp,
    tamIcono: Dp = 23.dp,
    fondo: Color = Color.Transparent,
    color: Color = LocalColores.current.texto,
    activo: Boolean = true,
    alTocar: () -> Unit,
) = Box(
    modifier.size(tam).background(fondo, CircleShape)
        .then(if (activo) Modifier.toque(CircleShape, alTocar = alTocar) else Modifier),
    Alignment.Center,
) { Icono(icono, tamIcono, if (activo) color else color.copy(alpha = .35f), dice = dice) }

/** La «galleta» de Material You: un círculo de borde ondulado. */
class Galleta(private val lobulos: Int = 9, private val hondura: Float = .055f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = minOf(size.width, size.height) / 2
        val medio = Offset(size.width / 2, size.height / 2)
        val pasos = lobulos * 16
        val p = Path()
        for (i in 0 until pasos) {
            val a = 2 * PI * i / pasos - PI / 2
            val d = r * (1 - hondura + hondura * cos(lobulos * (a + PI / 2)).toFloat())
            val x = medio.x + d * cos(a).toFloat()
            val y = medio.y + d * sin(a).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        return Outline.Generic(p)
    }
}

private val galleta = Galleta()

@Composable
fun CaritaDeLuna(tam: Dp, modifier: Modifier = Modifier) {
    val c = LocalColores.current
    val foto = LocalCarita.current
    Box(modifier.size(tam).clip(galleta).background(if (c.oscuro) c.brillo else c.pri).semantics { contentDescription = "Luna" }, Alignment.Center) {
        if (foto != null) Image(foto, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Lunita(tam * .56f, Color(0xFFF3EAFF))
    }
}

private const val LUNA =
    "M25 3.6A17 17 0 1 0 36.6 25.2 14.2 14.2 0 0 1 25 3.6Z" +
        "M31.5 5.5C32 9.4 33 10.4 37 11 33 11.6 32 12.6 31.5 16.5 31 12.6 30 11.6 26 11 30 10.4 31 9.4 31.5 5.5Z"

@Composable
fun Lunita(tam: Dp, color: Color, modifier: Modifier = Modifier) {
    val dibujo = remember { PathParser().parsePathString(LUNA).toPath() }
    Canvas(modifier.size(tam)) { scale(size.width / 40f, Offset.Zero) { drawPath(dibujo, color) } }
}

@Composable
fun Asa(modifier: Modifier = Modifier) = Box(
    modifier.size(38.dp, 4.dp).background(LocalColores.current.apagado.copy(alpha = .7f), CircleShape),
)

/** Una fila de lista: círculo con icono, título, detalle y algo a la derecha. */
@Composable
fun Fila(
    icono: String,
    titulo: String,
    detalle: String? = null,
    fondoIcono: Color = LocalColores.current.tarjeta,
    colorIcono: Color = LocalColores.current.tenue,
    imagen: ImageBitmap? = null,
    dibujo: (@Composable () -> Unit)? = null,
    largo: (() -> Unit)? = null,
    derecha: (@Composable RowScope.() -> Unit)? = null,
    alTocar: () -> Unit,
) {
    val c = LocalColores.current
    Row(
        Modifier.fillMaxWidth().toque(RoundedCornerShape(20.dp), largo, alTocar)
            .padding(start = 6.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).background(fondoIcono, CircleShape), Alignment.Center) {
            if (dibujo != null) dibujo()
            else if (imagen != null) Image(imagen, null, Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)))
            else Icono(icono, 21.dp, colorIcono)
        }
        Column(Modifier.weight(1f)) {
            Texto(titulo, 16.5, c.texto, lineas = 1, alto = 1.25)
            if (!detalle.isNullOrEmpty()) Texto(detalle, 13.0, c.tenue, lineas = 1)
        }
        derecha?.invoke(this)
    }
}

@Composable
fun Interruptor(prendido: Boolean, modifier: Modifier = Modifier) {
    // ✓ y ✗ dentro de la perilla.
    val c = LocalColores.current
    val pista = if (prendido) c.pri else c.tope
    Box(
        modifier.size(54.dp, 32.dp).background(pista, CircleShape).padding(4.dp)
            .semantics { contentDescription = if (prendido) "Prendido" else "Apagado" },
        if (prendido) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(24.dp).background(if (prendido) c.sobrePri else c.apagado, CircleShape), Alignment.Center) {
            Icono(if (prendido) Iconos.listo else Iconos.cerrar, 16.dp, if (prendido) c.pri else c.tope)
        }
    }
}

@Composable
fun Encabezado(titulo: String, alVolver: () -> Unit, derecha: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp).height(52.dp),
    Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
) {
    BotonRedondo(Iconos.atras, "Volver", tamIcono = 24.dp, alTocar = alVolver)
    Texto(titulo, 24.0, LocalColores.current.texto, Modifier.weight(1f).padding(start = 6.dp), 500, 1)
    derecha()
}

/** Dos o tres opciones pegadas, como los botones conectados de Material You. */
@Composable
fun Segmentos(opciones: List<Pair<String, String?>>, elegido: Int, modifier: Modifier = Modifier, alElegir: (Int) -> Unit) {
    val c = LocalColores.current
    Row(modifier.fillMaxWidth().height(44.dp), Arrangement.spacedBy(4.dp)) {
        opciones.forEachIndexed { i, (nombre, icono) ->
            val si = i == elegido
            val a = if (i == 0) 22.dp else 8.dp
            val b = if (i == opciones.lastIndex) 22.dp else 8.dp
            val forma = if (si) RoundedCornerShape(22.dp) else RoundedCornerShape(a, b, b, a)
            Row(
                Modifier.weight(1f).height(44.dp).background(if (si) c.pri else c.tarjeta, forma)
                    .toque(forma) { alElegir(i) },
                Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
            ) {
                val color = if (si) c.sobrePri else c.tenue
                val dibujo = if (si) Iconos.listo else icono
                if (dibujo != null) Icono(dibujo, 19.dp, color)
                Texto(nombre, 15.0, color, peso = 600, lineas = 1)
            }
        }
    }
}

enum class Lugar(val nombre: String, val icono: String, val lleno: String) {
    Inicio("Inicio", Iconos.casa, Iconos.casaLlena),
    Pestanas("Pestañas", Iconos.pestanas, Iconos.pestanasLleno),
    Guardado("Guardado", Iconos.marcador, Iconos.marcadorLleno),
    Historial("Historial", Iconos.historial, Iconos.historialLleno),
}

@Composable
fun BarraDeAbajo(actual: Lugar, pestanas: Int, abajo: Dp, modifier: Modifier = Modifier, alIr: (Lugar) -> Unit) {
    val c = LocalColores.current
    Row(
        modifier.fillMaxWidth().background(c.tarjeta).padding(8.dp, 10.dp, 8.dp, 10.dp + abajo),
        Arrangement.SpaceAround,
    ) {
        Lugar.values().forEach { l ->
            val si = l == actual
            Column(
                Modifier.width(88.dp).toque(RoundedCornerShape(20.dp)) { alIr(l) },
                Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(64.dp, 32.dp).background(if (si) c.sec else Color.Transparent, CircleShape), Alignment.Center) {
                    Icono(if (si) l.lleno else l.icono, 24.dp, if (si) c.sobreSec else c.tenue)
                    if (l == Lugar.Pestanas && pestanas > 0) Contador(pestanas, Modifier.offset(14.dp, (-7).dp))
                }
                Texto(l.nombre, 12.5, if (si) c.texto else c.tenue, peso = if (si) 600 else 500, lineas = 1)
            }
        }
    }
}

@Composable
private fun BoxScope.Contador(n: Int, modifier: Modifier) {
    val c = LocalColores.current
    Box(modifier.height(17.dp).background(c.pri, CircleShape).padding(horizontal = 5.5.dp), Alignment.Center) {
        Texto(if (n > 99) "99" else "$n", 11.0, c.sobrePri, peso = 700, alto = 1.0)
    }
}

fun Modifier.borde(forma: Shape, color: Color, ancho: Dp = 1.5.dp) = border(ancho, color, forma)
