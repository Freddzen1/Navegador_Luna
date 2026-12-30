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
     * así nada aparece para después borrarse. Con [numeros], una lista de viñetas sale numerada, para poder tocar cada punto.
     */
    fun limpia(crudo: String, acabada: Boolean = true, numeros: Boolean = false): String {
        val renglones = sinSueltas(renglones(crudo, acabada, numeros), acabada).map { it.first }
        return renglones.mapIndexed { i, r ->
            if (acabada || i < renglones.lastIndex) renglon(r, true).trimEnd()
            else if (SOLO_MARCA.matches(r)) ""
            else cerradas(renglon(r.replace(Regex("""]] ?\((?:h[a-z]*:?/?|w*)$"""), "]]"), false))
        }.joinToString("\n")
    }

    /** Los puntos numerados, con lo que copió de la página en cada uno. */
    fun puntos(crudo: String, numeros: Boolean = false): List<Punto> = sinSueltas(renglones(crudo, true, numeros), true).mapNotNull { (r, sueltas) ->
        val m = PUNTO.find(r) ?: return@mapNotNull null
        val texto = renglon(m.groupValues[2], true).replace("**", "").trim()
        Punto(m.groupValues[1].toInt(), citasDe(r) + sueltas.filter { repite(it, texto) >= .5 }, texto)
    }

    private fun renglones(crudo: String, acabada: Boolean, numeros: Boolean) =
        sinEnlaces(enOrden(enUnRenglon(sinFormulas(crudo, acabada), acabada))).lines().let { if (numeros) enNumeros(it) else it }

    /** Si la primera lista viene con viñetas, sus puntos se cuentan; los que van más adentro siguen de viñeta. */
    private fun enNumeros(renglones: List<String>): List<String> {
        val primera = renglones.firstOrNull { VINETA.containsMatchIn(it) || PUNTO.matches(it) }?.takeIf(VINETA::containsMatchIn) ?: return renglones
        fun sangria(r: String) = r.length - r.trimStart().length
        var n = 0
        return renglones.map { r ->
            val marca = PUNTO_ABRE.find(r) ?: VINETA.find(r)?.takeIf { sangria(r) <= sangria(primera) }
            if (marca == null) r else "${++n}. " + r.substring(marca.range.last + 1)
        }
    }

    /**
     * Una cita sola en su renglón, debajo de una lista ya completa, es de dónde salió lo de arriba y no algo que leer: se va,
     * y queda junto al último renglón que sí se ve. Si es el dato que faltaba («Masa:» y abajo la cita), se queda.
     */
    private fun sinSueltas(renglones: List<String>, acabada: Boolean): List<Pair<String, List<String>>> {
        val quedan = ArrayList<Pair<String, List<String>>>()
        var ultimo = -1 // el último con algo escrito
        var enLista = false
        for ((i, r) in renglones.withIndex()) {
            if (ultimo >= 0 && (acabada || i < renglones.lastIndex) && SOLO_CITAS.matches(r)) {
                val arriba = renglon(quedan[ultimo].first, true).replace(ALGO, "").replace("**", "").trim()
                val pide = espera(arriba) || arriba.lastOrNull() !in FINALES && palabras(arriba).size <= 4
                val citas = citasDe(r)
                if (!pide && (enLista || citas.all { c -> repite(c, quedan.joinToString(" ") { renglon(it.first, true) }) >= .6 })) {
                    quedan[ultimo] = quedan[ultimo].let { it.first to it.second + citas }
                    continue
                }
            }
            quedan += r to emptyList()
            if (r.isNotBlank()) { ultimo = quedan.lastIndex; if (ALGO.containsMatchIn(r)) enLista = true }
        }
        // Sin la cita, los renglones en blanco del final sobran.
        if (acabada && quedan.size < renglones.size) while (quedan.size > 1 && quedan.last().first.isBlank()) quedan.removeAt(quedan.lastIndex)
        return quedan
    }

    private fun citasDe(r: String) = CITA.findAll(r).map { it.groupValues[1].trim() }.toList()

    /** Los modelos chicos escriben el número del punto de varias formas («1..», «**1.**», «1.Algo»): todas quedan «1. ». */
    private fun enOrden(t: String) = t
        .replace(Regex("""(?m)^(\s*)\*\*(\d{1,2})[.)]+\*\*[ .:]*"""), "$1$2. ")
        .replace(Regex("""(?m)^(\s*)\*\*(\d{1,2})[.)]+\s*(?=\S)"""), "$1$2. **")
        .replace(Regex("""(?m)^(\s*\d{1,2})[.)](?:[ \t]*[.):]+)+[ \t]*"""), "$1. ")
        .replace(Regex("""(?m)^(\s*\d{1,2}[.)])(?=[\p{Lu}¿¡«"*\[])"""), "$1 ")

    /** Una cita que copió dos renglones de la página sigue siendo una. */
    private fun enUnRenglon(t: String, acabada: Boolean) =
        t.replace(Regex("""\[\[([^\[\]\n]*)\n([^\[\]\n]*)(]]${if (acabada) "" else "|]?$"})"""), "[[$1 $2$3")

    /** A veces la cita sale como enlace, «[[Tororoí](https://…)]», y la dirección se la inventa: queda la cita sola. */
    private fun sinEnlaces(t: String) = t.replace(ENLACE_INVENTADO, "[[$1]]")

    private fun renglon(r: String, completo: Boolean): String {
        val va = StringBuilder()
        var i = 0
        var seVio = false // la cita de antes se quedó a la vista
        var pegar = false // acaba de pasar una cita: cuidado con el punto y el espacio que siguen
        var adentro = false // una cita dentro de otra: «[[1705 [[predicción]]]]»
        while (true) {
            val abre = r.indexOf("[[", i)
            val entre = r.substring(i, if (abre < 0) i else abre)
            seguir(va, r.substring(i, if (abre < 0) r.length else abre), pegar, seVio)
            if (abre < 0) break
            val desde = abre + 2
            val doble = r.indexOf("]]", desde)
            val otra = r.indexOf("[[", desde).takeIf { it > desde && (doble < 0 || it < doble) }
            val cierra = when { otra != null -> otra; doble >= 0 -> doble; completo -> r.indexOf(']', desde).takeIf { it >= 0 } ?: r.length; else -> -1 }
            val antes = ALGO.replace(va, "").replace("**", "").trim()
            if (cierra < 0) {
                // Después de «Periodo:» lo que venga es el dato: puede ir saliendo.
                if (espera(antes)) poner(va, r.substring(desde).trimStart('[').substringBefore(']'), false)
                break
            }
            val cita = r.substring(desde, cierra).trim(' ', '[', ']')
            i = r.indexOfFirst(cierra) { it != ']' }
            val queda = when {
                adentro -> seVio && cita.isNotEmpty() && repite(cita, antes) < .6
                seVio && ENLACE.matches(entre) -> cita.isNotEmpty()
                else -> seQueda(antes, cita, r.substring(i), completo, ALGO.containsMatchIn(r) || r.trimStart().startsWith("**"))
            }
            if (queda == null) break
            if (queda) {
                val titulo = antes.isNotEmpty() && antes.last().isLetter() && esTitulo(antes, va) && !r.substring(i).trimStart().startsWithLower()
                if (titulo) { while (va.isNotEmpty() && va.last() == ' ') va.setLength(va.length - 1); va.append(": ") }
                poner(va, if (adentro) "($cita)" else cita, antes.isEmpty())
            } else while (va.isNotEmpty() && va.last() == ' ') va.setLength(va.length - 1)
            seVio = queda
            pegar = true
            adentro = otra != null
        }
        val listo = va.toString().replace("]]", "")
        // Un corchete abierto al final todavía puede volverse un enlace.
        return if (completo) listo else listo.replace(Regex("""!?\[[^\[\]]*(](\([^)]*)?)?$"""), "")
    }

    /** Verdadero: es el dato y se queda. Falso: repite la frase y se quita. Nulo: falta ver qué sigue. */
    private fun seQueda(antes: String, cita: String, despues: String, completo: Boolean, enLista: Boolean): Boolean? {
        if (cita.isEmpty() || cita.startsWith("http") || cita.length < 60 && MOLDE.containsMatchIn(cita)) return false
        if (espera(antes)) return true
        val repite = repite(cita, antes)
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
        return enLista && palabras(antes).size <= 4 && antes.none(Char::isDigit) ||
            repite == 0.0 && cita.any(Char::isDigit) && antes.last() !in ")»\""
    }

    /** Qué parte de la cita ya está dicha, de 0 a 1. */
    private fun repite(cita: String, antes: String): Double {
        val dichas = palabras(antes).toSet()
        val suyas = palabras(cita).let { p -> p.filter { it.length > 3 || it.any(Char::isDigit) }.ifEmpty { p } }
        return suyas.count { it in dichas }.toDouble() / suyas.size.coerceAtLeast(1)
    }

    /** Lo dicho pide que venga algo: «Periodo:», «(», unas comillas abiertas. */
    private fun espera(antes: String) = when (val c = antes.lastOrNull()) { null -> false; '"' -> antes.count { it == c } % 2 == 1; else -> c in ABREN }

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
            if (va.isNotEmpty() && va.last() != ' ' && s.isNotEmpty() && (s[0].isLetterOrDigit() || s[0] in "¿¡«(" || s[0] == '"' && va.count { it == '"' } % 2 == 0)) va.append(' ')
        }
        va.append(s)
    }

    /** Mientras escribe, lo que va en negrita o en cursiva sale ya así y no con sus asteriscos. */
    private fun cerradas(t: String): String {
        val desde = ALGO.find(t)?.range?.last?.plus(1) ?: 0
        val abiertas = ArrayList<String>()
        val marcas = Regex("""\*{1,2}""").findAll(t, desde).toList()
        for (m in marcas) if (abiertas.lastOrNull() == m.value) abiertas.removeAt(abiertas.lastIndex) else abiertas += m.value
        if (abiertas.isEmpty()) return t
        val fin = t.trimEnd()
        // Un asterisco solo, al final, puede ser el primero de dos.
        if (fin.endsWith("*")) return cerradas(fin.trimEnd('*').ifEmpty { return "" }).takeIf { fin.length > desde } ?: t
        return fin + abiertas.asReversed().joinToString("")
    }

    /** Los modelos chicos vuelven fórmula lo que lleva exponente: «$2.2 \times 10^{14}$» se lee «2.2 × 10¹⁴». */
    private fun sinFormulas(t: String, acabada: Boolean): String {
        val s = FORMULA.replace(t) { llana(it.value) }
        if (acabada) return s
        val abre = s.lastIndexOf('$')
        if (abre < 0 || s.indexOf('\n', abre) >= 0) return s
        val cola = s.substring(abre + 1)
        return when {
            // Todavía no se sabe si es dinero o una fórmula.
            cola.length < 3 || cola.all { it.isDigit() || it in "., -−" } -> s.substring(0, abre).trimEnd('$')
            DE_FORMULA.containsMatchIn(cola) -> s.substring(0, abre).trimEnd('$') + llana(cola.replace(Regex("""(\\[a-zA-Z]*|[\^_]\{?[^{}]*|\\[a-z]+\{[^{}]*)$"""), ""))
            else -> s
        }
    }

    private fun llana(formula: String): String {
        var s = formula.trim('$').replace(Regex("""^\\[(\[]|\\[)\]]$"""), "")
        for ((de, a) in SIGNOS_DE_FORMULA) s = s.replace(Regex("\\\\(?:$de)(?![a-zA-Z])"), a)
        s = s.replace(Regex("""\\(?:text|mathrm|mathbf|mathit|operatorname)\{([^{}]*)\}"""), "$1")
            .replace(Regex("""\\d?frac\{([^{}]*)\}\{([^{}]*)\}"""), "$1/$2").replace(Regex("""\^\{?°\}?"""), "°")
            .replace(Regex("""\^(?:\{([^{}]*)\}|(\w))""")) { m -> elevado(m.groupValues[1] + m.groupValues[2], ARRIBA, "^") }
            .replace(Regex("""_(?:\{([^{}]*)\}|(\w))""")) { m -> elevado(m.groupValues[1] + m.groupValues[2], ABAJO, "_") }
        return s.replace(Regex("""\\[,;:! ]|~"""), " ").replace(Regex("""\\([%$&#_{}])"""), "$1").replace(Regex(" {2,}"), " ").trim()
    }

    private fun elevado(t: String, letras: String, si: String): String {
        val s = t.trim().replace('−', '-')
        return if (s.all { it in NORMAL }) s.map { letras[NORMAL.indexOf(it)] }.joinToString("") else if (s.length == 1) s else "$si($s)"
    }

    private fun String.startsWithLower() = firstOrNull()?.isLowerCase() == true
    private inline fun String.indexOfFirst(desde: Int, que: (Char) -> Boolean): Int { for (k in desde until length) if (que(this[k])) return k; return length }
    private fun palabras(t: String) = Normalizer.normalize(t.lowercase(), Normalizer.Form.NFKD).replace(Regex("\\p{M}+"), "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** Entre signos de dólar o \\( \\), si adentro hay algo de fórmula: «$5 a $10» es dinero. */
    private val FORMULA = Regex("""\$\$?[^$\n]*?(?:\\[a-zA-Z,;%]|[\^_][\w{])[^$\n]*\$\$?|\$[\d.,]+\$|\\\([^\n]*?\\\)|\\\[[^\n]*?\\]""")
    private val DE_FORMULA = Regex("""\\[a-zA-Z]?|[\^_]""")
    private val SIGNOS_DE_FORMULA = listOf("times" to "×", "cdot" to "·", "approx" to "≈", "sim" to "~", "pm" to "±", "leq?" to "≤", "geq?" to "≥", "neq?" to "≠", "circ" to "°", "degree" to "°", "infty" to "∞", "(?:right|long)arrow|to" to "→", "pi" to "π", "alpha" to "α", "beta" to "β", "mu" to "μ", "lambda" to "λ", "Delta" to "Δ", "sqrt" to "√", "quad" to " ", "left|right" to "")
    private const val NORMAL = "0123456789+-=()n"
    private const val ARRIBA = "⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿ"
    private const val ABAJO = "₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎ₙ"

    private val PUNTO = Regex("""^\s*(\d{1,2})[.)]\s+(.*)$""")
    /** Lo que dice el ejemplo de la instrucción: a veces lo repiten tal cual. */
    private val MOLDE = Regex("palabras (?:seguidas )?copiadas", RegexOption.IGNORE_CASE)
    private val ENLACE_INVENTADO = Regex("""!?\[{1,3}([^\[\]\n]+)]{1,3} ?\((?:https?:|www\.|//?\w|#)[^()\s]*(?:\([^()\s]*\)?[^()\s]*)*\)?]{0,2}""")
    private val PUNTO_ABRE = Regex("""^\s*\d{1,2}[.)]\s+(?=\S)""")
    private val VINETA = Regex("""^\s*[-*•](?!\*)\s+(?=\S)""")
    private val SOLO_MARCA = Regex("""\s*[-*•]\s*""")
    private val SOLO_CITAS = Regex("""\s*(?:\[\[[^\[\]]*]]?[\s.,;]*)+""")
    private val FINALES = setOf<Char?>('.', '!', '?', '…')
    private val CITA = Regex("""\[\[(.+?)]]""")

    /** El número o la viñeta con que empieza el renglón. */
    private val ALGO = Regex("""^\s*(?:\d{1,2}[.)]|[-*•](?!\*))\s*""")
    private val ENLACE = Regex("""(?:]])?[\s.,;:/]*(?:y|e|o|u|a|hasta|and)?[\s]*""")
    private val SIGNOS = setOf<Char?>('.', ',', ';', ':')
    private val ABREN = setOf(':', '(', '«', '“', '–', '—', '-', '=', '→')
    private val ENLAZAN = (
        "a al ante con contra de del desde durante e el en entre es son era eran fue fueron sera seran esta estan hacia hasta la las lo los mas mide o para pero pesa por que se " +
            "segun sin sobre su sus tiene tienen tuvo u un una unas unos y cada como aproximadamente unicamente llamado llamada the of is was in at to and"
        ).split(' ').toSet()
}
