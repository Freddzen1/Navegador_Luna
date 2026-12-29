package info.plateaukao.einkbro.luna

import info.plateaukao.einkbro.preference.BrowserConfig
import android.content.Context
import info.plateaukao.einkbro.database.BookmarkManager
import info.plateaukao.einkbro.database.Record
import info.plateaukao.einkbro.database.RecordType
import info.plateaukao.einkbro.luna.ui.Sugerencia
import info.plateaukao.einkbro.luna.ui.Tipo
import info.plateaukao.einkbro.luna.ui.sitioDe
import info.plateaukao.einkbro.search.suggestion.SearchSuggestionViewModel
import info.plateaukao.einkbro.unit.BrowserUnit
import info.plateaukao.einkbro.unit.UrlHelper
import info.plateaukao.einkbro.view.Album
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Arma la lista que sale al escribir: ir, pestañas abiertas, guardadas, historial y sugerencias. */
class Buscador(
    private val context: Context,
    private val config: BrowserConfig,
    private val sugeridor: SearchSuggestionViewModel,
    private val marcadores: BookmarkManager,
) {
    suspend fun empezar() = withContext(Dispatchers.IO) { sugeridor.initSuggestions() }

    suspend fun lista(escrito: String, abiertas: List<Album>, actual: Album?, hayEnlace: Boolean, incognito: Boolean): List<Sugerencia> {
        val q = escrito.trim()
        val salida = ArrayList<Sugerencia>()
        if (q.isEmpty()) {
            if (hayEnlace) salida += Sugerencia(Tipo.Copiado, "Abrir el enlace que copiaste")
            if (!incognito) {
                val recientes = withContext(Dispatchers.IO) { sugeridor.updateSuggestions(""); sugeridor.suggestions.value }
                salida += recientes.filter { it.type == RecordType.History }.distinctBy { it.url }.take(8).map(::deHistorial)
            }
            return salida
        }
        salida += if (BrowserUnit.isURL(q)) Sugerencia(Tipo.Direccion, q, "Ir a esta dirección")
        else Sugerencia(Tipo.Web, q, "Buscar en la web")

        salida += abiertas.filter { it !== actual && it.getUrl().isNotBlank() && (coincide(it.albumTitle, q) || coincide(it.getUrl(), q)) }
            .take(2).map { Sugerencia(Tipo.Abierta, it.albumTitle, "Ya la tienes abierta, ir a esa pestaña", "${it.id}") }

        val guardadas = if (!config.showBookmarksInInputBar) emptyList() else withContext(Dispatchers.IO) { marcadores.getAllBookmarksOnly() }
            .filter { coincide(it.title, q) || coincide(it.url, q) }.take(2)
        salida += guardadas.map { Sugerencia(Tipo.Guardada, it.title, "Guardada · ${sitioDe(it.url)}", it.url) }

        // En incógnito lo escrito no sale del celular hasta que se busca.
        if (incognito) return salida
        val otras = withContext(Dispatchers.IO) { runCatching { sugeridor.updateSuggestions(q) }; sugeridor.suggestions.value }
        val vistas = guardadas.map { it.url }.toSet()
        salida += otras.filter { it.type == RecordType.History && it.url !in vistas }.distinctBy { it.url }.take(3).map(::deHistorial)
        salida += otras.filter { it.type == RecordType.Suggestion }.mapNotNull { it.title }
            .filter { !it.equals(q, true) }.distinct().map { Sugerencia(Tipo.Sugerencia, it) }
        return salida.distinctBy { it.tipo to it.valor }
    }

    private fun deHistorial(r: Record): Sugerencia {
        // De una búsqueda vieja se muestra lo que se buscó.
        val busqueda = UrlHelper.getQueryFromSearchUrl(r.url)
        return if (busqueda != null) Sugerencia(Tipo.Historial, busqueda, null, busqueda)
        else Sugerencia(Tipo.Historial, r.title.orEmpty().ifBlank { r.url }, sitioDe(r.url), r.url)
    }

    private fun coincide(donde: String, q: String) = donde.contains(q, ignoreCase = true)
}
