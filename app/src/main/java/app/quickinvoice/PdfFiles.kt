package app.quickinvoice

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import app.quickinvoice.core.Invoice
import java.io.File
import java.io.IOException
import java.util.UUID

/** Where PDFs go: tax invoices are saved to Documents, normal ones only exist temporarily. */
class PdfFiles(private val context: Context) {
    private val writer by lazy { PdfWriter(context) }
    private val resolver = context.contentResolver
    private val documents = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val temporary = File(context.cacheDir, "pdfs")

    fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    /** Writes a PDF that other apps can open, but that isn't kept. See [cleanUp]. */
    fun writeTemporary(invoice: Invoice): Uri {
        // A folder per PDF, because an app may still be reading an earlier one with the same name.
        val file = temporaryFile(invoice.fileName())
        file.outputStream().use { writer.write(invoice, it) }
        return uriFor(file)
    }

    /**
     * Temporary copies to share. Many apps show a saved PDF's internal number instead of its name,
     * but read the name of these correctly.
     */
    fun copiesForSharing(uris: List<Uri>): List<Uri> = uris.map { uri ->
        if (uri.authority != MediaStore.AUTHORITY) return@map uri
        val name = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Invoice.pdf"
        val copy = temporaryFile(name)
        val source = resolver.openInputStream(uri) ?: throw IOException("$name can't be read")
        source.use { input -> copy.outputStream().use { input.copyTo(it) } }
        uriFor(copy)
    }

    private fun temporaryFile(name: String) =
        File(File(temporary, UUID.randomUUID().toString()).apply { mkdirs() }, name)

    /** Saves a PDF to the Documents folder, without ever replacing a file that is there. */
    fun saveToDocuments(invoice: Invoice): Uri {
        val name = generateSequence(1) { it + 1 }.map(invoice::fileName).first { !isInDocuments(it) }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(documents, values) ?: throw IOException("Documents isn't available")
        try {
            val stream = resolver.openOutputStream(uri) ?: throw IOException("Documents isn't writable")
            stream.use { writer.write(invoice, it) }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (e: Exception) {
            delete(uri)
            throw e
        }
        return uri
    }

    /** Only sees files made by this install. Android itself renames on any other clash. */
    private fun isInDocuments(name: String): Boolean = resolver.query(
        documents,
        arrayOf(MediaStore.MediaColumns._ID),
        "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
        arrayOf("${Environment.DIRECTORY_DOCUMENTS}/", name),
        null,
    )?.use { it.count > 0 } ?: false

    fun exists(uri: String): Boolean = try {
        resolver.openFileDescriptor(uri.toUri(), "r")?.use { true } ?: false
    } catch (e: Exception) { // Missing, not ours after a reinstall, or not a content URI at all.
        false
    }

    fun delete(uri: Uri) {
        try {
            resolver.delete(uri, null, null)
        } catch (e: SecurityException) {
            Log.w("QuickInvoice", "Couldn't delete $uri", e)
        }
    }

    /**
     * Removes temporary PDFs after a day, by when nothing is still opening or sending them, and the
     * private copies that versions before 1.2 kept.
     */
    fun cleanUp() {
        val old = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        temporary.listFiles()?.filter { it.lastModified() < old }?.forEach { it.deleteRecursively() }
        File(context.filesDir, "invoices").deleteRecursively()
    }
}
