package info.plateaukao.einkbro.data.remote

import android.util.Log
import info.plateaukao.einkbro.util.TranslationLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray

/** Google Translate through the open address its own widgets use: no key and no account. */
class GoogleTranslator(private val client: OkHttpClient = SharedHttpClient.default) {

    /** [from]: the language Google found the text in, like "es". */
    class Translation(val text: String, val from: String)

    /** Null when there is no answer: no connection, or Google asks to slow down. */
    suspend fun translate(text: String, to: TranslationLanguage): Translation? = withContext(Dispatchers.IO) {
        val parts = split(text).map { ask(it, to) ?: return@withContext null }
        if (parts.isEmpty()) null else Translation(parts.joinToString("\n") { it.text }, parts.first().from)
    }

    private fun ask(text: String, to: TranslationLanguage): Translation? = try {
        val url = "https://translate.googleapis.com/translate_a/single".toHttpUrl().newBuilder()
            .addQueryParameter("client", "gtx")
            .addQueryParameter("sl", "auto")
            .addQueryParameter("tl", to.value)
            .addQueryParameter("dt", "t")
            .addQueryParameter("q", text)
            .build()
        val request = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0")
            .header("Referer", "https://translate.google.com/")
            .build()
        client.newCall(request).execute().use { r ->
            if (r.isSuccessful) parse(r.body?.string().orEmpty())
            else null.also { Log.w("GoogleTranslator", "HTTP ${r.code}") }
        }
    } catch (e: Exception) {
        Log.w("GoogleTranslator", "no translation: $e")
        null
    }

    companion object {
        /** The text goes in the address, and an address can only be so long. */
        private const val MAX_LENGTH = 1500

        internal fun split(text: String): List<String> {
            val parts = ArrayList<String>()
            val current = StringBuilder()
            fun flush() { if (current.isNotBlank()) parts += current.toString().trim(); current.clear() }
            for (line in text.lines()) {
                val pieces = if (line.length <= MAX_LENGTH) listOf(line) else line.split(Regex("(?<=[.!?…。])\\s+")).flatMap { it.chunked(MAX_LENGTH) }
                for (piece in pieces) {
                    if (current.length + piece.length + 1 > MAX_LENGTH) flush()
                    current.append(piece).append(if (piece === line) '\n' else ' ')
                }
            }
            flush()
            return parts
        }

        /** The answer is a list of lists: first the sentences, each with its translation in front, and third the language found. */
        internal fun parse(body: String): Translation {
            val answer = JSONArray(body)
            val sentences = answer.getJSONArray(0)
            val text = buildString {
                for (i in 0 until sentences.length()) sentences.optJSONArray(i)?.let { if (!it.isNull(0)) append(it.getString(0)) }
            }
            return Translation(text, answer.optString(2))
        }
    }
}
