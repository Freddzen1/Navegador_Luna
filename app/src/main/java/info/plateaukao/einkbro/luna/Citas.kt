package info.plateaukao.einkbro.luna

import java.text.Normalizer

/**
 * Luna copia palabras de la página entre dobles corchetes, para poder señalarlas ahí. Los corchetes nunca se ven. Si lo
 * copiado repite lo que ya dijo, se quita; si es el dato que faltaba («Periodo: [[76 años]]»), se queda como texto.
 */
object Citas {
    class Punto(val n: Int, val citas: List<String>, val texto: String)

    /**
     * La respuesta como se lee. Mientras escribe ([acabada] en falso), una cita sale solo cuando ya se sabe si se queda:
     * así nada aparece para después borrarse.
     */
    fun limpia(crudo: String, acabada: Boolean = true): String {
        val renglones = enOrden(crudo).lines()
        return renglones.mapIndexed { i, r ->
            if (acabada || i < renglones.lastIndex) renglon(r, true).trimEnd() else negritasCerradas(renglon(r, false))
        }.joinToString("\n")
    }

    /** Los puntos numerados, con lo que copió de la página en cada uno. */
    fun puntos(crudo: String): List<Punto> = enOrden(crudo).lines().mapNotNull { r ->
        val m = PUNTO.find(r) ?: return@mapNotNull null
        Punto(m.groupValues[1].toInt(), CITA.findAll(r).map { it.groupValues[1].trim() }.toList(), renglon(m.groupValues[2], true).replace("**", "").trim())
    }

    /** Los modelos chicos escriben el número del punto de varias formas («1..», «**1.**», «1.Algo»): todas quedan «1. ». */
    private fun enOrden(t: String) = t
        .replace(Regex("""(?m)^(\s*)\*\*(\d{1,2})[.)]+\*\*[ .:]*"""), "$1$2. ")
        .replace(Regex("""(?m)^(\s*)\*\*(\d{1,2})[.)]+\s*(?=\S)"""), "$1$2. **")
        .replace(Regex("""(?m)^(\s*\d{1,2})[.)](?:[ \t]*[.):]+)+[ \t]*"""), "$1. ")
        .replace(Regex("""(?m)^(\s*\d{1,2}[.)])(?=[\p{Lu}¿¡«"*\[])"""), "$1 ")

    private fun renglon(r: String, completo: Boolean): String {
        val va = StringBuilder()
        var i = 0
        var seVio = false // la cita de antes se quedó a la vista
        var pegar = false // acaba de pasar una cita: cuidado con el punto y el espacio que siguen
        while (true) {
            val abre = r.indexOf("[[", i)
            seguir(va, r.substring(i, if (abre < 0) r.length else abre), pegar, seVio)
            if (abre < 0) break
            val desde = abre + 2
            val doble = r.indexOf("]]", desde)
            val cierra = when { doble >= 0 -> doble; completo -> r.indexOf(']', desde).takeIf { it >= 0 } ?: r.length; else -> -1 }
            val antes = ALGO.replace(va, "").replace("**", "").trim()
            if (cierra < 0) {
                // Después de «Periodo:» lo que venga es el dato: puede ir saliendo.
                if (antes.lastOrNull() in ABREN) poner(va, r.substring(desde).trim('[', ']'), false)
                break
            }
            val cita = r.substring(desde, cierra).trim(' ', '[', ']')
            i = r.indexOfFirst(cierra) { it != ']' }
            val entre = r.substring(r.lastIndexOf("]]", abre).coerceAtLeast(0), abre)
            val queda = if (seVio && ENLACE.matches(entre)) cita.isNotEmpty() else seQueda(antes, cita, r.substring(i), completo, ALGO.containsMatchIn(r))
            if (queda == null) break
            if (queda) {
                val titulo = antes.isNotEmpty() && antes.last().isLetter() && antes.last() !in ABREN && esTitulo(antes, va) && !r.substring(i).trimStart().startsWithLower()
                if (titulo) { while (va.isNotEmpty() && va.last() == ' ') va.setLength(va.length - 1); va.append(": ") }
                poner(va, cita, antes.isEmpty())
            } else while (va.isNotEmpty() && va.last() == ' ') va.setLength(va.length - 1)
            seVio = queda
            pegar = true
        }
        val listo = va.toString().replace("]]", "")
        return if (completo) listo else listo.removeSuffix("[")
    }

