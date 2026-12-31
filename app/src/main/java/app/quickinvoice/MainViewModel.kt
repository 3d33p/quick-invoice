package app.quickinvoice

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.quickinvoice.core.AppState
import app.quickinvoice.core.Draft
import app.quickinvoice.core.Mode
import app.quickinvoice.core.advance
import app.quickinvoice.core.problem
import app.quickinvoice.core.resolve
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Event {
    data class Share(val files: List<Uri>, val type: String) : Event

    /** With [onlyDefault], nothing at all happens when there is no default app for PDFs. */
    data class Open(val file: Uri, val onlyDefault: Boolean) : Event
    data class Message(val text: String) : Event
    data object ShowInvoiceTab : Event
}

/** The invoice made last with a template, so it can be shared again or taken back. */
data class LastInvoice(val file: Uri, val number: String, val before: AppState)

/** A PDF waiting for the user to name it. */
data class Naming(val mode: Mode, val suggestion: String)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = (app as App).store
    private val pdfs = (app as App).pdfs

    val state = store.state
    val backup = store.backup
    val taxFolder = pdfs.folder
    val reminder = (app as App).reminder

    var today: LocalDate by mutableStateOf(LocalDate.now())
        private set
    var busy by mutableStateOf(false)
        private set
    var last by mutableStateOf(emptyMap<Mode, LastInvoice>())
        private set
    var pendingRestore by mutableStateOf<AppState?>(null)
        private set

    var naming by mutableStateOf<Naming?>(null)
        private set

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        // One-off dates belong to the day they were picked, not to the next time the app starts.
        update { it.copy(basic = it.basic.copy(issueDate = null, dueDate = null, month = null)) }
        viewModelScope.launch(Dispatchers.IO) {
            pdfs.cleanUp()
            val gone = state.value.batch.filterNot(pdfs::exists)
            if (gone.isNotEmpty()) withContext(Dispatchers.Main) { update { it.copy(batch = it.batch - gone.toSet()) } }
        }
    }

    fun update(transform: (AppState) -> AppState) = store.update(transform)

    fun toggleTax() {
        update { it.copy(taxEnabled = !it.taxEnabled) }
        message(if (state.value.taxEnabled) "Tax tab is on" else "Tax tab is hidden")
    }

    fun updateDraft(mode: Mode, transform: (Draft) -> Draft) =
        update { it.withDraft(mode, transform(it.draft(mode))) }

    fun onResume() {
        today = LocalDate.now()
        reminder.onResume()
    }

    fun onStop() = store.flush()

    fun generate(mode: Mode) {
        if (busy) return
        val invoice = state.value.resolve(mode, today)
        val problem = invoice.problem()
        when {
            problem != null -> message(problem)
            state.value.askName -> naming = Naming(mode, invoice.defaultName)
            else -> makePdf(mode, invoice.defaultName)
        }
    }

    /** Null cancels. A blank name falls back to the automatic one. */
    fun finishNaming(name: String?) {
        val waiting = naming ?: return
        naming = null
        if (name != null) makePdf(waiting.mode, name.ifBlank { waiting.suggestion })
    }

    private fun makePdf(mode: Mode, name: String) {
        if (busy) return
        val before = state.value
        val invoice = before.resolve(mode, today)
        busy = true
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    if (mode == Mode.TAX) pdfs.save(invoice, name) else pdfs.writeTemporary(invoice, name)
                }
                update { it.advance(mode, invoice, savedAs = file.toString()) }
                last = last + (mode to LastInvoice(file, invoice.number, before))
                when {
                    mode == Mode.TAX -> open(file, onlyDefault = true)
                    before.previewFirst -> open(file, onlyDefault = false)
                    else -> share(listOf(file))
                }
            } catch (e: Exception) {
                Log.e("QuickInvoice", "Making the PDF failed", e)
                message("Couldn't make the PDF: ${e.message ?: "unknown error"}")
            } finally {
                busy = false
            }
        }
    }

    /** Puts the form back to how it was before the last invoice, and removes that invoice's PDF. */
    fun undo(mode: Mode) {
        val made = last[mode] ?: return
        update {
            it.withDraft(mode, made.before.draft(mode)).let { state ->
                if (mode == Mode.BASIC) state
                else state.copy(batch = made.before.batch, issuedTaxNumbers = made.before.issuedTaxNumbers)
            }
        }
        last = last - mode
        viewModelScope.launch(Dispatchers.IO) { pdfs.delete(made.file) }
        message("Back to ${made.number}")
    }

    fun openLast(mode: Mode) {
        last[mode]?.let { open(it.file, onlyDefault = false) }
    }

    fun shareLast(mode: Mode) {
        last[mode]?.let { share(listOf(it.file)) }
    }

    fun shareBatch() {
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) { state.value.batch.filter(pdfs::exists) }
            if (files.isEmpty()) message("Those PDFs are no longer on this phone") else share(files.map { it.toUri() })
        }
    }

    fun clearBatch() = update { it.copy(batch = emptyList()) }

    /** Null goes back to Documents. */
    fun useTaxFolder(tree: Uri?) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { pdfs.useFolder(tree) }
            if (!ok) message("That folder can't be used. Pick another one.")
        }
    }

    fun connectBackup(uri: Uri) {
        viewModelScope.launch {
            val connected = withContext(Dispatchers.IO) { store.connect(uri) }
            message(
                when {
                    !connected -> "That location can't be used for automatic backup"
                    backup.value.failed -> "Connected, but the first backup failed"
                    else -> "Automatic backup is on"
                },
            )
        }
    }

    fun disconnectBackup() = store.disconnect()

    fun backUpNow() {
        viewModelScope.launch(Dispatchers.IO) {
            store.backUpNow()
            message(if (backup.value.failed) "Backup failed. Is the file still there?" else "Backed up")
        }
    }

    fun exportBackup() {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { store.exportFile("quick-invoice-backup-$today.json") }
            _events.send(Event.Share(listOf(pdfs.uriFor(file)), "application/json"))
        }
    }

    fun openBackup(uri: Uri) {
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { store.readBackup(uri) }
            if (found == null) message("That file isn't a Quick Invoice backup") else pendingRestore = found
        }
    }

    fun finishRestore(accept: Boolean) {
        val found = pendingRestore
        pendingRestore = null
        if (!accept || found == null) return
        store.restore(found)
        last = emptyMap()
        message("Backup restored")
    }

    private fun open(file: Uri, onlyDefault: Boolean) {
        _events.trySend(Event.Open(file, onlyDefault))
    }

    private fun share(files: List<Uri>) {
        viewModelScope.launch {
            try {
                val copies = withContext(Dispatchers.IO) { pdfs.copiesForSharing(files) }
                _events.send(Event.Share(copies, "application/pdf"))
            } catch (e: Exception) {
                Log.w("QuickInvoice", "Preparing to share failed", e)
                message("That PDF is no longer on this phone")
            }
        }
    }

    fun showInvoiceTab() {
        _events.trySend(Event.ShowInvoiceTab)
    }

    fun message(text: String) {
        _events.trySend(Event.Message(text))
    }
}
