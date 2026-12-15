package com.deanxworld.ui.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import com.deanxworld.domain.text.Markdown
import java.io.OutputStream

/**
 * Phase 5.3: a zero-dependency PDF writer for the Prophet's deliverables, on Android's own
 * [PdfDocument]. A4 pages, 54 pt margins, wrapped text, page breaks between lines (never inside
 * one), code blocks in monospace on a light panel, page numbers and a footer on every page.
 */
object MarkdownPdf {
    private const val W = 595
    private const val H = 842
    private const val M = 54f
    private const val FOOTER = 30f

    data class Doc(val title: String, val markdown: String, val footer: String)

    /** Writes the PDF and returns its page count. */
    fun write(doc: Doc, out: OutputStream): Int {
        val pages = layout(doc, null)
        val pdf = PdfDocument()
        try {
            layout(doc, Target(pdf, pages))
            pdf.writeTo(out)
        } finally {
            pdf.close()
        }
        return pages
    }

    /** The page count alone (used for "Page n of N" and tests). */
    fun pageCount(doc: Doc): Int = layout(doc, null)

    private class Target(val pdf: PdfDocument, val total: Int)

    private fun paint(size: Float, bold: Boolean = false, mono: Boolean = false, color: Int = INK) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = when {
            mono -> Typeface.MONOSPACE
            bold -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            else -> Typeface.SANS_SERIF
        }
    }

    private const val INK = 0xFF1C1C1E.toInt()
    private const val SOFT = 0xFF6B6B70.toInt()
    private const val PANEL = 0xFFF2F2F4.toInt()
    private const val ACCENT = 0xFFB08A2E.toInt()

    private fun styled(text: String): CharSequence {
        val b = SpannableStringBuilder()
        for (s in Markdown.spans(text)) {
            val start = b.length
            b.append(s.text)
            val end = b.length
            if (start == end) continue
            val style = when { s.bold && s.italic -> Typeface.BOLD_ITALIC; s.bold -> Typeface.BOLD; s.italic -> Typeface.ITALIC; else -> null }
            style?.let { b.setSpan(StyleSpan(it), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            if (s.code) {
                b.setSpan(TypefaceSpan("monospace"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                b.setSpan(BackgroundColorSpan(PANEL), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return b
    }

    private fun static(text: CharSequence, p: TextPaint, width: Int, spacing: Float = 1.25f) =
        StaticLayout.Builder.obtain(text, 0, text.length, p, width.coerceAtLeast(40))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, spacing).setIncludePad(false).build()

    /** Lays the document out; draws when [target] is given. Returns the number of pages. */
    private fun layout(doc: Doc, target: Target?): Int {
        val content = (W - 2 * M).toInt()
        val bottom = H - M - FOOTER
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var y = 0f

        fun finish() {
            val c = canvas
            if (c != null && target != null) {
                val f = paint(8f, color = SOFT)
                c.drawLine(M, H - M - 12f, W - M, H - M - 12f, Paint().apply { color = 0xFFDDDDE0.toInt(); strokeWidth = 0.6f })
                val left = (doc.title.take(70) + "  ·  " + doc.footer).take(110)
                c.drawText(left, M, H - M + 2f, f)
                val n = "Page $pageNo of ${target.total}"
                c.drawText(n, W - M - f.measureText(n), H - M + 2f, f)
                target.pdf.finishPage(page)
            }
            page = null; canvas = null
        }
        fun newPage() {
            finish()
            pageNo++
            if (target != null) {
                page = target.pdf.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
                canvas = page!!.canvas.also { it.drawColor(Color.WHITE) }
            }
            y = M
        }
        /** Draws [l] at [x], breaking to a new page between lines; [panel] paints a background behind each line. */
        fun flow(l: StaticLayout, x: Float, panel: Int? = null, panelPad: Float = 0f) {
            for (line in 0 until l.lineCount) {
                val top = l.getLineTop(line).toFloat()
                val h = l.getLineBottom(line) - top
                if (y + h > bottom) newPage()
                canvas?.let { c ->
                    panel?.let { c.drawRect(x - panelPad, y, x + l.width + panelPad, y + h, Paint().apply { color = it }) }
                    c.save()
                    c.clipRect(x - 1, y, x + l.width + 1, y + h)
                    c.translate(x, y - top)
                    l.draw(c)
                    c.restore()
                }
                y += h
            }
        }
        fun gap(v: Float) { y += v; if (y > bottom) newPage() }
        fun room(v: Float) { if (y + v > bottom) newPage() }

        newPage()
        // Title block.
        flow(static(doc.title, paint(20f, bold = true), content), M)
        gap(4f)
        canvas?.drawRect(M, y, M + 40f, y + 2f, Paint().apply { color = ACCENT })
        gap(14f)

        val blocks = Markdown.parse(doc.markdown).let { b ->
            // The title is already drawn: skip a leading '# ' heading with the same text.
            if ((b.firstOrNull() as? Markdown.Block.Heading)?.let { it.level == 1 && it.text.trim().equals(doc.title.trim(), true) } == true) b.drop(1) else b
        }
        for (b in blocks) when (b) {
            is Markdown.Block.Heading -> {
                val size = when (b.level) { 1 -> 17f; 2 -> 14.5f; else -> 12.5f }
                gap(if (b.level <= 2) 10f else 6f)
                room(size * 3.2f) // keep a heading with the first lines under it
                flow(static(styled(b.text), paint(size, bold = true), content), M)
                gap(4f)
            }
            is Markdown.Block.Paragraph -> { flow(static(styled(b.text), paint(10.5f), content), M); gap(7f) }
            is Markdown.Block.Item -> {
                val indent = 14f + 16f * b.depth
                val p = paint(10.5f)
                val markerW = if (b.ordered) 18f else 12f
                val l = static(styled(b.text), p, (content - indent - markerW).toInt())
                room(l.getLineBottom(0).toFloat())
                canvas?.drawText(b.marker, M + indent - 2f, y - l.getLineTop(0) + l.getLineBaseline(0), paint(10.5f, bold = b.ordered))
                flow(l, M + indent + markerW)
                gap(3f)
            }
            is Markdown.Block.Code -> {
                gap(2f)
                val text = b.lines.joinToString("\n").ifEmpty { " " }
                val l = static(text, paint(8.5f, mono = true), content - 16, 1.2f)
                fun strip() { canvas?.drawRect(M, y, W - M, y + 5f, Paint().apply { color = PANEL }); y += 5f }
                room(l.getLineBottom(0) + 5f)
                strip()
                flow(l, M + 8f, panel = PANEL, panelPad = 8f)
                if (y + 5f > bottom) newPage()
                strip()
                gap(9f)
            }
            is Markdown.Block.Quote -> {
                val startY = y
                val startPage = pageNo
                flow(static(styled(b.text), paint(10f, color = SOFT).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC) }, content - 14), M + 12f)
                if (startPage == pageNo) canvas?.drawRect(M, startY, M + 2.5f, y, Paint().apply { color = ACCENT })
                gap(7f)
            }
            Markdown.Block.Rule -> {
                gap(4f)
                canvas?.drawLine(M, y, W - M, y, Paint().apply { color = 0xFFDDDDE0.toInt(); strokeWidth = 0.8f })
                gap(8f)
            }
        }
        finish()
        return pageNo
    }

    /** A file name from a title: letters, digits and dashes. */
    fun fileName(title: String): String =
        title.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(60).ifEmpty { "prophet-work" } + ".pdf"
}
