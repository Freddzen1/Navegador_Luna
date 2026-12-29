package info.plateaukao.einkbro.data.remote

import info.plateaukao.einkbro.util.TranslationLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleTranslatorTest {
    @Test
    fun `an answer joins its sentences and skips the pronunciation`() {
        val t = GoogleTranslator.parse("""[[["El cóndor. ","The condor. ",null],["Vuela alto.","It flies high.",null],[null,null,"pronunciation"]],null,"en"]""")
        assertEquals("El cóndor. Vuela alto.", t.text)
        assertEquals("en", t.from)
    }

    @Test
    fun `short text goes in one piece and long text is cut between sentences`() {
        assertEquals(listOf("one\n\ntwo"), GoogleTranslator.split("one\n\ntwo"))
        assertTrue(GoogleTranslator.split("  \n ").isEmpty())
        val long = "This is a sentence that repeats itself. ".repeat(100)
        val parts = GoogleTranslator.split(long)
        assertTrue(parts.size > 1 && parts.all { it.length <= 1500 && it.endsWith(".") })
        assertEquals(long.trim(), parts.joinToString(" "))
    }

    @Test
    fun `languages are recognized however they are written`() {
        assertTrue(TranslationLanguage.ES.isSameAs("es-EC"))
        assertTrue(TranslationLanguage.PT.isSameAs("pt_BR"))
        assertFalse(TranslationLanguage.ES.isSameAs(""))
        assertFalse(TranslationLanguage.EN.isSameAs("es"))
        assertEquals("español", TranslationLanguage.ES.enEspanol())
    }
}
