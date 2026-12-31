package app.quickinvoice.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.quickinvoice.MainViewModel
import app.quickinvoice.R
import app.quickinvoice.core.AppState
import app.quickinvoice.core.Draft
import app.quickinvoice.core.Invoice
import app.quickinvoice.core.LineItem
import app.quickinvoice.core.MONTH_TOKEN
import app.quickinvoice.core.Mode
import app.quickinvoice.core.PERIOD_TOKEN
import app.quickinvoice.core.Party
import app.quickinvoice.core.client
import app.quickinvoice.core.collapseTokens
import app.quickinvoice.core.expandTokens
import app.quickinvoice.core.formatMoney
import app.quickinvoice.core.hasToken
import app.quickinvoice.core.label
import app.quickinvoice.core.resolve
import app.quickinvoice.core.sender
import app.quickinvoice.core.withPaymentDate
import app.quickinvoice.core.withTaxIssueDate

@Composable
fun InvoiceScreen(mode: Mode, state: AppState, model: MainViewModel, modifier: Modifier = Modifier) {
    val draft = state.draft(mode)
    val invoice = remember(state, mode, model.today) { state.resolve(mode, model.today) }
    val edit: ((Draft) -> Draft) -> Unit = { model.updateDraft(mode, it) }

    Column(modifier) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Hero(mode, invoice)
            LastInvoiceCard(mode, model)
            if (mode == Mode.TAX) BatchCard(state, model)
            DatesSection(mode, draft, invoice, model, edit)
            ItemsSection(draft, invoice, edit)
            PartySection(
                "To", invoice.to, overridden = draft.to != null,
                onChange = { party -> edit { it.copy(to = party) } },
                onReset = { edit { it.copy(to = null) } },
            ) {
                PartyChips(state.clients, state.client(mode)) { id -> edit { it.copy(clientId = id, to = null) } }
            }
            PartySection(
                "From", invoice.from, overridden = draft.from != null,
                onChange = { party -> edit { it.copy(from = party) } },
                onReset = { edit { it.copy(from = null) } },
            ) {
                PartyChips(state.senders, state.sender(mode)) { id -> edit { it.copy(senderId = id, from = null) } }
            }
            TermsSection(mode, draft, invoice, edit)
            Spacer(Modifier.height(8.dp))
        }
        Button(
            onClick = { model.generate(mode) },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .height(ButtonDefaults.MediumContainerHeight),
        ) {
            if (model.busy) {
                LoadingIndicator(Modifier.size(32.dp), color = MaterialTheme.colorScheme.onPrimary)
            } else {
                AppIcon(
                    when {
                        mode == Mode.TAX -> R.drawable.ic_save
                        state.previewFirst -> R.drawable.ic_receipt
                        else -> R.drawable.ic_share
                    },
                )
                Spacer(Modifier.size(12.dp))
                Text(
                    when {
                        mode == Mode.TAX -> "Generate and save"
                        state.previewFirst -> "Generate and open"
                        else -> "Generate and share"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
fun NameDialog(suggestion: String, onAnswer: (String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(suggestion) }
    AlertDialog(
        onDismissRequest = { onAnswer(null) },
        title = { Text("Name this PDF") },
        text = {
            TextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("File name") },
                suffix = { Text(".pdf") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onAnswer(name) }),
            )
        },
        confirmButton = { TextButton(onClick = { onAnswer(name) }) { Text("Generate") } },
        dismissButton = { TextButton(onClick = { onAnswer(null) }) { Text("Cancel") } },
    )
}

@Composable
private fun Hero(mode: Mode, invoice: Invoice) {
    val tax = mode == Mode.TAX
    Surface(
        shape = RoundedCornerShape(36.dp),
        color = if (tax) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
            Text(
                "Next up: ${invoice.number.ifBlank { "no number" }}",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                formatMoney(invoice.currency, invoice.total),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${invoice.to.name.ifBlank { "No client yet" }}, due ${invoice.due.short()}",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun LastInvoiceCard(mode: Mode, model: MainViewModel) {
    val last = model.last[mode]
    AnimatedVisibility(last != null) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${if (mode == Mode.TAX) "Saved" else "Made"} ${last?.number.orEmpty()}", Modifier.weight(1f))
                TextButton(
                    onClick = { model.undo(mode) },
                    colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
                ) { Text("Undo") }
                TextButton(
                    onClick = { model.openLast(mode) },
                    colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
                ) { Text("Open") }
                FilledTonalIconButton({ model.shareLast(mode) }) {
                    AppIcon(R.drawable.ic_share, "Share the last invoice again")
                }
            }
        }
    }
}

