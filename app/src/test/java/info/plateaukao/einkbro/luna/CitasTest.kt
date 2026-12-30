package info.plateaukao.einkbro.luna

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CitasTest {
    private val casos = listOf(
        // El dato va dentro de los corchetes.
        "1. **Periodo:** [[76 años en promedio]]." to "1. **Periodo:** 76 años en promedio.",
        "1. **Último y próximo paso:** [[9 de febrero de 1986]], [[28 de julio de 2061]]." to "1. **Último y próximo paso:** 9 de febrero de 1986, 28 de julio de 2061.",
        "1. **Último y próximo paso:** [[9 de febrero de 1986]] y [[28 de julio de 2061]]." to "1. **Último y próximo paso:** 9 de febrero de 1986 y 28 de julio de 2061.",
        "1. Descubrimiento: [[239 a. C. (primer avistamiento documentado)]]" to "1. Descubrimiento: 239 a. C. (primer avistamiento documentado)",
        "1. Fecha: [[239 a. C.]]." to "1. Fecha: 239 a. C.",
        "1. **Fecha:** [[239 a. C.]], [[1705]]." to "1. **Fecha:** 239 a. C., 1705.",
        "El cometa orbita el Sol cada 76 años en promedio. [[orbita alrededor del Sol cada 76 años en promedio]]." to "El cometa orbita el Sol cada 76 años en promedio.",
        "También se ve a simple vista [[a simple vista desde la Tierra]]." to "También se ve a simple vista.",
        "**Nombre** [[Edmund Halley]]" to "**Nombre** Edmund Halley",
        "1. **Nombre** [[Edmund Halley]]" to "1. **Nombre**: Edmund Halley",
        "- Masa: [[2.2 × 10¹⁴ kg]]" to "- Masa: 2.2 × 10¹⁴ kg",
        "Su masa es de [[2.2 × 10¹⁴ kg]]." to "Su masa es de 2.2 × 10¹⁴ kg.",
        "El cometa [[Halley]] orbita el Sol" to "El cometa Halley orbita el Sol",
        "Orbita el Sol [[cada 76 años en promedio]]." to "Orbita el Sol cada 76 años en promedio.",
        "[[Halley vuelve en 2061]]" to "Halley vuelve en 2061",
        "Datos:\n[[2.30 m/s]]\n[[54 horas]]" to "Datos:\n2.30 m/s\n54 horas",
        "1. Masa: [[2.2 kg" to "1. Masa: 2.2 kg",
        "1. Masa: [[2.2 kg]" to "1. Masa: 2.2 kg",
        "1. Masa: [[[2.2 kg]]]." to "1. Masa: 2.2 kg.",
        "1. **Periodo [[75.3 años]]**" to "1. **Periodo: 75.3 años**",
        "1. **[[Edmund Halley]]:** calculó la órbita." to "1. **Edmund Halley:** calculó la órbita.",
        "Periodo (en años): [[75.3]] y masa: [[2.2 kg]]." to "Periodo (en años): 75.3 y masa: 2.2 kg.",
        // La cita repite la frase, o va antes.
        "1. [[Halley determinó su período]]. En 1705, Halley determinó su período." to "1. En 1705, Halley determinó su período.",
        "1.. En 1705" to "1. En 1705",
        "1. En 1705 volvió. [[volvió en 1705 el]]" to "1. En 1705 volvió.",
        "1. En 1705 volvió [[volvió en 1705 el]]." to "1. En 1705 volvió.",
        "1. En 1705 volvió. [[a b c]]." to "1. En 1705 volvió.",
        "**1.** En 1705" to "1. En 1705",
        "**1. Masa:** 2 kg" to "1. **Masa:** 2 kg",
        "1.Su masa" to "1. Su masa",
        "1. [[solo la cita]].\n2. [[otra cosa]]. Va así." to "1. Solo la cita.\n2. Va así.",
        "1. Tu frase va. [[palabras copiadas]]" to "1. Tu frase va.",
        "1. **Masa:** [[palabras copiadas]]." to "1. **Masa:**",
        "Halley volvió en 1986, [[volvió en 1986]]." to "Halley volvió en 1986.",
        "Halley volvió en 1986 [[volvió en 1986]], y volverá." to "Halley volvió en 1986, y volverá.",
        // Esto no se toca.
        "3.5 km de largo" to "3.5 km de largo",
        "3.º lugar" to "3.º lugar",
        "1986. Fue" to "1986. Fue",
        "12) Algo" to "12) Algo",
        "* algo [1]" to "* algo [1]",
        "a[0] = b" to "a[0] = b",
        "Hola.\n\nQué tal" to "Hola.\n\nQué tal",
        "1. Pasó cerca. [[pasó cerca de la Tierra]] Después se alejó." to "1. Pasó cerca. Después se alejó.",
    )

    @Test
    fun `ningún punto se queda en blanco ni con signos sueltos`() {
        for ((crudo, debe) in casos) assertEquals(crudo, debe, Citas.limpia(crudo))
    }

    @Test
    fun `mientras escribe no se ven los corchetes, y lo que salió no se borra`() {
        for ((crudo, _) in casos.filterNot { "palabras copiadas" in it.first }) {
            var antes = ""
            for (i in 1..crudo.length) {
                val va = Citas.limpia(crudo.substring(0, i), acabada = false)
                assertFalse(va, "[[" in va || "]]" in va)
                // El número de la lista se acomoda y los signos del final esperan a lo que sigue.
                assertTrue("«$antes» → «$va»", va.replace("*", "").startsWith(antes.replace("*", "").trimEnd('.', ',', ' ', ':', ';', '(', '-', '1', '2', ')')))
                antes = va
            }
        }
    }

    @Test
    fun `cada punto lleva sus citas para señalarlas en la página`() {
        val p = Citas.puntos("Datos:\n1. [[vuelve en 2061]]. El cometa vuelve en 2061.\n2.. **Paso:** [[9 de febrero de 1986]], [[28 de julio de 2061]].")
        assertEquals(listOf(1, 2), p.map { it.n })
        assertEquals(listOf(listOf("vuelve en 2061"), listOf("9 de febrero de 1986", "28 de julio de 2061")), p.map { it.citas })
        assertEquals("Paso: 9 de febrero de 1986, 28 de julio de 2061.", p[1].texto)
    }
}
