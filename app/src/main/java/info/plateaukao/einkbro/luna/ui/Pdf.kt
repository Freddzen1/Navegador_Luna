package info.plateaukao.einkbro.luna.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Un PDF que ya hizo y al que se le pueden sumar páginas. */
data class PdfHecho(val nombre: String, val detalle: String, val uri: String)

interface AccionesDePdf {
    fun medida(cual: Int)
    fun nuevo()
    fun sumar(a: PdfHecho)
    fun quitar(cual: PdfHecho)
}

@Composable
fun HojaDePdf(foto: ImageBitmap?, titulo: String, medidas: List<String>, medida: Int, hechos: List<PdfHecho>, a: AccionesDePdf, altoPantalla: Dp, abajo: Dp, alCerrar: () -> Unit) =
    Hoja(altoPantalla, abajo, alCerrar) {
        val c = LocalColores.current
        Row(Modifier.fillMaxWidth().padding(6.dp, 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Box(Modifier.size(64.dp, 86.dp).shadow(6.dp, RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp)).background(Color.White)) {
                if (foto != null) Image(foto, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            }
            Column(Modifier.weight(1f)) {
                Texto("Guardar como PDF", 22.0, c.texto, peso = 500, lineas = 1)
                Texto(titulo, 14.0, c.tenue, Modifier.padding(top = 3.dp), lineas = 2)
            }
        }
        Texto("Tamaño de la hoja", 14.0, c.pri, Modifier.fillMaxWidth().padding(start = 10.dp, bottom = 8.dp), 600)
        Segmentos(medidas.map { it to null }, medida, alElegir = a::medida)
        Row(
            Modifier.padding(top = 14.dp).fillMaxWidth().toque(RoundedCornerShape(26.dp), c.priCaja, alTocar = a::nuevo).padding(12.dp, 11.dp, 16.dp, 11.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Box(Modifier.size(50.dp).background(c.pri, Galleta(8, .07f)), Alignment.Center) { Icono(Iconos.nuevo, 26.dp, c.sobrePri) }
            Column(Modifier.weight(1f)) {
                Texto("Un PDF nuevo", 17.0, c.sobrePriCaja, peso = 600, lineas = 1)
                Texto("Eliges su nombre y la carpeta", 13.0, c.sobrePriCaja.copy(alpha = .8f), lineas = 1)
            }
            Icono(Iconos.derecha, 24.dp, c.sobrePriCaja)
        }
        if (hechos.isNotEmpty()) Texto("O súmala a uno que ya hiciste", 14.0, c.pri, Modifier.fillMaxWidth().padding(start = 10.dp, top = 16.dp, bottom = 2.dp), 600)
        for (h in hechos) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).toque(RoundedCornerShape(20.dp)) { a.sumar(h) }.padding(6.dp, 7.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                CuadroDeArchivo(Clase.Documento, null, 46.dp)
                Column(Modifier.weight(1f)) {
                    Texto(h.nombre, 16.0, c.texto, lineas = 1)
                    Texto(h.detalle, 13.0, c.tenue, lineas = 1)
                }
            }
            BotonRedondo(Iconos.cerrar, "Quitar ${h.nombre} de la lista", tam = 42.dp, tamIcono = 21.dp, color = c.tenue) { a.quitar(h) }
        }
    }
