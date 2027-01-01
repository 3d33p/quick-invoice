package app.quickinvoice

import app.quickinvoice.core.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LogicTest {
    private val base = AppState(
        senders = listOf(Party("me", "Jane Doe", "1 Main St\nTown", "jane@example.com", "TAX123")),
        clients = listOf(Party("c", "Client GmbH", "2 High St\nBerlin", "hi@example.com")),
    ).let {
        it.copy(
            basic = it.basic.copy(number = "0030", items = listOf(LineItem("Programming in {month}", "1", "1000"))),
            tax = it.tax.copy(items = listOf(LineItem("Software Development Services", "1", "1,000"))),
        )
    }

    private fun day(text: String) = LocalDate.parse(text)

    @Test fun numbersKeepPadding() {
        assertEquals("0031", incrementNumber("0030"))
        assertEquals("10000", incrementNumber("9999"))
        assertEquals("INV-10/A", incrementNumber("INV-9/A"))
    }

    @Test fun basicDefaults() {
        val invoice = base.resolve(Mode.BASIC, day("2026-11-30"))
        assertEquals(day("2026-11-30"), invoice.due)
        assertEquals("Programming in November 2026", invoice.lines[0].description)
        assertEquals("$ 1,000.00", formatMoney(invoice.currency, invoice.total))
        assertEquals("0031", base.advance(Mode.BASIC, invoice).basic.number)
    }

    @Test fun earlyDaysBillPreviousMonth() {
        val invoice = base.resolve(Mode.BASIC, day("2027-01-02"))
        assertEquals("Programming in December 2026", invoice.lines[0].description)
        assertEquals(day("2027-01-31"), invoice.due)
        assertEquals("2027-01", base.resolve(Mode.BASIC, day("2027-01-08")).month.toString())
    }

    @Test fun taxFollowsPaymentAndAdvances() {
        var state = base.copy(tax = base.tax.withPaymentDate(day("2025-01-31")))
        val seen = List(4) {
            val invoice = state.resolve(Mode.TAX, day("2026-12-26"))
            state = state.advance(Mode.TAX, invoice, "saved as ${invoice.number}")
            invoice
        }
        assertEquals(listOf("TD-2025-01-28", "TD-2025-02-25", "TD-2025-03-28", "TD-2025-04-27"), seen.map { it.number })
        assertEquals(day("2025-03-31"), seen[2].due)
        assertTrue("Service Period: 1 March 2025 – 31 March 2025" in seen[2].terms)
        assertEquals(4, state.batch.size)
    }

    @Test fun movingTaxDateTeachesTheGap() {
        val draft = base.tax.withPaymentDate(day("2025-04-02")).withTaxIssueDate(day("2025-03-28"), day("2025-04-02"))
        val state = base.copy(tax = draft)
        val invoice = state.resolve(Mode.TAX, day("2026-01-01"))
        assertEquals(day("2025-03-28"), invoice.issued)
        assertEquals(day("2025-04-27"), state.advance(Mode.TAX, invoice).resolve(Mode.TAX, day("2026-01-01")).issued)
    }

    @Test fun sameDateGetsASuffix() {
        val dated = base.copy(tax = base.tax.withPaymentDate(day("2025-03-31")))
        val next = dated.advance(Mode.TAX, dated.resolve(Mode.TAX, day("2025-04-01")))
        val again = next.copy(tax = next.tax.withPaymentDate(day("2025-03-31")))
        assertEquals("TD-2025-03-28-2", again.resolve(Mode.TAX, day("2025-04-01")).number)
    }

    @Test fun editedTextStillFollowsTheMonth() {
        val month = java.time.YearMonth.of(2026, 11)
        assertEquals("Design in {month}", collapseTokens("Design in November 2026", month))
        assertEquals("A {period}", collapseTokens(expandTokens("A {period}", month), month))
    }

    @Test fun normalFilesAreNamedAfterSenderAndMonth() {
        val invoice = base.resolve(Mode.BASIC, day("2027-01-02"))
        assertEquals("Jane_Doe_2026_December", invoice.defaultName)
        assertEquals("Invoice_2026_December", invoice.copy(from = Party(name = "../")).defaultName)
    }

    @Test fun taxFilesAreNamedAfterTheNumber() {
        assertEquals("Invoice - TD-2025-03-28", base.resolve(Mode.TAX, day("2025-03-31")).defaultName)
    }

    @Test fun reminderIsTwoDaysBeforeTheMonthEnds() {
        fun next(now: String, time: String = "10:00") =
            nextReminder(java.time.LocalDateTime.parse(now), java.time.LocalTime.parse(time)).toString()
        assertEquals("2027-01-29T10:00", next("2027-01-01T00:53"))
        assertEquals("2027-01-29T10:00", next("2027-01-29T09:59"))
        assertEquals("2027-02-26T10:00", next("2027-01-29T10:00"))
        assertEquals("2027-01-29T21:30", next("2027-01-29T10:00", "21:30"))
        assertEquals("2028-02-27T10:00", next("2028-02-01T08:00"))
        assertEquals("2027-01-29T10:00", next("2026-12-31T12:00"))
    }

    @Test fun anyNameBecomesASafeFileName() {
        assertEquals("Invoice - 25-26-007.pdf", pdfFileName("Invoice - 25-26/007"))
        assertEquals("March (2).pdf", pdfFileName(" March.PDF ", 2))
        assertEquals("Invoice.pdf", pdfFileName(" .. "))
        assertEquals("a-b.c.pdf", pdfFileName("a\nb.c"))
        assertEquals(84, pdfFileName("x".repeat(300)).length)
    }

    @Test fun eachTemplateRemembersItsSender() {
        val studio = Party("studio", "Doe Studio")
        val state = base.copy(senders = base.senders + studio, tax = base.tax.copy(senderId = "studio"))
        assertEquals("Jane Doe", state.resolve(Mode.BASIC, day("2025-04-01")).from.name)
        val invoice = state.resolve(Mode.TAX, day("2025-04-01"))
        assertEquals("Doe Studio", invoice.from.name)
        assertEquals("studio", state.advance(Mode.TAX, invoice, "a").tax.senderId)
        assertEquals("Jane Doe", state.copy(senders = base.senders).resolve(Mode.TAX, day("2025-04-01")).from.name)
    }

    @Test fun oldSingleSenderIsKept() {
        val old = AppState(sender = Party("me", "Jane Doe"))
        assertEquals(listOf(Party("me", "Jane Doe")), old.migrated().senders)
        assertEquals(old.migrated(), old.migrated().migrated())
        assertEquals(0, AppState(sender = Party("me")).migrated().senders.size)
    }

    @Test fun sameNamesAreToldApart() {
        val all = listOf(
            Party("a", "Jane Doe", "1 Main St\nTown", "jane@example.com"),
            Party("b", "Jane Doe", "2 Side St\nTown", "jane@example.com"),
            Party("c", "Doe Studio"),
        )
        assertEquals(listOf("Jane Doe (1 Main St, Town)", "Jane Doe (2 Side St, Town)", "Doe Studio"), all.map { it.label(all) })
    }

    @Test fun onlyTaxInvoicesJoinTheBatch() {
        val today = day("2025-04-01")
        assertEquals(0, base.advance(Mode.BASIC, base.resolve(Mode.BASIC, today), "a").batch.size)
        assertEquals(listOf("a"), base.advance(Mode.TAX, base.resolve(Mode.TAX, today), "a").batch)
    }

    @Test fun longInvoicesPaginate() {
        val many = base.copy(basic = base.basic.copy(items = List(40) { LineItem("Work item number $it", "2", "10.5", "19") }, terms = "Pay soon"))
        val invoice = many.resolve(Mode.BASIC, day("2026-11-30"))
        val pages = InvoiceLayout.build(invoice) { text, _, size -> text.length * size * 0.5f }
        assertTrue(pages.size > 1)
        assertTrue(pages.flatten().filterIsInstance<Op.Text>().all { it.y < InvoiceLayout.PAGE_HEIGHT })
        assertEquals("159.60", invoice.tax.toPlainString())
    }
}
