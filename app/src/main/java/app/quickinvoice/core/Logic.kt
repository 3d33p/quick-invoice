package app.quickinvoice.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Until this day of the month, a basic invoice is assumed to bill the previous month. */
const val PREVIOUS_MONTH_UNTIL = 7

/** The first [time] after [now] that falls two days before the last day of a month. */
fun nextReminder(now: LocalDateTime, time: LocalTime): LocalDateTime {
    fun inMonth(month: YearMonth) = month.atEndOfMonth().minusDays(2).atTime(time)
    val month = YearMonth.from(now)
    return inMonth(month).takeIf { it > now } ?: inMonth(month.plusMonths(1))
}

const val MONTH_TOKEN = "{month}"
const val PERIOD_TOKEN = "{period}"

private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val longDate = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)

fun monthLabel(month: YearMonth): String = month.format(monthFormat)

fun periodLabel(month: YearMonth): String =
    "${month.atDay(1).format(longDate)} – ${month.atEndOfMonth().format(longDate)}"

fun expandTokens(text: String, month: YearMonth): String =
    text.replace(PERIOD_TOKEN, periodLabel(month)).replace(MONTH_TOKEN, monthLabel(month))

/** The reverse of [expandTokens], so edited text keeps following the selected month. */
fun collapseTokens(text: String, month: YearMonth): String =
    text.replace(periodLabel(month), PERIOD_TOKEN).replace(monthLabel(month), MONTH_TOKEN)

fun hasToken(text: String) = MONTH_TOKEN in text || PERIOD_TOKEN in text

/** Adds one to the last run of digits and keeps its padding: 0030 -> 0031, INV-9/A -> INV-10/A. */
fun incrementNumber(number: String): String {
    val match = Regex("\\d+").findAll(number).lastOrNull() ?: return if (number.isBlank()) "" else "$number-2"
    val next = match.value.toBigInteger().inc().toString().padStart(match.value.length, '0')
    return number.replaceRange(match.range, next)
}

fun parseAmount(text: String): BigDecimal =
    text.replace(",", "").trim().toBigDecimalOrNull() ?: BigDecimal.ZERO

fun formatMoney(currency: String, amount: BigDecimal): String {
    val number = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
        .apply { roundingMode = RoundingMode.HALF_UP }
        .format(amount)
    return if (currency.isBlank()) number else "${currency.trim()} $number"
}

data class InvoiceLine(
    val description: String,
    val quantity: String,
    val unitPrice: BigDecimal,
    val taxPercent: BigDecimal,
) {
    val net: BigDecimal get() = parseAmount(quantity).multiply(unitPrice).setScale(2, RoundingMode.HALF_UP)
    val tax: BigDecimal
        get() = net.multiply(taxPercent).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
}

/** Everything needed to print one invoice, with all the automatic values filled in. */
data class Invoice(
    val number: String,
    val issued: LocalDate,
    val due: LocalDate,
    val month: YearMonth,
    val from: Party,
    val to: Party,
    val currency: String,
    val lines: List<InvoiceLine>,
    val terms: String,
    val payment: LocalDate?,
) {
    val subtotal: BigDecimal get() = lines.fold(BigDecimal.ZERO) { sum, line -> sum + line.net }
    val tax: BigDecimal get() = lines.fold(BigDecimal.ZERO) { sum, line -> sum + line.tax }
    val total: BigDecimal get() = subtotal + tax

    /**
     * The automatic file name, without ".pdf". Tax invoices are named after their number, like
     * "Invoice - TD-2025-03-28", and normal ones after the sender and the month of the work, like
     * "Jane_Doe_2026_December".
     */
    val defaultName: String
        get() = if (payment != null) "Invoice - ${number.trim()}" else from.name.safe() + "_" + month.format(fileMonth)
}

/**
 * Makes [name] safe to use as a file name and adds ".pdf". [copy] tells apart files that would
 * otherwise share a name.
 */
fun pdfFileName(name: String, copy: Int = 1): String {
    val clean = name.trim().replace(Regex("\\.pdf$", RegexOption.IGNORE_CASE), "")
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "-")
        .trim(' ', '.')
        .take(80) // File systems allow 255 bytes, and some scripts need three per letter.
        .trim()
        .ifEmpty { "Invoice" }
    return clean + (if (copy > 1) " ($copy)" else "") + ".pdf"
}

private val fileMonth = DateTimeFormatter.ofPattern("yyyy_MMMM", Locale.ENGLISH)

private fun String.safe() =
    replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), "_").trim('_').ifEmpty { "Invoice" }

