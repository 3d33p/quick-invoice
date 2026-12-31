package app.quickinvoice

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import app.quickinvoice.core.Invoice
import app.quickinvoice.core.pdfFileName
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where PDFs go: tax invoices are saved to Documents or a folder the user picked, normal ones only
 * exist temporarily.
 */
class PdfFiles(private val context: Context) {
    private val writer by lazy { PdfWriter(context) }
    private val resolver = context.contentResolver
    private val documents = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val temporary = File(context.cacheDir, "pdfs")

    // Not part of AppState and its backup: access to a folder is only valid on this phone.
    private val prefs = context.getSharedPreferences("folder", Context.MODE_PRIVATE)
    private val _folder = MutableStateFlow(prefs.getString("name", null))

    /** Name of the folder picked for tax invoices, or null for Documents. */
    val folder: StateFlow<String?> = _folder.asStateFlow()

    fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    /** Writes a PDF that other apps can open, but that isn't kept. See [cleanUp]. */
    fun writeTemporary(invoice: Invoice, name: String): Uri {
        // A folder per PDF, because an app may still be reading an earlier one with the same name.
        val file = temporaryFile(pdfFileName(name))
        file.outputStream().use { writer.write(invoice, it) }
        return uriFor(file)
    }

    /**
     * Temporary copies to share. Many apps show a saved PDF's internal number instead of its name,
     * but read the name of these correctly.
     */
    fun copiesForSharing(uris: List<Uri>): List<Uri> = uris.map { uri ->
        if (uri.authority == "${context.packageName}.files") return@map uri
        val name = File(displayName(uri) ?: "Invoice.pdf").name
        val copy = temporaryFile(name)
        val source = resolver.openInputStream(uri) ?: throw IOException("$name can't be read")
        source.use { input -> copy.outputStream().use { input.copyTo(it) } }
        uriFor(copy)
    }

    private fun temporaryFile(name: String) =
        File(File(temporary, UUID.randomUUID().toString()).apply { mkdirs() }, name)

    /** Saves tax invoices in [tree] from now on, or in Documents when it is null. */
    fun useFolder(tree: Uri?): Boolean {
        if (tree == null) {
            prefs.edit().clear().apply()
            _folder.value = null
            return true
        }
        // Access to earlier folders is kept, so invoices saved there can still be opened and shared.
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            resolver.takePersistableUriPermission(tree, flags)
        } catch (e: SecurityException) {
            Log.w("QuickInvoice", "This folder doesn't allow lasting access", e)
            return false
        }
        val name = folderName(tree)
        prefs.edit().putString("uri", tree.toString()).putString("name", name).apply()
        _folder.value = name
        return true
    }

    /** Folders on the phone show their path, like Documents/Invoices, others just their name. */
    private fun folderName(tree: Uri): String {
        val id = DocumentsContract.getTreeDocumentId(tree)
        if (tree.authority == "com.android.externalstorage.documents") {
            id.substringAfter(':').ifEmpty { null }?.let { return it }
        }
        return try {
            displayName(DocumentsContract.buildDocumentUriUsingTree(tree, id))
        } catch (e: Exception) { // Providers throw all sorts of things.
            null
        } ?: "Chosen folder"
    }

    private fun displayName(uri: Uri): String? =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }

    /** Saves a PDF where the user wants it, without ever replacing a file that is there. */
    fun save(invoice: Invoice, name: String): Uri {
        val tree = prefs.getString("uri", null)?.toUri() ?: return saveToDocuments(invoice, name)
        val file = try {
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            // The folder's app adds a number itself when the name is taken.
            DocumentsContract.createDocument(resolver, parent, "application/pdf", pdfFileName(name))
        } catch (e: Exception) {
            Log.w("QuickInvoice", "Can't create a file in the chosen folder", e)
            null
        } ?: throw IOException("the folder ${folder.value} can't be used. Choose it again in Settings.")
        try {
            val stream = resolver.openOutputStream(file) ?: throw IOException("the folder isn't writable")
            stream.use { writer.write(invoice, it) }
        } catch (e: Exception) {
            delete(file)
            throw e
        }
        return file
    }

    private fun saveToDocuments(invoice: Invoice, name: String): Uri {
        val fileName = generateSequence(1) { it + 1 }.map { pdfFileName(name, it) }.first { !isInDocuments(it) }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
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
            if (DocumentsContract.isDocumentUri(context, uri)) DocumentsContract.deleteDocument(resolver, uri)
            else resolver.delete(uri, null, null)
        } catch (e: Exception) { // Already gone, or access was taken away.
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
