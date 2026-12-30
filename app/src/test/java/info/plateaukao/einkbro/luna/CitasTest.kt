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
        "1.  **Período orbital:** \"cada 76 años en promedio\" [[cada 76 años en promedio]]." to "1.  **Período orbital:** \"cada 76 años en promedio\".",
        "Lo llamaban \"[[la estrella con cola]]\"." to "Lo llamaban \"la estrella con cola\".",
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
        // La cita sale como enlace, con una dirección inventada.
        "Lo describieron en 1999, y es el tororoí jocotoco [[Tororoí Jocotoco](https://es.wikipedia.org/wiki/Tororo%C3%AD_Jocotoco)]." to "Lo describieron en 1999, y es el tororoí jocotoco.",
        "1. **Nombre:** [[Tororoí jocotoco](https://es.wikipedia.org/wiki/Tororo%C3%AD)]." to "1. **Nombre:** Tororoí jocotoco.",
        "1. **Nombre:** [Tororoí jocotoco](https://es.wikipedia.org/wiki/Grallaria_(ave))." to "1. **Nombre:** Tororoí jocotoco.",
        "1. Vive en el sur de los Andes. [[el sur de los Andes]](https://es.wikipedia.org/wiki/Andes)" to "1. Vive en el sur de los Andes.",
        "El [Tororoí](https://a.org/b) vive en Ecuador." to "El Tororoí vive en Ecuador.",
        "Vive en Ecuador y Perú. [[https://es.wikipedia.org/wiki/Ecuador]]" to "Vive en Ecuador y Perú.",
        "Vive en los Andes. [[los Andes](https://es.wikipedia.org/wiki" to "Vive en los Andes.",
        "Está en peligro [1] según la UICN (3.1)." to "Está en peligro [1] según la UICN (3.1).",
        // El número sale como fórmula.
        "La masa del cometa es de \$2.2 \\times 10^{14} \\text{ kg}\$. [[Masa: \$2.2 \\times 10^{14} \\text{ kg}\$]]" to "La masa del cometa es de 2.2 × 10¹⁴ kg.",
        "Su densidad es de \$0.315679226 \\text{ g/cm}^3\$ y su gravedad de \$0.0005\$." to "Su densidad es de 0.315679226 g/cm³ y su gravedad de 0.0005.",
        "Cuesta \$5 o \$10, según el día." to "Cuesta \$5 o \$10, según el día.",
        "La entrada cuesta \$5." to "La entrada cuesta \$5.",
        "Es agua, \$H_2O\$, a \$-20^\\circ\\text{C}\$." to "Es agua, H₂O, a -20°C.",
        "El *Grallaria ridgelyi* es un **ave *paseriforme*** chica." to "El *Grallaria ridgelyi* es un **ave *paseriforme*** chica.",
        "*   Es un ave del género *Grallaria*. [[Grallaria ridgelyi]]" to "*   Es un ave del género *Grallaria*.",
        "3. Está clasificada como En peligro (UICN 3.1) [[Estado de conservación]]." to "3. Está clasificada como En peligro (UICN 3.1).",
        // Una cita dentro de otra, o partida en dos renglones.
        "3. El primer avistamiento documentado se registró en [[239 a. C. [[primer avistamiento documentado]]]]." to "3. El primer avistamiento documentado se registró en 239 a. C.",
        "4. Su órbita fue calculada por el astrónomo Edmund Halley en [[1705 [[predicción]]]]." to "4. Su órbita fue calculada por el astrónomo Edmund Halley en 1705 (predicción).",
        "5. Fue la primera observada con detalle por [[sondas espaciales [[Vega 1 y 2, la Giotto]]]]." to "5. Fue la primera observada con detalle por sondas espaciales (Vega 1 y 2, la Giotto).",
        "2. Está en peligro según la UICN. [[Estado de conservación\nEn peligro (UICN 3.1)]]\n3. Mide 22 cm." to "2. Está en peligro según la UICN.\n3. Mide 22 cm.",
        "1. \$2.2 \\times 10^{14} \\text{ kg}\$ [[Masa: 2.2 × 10¹⁴ kg]]." to "1. 2.2 × 10¹⁴ kg.",
        "3. [[75.3 años]] Su período orbital sideral es de 75.3 años." to "3. Su período orbital sideral es de 75.3 años.",
        "1. [[Tororoí jocotoco (Grallaria ridgelyi)]]\n2. [[Ecuador y Perú]]" to "1. Tororoí jocotoco (Grallaria ridgelyi)\n2. Ecuador y Perú",
        // Esto no se toca.
        "3.5 km de largo" to "3.5 km de largo",
        "3.º lugar" to "3.º lugar",
        "1986. Fue" to "1986. Fue",
        "12) Algo" to "12) Algo",
        "* algo [1]" to "* algo [1]",
        "a[0] = b" to "a[0] = b",
        "Hola.\n\nQué tal" to "Hola.\n\nQué tal",
        "1. Pasó cerca. [[pasó cerca de la Tierra]] Después se alejó." to "1. Pasó cerca. Después se alejó.",
        // Una cita sola debajo de lo que ya dijo no es otro párrafo; si es el dato, sí.
        "- Mide 22 cm.\n- Se alimenta de insectos y lombrices.\n\n[[Grallaria ridgelyi Krabbe, Agro & Sornoza, 1999 en Avibase]]." to "- Mide 22 cm.\n- Se alimenta de insectos y lombrices.",
        "1. Mide 22 cm.\n2. Vive en Ecuador y Perú.\n[[Se encuentra en Ecuador y Perú]]\n[[Fue descubierto en 1997]]" to "1. Mide 22 cm.\n2. Vive en Ecuador y Perú.",
        "1. Mide 22 cm.\n[[Mide 22 cm de longitud]]\n2. Vive en Perú.\n[[norte de Perú]]" to "1. Mide 22 cm.\n2. Vive en Perú.",
        "El cóndor planea por horas casi sin aletear.\n\n[[planea por horas casi sin aletear]]" to "El cóndor planea por horas casi sin aletear.",
        "Sí.\n[[pone dos huevos blancos]]" to "Sí.\nPone dos huevos blancos",
        "La página dice:\n\n[[pone dos huevos]]." to "La página dice:\n\nPone dos huevos.",
        "1. **Nombre:**\n[[Tororoí jocotoco]]\n2. **Masa**\n[[200 gramos]]" to "1. **Nombre:**\nTororoí jocotoco\n2. **Masa**\n200 gramos",
        "Es un ave de Ecuador que vive en el bosque.\n[[Mide 22 cm de longitud]]" to "Es un ave de Ecuador que vive en el bosque.\nMide 22 cm de longitud",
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
                assertFalse(va, "[[" in va || "]]" in va || "http" in va || "\\" in va)
                // El número de la lista se acomoda y los signos del final esperan a lo que sigue.
                assertTrue("«$antes» → «$va»", va.replace("*", "").startsWith(antes.replace("*", "").trimEnd('.', ',', ' ', ':', ';', '(', '-', '1', '2', ')')))
                antes = va
            }
        }
    }

    private val conNumeros = listOf(
        "Es un ave chica.\n\n- Está en peligro. [[En peligro]]\n- Mide 22 cm.\n\n[[Krabbe, Agro & Sornoza, 1999 en Avibase]]." to "Es un ave chica.\n\n1. Está en peligro.\n2. Mide 22 cm.",
        "*   **Clase:** ave.\n    *   Muy chica.\n    *   Gris.\n*   **Casa:** Ecuador." to "1. **Clase:** ave.\n    *   Muy chica.\n    *   Gris.\n2. **Casa:** Ecuador.",
        "• [[Vive en Ecuador]]\n• [[Mide 22 cm]]" to "1. Vive en Ecuador\n2. Mide 22 cm",
        "* uno\n* dos\n\nPasos:\n1. tres\n2. cuatro" to "1. uno\n2. dos\n\nPasos:\n3. tres\n4. cuatro",
        "- Datos:\n  1. Mide 22 cm.\n  2. Es gris." to "1. Datos:\n2. Mide 22 cm.\n3. Es gris.",
        "1. Mide 22 cm.\n   - Es chica.\n2. Vive en Perú." to "1. Mide 22 cm.\n   - Es chica.\n2. Vive en Perú.",
        "**Nombre:** Tororoí\n**Masa:** 200 g" to "**Nombre:** Tororoí\n**Masa:** 200 g",
        "Hola, ¿qué tal? -dijo" to "Hola, ¿qué tal? -dijo",
    )

    @Test
    fun `una lista de viñetas sale con sus números, también mientras escribe`() {
        for ((crudo, debe) in conNumeros) {
            assertEquals(crudo, debe, Citas.limpia(crudo, numeros = true))
            var antes = ""
            for (i in 1..crudo.length) {
                val va = Citas.limpia(crudo.substring(0, i), acabada = false, numeros = true)
                assertFalse(va, "[[" in va || "]]" in va)
                assertTrue("«$antes» → «$va»", va.replace("*", "").startsWith(antes.replace("*", "").trimEnd('.', ',', ' ', ':', ';', '(', '-', '1', '2', '3', '4', ')', '\n')))
                antes = va
            }
        }
        val p = Citas.puntos("- Está en peligro. [[En peligro (UICN 3.1)]]\n- Vive en Ecuador y Perú.\n\n[[Se encuentra en Ecuador y Perú]]\n[[1999 en Avibase]]", numeros = true)
        assertEquals(listOf(1, 2), p.map { it.n })
        assertEquals(listOf(listOf("En peligro (UICN 3.1)"), listOf("Se encuentra en Ecuador y Perú")), p.map { it.citas })
    }

    @Test
    fun `cada punto lleva sus citas para señalarlas en la página`() {
        val p = Citas.puntos("Datos:\n1. [[vuelve en 2061]]. El cometa vuelve en 2061.\n2.. **Paso:** [[9 de febrero de 1986]], [[28 de julio de 2061]].")
        assertEquals(listOf(1, 2), p.map { it.n })
        assertEquals(listOf(listOf("vuelve en 2061"), listOf("9 de febrero de 1986", "28 de julio de 2061")), p.map { it.citas })
        assertEquals("Paso: 9 de febrero de 1986, 28 de julio de 2061.", p[1].texto)
    }
}
