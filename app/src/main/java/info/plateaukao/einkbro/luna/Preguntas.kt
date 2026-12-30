package info.plateaukao.einkbro.luna

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.webkit.HttpAuthHandler
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import info.plateaukao.einkbro.activity.BrowserActivity
import info.plateaukao.einkbro.luna.ui.Prestado
import info.plateaukao.einkbro.luna.ui.sitioDe
import info.plateaukao.einkbro.unit.HelperUnit
import info.plateaukao.einkbro.view.EBWebView
import info.plateaukao.einkbro.view.dialog.compose.AuthenticationDialogFragment
import java.util.WeakHashMap
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Lo que un sitio quiere y decide la persona: el micrófono, la ubicación, abrir otra app o su clave. */
object Preguntas : KoinComponent {
    enum class Respuesta { UnaVez, Siempre, No }

    private val sp: SharedPreferences by inject()

    /** Lo que ya contestó en la página que está abierta. */
    private val enPagina = WeakHashMap<EBWebView, HashMap<String, Boolean>>()

    private fun de(v: EBWebView) = enPagina.getOrPut(v) { HashMap() }

    private fun cara(v: EBWebView) = (v.context as? BrowserActivity)?.browserState?.cara

    /** Lo que valía mientras la página de antes estuviera abierta se acaba con ella. */
    fun paginaNueva(v: EBWebView) {
        enPagina.remove(v)
        cara(v)?.olvidarPermiso(v)
    }

    // ── El micrófono y la ubicación ──────────────────────────────────────

    fun permiso(v: EBWebView, que: Prestado, origen: Uri, responder: (Boolean) -> Unit) {
        val sitio = origen.sitio()
        val clave = "$que $sitio"
        de(v)[clave]?.let { return if (it) conAndroid(v, que, responder) else responder(false) }
        if (!v.incognito && sitio in siempre(que)) return conAndroid(v, que, responder)
        val contesta = { r: Respuesta? ->
            when (r) {
                Respuesta.UnaVez -> de(v)[clave] = true
                Respuesta.Siempre -> if (v.incognito) de(v)[clave] = true else poner(que, siempre(que) + sitio)
                Respuesta.No -> de(v)[clave] = false
                // Cerró la pregunta sin contestar: a la segunda, el sitio ya no insiste.
                null -> if (de(v).put("$clave?", true) != null) de(v)[clave] = false
            }
            if (r == Respuesta.UnaVez || r == Respuesta.Siempre) conAndroid(v, que, responder) else responder(false)
        }
        val cara = cara(v)
        if (cara != null) { if (!cara.pedirPermiso(v, que, sitio.substringAfter("://"), contesta)) responder(false) }
        else preguntaSimple(v, que.titulo, que.detalle(sitio.substringAfter("://")), "Solo esta vez") { contesta(if (it) Respuesta.UnaVez else Respuesta.No) }
    }

    /** Además del sí de la persona hace falta el de Android. */
    private fun conAndroid(v: EBWebView, que: Prestado, responder: (Boolean) -> Unit) {
        val a = v.context as Activity
        HelperUnit.requestPermissions(a, que.deAndroid) { si ->
            if (!si) cara(v)?.avisar("Android no me deja usar ${que.nombre}", "Permitir") {
                runCatching { a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.packageName, null))) }
            }
            responder(si)
        }
    }

    /** Con el candado puesto y sin él son dos sitios: el que no lo tiene lo puede suplantar cualquiera en la misma red. */
    private fun Uri.sitio() = "${scheme.orEmpty().lowercase()}://${host.orEmpty().lowercase()}" + (if (port > 0 && port != 443 && port != 80) ":$port" else "")

    private fun llave(que: Prestado) = "luna_siempre_${que.name.lowercase()}"

    private fun siempre(que: Prestado): Set<String> = sp.getString(llave(que), "").orEmpty().split(' ').filter { it.isNotEmpty() }.toSet()

    private fun poner(que: Prestado, sitios: Set<String>) = sp.edit { if (sitios.isEmpty()) remove(llave(que)) else putString(llave(que), sitios.joinToString(" ")) }

    private fun deEste(sitio: String, host: String) = sitio.substringAfter("://").substringBefore(':') == host

    fun tieneSiempre(host: String, que: Prestado) = siempre(que).any { deEste(it, host) }

    fun quitarSiempre(host: String, que: Prestado) = poner(que, siempre(que).filterNot { deEste(it, host) }.toSet())

    fun olvidarTodo() = Prestado.entries.forEach { poner(it, emptySet()) }

    // ── Irse a otra app ──────────────────────────────────────────────────

    fun salir(v: EBWebView, a: Intent, conToque: Boolean) {
        if (!conToque && (de(v)["salir"] == false || Suena.completa != null)) return
        val pm = v.context.packageManager
        val app = pm.resolveActivity(a, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo ?: return if (conToque) nadieLoAbre(v) else Unit
        // Cuando sirven varias, Android pregunta cuál.
        val varias = app.packageName == "android" || app.name.endsWith("ResolverActivity")
        val nombre = if (varias) null else pm.getApplicationLabel(app.applicationInfo).toString().take(40)
        val sitio = sitioDe(v.url.orEmpty())
        val contesta = { si: Boolean ->
            if (si) runCatching { v.context.startActivity(a) }.onFailure { nadieLoAbre(v) } else de(v)["salir"] = false
            Unit
        }
        val cara = cara(v)
        if (cara != null) cara.preguntarSalida(nombre, sitio, contesta)
        else preguntaSimple(v, tituloDeSalida(nombre), detalleDeSalida(sitio), "Abrir", contesta)
    }

    fun tituloDeSalida(app: String?) = if (app == null) "¿Abrir otra app?" else "¿Abrir la app $app?"

    fun detalleDeSalida(sitio: String) = "${sitio.ifBlank { "Esta página" }} quiere sacarte del navegador."

    fun nadieLoAbre(v: EBWebView) { cara(v)?.avisar("No hay una app para eso") }

    // ── El usuario y la clave que pide el propio sitio ───────────────────

    fun clave(v: EBWebView, sitio: String, handler: HttpAuthHandler?) {
        val cara = cara(v)
        if (cara == null) AuthenticationDialogFragment { usuario, clave -> handler?.proceed(usuario, clave) }.show((v.context as FragmentActivity).supportFragmentManager, "AuthenticationDialog")
        else if (!cara.pedirClave(sitio) { if (it == null) handler?.cancel() else handler?.proceed(it.first, it.second) }) handler?.cancel()
    }

    // ── Las ventanas que se abren solas ──────────────────────────────────

    fun ventanaSola(v: EBWebView, abrir: () -> Unit) { cara(v)?.detuveVentana(abrir) }

    /** Las webs puestas como app no tienen la cara de Luna Web. */
    private fun preguntaSimple(v: EBWebView, titulo: String, detalle: String, si: String, contesta: (Boolean) -> Unit) {
        AlertDialog.Builder(v.context).setTitle(titulo).setMessage(detalle)
            .setPositiveButton(si) { _, _ -> contesta(true) }.setNegativeButton("No") { _, _ -> contesta(false) }.setOnCancelListener { contesta(false) }.show()
    }
}
