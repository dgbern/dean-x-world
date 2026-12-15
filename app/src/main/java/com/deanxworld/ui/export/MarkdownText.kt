package com.deanxworld.ui.export

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deanxworld.domain.text.Markdown

/** Phase 5.3: draws a deliverable's Markdown on screen (same parser as the PDF). */
@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier, base: TextStyle = MaterialTheme.typography.bodyMedium) {
    val blocks = remember(markdown) { Markdown.parse(markdown) }
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (b in blocks) when (b) {
            is Markdown.Block.Heading -> Text(
                inline(b.text, codeBg),
                style = when (b.level) {
                    1 -> MaterialTheme.typography.titleLarge
                    2 -> MaterialTheme.typography.titleMedium
                    else -> MaterialTheme.typography.titleSmall
                },
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = if (b.level <= 2) 6.dp else 2.dp),
            )
            is Markdown.Block.Paragraph -> Text(inline(b.text, codeBg), style = base)
            is Markdown.Block.Item -> Row(Modifier.padding(start = (12 * b.depth).dp)) {
                Text(b.marker, style = base, fontWeight = if (b.ordered) FontWeight.SemiBold else null, modifier = Modifier.width(if (b.ordered) 24.dp else 16.dp))
                Text(inline(b.text, codeBg), style = base)
            }
            is Markdown.Block.Code -> Box(
                Modifier.fillMaxWidth().background(codeBg, RoundedCornerShape(6.dp)).horizontalScroll(rememberScrollState()).padding(10.dp),
            ) {
                Text(b.lines.joinToString("\n"), style = base.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp))
            }
            is Markdown.Block.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(Color(0xFFB08A2E)))
                Text(inline(b.text, codeBg), style = base, color = soft, fontStyle = FontStyle.Italic, modifier = Modifier.padding(start = 8.dp))
            }
            Markdown.Block.Rule -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
        }
    }
}

private fun inline(text: String, codeBg: Color): AnnotatedString = buildAnnotatedString {
    for (s in Markdown.spans(text)) {
        withStyle(
            SpanStyle(
                fontWeight = if (s.bold) FontWeight.Bold else null,
                fontStyle = if (s.italic) FontStyle.Italic else null,
                fontFamily = if (s.code) FontFamily.Monospace else null,
                background = if (s.code) codeBg else Color.Unspecified,
            ),
        ) { append(s.text) }
    }
}
