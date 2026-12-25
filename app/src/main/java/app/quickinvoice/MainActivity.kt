package app.quickinvoice

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.FileProvider
import app.quickinvoice.ui.AppTheme
import app.quickinvoice.ui.QuickInvoiceApp
import java.io.File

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

    /** Opens a PDF in the user's default app, or offers to share it when no app can show it. */
    private fun open(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/pdf")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            share(listOf(file), "application/pdf")
        }
    }

    private fun share(files: List<File>, type: String) {
        val uris = files.map { FileProvider.getUriForFile(this, "$packageName.files", it) }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
        }
        intent.type = type
        intent.putExtra(Intent.EXTRA_SUBJECT, files.singleOrNull()?.nameWithoutExtension ?: "Invoices")
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The clip data carries the read permission through the share sheet and shows a preview.
        intent.clipData = ClipData.newUri(contentResolver, files[0].name, uris[0]).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        startActivity(Intent.createChooser(intent, null))
    }
}
