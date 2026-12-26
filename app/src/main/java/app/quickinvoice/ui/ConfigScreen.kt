package app.quickinvoice.ui

import android.net.Uri
import android.provider.DocumentsContract
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.quickinvoice.BackupStatus
import app.quickinvoice.MainViewModel
import app.quickinvoice.R
import app.quickinvoice.core.AppState
import app.quickinvoice.core.Party
import java.util.UUID

@Composable
fun ConfigScreen(state: AppState, backup: BackupStatus, model: MainViewModel, modifier: Modifier = Modifier) {
    // Folded once filled in; a new install starts with the empty fields showing.
    var openSender by rememberSaveable { mutableStateOf(state.sender.name.isBlank()) }
    var openClient by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Section(
            "Your details",
            action = {
                IconButton({ openSender = !openSender }) {
                    if (openSender) AppIcon(R.drawable.ic_check, "Done editing your details")
                    else AppIcon(R.drawable.ic_edit, "Edit your details")
                }
            },
        ) {
            AnimatedVisibility(!openSender) {
                Text(
                    state.sender.name.ifBlank { "Not filled in yet" },
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            AnimatedVisibility(openSender) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PartyFields(state.sender) { sender -> model.update { it.copy(sender = sender) } }
                }
            }
        }

        state.clients.forEach { client ->
            val open = openClient == client.id
            Section(
                client.name.ifBlank { "New client" },
                action = {
                    IconButton({ deleting = client.id }) {
                        AppIcon(R.drawable.ic_delete, "Delete ${client.name}")
                    }
                    IconButton({ openClient = if (open) null else client.id }) {
                        if (open) AppIcon(R.drawable.ic_check, "Done editing ${client.name}")
                        else AppIcon(R.drawable.ic_edit, "Edit ${client.name}")
                    }
                },
            ) {
                AnimatedVisibility(open) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        PartyFields(client) { changed ->
                            model.update { current ->
                                current.copy(clients = current.clients.map { if (it.id == client.id) changed else it })
                            }
                        }
                    }
                }
            }
        }
        FilledTonalButton(
            onClick = {
                val client = Party(id = UUID.randomUUID().toString())
                model.update { it.copy(clients = it.clients + client) }
                openClient = client.id
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight),
        ) {
            AppIcon(R.drawable.ic_add)
            Spacer(Modifier.size(8.dp))
            Text("Add client")
        }

        TaxSection(state.taxEnabled, model)
        BackupSection(backup, model)
        Spacer(Modifier.height(16.dp))
    }

    deleting?.let { id ->
        val name = state.clients.firstOrNull { it.id == id }?.name?.ifBlank { null } ?: "this client"
        Confirm("Delete $name?", "Invoices you already made aren't affected.", "Delete") { yes ->
            deleting = null
            if (yes) model.update { current -> current.copy(clients = current.clients.filter { it.id != id }) }
        }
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

@Composable
private fun TaxSection(enabled: Boolean, model: MainViewModel) {
    val folder by model.taxFolder.collectAsStateWithLifecycle()
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        if (it != null) model.useTaxFolder(it)
    }
    val toggle = { on: Boolean -> model.update { it.copy(taxEnabled = on) } }

    Section("Tax invoices") {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(enabled, role = Role.Switch, onValueChange = toggle)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Show the Tax tab", Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = null)
        }
        AnimatedVisibility(enabled) {
            PickerField(
                "Save folder",
                folder ?: "Documents",
                onClick = { pickFolder.launch(DocumentsFolder) },
                onReset = if (folder == null) null else ({ model.useTaxFolder(null) }),
            )
        }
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
                        "itself whenever your details, clients, settings or invoice numbers change."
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
