package app.quickinvoice.core

import kotlinx.serialization.Serializable

enum class Mode { BASIC, TAX }

/** You or a client. [address] holds one printed line per text line. */
@Serializable
data class Party(
    val id: String = "",
    val name: String = "",
    val address: String = "",
    val email: String = "",
    val taxNumber: String = "",
)

/** [description] may contain the {month} and {period} tokens. */
@Serializable
data class LineItem(
    val description: String = "",
    val quantity: String = "1",
    val price: String = "",
    val tax: String = "",
)

/**
 * What the form for one template remembers between invoices.
 * Nullable fields are "automatic" until the user overrides them for the current invoice.
 */
@Serializable
data class Draft(
    /** Basic: the next number. Tax: blank means "prefix + invoice date". */
    val number: String = "",
    val prefix: String = "",
    val currency: String = "$",
    val senderId: String? = null,
    val clientId: String? = null,
    val items: List<LineItem> = listOf(LineItem()),
    val terms: String = "",
    val issueDate: String? = null,
    val dueDate: String? = null,
    val month: String? = null,
    val from: Party? = null,
    val to: Party? = null,
    // Tax template only
    val paymentDate: String? = null,
    /** Day of month the payment usually lands on, so 31 Jan -> 28 Feb -> 31 Mar works. */
    val paymentDay: Int = 0,
    val gapDays: Int = 3,
)

@Serializable
data class AppState(
    val version: Int = 1,
    /** Only read from data written before 1.4, which had a single sender. See [migrated]. */
    val sender: Party? = null,
    /** The user's own details, more than one when they invoice under several. */
    val senders: List<Party> = emptyList(),
    val clients: List<Party> = emptyList(),
    val basic: Draft = Draft(
        number = "0001",
        items = listOf(LineItem(description = "Programming in {month}")),
    ),
    val tax: Draft = Draft(
        prefix = "TD-",
        items = listOf(LineItem(description = "Software Development Services")),
        terms = "Service Period: {period}\nPlace of Supply: Outside India\nPayment Method: Bank Transfer",
    ),
    /** Content URIs of tax invoices made since the batch was last cleared. */
    val batch: List<String> = emptyList(),
    val issuedTaxNumbers: List<String> = emptyList(),
    /** Shows the Tax tab and its settings. */
    val taxEnabled: Boolean = false,
    /** Opens a normal invoice's PDF after making it, instead of the share menu. */
    val previewFirst: Boolean = true,
    /** Asks for a file name before making each PDF. */
    val askName: Boolean = false,
) {
    fun migrated(): AppState = when {
        sender == null -> this
        senders.isNotEmpty() || sender.copy(id = "") == Party() -> copy(sender = null)
        else -> copy(sender = null, senders = listOf(sender.copy(id = sender.id.ifEmpty { "me" })))
    }

    fun draft(mode: Mode) = if (mode == Mode.BASIC) basic else tax
    fun withDraft(mode: Mode, draft: Draft) =
        if (mode == Mode.BASIC) copy(basic = draft) else copy(tax = draft)
}