    /** Verdadero: es el dato y se queda. Falso: repite la frase y se quita. Nulo: falta ver qué sigue. */
    private fun seQueda(antes: String, cita: String, despues: String, completo: Boolean, enLista: Boolean): Boolean? {
        if (cita.isEmpty() || cita.lowercase().let { "palabras copiadas" in it && it.length < 40 }) return false
        if (antes.isNotEmpty() && antes.last() in ABREN) return true
        val dichas = claves(antes)
        val suyas = claves(cita).ifEmpty { palabras(cita) }
        val repite = suyas.count { it in dichas || it in palabras(antes) }.toDouble() / suyas.size.coerceAtLeast(1)
        if (antes.isNotEmpty()) {
            if (repite >= .6) return false
            if (antes.last() in ".!?…") return false
            if (palabras(antes).lastOrNull() in ENLAZAN) return true
        }
        val sigue = despues.trimStart(' ', '.', ',', ';', ':', '*')
        if (sigue.isEmpty() && !completo) return null
        val pegado = despues.trimStart(' ', '*').firstOrNull()?.isLetterOrDigit() == true
        // La cita puede ir antes que la frase: «1. [[vuelve cada 76 años]]. El cometa vuelve cada 76 años».
        if (antes.isEmpty()) return !(sigue.isNotEmpty() && (sigue[0].isUpperCase() || sigue[0] in "¿¡«\"" || !pegado && sigue[0].isDigit()))
        if (pegado && sigue[0].isLowerCase()) return true
        return enLista && palabras(antes).size <= 4 && dichas.none { c -> c.any(Char::isDigit) } || repite == 0.0
    }

    private fun esTitulo(antes: String, va: CharSequence) = palabras(antes).size <= 4 && ALGO.containsMatchIn(va) && palabras(antes).last() !in ENLAZAN

    private fun poner(va: StringBuilder, cita: String, alEmpezar: Boolean) {
        val negrita = Regex("""\*\*""").findAll(va).count() % 2 == 1
        if (va.isNotEmpty() && va.last() !in " («\"" && !negrita) va.append(' ')
        va.append(if (alEmpezar) cita.replaceFirstChar { it.uppercaseChar() } else cita)
    }

    /** Pega lo que sigue a una cita sin dejar «..», «:.» ni «,.». */
    private fun seguir(va: StringBuilder, t: String, pegar: Boolean, seVio: Boolean) {
        var s = t
        if (pegar) {
            val fin = va.toString().trimEnd(' ', '*').lastOrNull()
            val solo = ALGO.replace(va, "").isBlank()
            if (solo || fin != null && fin in ".!?…:(") s = s.trimStart(' ').let { x -> if (x.startsWith(".") || !seVio && x.firstOrNull() in SIGNOS) x.dropWhile { it in SIGNOS } else s }
            else if (fin == ',' || fin == ';') s.trimStart(' ').let { x -> if (x.firstOrNull() in SIGNOS) { va.setLength(va.trimEnd().length - 1); s = x } }
            if (va.isNotEmpty() && va.last() != ' ' && s.isNotEmpty() && (s[0].isLetterOrDigit() || s[0] in "¿¡«\"(")) va.append(' ')
        }
        va.append(s)
    }

    /** Mientras escribe, lo que va en negrita sale ya en negrita y no con sus asteriscos. */
    private fun negritasCerradas(t: String): String {
        val s = if (t.endsWith("*") && !t.endsWith("**")) t.dropLast(1) else t
        if (Regex("""\*\*""").findAll(s).count() % 2 == 0) return s
        return if (s.trimEnd().endsWith("**")) s.trimEnd().dropLast(2) else s.trimEnd() + "**"
    }

    private fun String.startsWithLower() = firstOrNull()?.isLowerCase() == true
    private inline fun String.indexOfFirst(desde: Int, que: (Char) -> Boolean): Int { for (k in desde until length) if (que(this[k])) return k; return length }
    private fun palabras(t: String) = Normalizer.normalize(t.lowercase(), Normalizer.Form.NFKD).replace(Regex("\\p{M}+"), "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    private fun claves(t: String) = palabras(t).filter { it.length > 3 || it.any(Char::isDigit) }

    private val PUNTO = Regex("""^\s*(\d{1,2})[.)]\s+(.*)$""")
    private val CITA = Regex("""\[\[(.+?)]]""")

    /** El número o la viñeta con que empieza el renglón. */
    private val ALGO = Regex("""^\s*(?:\d{1,2}[.)]|[-*•](?!\*))\s*""")
    private val ENLACE = Regex("""(?:]])?[\s.,;:/]*(?:y|e|o|u|a|hasta|and)?[\s]*""")
    private val SIGNOS = setOf<Char?>('.', ',', ';', ':')
    private val ABREN = setOf<Char?>(':', '(', '«', '"', '“', '–', '—', '-', '=', '→')
    private val ENLAZAN = (
        "a al ante con contra de del desde durante e el en entre es son era eran fue fueron sera seran esta estan hacia hasta la las lo los mas mide o para pero pesa por que se " +
            "segun sin sobre su sus tiene tienen tuvo u un una unas unos y cada como aproximadamente unicamente llamado llamada the of is was in at to and"
        ).split(' ').toSet()
}
