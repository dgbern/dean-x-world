package com.deanxworld.domain.text

/**
 * Phase 5.3: the small slice of Markdown the Prophet's deliverables use, parsed once and drawn
 * twice (Compose on screen, PdfDocument for export). Pure Kotlin, so it is unit-tested on the JVM.
 */
object Markdown {
    sealed interface Block {
        data class Heading(val level: Int, val text: String) : Block
        data class Paragraph(val text: String) : Block
        /** [depth] 0 for a top-level item; [marker] is "•" or "3." or "☐"/"☑". */
        data class Item(val marker: String, val text: String, val depth: Int, val ordered: Boolean) : Block
        data class Code(val language: String, val lines: List<String>) : Block
        data class Quote(val text: String) : Block
        data object Rule : Block
    }

    /** One run of inline text. */
    data class Span(val text: String, val bold: Boolean = false, val italic: Boolean = false, val code: Boolean = false)

    private val HEADING = Regex("^(#{1,6})\\s+(.*?)\\s*#*\\s*$")
    private val BULLET = Regex("^(\\s*)[-*+]\\s+(?:\\[([ xX])]\\s+)?(.*)$")
    private val NUMBER = Regex("^(\\s*)(\\d{1,3})[.)]\\s+(.*)$")
    private val FENCE = Regex("^\\s*(```|~~~)\\s*([\\w+#.-]*)\\s*$")
    private val RULE = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")

    fun parse(source: String): List<Block> {
        val out = ArrayList<Block>()
        val para = StringBuilder()
        fun flush() {
            if (para.isNotBlank()) out += Block.Paragraph(para.toString().trim())
            para.clear()
        }
        val lines = source.replace("\r\n", "\n").replace('\t', ' ').split('\n')
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val fence = FENCE.matchEntire(line)
            when {
                fence != null -> {
                    flush()
                    val code = ArrayList<String>()
                    i++
                    while (i < lines.size && !lines[i].trimStart().startsWith(fence.groupValues[1])) { code += lines[i]; i++ }
                    out += Block.Code(fence.groupValues[2], code.dropLastWhile { it.isBlank() })
                }
                line.isBlank() -> flush()
                RULE.matches(line) -> { flush(); out += Block.Rule }
                HEADING.matchEntire(line) != null -> {
                    flush()
                    val m = HEADING.matchEntire(line)!!
                    out += Block.Heading(m.groupValues[1].length, m.groupValues[2])
                }
                BULLET.matchEntire(line) != null -> {
                    flush()
                    val m = BULLET.matchEntire(line)!!
                    val box = m.groupValues[2]
                    val marker = when { box.isEmpty() -> "•"; box == " " -> "☐"; else -> "☑" }
                    out += Block.Item(marker, m.groupValues[3].trim(), m.groupValues[1].length / 2, ordered = false)
                }
                NUMBER.matchEntire(line) != null -> {
                    flush()
                    val m = NUMBER.matchEntire(line)!!
                    out += Block.Item("${m.groupValues[2]}.", m.groupValues[3].trim(), m.groupValues[1].length / 2, ordered = true)
                }
                line.trimStart().startsWith(">") -> {
                    flush()
                    val q = StringBuilder(line.trimStart().removePrefix(">").trim())
                    while (i + 1 < lines.size && lines[i + 1].trimStart().startsWith(">")) {
                        i++; q.append(' ').append(lines[i].trimStart().removePrefix(">").trim())
                    }
                    out += Block.Quote(q.toString().trim())
                }
                // A list item's wrapped continuation line joins the item.
                line.startsWith("  ") && para.isEmpty() && out.lastOrNull() is Block.Item -> {
                    val last = out.removeAt(out.size - 1) as Block.Item
                    out += last.copy(text = last.text + " " + line.trim())
                }
                // Two trailing spaces keep a hard line break (verse).
                else -> {
                    if (para.isNotEmpty()) para.append(if (lines[i - 1].endsWith("  ")) '\n' else ' ')
                    para.append(line.trim())
                }
            }
            i++
        }
        flush()
        return out
    }

    /** `**bold**`, `__bold__`, `*italic*`, `_italic_` and `` `code` ``; links keep their text. */
    fun spans(text: String): List<Span> {
        val s = text.replace(Regex("!?\\[([^\\]]+)]\\(([^)]+)\\)"), "$1")
        val out = ArrayList<Span>()
        val buf = StringBuilder()
        var bold = false
        var italic = false
        fun emit() { if (buf.isNotEmpty()) { out += Span(buf.toString(), bold, italic); buf.clear() } }
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\\' && i + 1 < s.length -> { buf.append(s[i + 1]); i += 2; continue }
                c == '`' -> {
                    val end = s.indexOf('`', i + 1)
                    if (end > i) { emit(); out += Span(s.substring(i + 1, end), bold, italic, code = true); i = end + 1; continue }
                }
                (c == '*' || c == '_') && i + 1 < s.length && s[i + 1] == c -> {
                    val close = s.indexOf("$c$c", i + 2)
                    if (bold || close > i) { emit(); bold = !bold; i += 2; continue }
                }
                (c == '*' || c == '_') && (italic || (i + 1 < s.length && !s[i + 1].isWhitespace() && s.indexOf(c, i + 1) > i)) &&
                    !(c == '_' && i > 0 && s[i - 1].isLetterOrDigit()) -> { emit(); italic = !italic; i++; continue }
            }
            buf.append(c)
            i++
        }
        emit()
        return out
    }

    /** Plain text for the clipboard's fallback and tests: markers kept, emphasis stripped. */
    fun plain(text: String): String = spans(text).joinToString("") { it.text }
}
