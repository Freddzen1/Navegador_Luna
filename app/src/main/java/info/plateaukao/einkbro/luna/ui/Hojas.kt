package info.plateaukao.einkbro.luna.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Una hoja que sube desde abajo, sobre la página oscurecida. */
@Composable
fun Hoja(altoPantalla: Dp, abajo: Dp, alCerrar: () -> Unit, contenido: @Composable ColumnScope.() -> Unit) {
    val c = LocalColores.current
    val sube = LocalEntrada.current.paso
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = sube.value.coerceIn(0f, 1f) }.background(Color(0x80120C1E))
                .clickable(remember { MutableInteractionSource() }, null, onClick = alCerrar),
        )
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxWidth()
                .graphicsLayer { translationY = (1 - sube.value) * size.height }
                // Lo que se asoma por debajo cuando rebota.
                .drawBehind { drawRect(c.bajo, Offset(0f, size.height - 1), Size(size.width, 60.dp.toPx())) }
                .heightIn(max = altoPantalla * .86f)
                .background(c.bajo, RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))
                .clickable(remember { MutableInteractionSource() }, null) {}
                .verticalScroll(rememberScrollState()).padding(14.dp, 12.dp, 14.dp, 14.dp + abajo),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Asa()
            contenido()
        }
    }
}

@Immutable
data class DatosDelMenu(
    val titulo: String,
    val sitio: String,
    val puedeVolver: Boolean = true,
    val puedeAvanzar: Boolean = false,
    val cargando: Boolean = false,
    val esFavorita: Boolean = false,
    val bloqueador: Boolean = true,
    val bloqueados: Int = 0,
    val escritorio: Boolean = false,
    val lectura: Boolean = false,
    val oscura: Boolean = false,
)

enum class Orden {
    Volver, Avanzar, Recargar, Favorita, Compartir, Bloqueador, ParaDespues, Encontrar, Lectura, Escritorio, Oscura,
    Traducir, Pdf, AgregarAlInicio, AbrirAfuera, Sitio, Descargas, Ajustes,
}

@Composable
fun HojaDelMenu(d: DatosDelMenu, altoPantalla: Dp, abajo: Dp, alCerrar: () -> Unit, alCompartirLargo: () -> Unit, alPedir: (Orden) -> Unit) =
    Hoja(altoPantalla, abajo, alCerrar) {
        val c = LocalColores.current
        Column(Modifier.fillMaxWidth().padding(8.dp, 12.dp, 8.dp, 12.dp)) {
            Texto(d.titulo.ifBlank { d.sitio }, 18.0, c.texto, peso = 600, lineas = 1)
            TextoDeSitio(d.sitio, 13.5, c.tenue)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            val boton: @Composable (String, String, Orden, Boolean, Boolean) -> Unit = { icono, dice, orden, puede, marcado ->
                val punta by animateDpAsState(if (marcado) 18.dp else 28.dp, Resorte.vivo())
                val forma = RoundedCornerShape(punta)
                val fondo by animateColorAsState(if (marcado) c.pri else c.tarjeta)
                Box(
                    Modifier.weight(1f).height(56.dp)
                        .then(if (puede) Modifier.toque(forma, fondo, alCompartirLargo.takeIf { orden == Orden.Compartir }, cambia = true) { alPedir(orden) } else Modifier.background(fondo, forma)),
                    Alignment.Center,
                ) { Icono(icono, 24.dp, if (marcado) c.sobrePri else c.texto.copy(alpha = if (puede) 1f else .3f), dice = dice) }
            }
            boton(Iconos.atras, "Atrás", Orden.Volver, d.puedeVolver, false)
            boton(Iconos.adelante, "Adelante", Orden.Avanzar, d.puedeAvanzar, false)
            boton(if (d.cargando) Iconos.cerrar else Iconos.repetir, if (d.cargando) "Parar" else "Recargar", Orden.Recargar, true, false)
            boton(if (d.esFavorita) Iconos.marcadorLleno else Iconos.marcador, "Favorita", Orden.Favorita, true, d.esFavorita)
            boton(Iconos.compartir, "Compartir", Orden.Compartir, true, false)
        }
        Bloqueador(d, Modifier.padding(top = 10.dp)) { alPedir(Orden.Bloqueador) }
        Column(Modifier.padding(top = 6.dp)) {
            Fila(Iconos.luegoLeer, "Guardar para después", "La lees también sin internet") { alPedir(Orden.ParaDespues) }
            Fila(Iconos.enPagina, "Buscar en la página") { alPedir(Orden.Encontrar) }
            Fila(Iconos.lectura, "Modo lectura", derecha = { Interruptor(d.lectura) }) { alPedir(Orden.Lectura) }
            Fila(Iconos.oscuro, "Página oscura", derecha = { Interruptor(d.oscura) }) { alPedir(Orden.Oscura) }
            Fila(Iconos.escritorio, "Versión de computadora", derecha = { Interruptor(d.escritorio) }) { alPedir(Orden.Escritorio) }
            Fila(Iconos.traducir, "Traducir") { alPedir(Orden.Traducir) }
            Fila(Iconos.agregarInicio, "Agregar al inicio") { alPedir(Orden.AgregarAlInicio) }
            Fila(Iconos.pdf, "Guardar como PDF") { alPedir(Orden.Pdf) }
            Fila(Iconos.abrirAfuera, "Abrir en otra app") { alPedir(Orden.AbrirAfuera) }
            Fila(Iconos.lista, "Permisos de este sitio") { alPedir(Orden.Sitio) }
            Fila(Iconos.descargar, "Descargas") { alPedir(Orden.Descargas) }
            Fila(Iconos.ajustes, "Ajustes") { alPedir(Orden.Ajustes) }
        }
    }

