package app.quickinvoice

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import android.util.Log
import androidx.core.net.toUri
import app.quickinvoice.core.AppState
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

data class BackupStatus(
    val fileName: String? = null,
    val lastBackup: Long = 0,
    val failed: Boolean = false,
) {
    val connected get() = fileName != null
}

/**
 * Keeps [AppState] in one private JSON file and mirrors it to a document the user picked,
 * normally in Google Drive. The mirror needs no Google sign-in: Android grants access to that
 * single file, and the Drive app uploads it.
 */
class Store(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    private val file = AtomicFile(File(context.filesDir, "state.json"))
    private val prefs = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
    private val backupLock = Mutex()
    private val saveLock = Any()
    private var pending: Job? = null

    private val invoiceDir = File(context.filesDir, "invoices").canonicalFile

    /** Paths can come from a restored backup, so they must not lead out of the invoice folder. */
    fun invoiceFile(path: String): File? =
        File(invoiceDir, path).canonicalFile.takeIf { it.startsWith(invoiceDir) && it != invoiceDir }

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val _backup = MutableStateFlow(readStatus())
    val backup: StateFlow<BackupStatus> = _backup.asStateFlow()

    init {
        // A backup that didn't finish last time (app closed, no Drive) is retried now.
        if (prefs.getBoolean("dirty", false)) scope.launch { backUpNow() }
    }

    fun update(transform: (AppState) -> AppState) {
        val before = _state.value
        val after = transform(before)
        if (after == before) return
        _state.value = after
        pending?.cancel()
        pending = scope.launch {
            delay(400)
            save()
            delay(2_500)
            backUpNow()
        }
    }

    /** Called when the app goes to the background, so nothing waits on the timers above. */
    fun flush() {
        if (pending?.isActive != true) return
        pending?.cancel()
        pending = null
        save()
        scope.launch { backUpNow() }
    }

    private fun save() = synchronized(saveLock) {
        prefs.edit().putBoolean("dirty", true).apply()
        val stream = file.startWrite()
        try {
            stream.write(json.encodeToString(AppState.serializer(), _state.value).toByteArray())
            file.finishWrite(stream)
        } catch (e: IOException) {
            file.failWrite(stream)
            Log.e(TAG, "Saving failed", e)
        }
    }

    private fun load(): AppState {
        if (!file.baseFile.exists()) return AppState()
        val text = file.readFully().decodeToString()
        return try {
            json.decodeFromString(AppState.serializer(), text)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Stored data is unreadable, keeping a copy", e)
            File(context.filesDir, "state-unreadable.json").writeText(text)
            AppState()
        }
    }

    // region Backup

    /** Uses the document at [uri] for automatic backups from now on. */
    suspend fun connect(uri: Uri): Boolean {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (e: SecurityException) {
            Log.w(TAG, "This provider doesn't allow lasting access", e)
            return false
        }
        val old = prefs.getString("uri", null)
        if (old != null && old != uri.toString()) release(old.toUri())
        prefs.edit()
            .putString("uri", uri.toString())
            .putString("name", displayName(uri))
            .putLong("time", 0)
            .putBoolean("dirty", true)
            .apply()
        backUpNow()
        return true
    }

    fun disconnect() {
        prefs.getString("uri", null)?.let { release(it.toUri()) }
        prefs.edit().clear().apply()
        _backup.value = readStatus()
    }

    suspend fun backUpNow() = backupLock.withLock {
        val uri = prefs.getString("uri", null)?.toUri() ?: return@withLock
        val text = json.encodeToString(AppState.serializer(), _state.value)
        val ok = try {
            // "wt" truncates, so a shorter backup never keeps the tail of a longer one.
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: throw IOException("No stream for the backup file")
            stream.use { it.write(text.toByteArray()) }
            true
        } catch (e: Exception) { // Providers throw all sorts of things, including RuntimeExceptions.
            Log.w(TAG, "Backup failed", e)
            false
        }
        // Ignore the result if the user switched or disconnected the file meanwhile.
        if (prefs.getString("uri", null) == uri.toString()) {
            prefs.edit().apply {
                putBoolean("failed", !ok)
                putBoolean("dirty", !ok)
                if (ok) putLong("time", System.currentTimeMillis())
            }.apply()
            _backup.value = readStatus()
        }
    }

    /** Writes a backup to a shareable cache file. */
    fun exportFile(name: String): File =
        File(File(context.cacheDir, "backups").apply { mkdirs() }, name).apply {
            writeText(json.encodeToString(AppState.serializer(), _state.value))
        }

    /** Reads a backup without applying it, or returns null if the file isn't one. */
    fun readBackup(uri: Uri): AppState? = try {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }.orEmpty()
        if ("\"sender\"" !in text) null else json.decodeFromString(AppState.serializer(), text)
    } catch (e: Exception) {
        Log.w(TAG, "Not a readable backup", e)
        null
    }

    fun restore(state: AppState) = update {
        // PDFs aren't part of the backup, so only list those that exist on this phone.
        state.copy(batch = state.batch.filter { invoiceFile(it)?.exists() == true })
    }

    // endregion

    private fun release(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.releasePersistableUriPermission(uri, flags)
        } catch (e: SecurityException) {
            Log.i(TAG, "Access was already gone", e)
        }
    }

    private fun displayName(uri: Uri): String = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: Exception) {
        null
    } ?: "Backup file"

    private fun readStatus() = BackupStatus(
        fileName = if (prefs.contains("uri")) prefs.getString("name", null) ?: "Backup file" else null,
        lastBackup = prefs.getLong("time", 0),
        failed = prefs.getBoolean("failed", false),
    )

    private companion object {
        const val TAG = "QuickInvoice"
    }
}
