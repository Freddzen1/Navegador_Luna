package info.plateaukao.einkbro.luna.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop

@Immutable
data class DatosDelSystem(
    val original: String,
    val mio: String,
    val esMio: Boolean,
    /** Lo que va siempre después de la página. */
    val fijo: String,
    val tope: Int,
)

interface AccionesDelSystem {
    fun volver()
    fun usar(elMio: Boolean)
    fun escribir(texto: String)
    /** Se copió el original encima de lo suyo. */
    fun copiado(deshacer: () -> Unit)
    fun probar()
}

/** Lo que se le pide a Luna cuando mira una página: verlo, cambiarlo y probarlo. */
@Composable
fun PantallaDelSystem(d: DatosDelSystem, a: AccionesDelSystem, arriba: Dp, abajo: Dp) {
    val c = LocalColores.current
    val escribiendo = abajo > 120.dp
    val campo = rememberTextFieldState(d.mio)
    val desliza = rememberScrollState()
    var alto by remember { mutableIntStateOf(0) }
    val letras = remember { arrayOf<() -> TextLayoutResult?>({ null }) }
    // Al salir el teclado la caja se achica: que el renglón donde escribe siga a la vista.
    LaunchedEffect(alto, escribiendo) {
        val r = letras[0]()
        if (escribiendo && r != null) {
            val abajoDelCursor = r.getCursorRect(campo.selection.end.coerceAtMost(r.layoutInput.text.length)).bottom.toInt()
            if (abajoDelCursor > desliza.value + alto) desliza.scrollTo(abajoDelCursor - alto)
        }
    }
    LaunchedEffect(Unit) { snapshotFlow { campo.text.toString() }.drop(1).collect(a::escribir) }
    val forma = RoundedCornerShape(28.dp)
    Column(Modifier.fillMaxSize().aparece().background(c.fondo).clickable(remember { MutableInteractionSource() }, null) {}.corre().padding(top = arriba)) {
        Encabezado("System de Luna", a::volver)
        BoxWithConstraints(Modifier.weight(1f)) {
            // En un celular chico, con el teclado afuera, el lugar es solo para lo que escribe.
            val apretado = escribiendo && maxHeight < 330.dp
            // Donde no cabe, como acostado, la pantalla corre y la caja del texto no se aplasta.
            Column(
                Modifier.verticalScroll(rememberScrollState()).height(maxOf(maxHeight, if (escribiendo) 200.dp else 440.dp)).padding(16.dp, 4.dp),
                Arrangement.spacedBy(12.dp),
            ) {
                Segmentos(listOf("Original" to null, "El mío" to null), if (d.esMio) 1 else 0) { a.usar(it == 1) }
                if (!apretado) Column(Modifier.fillMaxWidth().background(c.bajo, forma).padding(18.dp, 14.dp)) {
                    Row(Modifier, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Icono(Iconos.candado, 19.dp, c.tenue)
                        Texto("Esto va siempre, y no se cambia", 14.5, c.texto, peso = 600)
                    }
                    if (!escribiendo) Texto(
                        "El título, el sitio y el texto de la página. Después: «${d.fijo.replace('«', '“').replace('»', '”')}»",
                        14.0, c.tenue, Modifier.padding(top = 6.dp), alto = 1.4,
                    )
                }
                Column(
                    Modifier.fillMaxWidth().weight(1f).background(c.bajo, forma).then(if (d.esMio) Modifier.borde(forma, c.pri, 2.dp) else Modifier).padding(18.dp, 15.dp),
                ) {
                    Texto(if (d.esMio) "Escribe lo que quieras que haga" else "Lo que le pide a Luna", 14.5, c.pri, peso = 600)
                    if (d.esMio) {
                        BasicTextField(
                            campo, Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp).onSizeChanged { alto = it.height }.semantics { contentDescription = "Tu system" },
                            inputTransformation = InputTransformation { if (length > d.tope) replace(d.tope, length, "") },
                            textStyle = estilo(15.5, c.texto, alto = 1.45), cursorBrush = SolidColor(c.pri),
                            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                            scrollState = desliza, onTextLayout = { letras[0] = it },
                        )
                        val nota = when {
                            campo.text.length >= d.tope -> "Hasta ahí cabe. Lo demás es para el texto de la página."
                            "[[" !in campo.text || "]]" !in campo.text -> "Sin los [[ ]], los números ya no te llevan a la frase en la página."
                            else -> null
                        }
                        if (nota != null && !apretado) Row(
                            Modifier.padding(top = 10.dp).fillMaxWidth().background(c.priCaja, RoundedCornerShape(20.dp)).padding(14.dp, 11.dp),
                            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                        ) {
                            Icono(Iconos.info, 21.dp, c.sobrePriCaja)
                            Texto(nota, 14.0, c.sobrePriCaja, Modifier.weight(1f), alto = 1.35)
                        }
                    } else Texto(d.original, 15.5, c.texto, Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp), alto = 1.45)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp, 16.dp, abajo + if (escribiendo) 10.dp else 6.dp), Arrangement.spacedBy(8.dp)) {
            if (d.esMio) {
                BotonAncho("Copiar el original", c.tarjeta, c.texto, Modifier.weight(1f)) {
                    val antes = campo.text.toString()
                    campo.setTextAndPlaceCursorAtEnd(d.original)
                    if (antes != d.original) a.copiado { campo.setTextAndPlaceCursorAtEnd(antes); a.escribir(antes) }
                }
                BotonAncho("Probar", c.pri, c.sobrePri, Modifier.weight(1f)) { a.escribir(campo.text.toString()); a.probar() }
            } else BotonAncho("Cambiarlo a mi manera", c.pri, c.sobrePri, Modifier.fillMaxWidth()) { a.usar(true) }
        }
    }
}
