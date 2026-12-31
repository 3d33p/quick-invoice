package app.quickinvoice.ui

import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.quickinvoice.Event
import app.quickinvoice.MainViewModel
import app.quickinvoice.R
import app.quickinvoice.core.Mode
import kotlinx.coroutines.launch

private enum class Tab(val label: String, val title: String, @DrawableRes val icon: Int, @DrawableRes val selected: Int) {
    Invoice("Invoice", "Invoice", R.drawable.ic_receipt, R.drawable.ic_receipt_fill),
    Tax("Tax", "Tax invoices", R.drawable.ic_tax, R.drawable.ic_tax_fill),
    Settings("Settings", "Settings", R.drawable.ic_settings, R.drawable.ic_settings_fill),
}

@Composable
fun QuickInvoiceApp(
    model: MainViewModel,
    lockEnabled: Boolean,
    onToggleLock: () -> Unit,
    onOpen: (Uri, Boolean) -> Unit,
    onShare: (List<Uri>, String) -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val backup by model.backup.collectAsStateWithLifecycle()
    var tabName by rememberSaveable {
        // Nothing can be generated without a name, so a new install starts in Settings.
        mutableStateOf((if (model.state.value.senders.all { it.name.isBlank() }) Tab.Settings else Tab.Invoice).name)
    }
    val tabs = Tab.entries.filter { it != Tab.Tax || state.taxEnabled }
    val tab = tabs.firstOrNull { it.name == tabName } ?: Tab.Invoice
    val snackbar = remember { SnackbarHostState() }
    val tabStates = rememberSaveableStateHolder()

    LaunchedEffect(model) {
        model.events.collect { event ->
            when (event) {
                is Event.Open -> onOpen(event.file, event.onlyDefault)
                is Event.Share -> onShare(event.files, event.type)
                is Event.Message -> launch {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(event.text)
                }
            }
        }
    }

    model.naming?.let { NameDialog(it.suggestion, model::finishNaming) }

    Scaffold(
        topBar = { TopAppBar(title = { Text(tab.title, Modifier.onLongPress(model::toggleTax)) }) },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            ShortNavigationBar {
                tabs.forEach { item ->
                    key(item) {
                        ShortNavigationBarItem(
                            selected = tab == item,
                            onClick = { tabName = item.name },
                            icon = { AppIcon(if (tab == item) item.selected else item.icon) },
                            label = { Text(item.label) },
                            modifier = Modifier.onLongPress(model::toggleTax),
                        )
                    }
                }
            }
        },
    ) { padding ->
        val modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).keyboardPadding()
        tabStates.SaveableStateProvider(tab.name) {
            when (tab) {
                Tab.Invoice -> InvoiceScreen(Mode.BASIC, state, model, modifier)
                Tab.Tax -> InvoiceScreen(Mode.TAX, state, model, modifier)
                Tab.Settings -> SettingsScreen(state, backup, model, lockEnabled, onToggleLock, modifier)
            }
        }
    }
}