@Composable
private fun Bloqueador(d: DatosDelMenu, modifier: Modifier, alTocar: () -> Unit) {
    val c = LocalColores.current
    val forma = RoundedCornerShape(26.dp)
    val color = if (d.bloqueador) c.sobrePriCaja else c.texto
    Row(
        modifier.fillMaxWidth().toque(forma, animateColorAsState(if (d.bloqueador) c.priCaja else c.tarjeta).value, alTocar = alTocar)
            .padding(12.dp, 13.dp, 16.dp, 13.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).background(if (d.bloqueador) c.pri else c.tope, Galleta(8, .07f)), Alignment.Center) {
            Icono(if (d.bloqueador) Iconos.escudoLleno else Iconos.escudo, 24.dp, if (d.bloqueador) c.sobrePri else c.tenue)
        }
        Column(Modifier.weight(1f)) {
            Texto(
                when {
                    !d.bloqueador -> "Anuncios permitidos aquí"
                    d.bloqueados == 0 -> "Página limpia"
                    d.bloqueados == 1 -> "1 anuncio bloqueado"
                    else -> "${d.bloqueados} anuncios bloqueados"
                },
                17.0, color, peso = 600, lineas = 1,
            )
            Texto(if (d.bloqueador) "Anuncios y rastreadores" else "Toca para limpiar ${d.sitio}", 13.0, color.copy(alpha = .8f), lineas = 1)
        }
        Interruptor(d.bloqueador)
    }
}

/** Cambiar o crear un círculo del inicio. */
@Composable
fun HojaDeAcceso(
    nombre: String,
    url: String,
    nuevo: Boolean,
    altoPantalla: Dp,
    abajo: Dp,
    alCerrar: () -> Unit,
    alBorrar: () -> Unit,
    alGuardar: (String, String) -> Unit,
) = Hoja(altoPantalla, abajo, alCerrar) {
    val c = LocalColores.current
    var n by remember { mutableStateOf(nombre) }
    var u by remember { mutableStateOf(url) }
    Texto(if (nuevo) "Agregar al inicio" else "Cambiar este círculo", 22.0, c.texto, Modifier.fillMaxWidth().padding(8.dp, 14.dp), 500)
    Campo("Nombre", n) { n = it }
    Campo("Dirección", u, KeyboardType.Uri) { u = it }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
        if (!nuevo) BotonAncho("Quitar", c.tarjeta, c.texto, Modifier.weight(1f), alTocar = alBorrar)
        BotonAncho("Listo", c.pri, c.sobrePri, Modifier.weight(1f), u.isNotBlank()) { alGuardar(n.trim(), u.trim()) }
    }
}

/** [enlace]: a dónde lleva la imagen al tocarla, si lleva a algún lado. */
@Immutable
data class DatosDeImagen(val foto: ImageBitmap?, val titulo: String, val sitio: String, val enlace: String? = null)

enum class DeImagen { Lens, Guardar, Compartir, Abrir, Copiar, AbrirEnlace, MasDelEnlace }

