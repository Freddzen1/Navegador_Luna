package info.plateaukao.einkbro.luna.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class Tipo { Web, Direccion, Abierta, Guardada, Historial, Sugerencia, Copiado }

@Immutable
data class Sugerencia(val tipo: Tipo, val texto: String, val detalle: String? = null, val valor: String = texto)

interface AccionesDeBuscar {
    fun cambia(texto: TextFieldValue)
    fun volver()
    fun dictar()
    fun lens()
    fun preguntarALuna()
    fun abrir(s: Sugerencia)
    fun rellenar(s: Sugerencia)
    fun ir()
}

@Composable
fun PantallaDeBuscar(
    texto: TextFieldValue,
    sugerencias: List<Sugerencia>,
    a: AccionesDeBuscar,
    arriba: Dp,
    abajo: Dp,
    incognito: Boolean = false,
    enfocar: Boolean = true,
) {
    val c = LocalColores.current
    val foco = remember { FocusRequester() }
    Column(Modifier.fillMaxSize().background(c.fondo).clickable(remember { MutableInteractionSource() }, null) {}.padding(top = arriba)) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp, 10.dp, 12.dp, 0.dp).height(60.dp).background(c.tarjeta, CircleShape)
                .borde(CircleShape, c.pri, 2.dp).padding(start = 5.dp, end = 8.dp),
            Arrangement.spacedBy(2.dp), Alignment.CenterVertically,
        ) {
            BotonRedondo(Iconos.atras, "Volver", tamIcono = 24.dp, alTocar = a::volver)
            LogoDelBuscador(24.dp)
            Box(Modifier.weight(1f).padding(start = 10.dp), Alignment.CenterStart) {
                if (texto.text.isEmpty()) {
                    Texto(if (incognito) "Busca sin dejar rastro" else "Busca o escribe una web", 17.5, c.tenue, lineas = 1)
                }
                BasicTextField(
                    texto, a::cambia,
                    Modifier.fillMaxWidth().focusRequester(foco),
                    textStyle = estilo(17.5, c.texto),
                    singleLine = true,
                    cursorBrush = SolidColor(c.pri),
                    keyboardOptions = KeyboardOptions(
                        autoCorrect = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(onGo = { a.ir() }),
                )
            }
            if (texto.text.isNotEmpty()) {
                BotonRedondo(Iconos.cerrar, "Borrar", tam = 40.dp, tamIcono = 22.dp, color = c.tenue) { a.cambia(TextFieldValue("")) }
            }
            BotonFundido(Iconos.microfonoLleno, "Dictar", 42.dp, 28.dp, a::dictar)
            if (texto.text.isEmpty()) BotonFundido(Iconos.lens, "Google Lens", 42.dp, 28.dp, a::lens)
        }
        val caja = RoundedCornerShape(28.dp)
        Row(
            Modifier.fillMaxWidth().padding(12.dp, 14.dp, 12.dp, 10.dp).height(82.dp).background(c.priCaja, caja)
                .toque(caja, alTocar = a::preguntarALuna).padding(start = 13.dp, end = 16.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            CaritaDeLuna(56.dp)
            Column(Modifier.weight(1f)) {
                Texto("Preguntarle a Luna", 17.5, c.sobrePriCaja, peso = 600, lineas = 1, alto = 1.25)
                Texto("Te contesta en el celular", 13.5, c.sobrePriCaja.copy(alpha = .8f), lineas = 1)
            }
            Box(Modifier.size(40.dp).background(c.pri, CircleShape), Alignment.Center) { Icono(Iconos.subir, 23.dp, c.sobrePri) }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = abajo + 8.dp)) {
            items(sugerencias) { s -> FilaDeSugerencia(s, a) }
        }
    }
    if (enfocar) LaunchedEffect(Unit) { runCatching { foco.requestFocus() } }
}

@Composable
private fun FilaDeSugerencia(s: Sugerencia, a: AccionesDeBuscar) {
    val c = LocalColores.current
    val (icono, fondo, color) = when (s.tipo) {
        Tipo.Web, Tipo.Sugerencia -> Triple(Iconos.buscar, c.tarjeta, c.tenue)
        Tipo.Direccion -> Triple(Iconos.mundo, c.sec, c.sobreSec)
        Tipo.Abierta -> Triple(Iconos.pestanas, c.sec, c.sobreSec)
        Tipo.Guardada -> Triple(Iconos.marcadorLleno, c.terCaja, c.sobreTerCaja)
        Tipo.Historial -> Triple(Iconos.historial, c.tarjeta, c.tenue)
        Tipo.Copiado -> Triple(Iconos.copiar, c.sec, c.sobreSec)
    }
    Fila(icono, s.texto, s.detalle, fondo, color, derecha = {
        if (s.tipo == Tipo.Sugerencia || s.tipo == Tipo.Historial) {
            BotonRedondo(Iconos.rellenar, "Poner en el buscador", tam = 40.dp, tamIcono = 20.dp, color = c.apagado) { a.rellenar(s) }
        }
    }) { a.abrir(s) }
}
