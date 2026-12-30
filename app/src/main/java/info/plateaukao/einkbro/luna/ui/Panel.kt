package info.plateaukao.einkbro.luna.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class Mensaje(
    val deLuna: Boolean,
    val texto: String,
    /** Todavía está escribiendo. */
    val escribiendo: Boolean = false,
    /** Qué puntos sí se encontraron en la página, y ya están marcados. */
    val marcados: Set<Int> = emptySet(),
)

@Immutable
data class DatosDelPanel(
    /** Hay una página abierta debajo; si no, es una charla suelta. */
    val conPagina: Boolean = true,
    val mensajes: List<Mensaje> = emptyList(),
    val subtitulo: String = "Tu E4B, en el celular",
    /** Lo que falta para poder hablar con ella, en una línea; null si está lista. */
    val aviso: String? = null,
    val botonDelAviso: String? = null,
    val grande: Boolean = false,
    val hablando: Boolean = false,
    val figura: ImageBitmap? = null,
    /** Usa el system que él escribió: el botón lleva a cambiarlo. */
    val conSuSystem: Boolean = false,
)

interface AccionesDelPanel {
    fun enviar(texto: String)
    fun parar()
    fun cerrar()
    fun agrandar()
    fun masCosas()
    fun dictar()
    fun copiar(m: Mensaje)
    fun leerEnVoz(m: Mensaje)
    fun repetir()
    fun guardarNota(m: Mensaje)
    fun irAlPunto(n: Int)
    fun resolverAviso()
    fun system()
}

val SUGERENCIAS_DE_PAGINA = listOf(
    Iconos.resumen to "Resúmemela en cortito",
    Iconos.foco to "Explícamela más fácil",
    Iconos.preguntas to "Hazme preguntas para estudiarla",
)
val SUGERENCIAS_SUELTAS = listOf(
    Iconos.foco to "Explícame algo de mis clases",
    Iconos.cuervo to "Cuéntame de un ave del Ecuador",
    Iconos.codigo to "Ayúdame con un código",
)

@Composable
fun PanelDeLuna(
    d: DatosDelPanel,
    a: AccionesDelPanel,
    altoPantalla: Dp,
    arriba: Dp,
    abajo: Dp,
    dictado: String = "",
    modifier: Modifier = Modifier,
) {
    val c = LocalColores.current
    val vacio = d.mensajes.isEmpty()
    val conTeclado = abajo > 120.dp
    val e = LocalEntrada.current
    Box(modifier.fillMaxSize(), Alignment.BottomCenter) {
        // Recién llega: la página se oscurece un poco y tocarla la despide.
        val sombra = animateFloatAsState(if (vacio || d.grande) 1f else 0f, tween(260))
        val oscurece by remember { derivedStateOf { sombra.value > 0f } }
        if (oscurece) {
            Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = e.paso.value.coerceIn(0f, 1f) * sombra.value }
                    .background(Brush.verticalGradient(listOf(Color(0x0F181228), Color(0x80181228))))
                    .then(if (vacio || d.grande) Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = a::cerrar) else Modifier),
            )
        }
        Column(Modifier.widthIn(max = 600.dp), horizontalAlignment = Alignment.End) {
            // Primero sube el panel, y ella se asoma detrás con un saltito; al preguntarle, se agacha.
            Escena(d.figura?.takeIf { vacio && !d.grande && !conTeclado }) { figura ->
                Image(
                    figura, "Luna te saluda",
                    // Se ve de la cintura para arriba; el panel le tapa el resto.
                    Modifier.asoma(e).offset(x = 34.dp).height(248.dp).wrapContentHeight(Alignment.Top, true).height(530.dp)
                        .aspectRatio(figura.width / figura.height.toFloat()),
                    contentScale = ContentScale.Fit,
                )
            }
            val forma = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
            val todo = altoPantalla - arriba - 10.dp
            val alto = if (d.grande) todo else if (conTeclado) minOf(todo, abajo + 420.dp) else maxOf(altoPantalla * .56f, 340.dp)
            Column(
                Modifier.fillMaxWidth().graphicsLayer { translationY = (1 - e.paso.value) * size.height }
                    .drawBehind { drawRect(c.fondo, Offset(0f, size.height - 1), Size(size.width, 60.dp.toPx())); drawRect(c.brillo.copy(alpha = if (c.oscuro) .72f else .6f), Offset(0f, size.height - 1), Size(size.width, 60.dp.toPx())) }
                    .shadow(18.dp, forma)
                    .altoVivo(alto, d.grande, abajo)
                    .background(c.fondo, forma)
                    .background(Brush.verticalGradient(.45f to Color.Transparent, 1f to c.brillo.copy(alpha = if (c.oscuro) .72f else .6f)), forma)
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .padding(14.dp, 0.dp, 14.dp, 14.dp + abajo),
            ) {
                Cabecera(d, a, vacio)
                if (d.aviso != null) Aviso(d, a)
                else if (vacio) Sugerencias(d, a, Modifier.weight(1f))
                else Charla(d, a, Modifier.weight(1f))
                if (d.aviso == null || !vacio) Redactar(d, a, dictado)
            }
        }
    }
}

