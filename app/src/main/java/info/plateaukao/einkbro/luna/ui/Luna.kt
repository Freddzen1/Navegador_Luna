package info.plateaukao.einkbro.luna.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** La fase real de la luna: su ángulo con el sol, con las correcciones más grandes. */
class Fase(ahora: Long) {
    /** 0 nueva, 0.5 llena. */
    val vuelta: Double
    val iluminada: Int
    val nombre: String

    init {
        // Días desde el 1 de enero de 2000 al mediodía.
        val t = (ahora - 946_728_000_000L) / 86_400_000.0
        val d = rad(297.8502 + 12.19074912 * t)
        val sol = rad(357.5291 + 0.98560028 * t)
        val luna = rad(134.9634 + 13.06499295 * t)
        val angulo = d + rad(
            6.289 * sin(luna) - 2.100 * sin(sol) + 1.274 * sin(2 * d - luna) +
                0.658 * sin(2 * d) + 0.214 * sin(2 * luna) + 0.110 * sin(d),
        )
        vuelta = (angulo / (2 * PI)).mod(1.0)
        iluminada = ((1 - cos(angulo)) / 2 * 100).roundToInt()
        nombre = when {
            iluminada <= 2 -> "nueva"
            iluminada >= 98 -> "llena"
            vuelta < .5 -> "creciente"
            else -> "menguante"
        }
    }

    private fun rad(grados: Double) = grados.mod(360.0) * PI / 180
}

@Composable
fun LunaDeHoy(fase: Fase, tam: Dp, modifier: Modifier = Modifier) = Canvas(modifier.size(tam)) {
    val r = size.minDimension / 2 * .96f
    val m = center
    drawCircle(Color(0xFF4A4658), r, m)
    val f = fase.vuelta
    val ancho = r * abs(cos(2 * PI * f)).toFloat()
    val lado = Rect(m.x - r, m.y - r, m.x + r, m.y + r)
    val medio = Rect(m.x - ancho, m.y - r, m.x + ancho, m.y + r)
    val crece = f < .5
    val gorda = f in 0.25..0.75
    // Medio disco del lado con luz, y el borde de la sombra como media elipse.
    val luz = Path().apply {
        arcTo(lado, -90f, if (crece) 180f else -180f, true)
        arcTo(medio, 90f, if (crece == gorda) 180f else -180f, false)
        close()
    }
    drawPath(luz, Color(0xFFE9E6F2))
    clipPath(luz) {
        val manchas = listOf(
            Triple(-.30f, -.32f, .20f), Triple(.22f, -.20f, .13f), Triple(-.12f, .18f, .24f),
            Triple(.38f, .30f, .15f), Triple(-.52f, .10f, .11f), Triple(.06f, .62f, .12f),
        )
        for ((x, y, t) in manchas) drawCircle(Color(0x33706A8A), r * t, Offset(m.x + r * x, m.y + r * y))
    }
}
