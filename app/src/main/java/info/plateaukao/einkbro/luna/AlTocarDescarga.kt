package info.plateaukao.einkbro.luna

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import info.plateaukao.einkbro.activity.BrowserActivity

/** Tocar el aviso de algo que está bajando abre Descargas aquí mismo. */
class AlTocarDescarga : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_NOTIFICATION_CLICKED) return
        runCatching {
            context.startActivity(
                Intent(context, BrowserActivity::class.java).setAction(Intent.ACTION_MAIN)
                    .putExtra(Cara.VER_DESCARGAS, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
