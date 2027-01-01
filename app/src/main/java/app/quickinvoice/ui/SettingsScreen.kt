package app.quickinvoice.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.quickinvoice.BackupStatus
import app.quickinvoice.MainViewModel
import app.quickinvoice.R
import app.quickinvoice.core.AppState
import app.quickinvoice.core.Party
import app.quickinvoice.core.label
import java.util.UUID

@Composable
fun SettingsScreen(
    state: AppState,
    backup: BackupStatus,
    model: MainViewModel,
    lockEnabled: Boolean,
    onToggleLock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PartyListSection(
            title = "Your information",
            addLabel = "Add your information",
            parties = state.senders,
            onAdd = { party -> model.update { it.copy(senders = it.senders + party) } },
            onChange = { party -> model.update { it.copy(senders = it.senders.replacing(party)) } },
            onDelete = { id -> model.update { it.copy(senders = it.senders.filter { party -> party.id != id }) } },
        )
        PartyListSection(
            title = "Clients",
            addLabel = "Add client",
            parties = state.clients,
            onAdd = { party -> model.update { it.copy(clients = it.clients + party) } },
            onChange = { party -> model.update { it.copy(clients = it.clients.replacing(party)) } },
            onDelete = { id -> model.update { it.copy(clients = it.clients.filter { party -> party.id != id }) } },
        )
        PdfSection(state, model)
        if (state.taxEnabled) TaxSection(model)
        ReminderSection(model)
        Section("Security") {
            SwitchRow(
                "Unlock with biometrics",
                "Asks for your fingerprint, face or screen lock when you open the app",
                lockEnabled,
            ) { onToggleLock() }
        }
        BackupSection(backup, model)
        AboutSection(model)
        Spacer(Modifier.height(16.dp))
    }

    model.pendingRestore?.let { found ->
        val clients = if (found.clients.size == 1) "1 client" else "${found.clients.size} clients"
        Confirm(
            "Restore this backup?",
            "It has $clients and next invoice number ${found.basic.number}. " +
                "It replaces everything in the app now.",
            "Restore",
            model::finishRestore,
        )
    }
}

private fun List<Party>.replacing(changed: Party) = map { if (it.id == changed.id) changed else it }

/** Saved parties in one box, each folded to its name until it is edited. */
@Composable
private fun PartyListSection(
    title: String,
    addLabel: String,
    parties: List<Party>,
    onAdd: (Party) -> Unit,
    onChange: (Party) -> Unit,
    onDelete: (String) -> Unit,
) {
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }

    Section(title) {
        parties.forEachIndexed { index, party ->
            key(party.id) {
                val open = openId == party.id
                val label = party.label(parties).ifEmpty { "No name yet" }
                if (index > 0) HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                    )
                    IconButton({ deletingId = party.id }) { AppIcon(R.drawable.ic_delete, "Delete $label") }
                    IconButton({ openId = if (open) null else party.id }) {
                        if (open) AppIcon(R.drawable.ic_check, "Done editing $label")
                        else AppIcon(R.drawable.ic_edit, "Edit $label")
                    }
                }
                AnimatedVisibility(open) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { PartyFields(party, onChange) }
                }
            }
        }
        FilledTonalButton(
            onClick = {
                val party = Party(id = UUID.randomUUID().toString())
                onAdd(party)
                openId = party.id
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            AppIcon(R.drawable.ic_add)
            Spacer(Modifier.size(8.dp))
            Text(addLabel)
        }
    }

    deletingId?.let { id ->
        val name = parties.firstOrNull { it.id == id }?.label(parties)?.ifEmpty { null } ?: "this entry"
        Confirm("Delete $name?", "Invoices you already made aren't affected.", "Delete") { yes ->
            deletingId = null
            if (yes) onDelete(id)
        }
    }
}

