package app.quickinvoice

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import app.quickinvoice.ui.AppTheme
import app.quickinvoice.ui.LockScreen
import app.quickinvoice.ui.QuickInvoiceApp

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()
    private val lock get() = (application as App).lock

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent {
            AppTheme {
                // Keeps scroll positions, open editors and pending file pickers while locked.
                val holder = rememberSaveableStateHolder()
                if (lock.locked) {
                    LockScreen(onUnlock = { lock.unlock(this) })
                } else {
                    holder.SaveableStateProvider("app") {
                        QuickInvoiceApp(model, lock.enabled, ::toggleLock, ::open, ::share)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** The reminder opens the Invoice tab, whichever tab was open before. */
    private fun handle(intent: Intent) {
        if (intent.action == ACTION_SEND_INVOICES) model.showInvoiceTab()
    }

    override fun onStart() {
        super.onStart()
        lock.onStart()
    }

    override fun onResume() {
        super.onResume()
        model.onResume()
        lock.onResume(this)
    }

    override fun onStop() {
        super.onStop()
        model.onStop()
        lock.onStop()
    }

    private fun toggleLock() {
        if (!lock.toggle(this)) model.message("Set up a fingerprint or screen lock in Android's settings first")
    }

    /**
     * Opens a PDF in the user's default app. Without one, [onlyDefault] decides whether to do nothing
     * or to let Android ask which app to use, falling back to the share menu.
     */
    private fun open(uri: Uri, onlyDefault: Boolean) {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/pdf")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (onlyDefault && !hasDefaultApp(intent)) return
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            if (!onlyDefault) share(listOf(uri), "application/pdf")
        }
    }

    /** False when no app fits, and also when several do and Android would have to ask. */
    private fun hasDefaultApp(intent: Intent): Boolean {
        val chosen = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo ?: return false
        return packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .any { it.activityInfo.packageName == chosen.packageName && it.activityInfo.name == chosen.name }
    }

    private fun share(uris: List<Uri>, type: String) {
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
        }
        intent.type = type
        intent.putExtra(Intent.EXTRA_SUBJECT, if (type == "application/pdf") (if (uris.size == 1) "Invoice" else "Invoices") else "Quick Invoice backup")
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The clip data carries the read permission through the share sheet and shows a preview.
        intent.clipData = ClipData.newUri(contentResolver, "Quick Invoice", uris[0]).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        startActivity(Intent.createChooser(intent, null))
    }

    companion object {
        const val ACTION_SEND_INVOICES = "app.quickinvoice.SEND_INVOICES"
    }
}
