package info.plateaukao.einkbro.luna.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Cómo se mueve todo. Los resortes son dos: uno que rebota, para lo chico, y uno que apenas se pasa,
 * para lo grande. Nada se mueve si no hay algo que contar, y Android los apaga con «Quitar animaciones».
 */
object Resorte {
    fun <T> vivo(): AnimationSpec<T> = spring(.48f, 520f)
    fun <T> suave(): AnimationSpec<T> = spring(.82f, 330f)
    fun <T> salida(): AnimationSpec<T> = tween(190, easing = FastOutSlowInEasing)
}

/** Con «Quitar animaciones» puesto en Android. Lo que da vueltas sin fin se queda quieto en vez de parpadear. */
internal suspend fun sinAnimaciones() = currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f

/** Espera con el reloj de las animaciones, así sin animaciones tampoco hay espera. */
suspend fun esperar(ms: Int) { if (ms > 0 && !sinAnimaciones()) animate(0f, 1f, animationSpec = tween(ms, easing = LinearEasing)) { _, _ -> } }

/** Por dónde va la entrada de la pantalla o el panel de encima: 0 afuera, 1 en su sitio. */
class Entrada(inicio: Float) {
    val paso = Animatable(inicio)
    var seVa by mutableStateOf(false)
}

val LocalEntrada = compositionLocalOf { Entrada(1f) }

private class Puesta<T>(var valor: T, val entrada: Entrada = Entrada(0f))

/** Muestra [valor] con su entrada, y lo despide con la salida antes de quitarlo. */
@Composable
fun <T : Any> Escena(valor: T?, clave: (T) -> Any = { it }, contenido: @Composable (T) -> Unit) {
    var puestas by remember { mutableStateOf(emptyList<Puesta<T>>()) }
    val ultima = puestas.lastOrNull()
    if (valor == null) ultima?.entrada?.seVa = true
    else if (ultima == null || clave(ultima.valor) != clave(valor)) {
        ultima?.entrada?.seVa = true
        puestas = puestas + Puesta(valor)
    } else {
        // La misma otra vez, aunque ya se estuviera yendo: regresa desde donde iba.
        ultima.valor = valor
        ultima.entrada.seVa = false
    }
    for (p in puestas) key(p) {
        LaunchedEffect(p.entrada.seVa) {
            if (p.entrada.seVa) { p.entrada.paso.animateTo(0f, Resorte.salida()); puestas = puestas - p }
            else p.entrada.paso.animateTo(1f, Resorte.suave())
        }
        CompositionLocalProvider(LocalEntrada provides p.entrada) { contenido(p.valor) }
    }
}

/** Se anota en [cubierto] mientras esta pantalla tapa del todo a la de atrás. */
@Composable
fun Cubre(cubierto: MutableState<Entrada?>) {
    val e = LocalEntrada.current
    LaunchedEffect(e) {
        snapshotFlow { !e.seVa && e.paso.value >= 1f && !e.paso.isRunning }.collect { if (it) cubierto.value = e else if (cubierto.value === e) cubierto.value = null }
    }
    DisposableEffect(e) { onDispose { if (cubierto.value === e) cubierto.value = null } }
}

/** La pantalla aparece y se va fundiéndose. */
fun Modifier.aparece(): Modifier = composed {
    val e = LocalEntrada.current
    graphicsLayer { alpha = (e.paso.value * if (e.seVa) 1f else 2.4f).coerceIn(0f, 1f) }
}

/** Lo de adentro llega corriéndose un poquito desde su [lado]; la barra de abajo se queda en su sitio. */
fun Modifier.corre(lado: Int = 1): Modifier = composed {
    val e = LocalEntrada.current
    graphicsLayer { translationX = (1 - e.paso.value) * 36.dp.toPx() * lado * if (e.seVa) -1 else 1 }
}

