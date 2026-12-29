package info.plateaukao.einkbro.preference

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import info.plateaukao.einkbro.database.DomainConfigurationData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Round-trip tests for the data classes persisted as JSON / delimited strings
 * in SharedPreferences. If any of these encodings break, users lose settings
 * on upgrade, so the wire format is asserted explicitly where it matters.
 */
class SerializableDataTest {

    private val lenientJson = Json { ignoreUnknownKeys = true }

    // ── DomainConfigurationData (kotlinx.serialization) ─────────────────────

    @Test
    fun `site rules saved with the old translation fields still open`() {
        val rule = lenientJson.decodeFromString<DomainConfigurationData>(
            """{"domain":"example.com","shouldTranslateSite":true,"translationMode":"GEMINI_IN_PLACE","fontSize":120}"""
        )
        assertEquals(DomainConfigurationData("example.com", shouldTranslateSite = true, fontSize = 120), rule)
    }

    // ── SplitSearchItemInfo (kotlinx.serialization) ──────────────────────────

    @Test
    fun `SplitSearchItemInfo round trips through Json`() {
        val item = SplitSearchItemInfo("Wiki", "https://en.wikipedia.org/wiki/%s", true)
        assertEquals(item, Json.decodeFromString<SplitSearchItemInfo>(Json.encodeToString(item)))
    }

    // ── CustomFontInfo (delimited string) ────────────────────────────────────

    @Test
    fun `CustomFontInfo round trips through serialized string`() {
        val info = CustomFontInfo("My Font", "content://com.android.providers/font.ttf")
        assertEquals(info, info.toSerializedString().toCustomFontInfo())
    }

    @Test
    fun `CustomFontInfo url containing separator survives round trip`() {
        val info = CustomFontInfo("Font", "https://host/path::with::colons")
        assertEquals(info, info.toSerializedString().toCustomFontInfo())
    }

    @Test
    fun `CustomFontInfo parsing returns null for malformed string`() {
        assertNull("no-separator-here".toCustomFontInfo())
    }

    // ── AlbumInfo (legacy delimited string) ──────────────────────────────────

    @Test
    fun `AlbumInfo parses legacy serialized string`() {
        val info = AlbumInfo("EinkBro - E-ink Browser", "https://github.com/plateaukao/einkbro")
        assertEquals(
            info,
            "EinkBro - E-ink Browser::https://github.com/plateaukao/einkbro".toAlbumInfo()
        )
    }

    @Test
    fun `AlbumInfo parsing returns null for malformed string`() {
        assertNull("just a title".toAlbumInfo())
    }

    // ── RecentBookmark (delimited string) ────────────────────────────────────

    @Test
    fun `RecentBookmark round trips through serialized string`() {
        val bookmark = RecentBookmark("News", "https://news.example.com/page?a=1", 7)
        assertEquals(bookmark, bookmark.toSerializedString().toRecentBookmark())
    }

    @Test
    fun `RecentBookmark parsing returns null for malformed string`() {
        assertNull("name::url-only".toRecentBookmark())
    }
}