@Composable
private fun BatchCard(state: AppState, model: MainViewModel) {
    if (state.batch.isEmpty()) return
    Section("Batch", action = { TextButton(onClick = model::clearBatch) { Text("Clear") } }) {
        Text(
            "Clear only empties this list. The saved PDFs stay.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        FilledTonalButton(
            onClick = model::shareBatch,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val count = state.batch.size
            Text(if (count == 1) "Share 1 invoice" else "Share all $count invoices")
        }
    }
}

@Composable
private fun DatesSection(
    mode: Mode,
    draft: Draft,
    invoice: Invoice,
    model: MainViewModel,
    edit: ((Draft) -> Draft) -> Unit,
) {
    Section(if (mode == Mode.TAX) "Payment and dates" else "Number and dates") {
        val payment = invoice.payment
        if (payment != null) {
            DateField("Payment received", payment, { date -> edit { it.withPaymentDate(date) } })
            if (payment > model.today) {
                Text(
                    "This payment date is in the future. Pick the real one if you have it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (val gap = draft.gapDays) {
                        0 -> "Invoice on the same day"
                        1 -> "Invoice 1 day before"
                        in 2..Int.MAX_VALUE -> "Invoice $gap days before"
                        -1 -> "Invoice 1 day after"
                        else -> "Invoice ${-gap} days after"
                    },
                    Modifier.weight(1f),
                )
                FilledTonalIconButton({ edit { it.copy(gapDays = it.gapDays - 1) } }) {
                    AppIcon(R.drawable.ic_remove, "Fewer days before")
                }
                Spacer(Modifier.size(8.dp))
                FilledTonalIconButton({ edit { it.copy(gapDays = it.gapDays + 1) } }) {
                    AppIcon(R.drawable.ic_add, "More days before")
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DateField(
                "Invoice date", invoice.issued,
                onPick = { date ->
                    edit { if (payment != null) it.withTaxIssueDate(date, payment) else it.copy(issueDate = date.toString()) }
                },
                modifier = Modifier.weight(1f),
                onReset = draft.issueDate?.let { { edit { it.copy(issueDate = null) } } },
            )
            DateField(
                "Due date", invoice.due,
                onPick = { date -> edit { it.copy(dueDate = date.toString()) } },
                modifier = Modifier.weight(1f),
                onReset = draft.dueDate?.let { { edit { it.copy(dueDate = null) } } },
            )
        }
        MonthField(
            if (mode == Mode.TAX) "Service month" else "Work month", invoice.month,
            onPick = { month -> edit { it.copy(month = month.toString()) } },
            onReset = draft.month?.let { { edit { it.copy(month = null) } } },
        )
        if (mode == Mode.BASIC) {
            Field("Invoice number", draft.number, { text -> edit { it.copy(number = text) } })
        } else {
            TaxNumberField(draft, invoice, edit)
        }
    }
}

@Composable
private fun TaxNumberField(draft: Draft, invoice: Invoice, edit: ((Draft) -> Draft) -> Unit) {
    if (draft.number.isBlank()) {
        Field(
            "Number prefix", draft.prefix, { text -> edit { it.copy(prefix = text) } },
            hint = "This one will be ${invoice.number}",
        )
        TextButton(onClick = { edit { it.copy(number = invoice.number) } }) { Text("Type my own number") }
    } else {
        Field("Invoice number", draft.number, { text -> edit { it.copy(number = text) } })
        TextButton(onClick = { edit { it.copy(number = "") } }) { Text("Use the invoice date as the number") }
    }
}

@Composable
private fun ItemsSection(draft: Draft, invoice: Invoice, edit: ((Draft) -> Draft) -> Unit) {
    fun change(index: Int, transform: (LineItem) -> LineItem) = edit { current ->
        current.copy(items = current.items.mapIndexed { i, item -> if (i == index) transform(item) else item })
    }
    Section(
        "Work",
        action = {
            IconButton({ edit { it.copy(items = it.items + LineItem()) } }) {
                AppIcon(R.drawable.ic_add, "Add another line")
            }
        },
    ) {
        draft.items.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(
                    "Description", expandTokens(item.description, invoice.month),
                    { text -> change(index) { it.copy(description = collapseTokens(text, invoice.month)) } },
                    Modifier.weight(1f),
                )
                if (draft.items.size > 1) {
                    IconButton({ edit { it.copy(items = it.items.filterIndexed { i, _ -> i != index }) } }) {
                        AppIcon(R.drawable.ic_delete, "Remove line ${index + 1}")
                    }
                }
            }
            TokenHint(
                item.description, "Changes with the work month", "Add the month",
            ) { change(index) { it.copy(description = "${it.description.trimEnd()} $MONTH_TOKEN".trim()) } }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(
                    "Price", item.price, { text -> change(index) { it.copy(price = text) } },
                    Modifier.weight(1.6f), KeyboardType.Decimal,
                )
                Field(
                    "Qty", item.quantity, { text -> change(index) { it.copy(quantity = text) } },
                    Modifier.weight(1f), KeyboardType.Decimal,
                )
                Field(
                    "Tax %", item.tax, { text -> change(index) { it.copy(tax = text) } },
                    Modifier.weight(1f), KeyboardType.Decimal,
                )
            }
        }
        Field("Currency symbol", draft.currency, { text -> edit { it.copy(currency = text) } })
    }
}