fun suggestedMonth(issued: LocalDate): YearMonth =
    YearMonth.from(issued).let { if (issued.dayOfMonth <= PREVIOUS_MONTH_UNTIL) it.minusMonths(1) else it }

private fun uniqueTaxNumber(base: String, issued: List<String>): String {
    if (base !in issued) return base
    var suffix = 2
    while ("$base-$suffix" in issued) suffix++
    return "$base-$suffix"
}

fun AppState.client(mode: Mode): Party = clients.chosen(draft(mode).clientId)

fun AppState.sender(mode: Mode): Party = senders.chosen(draft(mode).senderId)

private fun List<Party>.chosen(id: String?) = firstOrNull { it.id == id } ?: firstOrNull() ?: Party()

/** The name of a saved party, with the first detail that sets it apart from others of that name. */
fun Party.label(all: List<Party>): String {
    val name = name.trim()
    val twins = all.filter { it.id != id && it.name.trim() == name }
    if (name.isEmpty() || twins.isEmpty()) return name
    val details = listOf<(Party) -> String>(
        { it.email.trim() },
        { it.taxNumber.trim() },
        { it.address.trim().lines().joinToString(", ") { line -> line.trim() } },
    )
    val detail = details.firstOrNull { get -> get(this).isNotEmpty() && twins.none { get(it) == get(this) } }
    return if (detail == null) name else "$name (${detail(this)})"
}

fun AppState.resolve(mode: Mode, today: LocalDate): Invoice {
    val draft = draft(mode)
    val payment = if (mode == Mode.TAX) draft.paymentDate?.let(LocalDate::parse) ?: today else null
    val issued = payment?.minusDays(draft.gapDays.toLong())
        ?: draft.issueDate?.let(LocalDate::parse) ?: today
    val month = draft.month?.let(YearMonth::parse)
        ?: if (mode == Mode.TAX) YearMonth.from(issued) else suggestedMonth(issued)
    return Invoice(
        number = if (mode == Mode.TAX && draft.number.isBlank()) {
            uniqueTaxNumber("${draft.prefix}$issued", issuedTaxNumbers)
        } else {
            draft.number
        },
        issued = issued,
        due = draft.dueDate?.let(LocalDate::parse) ?: YearMonth.from(issued).atEndOfMonth(),
        month = month,
        from = draft.from ?: sender(mode),
        to = draft.to ?: client(mode),
        currency = draft.currency,
        lines = draft.items.map {
            InvoiceLine(
                expandTokens(it.description, month), it.quantity.trim(),
                parseAmount(it.price), parseAmount(it.tax),
            )
        },
        terms = expandTokens(draft.terms, month).trim(),
        payment = payment,
    )
}

/** First thing that stops this invoice from being generated, or null when it is ready. */
fun Invoice.problem(): String? = when {
    from.name.isBlank() -> "Add your information in Settings first"
    to.name.isBlank() -> "Add a client in Settings first"
    number.isBlank() -> "Enter an invoice number"
    lines.none { it.description.isNotBlank() } -> "Describe the work on this invoice"
    total.signum() == 0 -> "Enter a price"
    else -> null
}

fun Draft.withPaymentDate(date: LocalDate) =
    copy(paymentDate = date.toString(), paymentDay = date.dayOfMonth)

/** Moving a tax invoice's date changes the remembered gap, so the next ones follow it. */
fun Draft.withTaxIssueDate(date: LocalDate, payment: LocalDate) =
    copy(gapDays = ChronoUnit.DAYS.between(date, payment).toInt())

/**
 * The state after [invoice] was generated: next number, next dates, one-off edits dropped.
 * [savedAs] is where a tax invoice was saved, so the batch can be shared later.
 */
fun AppState.advance(mode: Mode, invoice: Invoice, savedAs: String? = null): AppState {
    val draft = draft(mode).copy(issueDate = null, dueDate = null, month = null, from = null, to = null)
    if (mode == Mode.BASIC) return copy(basic = draft.copy(number = incrementNumber(invoice.number)))

    val payment = requireNotNull(invoice.payment)
    val day = draft.paymentDay.takeIf { it > 0 } ?: payment.dayOfMonth
    val nextMonth = YearMonth.from(payment).plusMonths(1)
    return copy(
        tax = draft.copy(
            number = if (draft.number.isBlank()) "" else incrementNumber(invoice.number),
            paymentDate = nextMonth.atDay(minOf(day, nextMonth.lengthOfMonth())).toString(),
            paymentDay = day,
        ),
        batch = if (savedAs == null) batch else batch - savedAs + savedAs,
        issuedTaxNumbers = (issuedTaxNumbers - invoice.number + invoice.number).takeLast(500),
    )
}
