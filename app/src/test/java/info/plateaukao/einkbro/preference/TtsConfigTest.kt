package info.plateaukao.einkbro.preference

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class TtsConfigTest {

    private lateinit var sp: FakeSharedPreferences
    private lateinit var config: TtsConfig

    @Before
    fun setUp() {
        sp = FakeSharedPreferences()
        config = TtsConfig(sp)
    }

    @Test
    fun `ttsSpeedValue defaults to 100 and round trips as string`() {
        assertEquals(100, config.ttsSpeedValue)
        config.ttsSpeedValue = 85
        assertEquals(85, config.ttsSpeedValue)
        assertEquals("85", sp.store[TtsConfig.K_TTS_SPEED_VALUE])
    }
}
