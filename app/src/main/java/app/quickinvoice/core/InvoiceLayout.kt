package app.quickinvoice.core

/** Drawing instructions in PDF points on an A4 page. Free of Android types so it can be tested. */
sealed interface Op {
    data class Text(
        val text: String, val x: Float, val y: Float, val size: Float,
        val bold: Boolean, val color: Int, val alignRight: Boolean,
    ) : Op

    /** [topRadius] and [bottomRadius] round the matching corners. */
    data class Box(
        val left: Float, val top: Float, val right: Float, val bottom: Float,
        val color: Int, val topRadius: Float = 0f, val bottomRadius: Float = 0f,
    ) : Op
}

fun interface TextMeasure {
    fun width(text: String, bold: Boolean, size: Float): Float
}

object InvoiceLayout {
    const val PAGE_WIDTH = 595
    const val PAGE_HEIGHT = 842

    private const val LEFT = 25f
    private const val RIGHT = 572f
    private const val HALF = 311f
    private const val BODY = 10.5f
    private const val LINE = 15.9f
    private const val CELL = 2.8f
    private const val QTY = 341.3f
    private const val UNIT = 435f
    private const val TAX = 476f
    private const val SUMMARY = 394f
    private const val BOTTOM = 786f

    private const val INK = 0xFF000000.toInt()
    private const val GRAY = 0xFF495057.toInt()
    private const val FILL = 0xFFDEE2E6.toInt()

    fun build(invoice: Invoice, measure: TextMeasure): List<List<Op>> = Builder(invoice, measure).build()

    private class Builder(val invoice: Invoice, val measure: TextMeasure) {
        val pages = mutableListOf(mutableListOf<Op>())
        val page get() = pages.last()

        fun text(
            text: String, x: Float, y: Float, size: Float = BODY,
            bold: Boolean = false, color: Int = INK, right: Boolean = false,
        ) {
            if (text.isNotEmpty()) page += Op.Text(text, x, y, size, bold, color, right)
        }

        fun wrap(text: String, width: Float, bold: Boolean = false, size: Float = BODY): List<String> =
            text.trim().lines().flatMap { paragraph ->
                val out = mutableListOf<String>()
                var line = ""
                for (word in paragraph.trim().split(Regex("\\s+"))) {
                    val joined = if (line.isEmpty()) word else "$line $word"
                    if (measure.width(joined, bold, size) <= width) {
                        line = joined
                        continue
                    }
                    if (line.isNotEmpty()) out += line
                    line = word
                    while (line.length > 1 && measure.width(line, bold, size) > width) {
                        var cut = line.length - 1
                        while (cut > 1 && measure.width(line.take(cut), bold, size) > width) cut--
                        out += line.take(cut)
                        line = line.drop(cut)
                    }
                }
                out + line
            }

        fun money(amount: java.math.BigDecimal) = formatMoney(invoice.currency, amount)

        fun build(): List<List<Op>> {
            var titleSize = 24f
            val title = "Invoice: ${invoice.number}"
            while (titleSize > 12f && measure.width(title, false, titleSize) > 350f) titleSize -= 1f
            text(title, RIGHT, 50f, titleSize, right = true)
            text("Issued on: ${invoice.issued}", RIGHT, 69.5f, 9.4f, color = GRAY, right = true)
            text("Due by: ${invoice.due}", RIGHT, 86f, 9.4f, color = GRAY, right = true)
            val nameWidth = RIGHT - LEFT - measure.width(title, false, titleSize) - 20f
            wrap(invoice.from.name, nameWidth, size = 15.5f)
                .forEachIndexed { i, line -> text(line, LEFT, 64f + i * 19f, 15.5f) }

            var y = maxOf(party("From", invoice.from, LEFT), party("To", invoice.to, HALF))
            val taxIds = listOf(invoice.from.taxNumber to LEFT, invoice.to.taxNumber to HALF)
                .filter { it.first.isNotBlank() }
            if (taxIds.isNotEmpty()) {
                for ((number, x) in taxIds) {
                    text("Tax registration number", x, y + 47.5f, 11.8f, bold = true)
                    text(number.trim(), x, y + 70.5f)
                }
                y += 70.5f
            }
            y = tableHeader(y + 35f)

            for (line in invoice.lines) {
                val description = wrap(line.description, QTY - 55f - LEFT, bold = true)
                val height = 42.5f + (description.size - 1) * LINE
                if (y + height > BOTTOM) y = newPage(withTable = true)
                description.forEachIndexed { i, part ->
                    text(part, LEFT + CELL, y + 25f + i * LINE, bold = true)
                }
                text(line.quantity, QTY, y + 25f, right = true)
                text(money(line.unitPrice), UNIT, y + 25f, right = true)
                if (line.taxPercent.signum() != 0) {
                    text(line.taxPercent.stripTrailingZeros().toPlainString() + "%", TAX, y + 25f, right = true)
                }
                text(money(line.net), RIGHT - CELL, y + 25f, right = true)
                y += height
                page += Op.Box(LEFT, y - 0.4f, RIGHT, y + 0.4f, FILL)
            }

            if (y + 110f > BOTTOM) y = newPage(withTable = false)
            y = summary(y + 12.5f)
            terms(y)

            pages.forEachIndexed { index, ops ->
                ops += Op.Text("${index + 1} / ${pages.size}", RIGHT, 815f, 9.4f, false, INK, true)
            }
            return pages
        }

