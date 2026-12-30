package info.plateaukao.einkbro.luna.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class DeSitio(val icono: String, val titulo: String) {
    Anuncios(Iconos.escudoLleno, "Bloquear anuncios"),
    Cookies(Iconos.galletaIcono, "Cookies"),
    JavaScript(Iconos.js, "JavaScript"),
    Imagenes(Iconos.imagen, "Imágenes"),
    Micro(Iconos.microfono, "Micrófono"),
    Lugar(Iconos.lugar, "Tu ubicación"),
    Tam(Iconos.tamLetra, "Tamaño de letra"),
    Letra(Iconos.letra, "Tipo de letra"),
    Negrita(Iconos.negrita, "Letra en negrita"),
    Grosor(Iconos.negrita, "Su grosor"),
    Negra(Iconos.letraNegra, "Letra negra"),
    Blanco(Iconos.relleno, "Fondo blanco"),
    Invertir(Iconos.invertir, "Invertir colores"),
    Oscura(Iconos.oscuro, "Página oscura"),
    Escritorio(Iconos.escritorio, "Versión de computadora"),
    Ancho(Iconos.agrandar, "Su ancho"),
    Traducir(Iconos.traducir, "Traducir solo"),
    Reserva(Iconos.reserva, "Reserva al pasar de página"),
    Css(Iconos.css, "CSS propio"),
    Guion(Iconos.codigo, "JavaScript propio"),
}

/** Cómo está una cosa aquí. [propia]: cambiada solo para este sitio; si no, sigue a lo general. */
@Immutable
data class Regla(val si: Boolean = false, val valor: String = "", val propia: Boolean = false)

@Immutable
data class DatosDelSitio(
    val sitio: String,
    val cambios: Int,
    val alcances: List<String>,
    val alcance: Int,
    val reglas: Map<DeSitio, Regla>,
)

interface AccionesDelSitio {
    fun volver()
    fun alcance(cual: Int)
    fun tocar(que: DeSitio)
    fun paso(que: DeSitio, mas: Boolean)
    fun deshacer(que: DeSitio)
    fun todoALoGeneral()
}

@Composable
fun PantallaDelSitio(d: DatosDelSitio, a: AccionesDelSitio, arriba: Dp, abajo: Dp) {
    val c = LocalColores.current
    @Composable fun regla(que: DeSitio) = d.reglas[que] ?: Regla()
    @Composable fun Si(que: DeSitio, detalle: String? = null) { val r = regla(que); DelSitio(que, r, a, detalle) { Interruptor(r.si) } }
    @Composable fun Va(que: DeSitio, detalle: String? = null) {
        val r = regla(que)
        DelSitio(que, r, a, detalle) { Texto(r.valor, 14.5, c.tenue, Modifier.widthIn(max = 130.dp), lineas = 1); Icono(Iconos.derecha, 22.dp, c.apagado) }
    }
    @Composable fun Pasos(que: DeSitio) {
        val r = regla(que)
        DelSitio(que, r, a, tocable = false) { Pasos(r.valor) { a.paso(que, it) } }
    }
    Column(Modifier.fillMaxSize().background(c.fondo).padding(top = arriba), horizontalAlignment = Alignment.CenterHorizontally) {
        Encabezado("Permisos de este sitio", a::volver)
        Column(
            Modifier.weight(1f).widthIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 20.dp + abajo),
            Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth().background(c.priCaja, RoundedCornerShape(28.dp)).padding(14.dp, 13.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Box(Modifier.size(50.dp).background(c.pri, Galleta(8, .07f)), Alignment.Center) { Icono(Iconos.mundo, 26.dp, c.sobrePri) }
                Column(Modifier.weight(1f)) {
                    TextoDeSitio(d.sitio, 18.0, c.sobrePriCaja, peso = 600)
                    val solo = if (d.alcance == 0) "solo para este sitio" else "solo para ${d.alcances[d.alcance].replaceFirstChar { it.lowercase() }}"
                    Texto(
                        when (d.cambios) { 0 -> "Igual que los demás sitios"; 1 -> "1 cambio $solo"; else -> "${d.cambios} cambios $solo" },
                        13.0, c.sobrePriCaja.copy(alpha = .8f), lineas = 1,
                    )
                }
            }
            Alcances(d.alcances, d.alcance, a::alcance)
            Caja("Permisos") {
                Si(DeSitio.Anuncios); Si(DeSitio.Cookies); Si(DeSitio.JavaScript); Si(DeSitio.Imagenes)
                // Solo si le dijiste «Siempre aquí»: quitarlo es volver a que pregunte.
                for (x in listOf(DeSitio.Micro, DeSitio.Lugar)) if (x in d.reglas) Si(x)
            }
            Caja("Cómo se ve") {
                Pasos(DeSitio.Tam)
                Va(DeSitio.Letra)
                Si(DeSitio.Negrita, "Prendida, eliges su grosor".takeIf { !regla(DeSitio.Negrita).si })
                if (regla(DeSitio.Negrita).si) Pasos(DeSitio.Grosor)
                Si(DeSitio.Negra); Si(DeSitio.Blanco); Si(DeSitio.Invertir); Si(DeSitio.Oscura)
            }
            Caja("Al abrirlo") {
                Si(DeSitio.Escritorio)
                if (regla(DeSitio.Escritorio).si) Pasos(DeSitio.Ancho)
                Si(DeSitio.Traducir, "Con Google, cada vez que entras")
                Va(DeSitio.Reserva)
            }
            Caja("Avanzado") {
                Codigo(DeSitio.Css, regla(DeSitio.Css), a, null)
                Codigo(DeSitio.Guion, regla(DeSitio.Guion), a, "Al terminar de cargar")
            }
            BotonAncho("Volver todo a lo general", c.tarjeta, if (d.cambios > 0) c.texto else c.apagado, Modifier.fillMaxWidth().padding(top = 4.dp), d.cambios > 0, a::todoALoGeneral)
        }
    }
}