/** Lo que sale al dejar apretada una imagen. */
@Composable
fun HojaDeImagen(d: DatosDeImagen, altoPantalla: Dp, abajo: Dp, alCerrar: () -> Unit, alPedir: (DeImagen) -> Unit) =
    Hoja(altoPantalla, abajo, alCerrar) {
        val c = LocalColores.current
        Row(Modifier.fillMaxWidth().padding(6.dp, 14.dp, 6.dp, 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(76.dp).clip(RoundedCornerShape(22.dp)).background(c.tarjeta)) {
                d.foto?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Column(Modifier.weight(1f)) {
                Texto(d.titulo, 18.0, c.texto, peso = 600, lineas = 2, alto = 1.2)
                TextoDeSitio(d.sitio, 13.5, c.tenue)
            }
        }
        val forma = RoundedCornerShape(26.dp)
        Row(
            Modifier.fillMaxWidth().toque(forma, c.priCaja) { alPedir(DeImagen.Lens) }.padding(12.dp, 13.dp, 16.dp, 13.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Box(Modifier.size(50.dp).background(c.pri, Galleta(8, .07f)), Alignment.Center) { Icono(Iconos.lens, 27.dp, c.sobrePri) }
            Column(Modifier.weight(1f)) {
                Texto("Buscar con Google Lens", 17.0, c.sobrePriCaja, peso = 600, lineas = 1)
                Texto("De dónde sale, parecidas y su texto", 13.0, c.sobrePriCaja.copy(alpha = .8f), lineas = 1)
            }
            Icono(Iconos.derecha, 24.dp, c.sobrePriCaja)
        }
        Column(Modifier.padding(top = 6.dp)) {
            Fila(Iconos.descargar, "Guardar imagen") { alPedir(DeImagen.Guardar) }
            Fila(Iconos.compartir, "Compartir imagen") { alPedir(DeImagen.Compartir) }
            Fila(Iconos.pestanas, "Abrir en otra pestaña") { alPedir(DeImagen.Abrir) }
            Fila(Iconos.copiar, "Copiar su dirección") { alPedir(DeImagen.Copiar) }
            if (d.enlace != null) {
                Fila(Iconos.abrirAfuera, "Abrir a dónde lleva", d.enlace) { alPedir(DeImagen.AbrirEnlace) }
                Fila(Iconos.puntos, "Más opciones del enlace") { alPedir(DeImagen.MasDelEnlace) }
            }
        }
    }

/** Una pregunta corta con su sí y su no. */
@Composable
fun HojaDePregunta(pregunta: String, detalle: String, si: String, altoPantalla: Dp, abajo: Dp, alCerrar: () -> Unit, alAceptar: () -> Unit) =
    Hoja(altoPantalla, abajo, alCerrar) {
        val c = LocalColores.current
        Column(Modifier.fillMaxWidth().padding(8.dp, 16.dp)) {
            Texto(pregunta, 22.0, c.texto, peso = 500)
            Texto(detalle, 15.5, c.tenue, Modifier.padding(top = 6.dp))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            BotonAncho("No", c.tarjeta, c.texto, Modifier.weight(1f), alTocar = alCerrar)
            BotonAncho(si, c.pri, c.sobrePri, Modifier.weight(1f), alTocar = alAceptar)
        }
    }

@Composable
fun BotonAncho(texto: String, fondo: Color, color: Color, modifier: Modifier, activo: Boolean = true, alTocar: () -> Unit) = Box(
    modifier.height(54.dp).then(if (activo) Modifier.toque(CircleShape, fondo, alTocar = alTocar) else Modifier.background(fondo.copy(alpha = .4f), CircleShape)),
    Alignment.Center,
) { Texto(texto, 16.5, color, peso = 600, lineas = 1) }

@Composable
internal fun Campo(nombre: String, valor: String, teclado: KeyboardType = KeyboardType.Text, alCambiar: (String) -> Unit) {
    val c = LocalColores.current
    val foco = remember { FocusRequester() }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).background(c.tarjeta, RoundedCornerShape(22.dp))
            .clickable(remember { MutableInteractionSource() }, null) { foco.requestFocus() }.padding(18.dp, 10.dp),
    ) {
        Texto(nombre, 12.5, c.pri, peso = 600)
        BasicTextField(
            valor, alCambiar, Modifier.fillMaxWidth().padding(top = 2.dp).focusRequester(foco), singleLine = true,
            textStyle = estilo(17.0, c.texto), cursorBrush = SolidColor(c.pri),
            keyboardOptions = KeyboardOptions(keyboardType = teclado),
            visualTransformation = if (teclado == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
        )
    }
}

@Immutable
data class DatosDeAjustes(
    val buscador: String,
    val buscadores: List<String>,
    val logos: Map<String, Logo> = emptyMap(),
    val bloqueador: Boolean,
    val listas: String,
    val ventanita: Boolean = true,
    val seguir: Boolean = true,
    val tema: Int,
    val delFondo: Boolean,
    val puedeDelFondo: Boolean,
    val luna: String,
    val system: String = "Ahora usa el original",
    val version: String,
)

interface AccionesDeAjustes {
    fun volver()
    fun buscador(nombre: String)
    fun bloqueador()
    fun listas()
    fun ventanita()
    fun seguir()
    fun tema(cual: Int)
    fun delFondo()
    fun luna()
    fun system()
    fun borrarDatos()
    fun navegadorPrincipal()
    fun todos()
    fun acerca()
}

@Composable
fun PantallaDeAjustes(d: DatosDeAjustes, a: AccionesDeAjustes, arriba: Dp, abajo: Dp) {
    val c = LocalColores.current
    Column(Modifier.fillMaxSize().aparece().background(c.fondo).clickable(remember { MutableInteractionSource() }, null) {}.corre().padding(top = arriba)) {
        Encabezado("Ajustes", a::volver)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 20.dp + abajo),
            Arrangement.spacedBy(10.dp),
        ) {
            Caja("Anuncios") {
                Fila(Iconos.escudoLleno, "Bloquear anuncios", "Y a los rastreadores", c.priCaja, c.sobrePriCaja, derecha = { Interruptor(d.bloqueador) }, alTocar = a::bloqueador)
                Fila(Iconos.repetir, "Listas del bloqueador", d.listas, alTocar = a::listas)
            }
            Caja("Video y música") {
                Fila(Iconos.ventanitaLlena, "Ventanita al salir", "El video se achica y te sigue", c.priCaja, c.sobrePriCaja, derecha = { Interruptor(d.ventanita) }, alTocar = a::ventanita)
                Fila(Iconos.audifonos, "Seguir sonando", "Con otra app o la pantalla apagada", c.priCaja, c.sobrePriCaja, derecha = { Interruptor(d.seguir) }, alTocar = a::seguir)
            }
            Caja("Luna") {
                Fila(Iconos.foco, "Tu app Luna", d.luna, c.priCaja, c.sobrePriCaja, alTocar = a::luna)
                Fila(Iconos.perillas, "System de Luna", d.system, c.priCaja, c.sobrePriCaja, alTocar = a::system)
            }
            Caja("Cómo se ve") {
                Segmentos(listOf("Auto" to null, "Claro" to null, "Oscuro" to null), d.tema, Modifier.padding(6.dp, 6.dp, 6.dp, 4.dp), a::tema)
                if (d.puedeDelFondo) {
                    Fila(Iconos.paleta, "Colores de tu fondo", if (d.delFondo) null else "Ahora usa el lila de Luna", derecha = { Interruptor(d.delFondo) }, alTocar = a::delFondo)
                }
            }
            Caja("Buscador") {
                for (b in d.buscadores) {
                    val si = b == d.buscador
                    Fila(Iconos.buscar, b, null, c.alto, c.tenue, dibujo = d.logos[b]?.let { { LogoDelBuscador(24.dp, it) } }, derecha = {
                        if (si) Icono(Iconos.listo, 22.dp, c.pri, Modifier.padding(end = 10.dp))
                    }) { a.buscador(b) }
                }
            }
            Caja("Más") {
                Fila(Iconos.mundo, "Usar como navegador principal", alTocar = a::navegadorPrincipal)
                Fila(Iconos.limpiar, "Borrar datos de navegación", alTocar = a::borrarDatos)
                Fila(Iconos.lista, "Todos los ajustes", "Los que trae EinkBro: gestos, respaldo, guiones, voz", alTocar = a::todos)
                Fila(Iconos.codigo, "Luna Web ${d.version}", "Hecho sobre EinkBro, código libre GPL-3.0", alTocar = a::acerca)
            }
        }
    }
}
