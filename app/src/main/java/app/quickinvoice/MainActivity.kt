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
import app.quickinvoice.ui.AppTheme
import app.quickinvoice.ui.QuickInvoiceApp

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { AppTheme { QuickInvoiceApp(model, ::open, ::share) } }
    }

    override fun onResume() {
        super.onResume()
        model.onResume()
    }

    override fun onStop() {
        super.onStop()
        model.onStop()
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
}
