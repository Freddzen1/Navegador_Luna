package info.plateaukao.einkbro.luna

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import androidx.core.content.edit
import io.github.edsuns.adfilter.FilterViewModel

/**
 * Las listas del bloqueador de anuncios. Vienen dentro del APK y ya armadas, así que bloquea
 * desde la primera vez que se abre; después se ponen al día solas.
 */
class ListasDeAnuncios(
    private val context: Context,
    private val sp: SharedPreferences,
    private val filtros: FilterViewModel,
) {
    private class Lista(val numero: Int, val nombre: String) {
        val url = "https://filters.adtidy.org/extension/chromium/filters/$numero.txt"
    }

    /** Devuelve las que ya toca poner al día. */
    fun preparar(): List<String> {
        val viejas = ArrayList<String>()
        // Se apunta cuáles ya se pusieron: una lista que se borra a mano no vuelve.
        val puestas = sp.getStringSet(K_PUESTAS, emptySet()).orEmpty().toMutableSet()
        for (lista in LISTAS) {
            val actual = filtros.filters.value.values.firstOrNull { it.url == lista.url }
            when {
                actual == null && lista.url in puestas -> continue
                actual == null -> instalar(filtros.addFilter(lista.nombre, lista.url).id, lista)
                !actual.hasDownloaded() -> instalar(actual.id, lista)
                tocaActualizar(actual.updateTime) -> viejas += actual.id
            }
            puestas += lista.url
        }
        sp.edit { putStringSet(K_PUESTAS, puestas) }
        return viejas
    }

    private fun leer(cual: String) = context.assets.open("$CARPETA/$cual").bufferedReader().use { it.readText().trim() }

    private fun instalar(id: String, lista: Lista) {
        val fecha = runCatching { leer("fecha.txt").toLong() }.getOrNull()
        // Sin la copia de adentro (una compilación hecha a mano), se baja.
        if (fecha == null) filtros.download(id)
        else filtros.installBundled(id, fecha) {
            FilterViewModel.Bundled(
                context.assets.open("$CARPETA/${lista.numero}.dat").use { it.readBytes() },
                leer("${lista.numero}.cuantas").toInt(), leer("${lista.numero}.regex"),
            )
        }
    }

    /** Cada semana con Wi-Fi; con datos móviles, solo si ya pasó un mes. */
    private fun tocaActualizar(desde: Long): Boolean {
        val dias = (System.currentTimeMillis() - desde) / DIA
        val red = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val gastaDatos = runCatching { red?.isActiveNetworkMetered }.getOrNull() ?: true
        return dias >= if (gastaDatos) 30 else 7
    }

    companion object {
        private const val CARPETA = "listas"
        private const val K_PUESTAS = "luna_listas_puestas"
        private const val DIA = 24L * 60 * 60 * 1000
        private val LISTAS = listOf(
            Lista(2, "AdGuard Base"),
            Lista(9, "AdGuard español y portugués"),
            Lista(3, "AdGuard contra rastreadores"),
        )
    }
}