/** A setting that is on or off, with the whole row to tap. */
@Composable
private fun SwitchRow(title: String, text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun PdfSection(state: AppState, model: MainViewModel) {
    Section("PDF") {
        SwitchRow(
            "Preview PDF first",
            if (state.previewFirst) "The Invoice tab opens the PDF. Turn off to go straight to the share menu."
            else "The Invoice tab goes straight to the share menu. Turn on to open the PDF instead.",
            state.previewFirst,
        ) { on -> model.update { it.copy(previewFirst = on) } }
        SwitchRow(
            "Name PDFs myself",
            "Asks for a file name each time you generate",
            state.askName,
        ) { on -> model.update { it.copy(askName = on) } }
    }
}

@Composable
private fun TaxSection(model: MainViewModel) {
    val folder by model.taxFolder.collectAsStateWithLifecycle()
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        if (it != null) model.useTaxFolder(it)
    }
    Section("Tax invoices") {
        PickerField(
            "Save folder",
            folder ?: "Documents",
            onClick = { pickFolder.launch(DocumentsFolder) },
            onReset = if (folder == null) null else ({ model.useTaxFolder(null) }),
        )
    }
}

@Composable
private fun ReminderSection(model: MainViewModel) {
    val reminder = model.reminder
    val turnOn = {
        if (reminder.allowed) reminder.turnOn()
        else model.message("Allow notifications for Quick Invoice in Android's settings first")
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { turnOn() }
    Section("Reminder") {
        SwitchRow(
            "Remind me to send invoices",
            "A notification 2 days before each month ends",
            reminder.enabled,
        ) { on ->
            when {
                !on -> reminder.turnOff()
                Build.VERSION.SDK_INT >= 33 && !reminder.allowed -> askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> turnOn()
            }
        }
        AnimatedVisibility(reminder.enabled) {
            TimeField("Time", reminder.time, reminder::changeTime)
        }
    }
}

private const val REPOSITORY = "https://github.com/3d33p/quick-invoice"

@Composable
private fun AboutSection(model: MainViewModel) {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    val links = LocalUriHandler.current
    val open = { url: String ->
        try {
            links.openUri(url)
        } catch (_: IllegalArgumentException) {
            model.message("No app can open $url")
        }
    }
    Section("About") {
        AboutRow("Version", version)
        AboutRow("Source code", "GitHub, 3d33p/quick-invoice") { open(REPOSITORY) }
        AboutRow("What's new", "Changes in each version") { open("$REPOSITORY/releases") }
        AboutRow("License", "GNU General Public License v3.0") { open("$REPOSITORY/blob/main/LICENSE") }
    }
}

@Composable
private fun AboutRow(title: String, text: String, onClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
            .heightIn(min = 48.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onClick != null) AppIcon(R.drawable.ic_right)
    }
}

/** Where the folder picker starts. */
private val DocumentsFolder: Uri =
    DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents")

@Composable
private fun BackupSection(backup: BackupStatus, model: MainViewModel) {
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        if (it != null) model.connectBackup(it)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) model.openBackup(it)
    }
    val chooseFile = { create.launch("quick-invoice-backup.json") }

    Section("Backup") {
        Text(
            when {
                !backup.connected ->
                    "Pick Google Drive as the place to save, once. After that, the app updates the file by " +
                        "itself whenever your information, clients, settings or invoice numbers change."
                backup.failed -> "The last backup to ${backup.fileName} failed. The app will try again."
                backup.lastBackup == 0L -> "Backing up to ${backup.fileName}"
                System.currentTimeMillis() - backup.lastBackup < DateUtils.MINUTE_IN_MILLIS ->
                    "${backup.fileName}, backed up just now"
                else -> "${backup.fileName}, backed up " + DateUtils.getRelativeTimeSpanString(
                    backup.lastBackup, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
                ).toString().replaceFirstChar(Char::lowercase)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (backup.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (backup.connected) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledTonalButton(onClick = model::backUpNow, shapes = ButtonDefaults.shapes()) { Text("Back up now") }
                TextButton(onClick = chooseFile) { Text("Change") }
                TextButton(onClick = model::disconnectBackup) { Text("Turn off") }
            }
        } else {
            Button(onClick = chooseFile, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) {
                AppIcon(R.drawable.ic_cloud_upload)
                Spacer(Modifier.size(8.dp))
                Text("Turn on automatic backup")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = model::exportBackup, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                Text("Share a backup")
            }
            OutlinedButton(
                onClick = { open.launch(arrayOf("*/*")) },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f),
            ) { Text("Restore") }
        }
    }
}