/** Cada pedazo de la pantalla sube a su sitio, uno detrás de otro. */
fun Modifier.entra(turno: Int, sube: Dp = 26.dp, crece: Float = 1f, desde: TransformOrigin = TransformOrigin.Center, espera: Int = 38): Modifier = composed {
    val e = LocalEntrada.current
    val quieta = remember { e.paso.value >= 1f }
    val p = remember { Animatable(if (quieta) 1f else 0f) }
    LaunchedEffect(Unit) { if (!quieta) { esperar(turno * espera); p.animateTo(1f, spring(.68f, 360f)) } }
    graphicsLayer {
        val x = p.value
        alpha = (x * 1.8f).coerceIn(0f, 1f)
        translationY = (1 - x) * sube.toPx()
        val k = crece + (1 - crece) * x
        scaleX = k; scaleY = k; transformOrigin = desde
    }
}

/** Sale de golpe con un rebote, como una burbuja. Si no es [nuevo], ya está ahí. */
fun Modifier.brota(desde: TransformOrigin = TransformOrigin.Center, espera: Int = 0, de: Float = .4f, nuevo: Boolean = true): Modifier = composed {
    val p = remember { Animatable(if (nuevo) 0f else 1f) }
    LaunchedEffect(Unit) { esperar(espera); p.animateTo(1f, Resorte.vivo()) }
    graphicsLayer {
        alpha = (p.value * 2.5f).coerceIn(0f, 1f)
        val k = de + (1 - de) * p.value
        scaleX = k; scaleY = k; transformOrigin = desde
    }
}

/** Una barra que sube con un rebote chiquito y se estira hasta su ancho. */
fun Modifier.salePorAbajo(): Modifier = composed {
    val e = LocalEntrada.current
    graphicsLayer {
        val p = e.paso.value
        translationY = (1 - p) * (size.height + 40.dp.toPx())
        scaleX = .8f + .2f * p.coerceAtMost(1.02f)
    }
}

/** El dedo que sigue puesto después de dejar apretado un enlace: al soltarlo se elige lo que tenga debajo. */
class Arrastre {
    var punto by mutableStateOf<Offset?>(null)
    internal val zonas = HashMap<Any, Pair<() -> Rect, () -> Unit>>()

    fun soltar() {
        val p = punto ?: return
        punto = null
        zonas.values.firstOrNull { p in it.first() }?.second?.invoke()
    }
}

val LocalArrastre = staticCompositionLocalOf<Arrastre?> { null }

/** Lo mismo que tocarlo, pero llegando con el dedo que ya estaba puesto. */
private fun Modifier.alcanzable(pri: Color, alTocar: () -> Unit): Modifier = composed {
    val arrastre = LocalArrastre.current ?: return@composed this
    val yo = remember { Any() }
    var sitio by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val toca by rememberUpdatedState(alTocar)
    val zona = { sitio?.takeIf { it.isAttached }?.boundsInWindow() ?: Rect.Zero }
    val encima by remember { derivedStateOf { arrastre.punto?.let { it in zona() } == true } }
    DisposableEffect(arrastre) { arrastre.zonas[yo] = zona to { toca() }; onDispose { arrastre.zonas.remove(yo) } }
    onGloballyPositioned { sitio = it }
        .drawWithContent { drawContent(); if (encima) drawRect(pri.copy(alpha = .22f)) }
}

/** Recorta dibujando. En Android 10, una capa que cambia de [forma] desaparece al terminar el cambio. */
private fun Modifier.recorta(forma: Shape) = drawWithCache {
    val p = Path().apply { addOutline(forma.createOutline(size, layoutDirection, this@drawWithCache)) }
    onDrawWithContent { clipPath(p) { this@onDrawWithContent.drawContent() } }
}

