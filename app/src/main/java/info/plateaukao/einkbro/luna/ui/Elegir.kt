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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Una opción de una lista, con su ✓ si es la puesta. */
@Composable
fun Opcion(nombre: String, puesta: Boolean, alTocar: () -> Unit) {
    val c = LocalColores.current
    Row(
        Modifier.fillMaxWidth().toque(RoundedCornerShape(18.dp), if (puesta) c.priCaja else c.bajo, alTocar = alTocar).heightIn(min = 52.dp).padding(16.dp, 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Texto(nombre, 16.5, if (puesta) c.sobrePriCaja else c.texto, Modifier.weight(1f), if (puesta) 600 else 400, 2)
        if (puesta) Icono(Iconos.listo, 22.dp, c.sobrePriCaja, dice = "Puesta")
    }
}

/** Elegir una de varias: al tocarla queda puesta. */
@Composable
fun HojaDeOpciones(titulo: String, detalle: String?, opciones: List<String>, puesta: Int, altoPantalla: Dp, abajo: Dp, alCerrar: () -> Unit, alElegir: (Int) -> Unit) =
    Hoja(altoPantalla, abajo, alCerrar) {
        Titulo(titulo, detalle)
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp)) {
            opciones.forEachIndexed { i, o -> Opcion(o, i == puesta) { alElegir(i) } }
        }
    }

/** Escribir un valor corto. */
@Composable
fun HojaDeValor(titulo: String, detalle: String?, nombre: String, valor: String, altoPantalla: Dp, abajo: Dp, alCerrar: () -> Unit, alGuardar: (String) -> Unit) =
    Hoja(altoPantalla, abajo, alCerrar) {
        val c = LocalColores.current
        var v by remember { mutableStateOf(valor) }
        Titulo(titulo, detalle)
        Campo(nombre, v) { v = it }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
            BotonAncho("Cancelar", c.tarjeta, c.texto, Modifier.weight(1f), alTocar = alCerrar)
            BotonAncho("Listo", c.pri, c.sobrePri, Modifier.weight(1f)) { alGuardar(v.trim()) }
        }
    }

@Composable
internal fun Titulo(titulo: String, detalle: String?) {
    val c = LocalColores.current
    Column(Modifier.fillMaxWidth().padding(8.dp, 14.dp)) {
        Texto(titulo, 22.0, c.texto, peso = 500)
        if (detalle != null) Texto(detalle, 14.5, c.tenue, Modifier.padding(top = 4.dp))
    }
}

/** Pegar o escribir código, en toda la pantalla. */
@Composable
fun PantallaDeCodigo(titulo: String, codigo: String, arriba: Dp, abajo: Dp, alVolver: () -> Unit, alGuardar: (String) -> Unit) {
    val c = LocalColores.current
    var texto by remember { mutableStateOf(codigo) }
    Column(Modifier.fillMaxSize().aparece().background(c.fondo).clickable(remember { MutableInteractionSource() }, null) {}.corre().padding(top = arriba)) {
        Encabezado(titulo, alVolver)
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp).background(c.bajo, RoundedCornerShape(28.dp)).padding(18.dp, 16.dp)) {
            if (texto.isEmpty()) Texto("Escribe o pega el código aquí", 15.0, c.apagado)
            BasicTextField(
                texto, { texto = it }, Modifier.fillMaxSize().semantics { contentDescription = titulo },
                textStyle = estilo(14.0, c.texto, alto = 1.45).copy(fontFamily = FontFamily.Monospace), cursorBrush = SolidColor(c.pri),
            )
        }
        Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp, 16.dp, 12.dp + abajo), Arrangement.spacedBy(8.dp)) {
            BotonAncho("Cancelar", c.tarjeta, c.texto, Modifier.weight(1f), alTocar = alVolver)
            BotonAncho("Guardar", c.pri, c.sobrePri, Modifier.weight(1f)) { alGuardar(texto) }
        }
    }
}