@Composable
private fun Cabecera(d: DatosDelPanel, a: AccionesDelPanel, vacio: Boolean) {
    val c = LocalColores.current
    var arrastre by remember { mutableStateOf(0f) }
    Column(
        Modifier.fillMaxWidth().pointerInput(d.grande) {
            detectVerticalDragGestures(
                onDragEnd = {
                    if (arrastre < -60) { if (!d.grande) a.agrandar() }
                    else if (arrastre > 60) { if (d.grande) a.agrandar() else a.cerrar() }
                    arrastre = 0f
                },
            ) { _, y -> arrastre += y }
        }.padding(top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Asa()
        Row(Modifier.fillMaxWidth().padding(2.dp, 10.dp, 2.dp, 0.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            if (vacio && d.conPagina) {
                Box(Modifier.weight(1f)) {
                    Row(
                        Modifier.height(38.dp).borde(CircleShape, c.linea).padding(start = 10.dp, end = 14.dp),
                        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
                    ) {
                        Icono(Iconos.leyendo, 19.dp, c.pri)
                        Texto("Leyendo esta página", 14.5, c.texto, peso = 500, lineas = 1)
                    }
                }
            } else {
                CaritaDeLuna(46.dp, piensa = d.mensajes.lastOrNull()?.let { it.escribiendo && it.texto.isNotBlank() } == true)
                Column(Modifier.weight(1f).padding(start = 5.dp)) {
                    Texto("Luna", 18.0, c.texto, peso = 600, alto = 1.2)
                    Texto(d.subtitulo, 13.0, c.tenue, lineas = 1)
                }
            }
            if (d.conSuSystem) BotonRedondo(Iconos.perillas, "Cambiar el system", tam = 40.dp, tamIcono = 24.dp, color = c.pri, alTocar = a::system)
            BotonRedondo(if (d.grande) Iconos.achicar else Iconos.agrandar, if (d.grande) "Achicar" else "Agrandar", tam = 40.dp, tamIcono = 20.dp, color = c.tenue, alTocar = a::agrandar)
            BotonRedondo(Iconos.cerrar, "Cerrar", tam = 40.dp, tamIcono = 22.dp, fondo = c.tarjeta, alTocar = a::cerrar)
        }
    }
}

@Composable
private fun Sugerencias(d: DatosDelPanel, a: AccionesDelPanel, modifier: Modifier) = Column(modifier.verticalScroll(rememberScrollState())) {
    val c = LocalColores.current
    Texto(
        if (d.conPagina) "¿Qué hacemos con esta página?" else "¿Qué quieres saber hoy?",
        24.5, c.texto, Modifier.padding(6.dp, 16.dp, 0.dp, 14.dp), 500, 2, 1.25, (-.5).sp,
    )
    Column(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
        for ((i, s) in (if (d.conPagina) SUGERENCIAS_DE_PAGINA else SUGERENCIAS_SUELTAS).withIndex()) {
            val (icono, texto) = s
            Row(
                Modifier.entra(4 + i * 2, 30.dp).fillMaxWidth().height(54.dp)
                    .toque(CircleShape, if (c.oscuro) Color(0x12FFFFFF) else Color(0x0D000000)) { a.enviar(texto) }.padding(horizontal = 18.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                Icono(icono, 22.dp, c.pri)
                Texto(texto, 16.5, c.texto, peso = 500, lineas = 1)
            }
        }
    }
}

@Composable
private fun Aviso(d: DatosDelPanel, a: AccionesDelPanel) {
    val c = LocalColores.current
    Column(Modifier.fillMaxWidth().padding(6.dp, 18.dp, 6.dp, 6.dp), Arrangement.spacedBy(16.dp)) {
        Texto(d.aviso.orEmpty(), 17.0, c.texto, alto = 1.4)
        if (d.botonDelAviso != null) {
            Row(
                Modifier.height(50.dp).toque(CircleShape, c.pri, alTocar = a::resolverAviso)
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { Texto(d.botonDelAviso, 16.0, c.sobrePri, peso = 600, lineas = 1) }
        }
    }
}

@Composable
private fun ColumnScope.Charla(d: DatosDelPanel, a: AccionesDelPanel, modifier: Modifier) {
    val c = LocalColores.current
    val rollo = rememberScrollState()
    // La charla que ya estaba llega con el panel; solo lo que se dice después entra saltando.
    val e = LocalEntrada.current
    val habia = remember { if (e.paso.value < .9f) d.mensajes.size else 0 }
    Column(
        modifier.fillMaxWidth().verticalScroll(rollo).padding(bottom = 8.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        d.mensajes.forEachIndexed { i, m ->
            if (!m.deLuna) {
                Box(Modifier.brota(TransformOrigin(1f, 1f), de = .55f, nuevo = i >= habia).fillMaxWidth().padding(top = 12.dp, start = 48.dp), Alignment.CenterEnd) {
                    Texto(
                        m.texto, 16.5, c.sobrePriCaja,
                        Modifier.background(c.priCaja, RoundedCornerShape(24.dp, 24.dp, 6.dp, 24.dp)).padding(18.dp, 11.dp),
                        500,
                    )
                }
            } else {
                Respuesta(m, a)
                if (!m.escribiendo && m.texto.isNotBlank()) {
                    Row(Modifier.brota(TransformOrigin(0f, .5f), de = .7f, nuevo = i >= habia).padding(top = 2.dp), Arrangement.spacedBy(4.dp)) {
                        BotonRedondo(Iconos.copiar, "Copiar", tam = 42.dp, tamIcono = 19.dp, color = c.tenue) { a.copiar(m) }
                        BotonRedondo(
                            if (d.hablando) Iconos.parar else Iconos.voz, if (d.hablando) "Callar" else "Leer en voz alta",
                            tam = 42.dp, tamIcono = 22.dp, color = c.tenue,
                        ) { a.leerEnVoz(m) }
                        if (i == d.mensajes.lastIndex) {
                            BotonRedondo(Iconos.repetir, "Otra respuesta", tam = 42.dp, tamIcono = 21.dp, color = c.tenue, alTocar = a::repetir)
                        }
                        BotonRedondo(Iconos.nota, "Compartir como nota", tam = 42.dp, tamIcono = 24.dp, color = c.tenue) { a.guardarNota(m) }
                    }
                }
            }
        }
    }
    val largo = d.mensajes.lastOrNull()?.texto?.length ?: 0
    LaunchedEffect(d.mensajes.size, largo / 40, d.mensajes.lastOrNull()?.escribiendo) {
        // En el cuadro que sigue ya se sabe cuánto creció.
        withFrameNanos {}
        rollo.animateScrollTo(rollo.maxValue, tween(220))
    }
}

/** Una línea «1. algo» es un punto con su número; lo demás, párrafos. */
sealed interface Trozo {
    data class Punto(val n: Int, val texto: String) : Trozo
    data class Vineta(val texto: String) : Trozo
    data class Titulo(val texto: String) : Trozo
    data class Parrafo(val texto: String) : Trozo
}

private val PUNTO = Regex("""^\s*(\d{1,2})[.)]\s+(.*)$""")
private val VINETA = Regex("""^\s*[-*•]\s+(.*)$""")

fun trozosDe(texto: String): List<Trozo> = texto.lines().mapNotNull { linea ->
    val l = linea.trim()
    when {
        l.isEmpty() -> null
        PUNTO.matches(l) -> PUNTO.find(l)!!.let { Trozo.Punto(it.groupValues[1].toInt(), it.groupValues[2]) }
        VINETA.matches(l) -> Trozo.Vineta(VINETA.find(l)!!.groupValues[1])
        l.startsWith("#") -> Trozo.Titulo(l.trimStart('#', ' '))
        else -> Trozo.Parrafo(l)
    }
}

@Composable
private fun Respuesta(m: Mensaje, a: AccionesDelPanel) {
    val c = LocalColores.current
    if (m.texto.isBlank() && m.escribiendo) {
        Row(Modifier.brota(TransformOrigin(0f, .5f), 90).padding(6.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            CaritaDeLuna(40.dp, piensa = true)
            Texto("Pensando…", 16.5, c.tenue, Modifier.destello(c.texto))
        }
        return
    }
    Column(Modifier.padding(6.dp, 4.dp, 6.dp, 0.dp), Arrangement.spacedBy(12.dp)) {
        for (t in trozosDe(m.texto)) when (t) {
            is Trozo.Punto -> Row(
                Modifier.fillMaxWidth().then(
                    if (t.n in m.marcados) Modifier.toque(RoundedCornerShape(12.dp)) { a.irAlPunto(t.n) } else Modifier,
                ),
                Arrangement.spacedBy(12.dp),
            ) {
                // Al encontrarlo en la página, el número se prende y da un salto.
                val si = t.n in m.marcados
                Box(
                    Modifier.padding(top = 1.dp).salta(si).size(24.dp).background(animateColorAsState(if (si) c.pri else c.tope).value, CircleShape),
                    Alignment.Center,
                ) { Texto("${t.n}", 13.5, if (si) c.sobrePri else c.texto, peso = 700, alto = 1.0) }
                ConNegritas(t.texto, 17.0, 400, Modifier.weight(1f))
            }
            is Trozo.Vineta -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Box(Modifier.padding(start = 9.dp, top = 10.dp, end = 3.dp).size(6.dp).background(c.pri, CircleShape))
                ConNegritas(t.texto, 17.0, 400, Modifier.weight(1f))
            }
            is Trozo.Titulo -> ConNegritas(t.texto, 18.5, 600)
            is Trozo.Parrafo -> ConNegritas(t.texto, 17.0, 400)
        }
    }
}

@Composable
private fun ConNegritas(texto: String, tam: Double, peso: Int, modifier: Modifier = Modifier) {
    val c = LocalColores.current
    val listo = remember(texto) {
        buildAnnotatedString {
            var i = 0
            for (r in Regex("""\*\*(.+?)\*\*|\*(\S.*?)\*|`(.+?)`""").findAll(texto)) {
                append(texto.substring(i, r.range.first))
                val (fuerte, cursiva, codigo) = r.destructured
                when {
                    fuerte.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(fuerte) }
                    cursiva.isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(cursiva) }
                    else -> append(codigo)
                }
                i = r.range.last + 1
            }
            append(texto.substring(i))
            // La letra de la app solo trae ¹²³: así todo el exponente sale del mismo tamaño.
            for (r in Regex("[¹²³⁰-ⁿ₀-₎]+").findAll(toAnnotatedString().text)) addStyle(SpanStyle(fontFamily = FontFamily.SansSerif), r.range.first, r.range.last + 1)
        }
    }
    BasicText(listo, modifier, estilo(tam, c.texto, peso, 1.4))
}

@Composable
private fun Redactar(d: DatosDelPanel, a: AccionesDelPanel, dictado: String) {
    val c = LocalColores.current
    var texto by remember { mutableStateOf("") }
    LaunchedEffect(dictado) { if (dictado.isNotBlank()) texto = (texto.trim() + " " + dictado).trim() }
    val ocupada = d.mensajes.lastOrNull()?.escribiendo == true
    val mandar = {
        if (texto.isNotBlank() && !ocupada) {
            a.enviar(texto.trim())
            texto = ""
        }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).background(c.alto, RoundedCornerShape(32.dp)).padding(horizontal = 8.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) {
        BotonRedondo(Iconos.mas, "Más cosas", tam = 46.dp, tamIcono = 27.dp, alTocar = a::masCosas)
        Box(Modifier.weight(1f).padding(vertical = 12.dp), Alignment.CenterStart) {
            if (texto.isEmpty()) {
                Texto(if (d.mensajes.isEmpty()) "Pregúntale a Luna" else "Pregúntale otra cosa", 17.0, c.tenue, lineas = 1)
            }
            BasicTextField(
                texto, { texto = it }, Modifier.fillMaxWidth(), maxLines = 5,
                textStyle = estilo(17.0, c.texto), cursorBrush = SolidColor(c.pri),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { mandar() }),
            )
        }
        when {
            ocupada -> BotonRedondo(Iconos.parar, "Parar", tam = 48.dp, tamIcono = 24.dp, fondo = c.pri, color = c.sobrePri, alTocar = a::parar)
            texto.isNotBlank() -> BotonRedondo(Iconos.subir, "Enviar", tam = 48.dp, tamIcono = 24.dp, fondo = c.pri, color = c.sobrePri, alTocar = mandar)
            else -> BotonRedondo(Iconos.microfonoLleno, "Dictar", tam = 48.dp, tamIcono = 24.dp, fondo = c.pri, color = c.sobrePri, alTocar = a::dictar)
        }
    }
}
