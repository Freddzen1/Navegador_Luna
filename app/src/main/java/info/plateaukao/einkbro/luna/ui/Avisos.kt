package info.plateaukao.einkbro.luna.ui

import android.Manifest
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Lo que un sitio puede pedir prestado del celular. */
enum class Prestado(val icono: String, val titulo: String, val nombre: String, private val quiere: String, vararg val deAndroid: String) {
    Micro(Iconos.microfonoLleno, "¿Le prestas el micrófono?", "el micrófono", "quiere escucharte mientras tengas abierta esta página.", Manifest.permission.RECORD_AUDIO),
    Lugar(Iconos.lugarLleno, "¿Le dices dónde estás?", "tu ubicación", "quiere saber tu ubicación.", Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION);

    fun detalle(sitio: String) = "$sitio $quiere"
}

@Composable
private fun ColumnScope.Cabeza(icono: String, titulo: String, detalle: String) {
    val c = LocalColores.current
    Box(Modifier.padding(top = 18.dp).size(76.dp).background(c.priCaja, Galleta(9, .07f)), Alignment.Center) { Icono(icono, 34.dp, c.sobrePriCaja) }
    Texto(titulo, 23.0, c.texto, Modifier.padding(top = 14.dp), 500, alinea = TextAlign.Center)
    Texto(detalle, 15.5, c.tenue, Modifier.padding(18.dp, 6.dp, 18.dp, 20.dp), alto = 1.35, alinea = TextAlign.Center)
}

@Composable
fun HojaDePermiso(que: Prestado, sitio: String, alto: Dp, abajo: Dp, alCerrar: () -> Unit, unaVez: () -> Unit, siempre: () -> Unit, no: () -> Unit) = Hoja(alto, abajo, alCerrar) {
    val c = LocalColores.current
    Cabeza(que.icono, que.titulo, que.detalle(sitio))
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        BotonAncho("Solo esta vez", c.pri, c.sobrePri, Modifier.fillMaxWidth(), alTocar = unaVez)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            BotonAncho("Siempre aquí", c.tarjeta, c.texto, Modifier.weight(1f), alTocar = siempre)
            BotonAncho("No", c.tarjeta, c.texto, Modifier.weight(1f), alTocar = no)
        }
    }
}

@Composable
fun HojaDeSalida(titulo: String, detalle: String, alto: Dp, abajo: Dp, alCerrar: () -> Unit, alAbrir: () -> Unit) = Hoja(alto, abajo, alCerrar) {
    val c = LocalColores.current
    Cabeza(Iconos.abrirAfuera, titulo, detalle)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        BotonAncho("Quedarme aquí", c.tarjeta, c.texto, Modifier.weight(1f), alTocar = alCerrar)
        BotonAncho("Abrir", c.pri, c.sobrePri, Modifier.weight(1f), alTocar = alAbrir)
    }
}

/** El usuario y la clave que pide el propio sitio, antes de mostrar nada. */
@Composable
fun HojaDeClave(sitio: String, alto: Dp, abajo: Dp, alCerrar: () -> Unit, alEntrar: (String, String) -> Unit) = Hoja(alto, abajo, alCerrar) {
    val c = LocalColores.current
    var usuario by remember { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    Cabeza(Iconos.llave, "Entrar a $sitio", "El sitio pide un usuario y una clave.")
    Campo("Usuario", usuario) { usuario = it }
    Campo("Clave", clave, KeyboardType.Password) { clave = it }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
        BotonAncho("Cancelar", c.tarjeta, c.texto, Modifier.weight(1f), alTocar = alCerrar)
        BotonAncho("Entrar", c.pri, c.sobrePri, Modifier.weight(1f), usuario.isNotEmpty()) { alEntrar(usuario, clave) }
    }
}

/** Achica el video para seguir en otra cosa. Sale encima de la barra mientras uno suena. */
@Composable
fun BotonVentanita(modifier: Modifier, alTocar: () -> Unit) {
    val c = LocalColores.current
    Row(
        modifier.despide().entra(0, 20.dp, .8f).shadow(8.dp, CircleShape).height(52.dp).toque(CircleShape, c.priCaja, alTocar = alTocar).padding(start = 16.dp, end = 20.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Icono(Iconos.ventanita, 24.dp, c.sobrePriCaja)
        Texto("Ventanita", 15.5, c.sobrePriCaja, peso = 600, lineas = 1)
    }
}

/** El aviso de una ventana que se abrió sola, con su botón a la derecha. */
@Composable
fun AvisoAncho(texto: String, boton: String, modifier: Modifier, alTocar: () -> Unit) {
    val c = LocalColores.current
    Row(
        modifier.despide().entra(0, 20.dp, .8f).fillMaxWidth().height(56.dp).background(c.texto, CircleShape).padding(start = 20.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto(texto, 14.5, c.fondo, Modifier.weight(1f), 500, 1)
        Box(Modifier.height(42.dp).toque(CircleShape, c.fondo.copy(alpha = .12f), alTocar = alTocar).padding(horizontal = 16.dp), Alignment.Center) { Texto(boton, 14.5, c.fondo, peso = 700) }
    }
}
