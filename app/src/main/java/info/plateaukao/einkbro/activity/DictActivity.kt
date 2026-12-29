package info.plateaukao.einkbro.activity

import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import info.plateaukao.einkbro.util.Constants.Companion.ACTION_DICT

/** Where other apps send a word or a text to look up; the browser searches it. */
class DictActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        forward(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        forward(intent)
    }

    private fun forward(intent: Intent) {
        val forwarded = Intent(this, BrowserActivity::class.java)
        when (intent.action) {
            "colordict.intent.action.PICK_RESULT", "colordict.intent.action.SEARCH" ->
                forwarded.setAction(ACTION_DICT)
                    .putExtra("EXTRA_QUERY", intent.getStringExtra("EXTRA_QUERY"))

            Intent.ACTION_PROCESS_TEXT ->
                forwarded.setAction(Intent.ACTION_PROCESS_TEXT)
                    .putExtra(Intent.EXTRA_PROCESS_TEXT, intent.getStringExtra(Intent.EXTRA_PROCESS_TEXT))

            else -> return finish()
        }
        startActivity(forwarded)
        finish()
    }
}