        /** Returns the baseline of the last line printed. */
        fun party(label: String, party: Party, x: Float): Float {
            val width = 245f
            var y = 126f
            text(label, x, y, bold = true)
            val lines = wrap(party.name, width) + wrap(party.address, width).filter { it.isNotBlank() }
            for (line in lines) {
                y += LINE
                text(line, x, y)
            }
            if (party.email.isNotBlank()) {
                y += 3.1f
                for (line in wrap(party.email, width)) {
                    y += LINE
                    text(line, x, y)
                }
            }
            return y
        }

        fun tableHeader(top: Float): Float {
            page += Op.Box(LEFT, top, RIGHT, top + 36.8f, FILL, topRadius = 3f)
            val y = top + 21.3f
            text("Product", LEFT + CELL, y, 9.3f, true, GRAY)
            text("Quantity", QTY, y, 9.3f, true, GRAY, true)
            text("Unit Price", UNIT, y, 9.3f, true, GRAY, true)
            text("Tax", TAX, y, 9.3f, true, GRAY, true)
            text("Total", RIGHT - CELL, y, 9.3f, true, GRAY, true)
            return top + 36.8f
        }

        fun newPage(withTable: Boolean): Float {
            pages += mutableListOf<Op>()
            return if (withTable) tableHeader(40f) else 28f
        }

        fun summary(top: Float): Float {
            page += Op.Box(SUMMARY, top, RIGHT, top + 34.4f, FILL, topRadius = 3f, bottomRadius = 3f)
            // Bar chart icon
            val x = SUMMARY + 6f
            val y = top + 7f
            page += Op.Box(x, y, x + 1.5f, y + 18.4f, GRAY)
            page += Op.Box(x, y + 16.9f, x + 24.5f, y + 18.4f, GRAY)
            listOf(9.7f, 3.2f, 7.4f, 1.6f).forEachIndexed { i, offset ->
                val left = x + 5.2f + i * 4.4f
                page += Op.Box(left, y + offset, left + 2.7f, y + 14.8f, GRAY)
            }
            text("Invoice Summary", RIGHT - 6f, top + 23.4f, 11.8f, true, GRAY, true)
            var row = top + 49.8f
            for ((label, amount) in listOf(
                "Subtotal" to invoice.subtotal, "Tax" to invoice.tax, "Total" to invoice.total,
            )) {
                text(label, SUMMARY, row)
                text(money(amount), RIGHT, row, right = true)
                row += 19f
            }
            return row - 19f
        }

        /** Terms sit at the foot of the page, like on the original invoices. */
        fun terms(contentEnd: Float) {
            if (invoice.terms.isBlank()) return
            var lines = wrap(invoice.terms, RIGHT - LEFT)
            var free = contentEnd + 24f
            while (lines.isNotEmpty()) {
                val room = ((BOTTOM + 4f - free) / LINE).toInt()
                if (room < minOf(lines.size, 3) + 1) {
                    newPage(withTable = false)
                    free = 40f
                    continue
                }
                val here = lines.take(room - 1)
                lines = lines.drop(here.size)
                val heading = if (lines.isEmpty()) BOTTOM + 4f - here.size * LINE else free
                text("Terms", LEFT, heading, bold = true, color = GRAY)
                here.forEachIndexed { i, line -> text(line, LEFT, heading + (i + 1) * LINE) }
                if (lines.isNotEmpty()) {
                    newPage(withTable = false)
                    free = 40f
                }
            }
        }
    }
}
