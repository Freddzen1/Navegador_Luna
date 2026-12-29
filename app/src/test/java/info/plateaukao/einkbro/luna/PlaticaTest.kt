package info.plateaukao.einkbro.luna

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaticaTest {
    @Test
    fun `reconoce cuando le piden traducir la página`() {
        for (t in listOf("Tradúceme esta página", "luna traduce jejeje (｡•̀ᴗ-)💎💎", "¿me puedes traducir todo?", "traduce")) assertEquals(t, "", Platica.pideTraducir(t))
        assertEquals("inglés", Platica.pideTraducir("Tradúcela al ingles por favor"))
        assertEquals("español", Platica.pideTraducir("traduce esto al Español"))
    }

    @Test
    fun `lo demás es una pregunta cualquiera`() {
        for (t in listOf("traduce el segundo párrafo", "¿qué significa condor?", "resúmemela", "¿quién tradujo este libro?", "")) assertNull(t, Platica.pideTraducir(t))
    }
}