/** Says whether a text follows the month, and offers to make it do so when it doesn't. */
@Composable
private fun TokenHint(raw: String, linked: String, offer: String, onAdd: () -> Unit) {
    if (hasToken(raw)) {
        Text(
            linked,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    } else {
        AssistChip(onAdd, { Text(offer) }, leadingIcon = { AppIcon(R.drawable.ic_calendar, modifier = Modifier.size(18.dp)) })
    }
}

/** Lets the user pick one of several saved parties. */
@Composable
private fun PartyChips(parties: List<Party>, selected: Party, onSelect: (String) -> Unit) {
    if (parties.size < 2) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        parties.forEach { party ->
            FilterChip(
                selected = party.id == selected.id,
                onClick = { onSelect(party.id) },
                label = { Text(party.label(parties).ifEmpty { "No name yet" }) },
            )
        }
    }
}

@Composable
private fun PartySection(
    title: String,
    party: Party,
    overridden: Boolean,
    onChange: (Party) -> Unit,
    onReset: () -> Unit,
    top: @Composable () -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }
    Section(
        title,
        action = {
            if (overridden) TextButton(onClick = onReset) { Text("Reset") }
            IconButton({ open = !open }) {
                if (open) AppIcon(R.drawable.ic_check, "Done editing $title")
                else AppIcon(R.drawable.ic_edit, "Edit $title for this invoice")
            }
        },
    ) {
        top()
        Text(
            party.name.ifBlank { "Add this in Settings" },
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        AnimatedVisibility(open) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Changes here are for this invoice only. Use Settings to change them for good.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                PartyFields(party, onChange)
            }
        }
    }
}

@Composable
private fun TermsSection(mode: Mode, draft: Draft, invoice: Invoice, edit: ((Draft) -> Draft) -> Unit) {
    Section("Terms") {
        Field(
            "Terms (optional)", expandTokens(draft.terms, invoice.month),
            { text -> edit { it.copy(terms = collapseTokens(text, invoice.month)) } },
            lines = if (mode == Mode.TAX) 3 else 2,
            hint = "Prints at the bottom of the PDF under \"Terms\"",
        )
        if (mode == Mode.TAX) {
            TokenHint(draft.terms, "The service period changes with the service month", "Add the service period") {
                edit { it.copy(terms = "Service Period: $PERIOD_TOKEN\n${it.terms}".trim()) }
            }
        }
    }
}
