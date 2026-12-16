package com.deanxworld.ui

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deanxworld.ui.export.MarkdownPdf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Phase 5.3: a long deliverable becomes a real multi-page PDF that Android itself can open. */
@RunWith(AndroidJUnit4::class)
class PdfExportTest {
    @Test fun longMarkdownPaginatesIntoAValidPdf() {
        val md = buildString {
            appendLine("# Solar Water Heaters for Homes")
            appendLine()
            for (s in 1..12) {
                appendLine("## Section $s")
                appendLine("A paragraph with **bold labels**, `inline code` and enough words to wrap across the page width several times over, so the layout has real work to do.")
                appendLine()
                for (i in 1..6) appendLine("$i. Step $i of section $s, which also runs long enough to wrap onto a second line in the PDF.")
                appendLine("- a bullet\n  - a nested bullet")
                appendLine("```kotlin\nfun section$s() = println(\"$s\")\n```")
                appendLine("> Prices and rules vary by city.")
                appendLine()
            }
        }
        val doc = MarkdownPdf.Doc("Solar Water Heaters for Homes", md, "Dean x World · Year 2083, Day 234")
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "pdf-test.pdf")
        val pages = file.outputStream().use { MarkdownPdf.write(doc, it) }
        assertTrue("several pages: $pages", pages >= 4)
        assertEquals("%PDF", file.readBytes().copyOfRange(0, 4).toString(Charsets.US_ASCII))
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
            assertEquals(pages, r.pageCount)
            r.openPage(0).use { p -> assertEquals(595, p.width); assertEquals(842, p.height) }
        }
        assertEquals("solar-water-heaters-for-homes.pdf", MarkdownPdf.fileName(doc.title))
        // Kept in the app cache so a person can look at it; the cache is the OS's to clear.
    }

    /** Phase 6B: an expanded frontier paper goes through the same Copy / Save PDF path. */
    @Test fun frontierPaperExportsAsPdf() {
        val pair = com.deanxworld.domain.catalog.FrontierCatalog.pairs.first()
        val node = com.deanxworld.domain.catalog.FrontierCatalog.node(com.deanxworld.domain.catalog.FrontierCatalog.id(pair.id, pair.mechanisms[0].key, 2))!!
        val md = com.deanxworld.domain.usecase.FrontierPaperUseCase.localPaper(node, null)
        val doc = MarkdownPdf.Doc(node.name, md, "Dean x World · Research Frontier")
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "frontier-paper.pdf")
        val pages = file.outputStream().use { MarkdownPdf.write(doc, it) }
        assertTrue(pages >= 1)
        assertEquals("%PDF", file.readBytes().copyOfRange(0, 4).toString(Charsets.US_ASCII))
    }

    /** Phase 8B: a creation's Story & Design Note (offline and Gemini-shaped) exports through the same PDF path. */
    @Test fun creationNoteExportsAsPdf() {
        val facts = com.deanxworld.domain.usecase.CreationNoteUseCase.Facts(
            "Lantern Bridge Garden", "Structure", listOf("Origin" to "Citizen-Conceived (AI Imagination)", "Designers" to "Mara Quill", "Design" to "Moonlit palette, 2×2 tiles"),
            "A garden of lanterns where neighbours meet at dusk", null,
        )
        for ((name, md) in listOf(
            "note-offline.pdf" to com.deanxworld.domain.usecase.CreationNoteUseCase.local(facts),
            "note-gemini.pdf" to "# Lantern Bridge Garden\n\n" + "The idea came at dusk. ".repeat(60) + "\n\n## Design notes\n\n- Moonlit palette\n- Lanterns that sway\n",
        )) {
            val doc = MarkdownPdf.Doc(facts.title, md, "Dean x World · Citizen-Conceived")
            val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, name)
            val pages = file.outputStream().use { MarkdownPdf.write(doc, it) }
            assertTrue(pages >= 1)
            assertEquals("%PDF", file.readBytes().copyOfRange(0, 4).toString(Charsets.US_ASCII))
        }
    }
}