/** Se hunde un poquito bajo el dedo y rebota al soltarlo, con su fondo y todo. Con [cambia], la forma se está moviendo. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.toque(forma: Shape, fondo: Color = Color.Transparent, largo: (() -> Unit)? = null, cambia: Boolean = false, alTocar: () -> Unit): Modifier = composed {
    val e = LocalEntrada.current
    val i = remember { MutableInteractionSource() }
    val hundido = remember { Animatable(0f) }
    LaunchedEffect(i) {
        i.interactions.collectLatest {
            when (it) {
                is PressInteraction.Press -> hundido.animateTo(1f, tween(90, easing = LinearOutSlowInEasing))
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    // Un toque cortito también se tiene que notar.
                    if (hundido.value < .8f) hundido.animateTo(1f, tween(60))
                    hundido.animateTo(0f, Resorte.vivo())
                }
            }
        }
    }
    graphicsLayer {
        val k = 1 - hundido.value * (9.dp.toPx() / maxOf(size.width, size.height, 1f)).coerceAtMost(.14f)
        scaleX = k; scaleY = k
    }.then(if (cambia) Modifier.background(fondo, forma).recorta(forma) else Modifier.clip(forma).background(fondo)).alcanzable(LocalColores.current.pri) { if (!e.seVa) alTocar() }.then(
        // Lo que ya se está yendo no vuelve a contestar.
        if (largo == null) Modifier.clickable(i, LocalIndication.current, role = Role.Button) { if (!e.seVa) alTocar() }
        else Modifier.combinedClickable(i, LocalIndication.current, role = Role.Button, onLongClick = largo) { if (!e.seVa) alTocar() },
    )
}

/** La «galleta» de Material You: un círculo de borde ondulado. Puede ir de una forma a otra y girar. */
class Galleta(
    private val lobulos: Int = 9, private val hondura: Float = .055f,
    private val otra: Galleta? = null, private val mezcla: Float = 0f, private val giro: Float = 0f,
) : Shape {
    private fun radio(a: Double) = 1 - hondura + hondura * cos(lobulos * a).toFloat()

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = minOf(size.width, size.height) / 2
        val medio = Offset(size.width / 2, size.height / 2)
        val pasos = 144
        val p = Path()
        for (i in 0 until pasos) {
            val a = 2 * PI * i / pasos
            val d = r * (if (otra == null) radio(a) else radio(a) * (1 - mezcla) + otra.radio(a) * mezcla)
            val b = a - PI / 2 + giro * PI / 180
            val x = medio.x + d * cos(b).toFloat()
            val y = medio.y + d * sin(b).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        return Outline.Generic(p)
    }
}

private val FORMAS = listOf(9 to .055f, 5 to .085f, 8 to .075f, 4 to .1f, 12 to .05f, 6 to .08f)

/** El marco de Luna: quieto casi siempre; mientras piensa va cambiando de forma y dando vueltas. */
class MarcoVivo {
    private val vuelta = Animatable(0f)
    private val paso = Animatable(0f)

    fun forma(): Shape {
        val p = paso.value.coerceAtLeast(0f)
        val i = p.toInt()
        val (a, ha) = FORMAS[i % FORMAS.size]
        val (b, hb) = FORMAS[(i + 1) % FORMAS.size]
        return Galleta(a, ha, Galleta(b, hb), p - i, vuelta.value)
    }

    /** Una sola vuelta corta, de saludo. */
    suspend fun saludar() { vuelta.animateTo(vuelta.value + 120f, spring(.5f, 160f)) }

    suspend fun pensar() = coroutineScope {
        if (sinAnimaciones()) return@coroutineScope
        launch { while (true) vuelta.animateTo(vuelta.value + 360f, tween(5200, easing = LinearEasing)) }
        while (true) { paso.animateTo(paso.value.toInt() + 1f, spring(.62f, 190f)); esperar(120) }
    }

    /** Termina en su galleta de siempre. */
    suspend fun calmar() = coroutineScope {
        if (paso.value == 0f && vuelta.value == 0f) return@coroutineScope
        val fin = ((paso.value.toInt() + FORMAS.size - 1) / FORMAS.size) * FORMAS.size
        launch { paso.snapTo(if (fin == 0) 0f else fin - 1 + (paso.value % 1f)); paso.animateTo(fin.toFloat(), Resorte.vivo()); paso.snapTo(0f) }
        vuelta.animateTo((vuelta.value / 40f).toInt() * 40f + 40f, Resorte.suave())
    }
}