/** Para qué parte del sitio son los cambios. Si no entran los tres de siempre, la tira se corre. */
@Composable
private fun Alcances(nombres: List<String>, puesto: Int, alElegir: (Int) -> Unit) {
    if (nombres.size < 2) return
    if (nombres.size <= 3 && nombres.all { it.length <= 14 }) return Segmentos(nombres.map { it to null }, puesto, alElegir = alElegir)
    val c = LocalColores.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
        nombres.forEachIndexed { i, n ->
            val si = i == puesto
            Row(
                Modifier.height(44.dp).toque(CircleShape, if (si) c.pri else c.tarjeta) { alElegir(i) }.padding(horizontal = 18.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                if (si) Icono(Iconos.listo, 19.dp, c.sobrePri)
                Texto(n, 15.0, if (si) c.sobrePri else c.tenue, Modifier.widthIn(max = 220.dp), 600, 1)
            }
        }
    }
}

@Composable
private fun DelSitio(que: DeSitio, r: Regla, a: AccionesDelSitio, detalle: String? = null, tocable: Boolean = true, derecha: @Composable RowScope.() -> Unit) {
    val c = LocalColores.current
    val forma = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().then(if (tocable) Modifier.toque(forma) { a.tocar(que) } else Modifier).padding(6.dp, 7.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).background(if (r.propia) c.priCaja else c.tarjeta, CircleShape), Alignment.Center) { Icono(que.icono, 21.dp, if (r.propia) c.sobrePriCaja else c.tenue) }
        Column(Modifier.weight(1f)) {
            Texto(que.titulo, 16.5, c.texto, lineas = 1, alto = 1.25)
            if (r.propia) Row(
                Modifier.toque(CircleShape) { a.deshacer(que) }.padding(end = 8.dp),
                Arrangement.spacedBy(5.dp), Alignment.CenterVertically,
            ) {
                Texto("Solo aquí", 13.0, c.pri, peso = 600, lineas = 1)
                Icono(Iconos.deshacer, 15.dp, c.pri, dice = "Volver ${que.titulo} a lo general")
            } else if (detalle != null) Texto(detalle, 13.0, c.tenue, lineas = 1)
        }
        derecha()
    }
}

/** Con código guardado, se prende y se apaga sin perderlo; tocar la fila lo abre. */
@Composable
private fun Codigo(que: DeSitio, r: Regla, a: AccionesDelSitio, detalle: String?) {
    val c = LocalColores.current
    DelSitio(que, r, a, detalle) {
        if (r.propia) Interruptor(r.si, Modifier.toque(CircleShape) { a.paso(que, !r.si) })
        else { Texto("Agregar", 14.5, c.tenue, lineas = 1); Icono(Iconos.derecha, 22.dp, c.apagado) }
    }
}

@Composable
fun Pasos(valor: String, alMover: (Boolean) -> Unit) {
    val c = LocalColores.current
    Row(Modifier.height(38.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
        Box(Modifier.size(40.dp, 38.dp).toque(RoundedCornerShape(19.dp, 8.dp, 8.dp, 19.dp), c.tarjeta) { alMover(false) }, Alignment.Center) { Icono(Iconos.menos, 19.dp, c.texto, dice = "Menos") }
        Box(Modifier.width(56.dp).height(38.dp).background(c.tarjeta, RoundedCornerShape(8.dp)), Alignment.Center) { Texto(valor, 14.5, c.texto, peso = 600, lineas = 1) }
        Box(Modifier.size(40.dp, 38.dp).toque(RoundedCornerShape(8.dp, 19.dp, 19.dp, 8.dp), c.tarjeta) { alMover(true) }, Alignment.Center) { Icono(Iconos.mas, 19.dp, c.texto, dice = "Más") }
    }
}
