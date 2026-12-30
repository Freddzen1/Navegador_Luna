package info.plateaukao.einkbro.luna.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

@Immutable
data class DatosDeBarra(
    val sitio: String = "",
    val segura: Boolean = true,
    val incognito: Boolean = false,
    val pestanas: Int = 1,
    /** De 0 a 1 mientras carga; null cuando ya cargó. */
    val carga: Float? = null,
)

interface AccionesDeBarra {
    fun inicio()
    fun direccion()
    fun luna()
    fun pestanas()
    fun nuevaPestana()
    fun menu()
}

@Composable
fun BarraFlotante(d: DatosDeBarra, a: AccionesDeBarra, modifier: Modifier = Modifier) {
    val c = LocalColores.current
    Row(
        modifier.salePorAbajo().fillMaxWidth().widthIn(max = 560.dp).shadow(10.dp, CircleShape).height(68.dp)
            .background(c.tarjeta, CircleShape).padding(horizontal = 8.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        BotonRedondo(Iconos.casa, "Inicio", tamIcono = 25.dp, alTocar = a::inicio)
        // Al terminar, la carga llena la pastilla y recién ahí se desvanece.
        val carga by animateFloatAsState(d.carga ?: 1f, tween(260))
        val seVe by animateFloatAsState(if (d.carga != null) 1f else 0f, tween(if (d.carga != null) 80 else 420, if (d.carga != null) 0 else 200))
        Row(
            Modifier.weight(1f).padding(horizontal = 4.dp).height(48.dp).toque(CircleShape, c.alto, alTocar = a::direccion)
                .drawBehind {
                    if (seVe > 0f) drawRoundRect(c.pri.copy(alpha = .28f * seVe), size = Size(size.width * carga, size.height), cornerRadius = CornerRadius(size.height / 2))
                }
                .padding(horizontal = 14.dp),
            Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
        ) {
            Icono(
                if (d.incognito) Iconos.antifaz else if (d.segura) Iconos.candado else Iconos.candadoAbierto,
                if (d.incognito) 18.dp else 15.dp, c.tenue,
                dice = if (d.segura) "Conexión segura" else "Conexión no segura",
            )
            TextoDeSitio(d.sitio, 15.5, c.texto, Modifier.weight(1f, false), 500)
        }
        CaritaDeLuna(54.dp, Modifier.toque(CircleShape, alTocar = a::luna), saluda = true)
        Box(Modifier.size(42.dp).salta(d.pestanas).toque(CircleShape, largo = a::nuevaPestana, alTocar = a::pestanas).semantics { contentDescription = "Pestañas abiertas" }, Alignment.Center) {
            Box(Modifier.size(25.dp).border(2.2.dp, c.texto, RoundedCornerShape(8.dp)), Alignment.Center) {
                Texto(if (d.pestanas > 99) "∞" else "${d.pestanas}", if (d.pestanas > 9) 11.5 else 13.5, c.texto, peso = 700, alto = 1.0)
            }
        }
        BotonRedondo(Iconos.puntos, "Menú", tam = 40.dp, tamIcono = 25.dp, alTocar = a::menu)
    }
}

/** Buscar una palabra dentro de la página, en el lugar de la barra. */
@Composable
fun BarraDeEncontrar(
    texto: String,
    cual: Int,
    total: Int,
    alCambiar: (String) -> Unit,
    alMover: (Boolean) -> Unit,
    alCerrar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalColores.current
    val foco = remember { FocusRequester() }
    Row(
        modifier.salePorAbajo().fillMaxWidth().widthIn(max = 560.dp).shadow(10.dp, CircleShape).height(64.dp)
            .background(c.tarjeta, CircleShape).padding(start = 20.dp, end = 8.dp),
        Arrangement.spacedBy(2.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (texto.isEmpty()) Texto("Buscar en la página", 16.5, c.tenue, lineas = 1)
            BasicTextField(
                texto, alCambiar, Modifier.fillMaxWidth().focusRequester(foco), singleLine = true,
                textStyle = estilo(16.5, c.texto), cursorBrush = SolidColor(c.pri),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { alMover(true) }),
            )
        }
        if (texto.isNotEmpty()) Texto(if (total == 0) "0" else "${cual + 1} de $total", 13.5, c.tenue, lineas = 1)
        BotonRedondo(Iconos.arriba, "Anterior", tam = 40.dp, activo = total > 1) { alMover(false) }
        BotonRedondo(Iconos.abajo, "Siguiente", tam = 40.dp, activo = total > 1) { alMover(true) }
        BotonRedondo(Iconos.cerrar, "Cerrar", tam = 40.dp, fondo = c.alto, alTocar = alCerrar)
    }
    LaunchedEffect(Unit) { runCatching { foco.requestFocus() } }
}
