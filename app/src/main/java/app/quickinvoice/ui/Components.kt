package app.quickinvoice.ui

import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.quickinvoice.R
import app.quickinvoice.core.Party
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val FieldShape = RoundedCornerShape(16.dp)

fun LocalDate.short(): String = format(dateFormat)

@Composable
fun AppIcon(@DrawableRes id: Int, description: String? = null, modifier: Modifier = Modifier) {
    Icon(painterResource(id), description, modifier)
}

/** A titled group of fields. */
@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 40.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(start = 4.dp).semantics { heading() },
                )
                action()
            }
            content()
        }
    }
}

@Composable
fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    lines: Int = 1,
    hint: String? = null,
) {
    TextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, maxLines = 1) },
        supportingText = hint?.let { { Text(it) } },
        singleLine = lines == 1,
        minLines = lines,
        shape = FieldShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboard,
            capitalization = if (keyboard == KeyboardType.Text) KeyboardCapitalization.Sentences
            else KeyboardCapitalization.None,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Looks like a field but opens a picker. */
@Composable
fun PickerField(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onReset: (() -> Unit)? = null,
) {
    Surface(
        shape = FieldShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .clip(FieldShape)
                .clickable(onClickLabel = "Change $label", role = Role.Button, onClick = onClick)
                .heightIn(min = 60.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AnimatedContent(value, label = label) {
                    Text(it, style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (onReset != null) {
                IconButton(onReset) { AppIcon(R.drawable.ic_refresh, "Reset $label to automatic") }
            }
        }
    }
}

@Composable
fun DateField(
    label: String,
    date: LocalDate,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    onReset: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    PickerField(label, date.short(), { open = true }, modifier, onReset)
    if (!open) return
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    DatePickerDialog(
        onDismissRequest = { open = false },
        confirmButton = {
            TextButton(onClick = {
                open = false
                picker.selectedDateMillis?.let {
                    onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                }
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
    ) { DatePicker(picker) }
}

@Composable
fun TimeField(label: String, time: LocalTime, onPick: (LocalTime) -> Unit) {
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    var open by remember { mutableStateOf(false) }
    val text = time.format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", Locale.ENGLISH))
    PickerField(label, text, { open = true })
    if (!open) return
    val picker = rememberTimePickerState(time.hour, time.minute, is24Hour)
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Reminder time") },
        text = { TimePicker(picker) },
        confirmButton = {
            TextButton(onClick = {
                open = false
                onPick(LocalTime.of(picker.hour, picker.minute))
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
    )
}

@Composable
fun MonthField(
    label: String,
    month: YearMonth,
    onPick: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
    onReset: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val name = month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    PickerField(label, "$name ${month.year}", { open = true }, modifier, onReset)
    if (!open) return
    var year by remember { mutableIntStateOf(month.year) }
    AlertDialog(
        onDismissRequest = { open = false },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton({ year-- }) { AppIcon(R.drawable.ic_left, "Previous year") }
                Text(
                    "$year",
                    Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                FilledTonalIconButton({ year++ }) { AppIcon(R.drawable.ic_right, "Next year") }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Month.entries.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { item ->
                            ToggleButton(
                                checked = month == YearMonth.of(year, item),
                                onCheckedChange = {
                                    open = false
                                    onPick(YearMonth.of(year, item))
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(item.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), maxLines = 1) }
                        }
                    }
                }
            }
        },
    )
}

@Composable
fun PartyFields(party: Party, onChange: (Party) -> Unit) {
    Field("Name", party.name, { onChange(party.copy(name = it)) })
    Field(
        "Address", party.address, { onChange(party.copy(address = it)) },
        lines = 3, hint = "Prints exactly as you type it, line by line",
    )
    Field("Email", party.email, { onChange(party.copy(email = it)) }, keyboard = KeyboardType.Email)
    Field("Tax registration number (optional)", party.taxNumber, { onChange(party.copy(taxNumber = it)) })
}

@Composable
fun Confirm(title: String, text: String, action: String, onAnswer: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onAnswer(true) }) { Text(action) } },
        dismissButton = { TextButton(onClick = { onAnswer(false) }) { Text("Cancel") } },
    )
}
