package info.plateaukao.einkbro.view.data

import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable

/** One thing to do with a selected text: another app's [intent], or a [splitSearch] pattern. */
data class MenuInfo(
    val title: String,
    val drawable: Drawable? = null,
    val intent: Intent? = null,
    val splitSearch: String? = null,
)

fun ResolveInfo.toMenuInfo(pm: PackageManager) = MenuInfo(
    loadLabel(pm).toString(),
    loadIcon(pm),
    Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").setClassName(activityInfo.packageName, activityInfo.name),
)
