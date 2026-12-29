package info.plateaukao.einkbro.browser

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.net.http.SslError
import android.security.KeyChain
import android.util.Log
import android.webkit.ClientCertRequest
import android.webkit.HttpAuthHandler
import android.webkit.SslErrorHandler
import android.webkit.WebView
import androidx.fragment.app.FragmentActivity
import info.plateaukao.einkbro.preference.ConfigManager
import info.plateaukao.einkbro.view.dialog.DialogManager
import info.plateaukao.einkbro.view.dialog.compose.AuthenticationDialogFragment

class WebViewSslHandler(
    private val context: Context,
    private val config: ConfigManager,
) {
    private val dialogManager: DialogManager by lazy { DialogManager(context as Activity) }

    fun onReceivedHttpAuthRequest(handler: HttpAuthHandler?) {
        AuthenticationDialogFragment { username, password ->
            handler?.proceed(username, password)
        }.show((context as FragmentActivity).supportFragmentManager, "AuthenticationDialog")
    }

    // return true means it's processed
    private fun handlePrivateKeyAlias(request: ClientCertRequest, alias: String?): Boolean {
        val keyAlias = alias ?: return false
        val holder = context as? Activity ?: return false
        try {
            val certChain = KeyChain.getCertificateChain(holder, keyAlias) ?: return false
            val privateKey = KeyChain.getPrivateKey(holder, keyAlias) ?: return false
            request.proceed(privateKey, certChain)
            return true
        } catch (e: Exception) {
            Log.e(
                "ebWebViewClient",
                "Error when getting CertificateChain or PrivateKey for alias '${alias}'",
                e
            )
        }
        return false
    }

    fun onReceivedClientCertRequest(view: WebView, request: ClientCertRequest, fallback: () -> Unit) {
        val holder = view.context as? Activity ?: return
        KeyChain.choosePrivateKeyAlias(
            holder,
            { alias ->
                if (!handlePrivateKeyAlias(request, alias)) {
                    fallback()
                }
            },
            request.keyTypes, request.principals, request.host, request.port, null
        )
    }

    /** Solo se pregunta por la página misma; una pieza suya con mal certificado no se carga y ya. */
    fun onReceivedSslError(handler: SslErrorHandler, error: SslError, esLaPagina: Boolean) {
        Log.e(TAG, "onReceivedSslError: ${error.primaryError} ${error.url}")
        if (!esLaPagina) return handler.cancel()
        val entrar = { sinGarantia += Uri.parse(error.url).host.orEmpty(); handler.proceed() }
        if (!config.browser.enableCertificateErrorDialog) return entrar()
        val motivo = when (error.primaryError) {
            SslError.SSL_UNTRUSTED -> "nadie de confianza respalda su certificado"
            SslError.SSL_EXPIRED -> "su certificado ya venció"
            SslError.SSL_IDMISMATCH -> "su certificado es de otro sitio"
            SslError.SSL_NOTYETVALID -> "su certificado todavía no empieza a valer; mira si el celular tiene bien la fecha"
            SslError.SSL_DATE_INVALID -> "la fecha de su certificado está mal"
            else -> "su certificado no es válido"
        }
        dialogManager.showOkCancelDialog(
            title = "Esta página no es segura",
            message = "${Uri.parse(error.url).host}: $motivo. Alguien podría ver o cambiar lo que escribas ahí.\n\nPara entrar igual, toca Aceptar.",
            showInCenter = true,
            okAction = { entrar() },
            cancelAction = { handler.cancel() }
        )
    }

    companion object {
        private const val TAG = "ebWebViewClient"

        /** Sitios con mal certificado a los que se entró igual: la barra no les pone el candado cerrado. */
        val sinGarantia = mutableSetOf<String>()
    }
}