/** Da un saltito cada vez que [algo] cambia. */
fun Modifier.salta(algo: Any?): Modifier = composed {
    val p = remember { Animatable(1f) }
    var antes by remember { mutableStateOf(algo) }
    LaunchedEffect(algo) { if (algo != antes) { antes = algo; p.snapTo(1.32f); p.animateTo(1f, Resorte.vivo()) } }
    graphicsLayer { scaleX = p.value; scaleY = p.value }
}

/** Al irse la pantalla, esto se desvanece con ella. */
fun Modifier.despide(): Modifier = composed {
    val e = LocalEntrada.current
    graphicsLayer { alpha = if (e.seVa) e.paso.value.coerceIn(0f, 1f) else 1f }
}

/** Luna se asoma por detrás del panel, y se agacha cuando se va ella o cuando se va el [panel]. */
fun Modifier.asoma(panel: Entrada): Modifier = composed {
    val e = LocalEntrada.current
    val sube = remember { Animatable(0f) }
    val mece = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        esperar(170)
        launch { esperar(260); mece.animateTo(-2.6f, spring(.6f, 120f)); mece.animateTo(1.6f, spring(.6f, 110f)); mece.animateTo(0f, spring(.5f, 90f)) }
        sube.animateTo(1f, spring(.56f, 210f))
    }
    // El panel la tapa por abajo; por arriba queda aire para el saltito.
    drawWithContent { clipRect(-size.width, -size.height, size.width * 2) { this@drawWithContent.drawContent() } }.graphicsLayer {
        val seVa = minOf(if (e.seVa) e.paso.value else 1f, if (panel.seVa) panel.paso.value else 1f)
        translationY = size.height * (1 - sube.value + 1 - seVa) + 14.dp.toPx() * sube.value.coerceAtMost(1f)
        rotationZ = mece.value; transformOrigin = TransformOrigin(.5f, 1.6f)
    }
}

/** Un brillo que pasa por las letras mientras piensa. */
fun Modifier.destello(luz: Color): Modifier = composed {
    val x = remember { Animatable(-.4f) }
    LaunchedEffect(Unit) { if (!sinAnimaciones()) while (true) { x.snapTo(-.4f); x.animateTo(1.4f, tween(1300, easing = LinearEasing)); esperar(150) } }
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val m = size.width * x.value; val r = size.width * .3f
        drawRect(Brush.horizontalGradient(listOf(luz.copy(alpha = 0f), luz, luz.copy(alpha = 0f)), m - r, m + r), blendMode = BlendMode.SrcAtop)
    }
}

/**
 * El panel mide lo que pide su contenido, y llega a la medida nueva estirándose: la cabecera arriba, el campo abajo.
 * Lo que tapa el teclado ([abajo]) se mueve con el teclado, sin resorte.
 */
fun Modifier.altoVivo(maximo: Dp, lleno: Boolean, abajo: Dp): Modifier = composed {
    val alto = remember { Animatable(-1f) }
    var meta by remember { mutableStateOf(-1f) }
    LaunchedEffect(meta) { if (meta >= 0) { if (alto.value < 0) alto.snapTo(meta) else alto.animateTo(meta, spring(.86f, 360f)) } }
    layout { pieza, limites ->
        val tope = maxOf(minOf(maximo.roundToPx(), limites.maxHeight), 0)
        val pide = if (lleno) tope else minOf(pieza.maxIntrinsicHeight(limites.maxWidth), tope)
        val tapa = abajo.roundToPx()
        meta = (pide - tapa).toFloat().coerceAtLeast(0f)
        val h = (if (alto.value < 0) pide else alto.value.roundToInt() + tapa).coerceIn(0, tope)
        val p = pieza.measure(limites.copy(minHeight = h, maxHeight = h))
        layout(p.width, p.height) { p.place(0, 0) }
    }
}
