package app.quickinvoice

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.res.ResourcesCompat
import app.quickinvoice.core.Invoice
import app.quickinvoice.core.InvoiceLayout
import app.quickinvoice.core.Op
import java.io.File

/** Prints an [Invoice] to a PDF with real, selectable text. */
class PdfWriter(context: Context) {
    private val regular: Typeface = requireNotNull(ResourcesCompat.getFont(context, R.font.lato_regular))
    private val bold: Typeface = requireNotNull(ResourcesCompat.getFont(context, R.font.lato_bold))

    fun write(invoice: Invoice, target: File) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
        // Joined letters like "fi" look nice but come out wrong when copied or searched.
        textPaint.fontFeatureSettings = "'liga' 0"
        fun Paint.style(isBold: Boolean, size: Float) = apply {
            typeface = if (isBold) bold else regular
            textSize = size
        }

        val pages = InvoiceLayout.build(invoice) { text, isBold, size ->
            textPaint.style(isBold, size).measureText(text)
        }
        val document = PdfDocument()
        try {
            pages.forEachIndexed { index, ops ->
                val info = PdfDocument.PageInfo
                    .Builder(InvoiceLayout.PAGE_WIDTH, InvoiceLayout.PAGE_HEIGHT, index + 1).create()
                val page = document.startPage(info)
                for (op in ops) when (op) {
                    is Op.Text -> {
                        textPaint.style(op.bold, op.size).color = op.color
                        textPaint.textAlign = if (op.alignRight) Paint.Align.RIGHT else Paint.Align.LEFT
                        page.canvas.drawText(op.text, op.x, op.y, textPaint)
                    }
                    is Op.Box -> page.canvas.drawBox(op)
                }
                document.finishPage(page)
            }
            target.parentFile?.mkdirs()
            // Write beside the target first, so a failure never leaves half a PDF behind.
            val part = File(target.path + ".part")
            part.outputStream().use(document::writeTo)
            check(part.renameTo(target)) { "Could not save ${target.name}" }
        } finally {
            document.close()
        }
    }

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun Canvas.drawBox(box: Op.Box) {
        boxPaint.color = box.color
        val top = box.topRadius
        val bottom = box.bottomRadius
        val rect = RectF(box.left, box.top, box.right, box.bottom)
        if (top == 0f && bottom == 0f) return drawRect(rect, boxPaint)
        val radii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
        drawPath(Path().apply { addRoundRect(rect, radii, Path.Direction.CW) }, boxPaint)
    }
}
