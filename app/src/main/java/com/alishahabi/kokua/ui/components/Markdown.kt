package com.alishahabi.kokua.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alishahabi.kokua.ui.isRtlText
import com.alishahabi.kokua.ui.theme.KokuaColors
import com.alishahabi.kokua.ui.theme.KokuaPalette

private sealed interface MdBlock {
    val plainText: String

    data class Paragraph(val text: String) : MdBlock { override val plainText: String get() = text }
    data class Heading(val level: Int, val text: String) : MdBlock { override val plainText: String get() = text }
    data class ListItem(val ordered: Boolean, val marker: String, val text: String, val depth: Int) : MdBlock {
        override val plainText: String get() = text
    }
    data class Code(val text: String) : MdBlock { override val plainText: String get() = text }
    data class Quote(val text: String) : MdBlock { override val plainText: String get() = text }
    data object Divider : MdBlock { override val plainText: String get() = "" }
}

private fun parseBlocks(raw: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val lines = raw.replace("\r\n", "\n").split('\n')
    var i = 0
    val paragraph = StringBuilder()
    fun flushParagraph() {
        if (paragraph.isNotBlank()) blocks.add(MdBlock.Paragraph(paragraph.toString().trim()))
        paragraph.clear()
    }
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            flushParagraph()
            val code = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                if (code.isNotEmpty()) code.append('\n')
                code.append(lines[i])
                i++
            }
            blocks.add(MdBlock.Code(code.toString()))
            i++
            continue
        }
        when {
            trimmed.isEmpty() -> flushParagraph()
            Regex("^#{1,4}\\s+.*").matches(trimmed) -> {
                flushParagraph()
                val level = trimmed.takeWhile { it == '#' }.length
                blocks.add(MdBlock.Heading(level, trimmed.drop(level).trim()))
            }
            Regex("^([-*_])\\1{2,}$").matches(trimmed) -> {
                flushParagraph()
                blocks.add(MdBlock.Divider)
            }
            trimmed.startsWith("> ") || trimmed == ">" -> {
                flushParagraph()
                val quote = StringBuilder(trimmed.removePrefix(">").trim())
                while (i + 1 < lines.size && lines[i + 1].trim().startsWith(">")) {
                    i++
                    quote.append(' ').append(lines[i].trim().removePrefix(">").trim())
                }
                blocks.add(MdBlock.Quote(quote.toString()))
            }
            else -> {
                val bullet = Regex("^(\\s*)([-*•+])\\s+(.*)$").matchEntire(line)
                val numbered = Regex("^(\\s*)(\\d{1,2})[.)]\\s+(.*)$").matchEntire(line)
                when {
                    bullet != null -> {
                        flushParagraph()
                        val depth = bullet.groupValues[1].length / 2
                        blocks.add(MdBlock.ListItem(false, "•", bullet.groupValues[3], depth))
                    }
                    numbered != null -> {
                        flushParagraph()
                        val depth = numbered.groupValues[1].length / 2
                        blocks.add(MdBlock.ListItem(true, numbered.groupValues[2] + ".", numbered.groupValues[3], depth))
                    }
                    else -> {
                        if (paragraph.isNotEmpty()) paragraph.append(' ')
                        paragraph.append(trimmed)
                    }
                }
            }
        }
        i++
    }
    flushParagraph()
    return blocks
}

@Composable
private fun Directed(rtl: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        content = content,
    )
}

@Composable
fun KokuaMarkdown(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = KokuaColors.current.text,
    secondaryColor: Color = KokuaColors.current.textSecondary,
    baseSize: Int = 16,
) {
    val palette = KokuaColors.current
    val blocks = remember(text) { parseBlocks(text) }
    // Block direction is detected from each block's own first strong character. The overall
    // direction only decides which edge shorter blocks hug inside the bubble.
    val overallRtl = remember(text) { isRtlText(text) }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = if (overallRtl) Alignment.End else Alignment.Start,
    ) {
        blocks.forEach { block ->
            // Each block gets its own base direction from its first strong character, so a Persian
            // paragraph inside an English answer (and vice versa) is shaped and aligned correctly.
            val rtl = remember(block) { isRtlText(block.plainText) }
            val bodyStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = baseSize.sp, lineHeight = (baseSize + 9).sp)
            when (block) {
                is MdBlock.Paragraph -> Directed(rtl) {
                    Text(
                        text = inlineMarkdown(block.text, palette, color),
                        style = bodyStyle,
                        color = color,
                        textAlign = TextAlign.Start,
                    )
                }
                is MdBlock.Heading -> Directed(rtl) {
                    Text(
                        text = inlineMarkdown(block.text, palette, color),
                        style = when (block.level) {
                            1 -> MaterialTheme.typography.headlineSmall
                            2 -> MaterialTheme.typography.titleLarge
                            else -> MaterialTheme.typography.titleMedium
                        },
                        color = color,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                is MdBlock.ListItem -> Directed(rtl) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.depth * 14).dp),
                    ) {
                        Text(
                            text = block.marker,
                            style = bodyStyle,
                            color = secondaryColor,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.width(if (block.ordered) 26.dp else 18.dp),
                        )
                        Text(
                            text = inlineMarkdown(block.text, palette, color),
                            style = bodyStyle,
                            color = color,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is MdBlock.Code -> CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.codeBg)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = block.text,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                            ),
                            color = palette.text,
                        )
                    }
                }
                is MdBlock.Quote -> Directed(rtl) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(22.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(palette.blue.copy(alpha = 0.5f))
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = inlineMarkdown(block.text, palette, secondaryColor),
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = baseSize.sp, lineHeight = (baseSize + 8).sp),
                            color = secondaryColor,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                MdBlock.Divider -> Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .height(1.dp)
                        .background(palette.divider)
                )
            }
        }
    }
}

fun inlineMarkdown(text: String, palette: KokuaPalette, baseColor: Color = palette.text): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        val rest = text.substring(i)
        when {
            rest.startsWith("**") || rest.startsWith("__") -> {
                val marker = rest.take(2)
                val end = text.indexOf(marker, i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = baseColor)) {
                        append(inlineMarkdown(text.substring(i + 2, end), palette, baseColor))
                    }
                    i = end + 2
                } else {
                    append(text[i]); i++
                }
            }
            rest.startsWith("`") -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            background = palette.codeBg,
                            color = baseColor,
                        )
                    ) { append(text.substring(i + 1, end)) }
                    i = end + 1
                } else {
                    append(text[i]); i++
                }
            }
            rest.startsWith("~~") -> {
                val end = text.indexOf("~~", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = palette.textSecondary)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(text[i]); i++
                }
            }
            rest.startsWith("[") -> {
                val close = text.indexOf(']', i + 1)
                if (close > i + 1 && close + 1 < text.length && text[close + 1] == '(') {
                    val end = text.indexOf(')', close + 2)
                    if (end > close + 2) {
                        val label = text.substring(i + 1, close)
                        val url = text.substring(close + 2, end).trim()
                        val link = LinkAnnotation.Url(
                            url = url,
                            styles = TextLinkStyles(
                                style = SpanStyle(color = palette.blue, textDecoration = TextDecoration.Underline)
                            ),
                        )
                        withLink(link) { append(label) }
                        i = end + 1
                    } else {
                        append(text[i]); i++
                    }
                } else {
                    append(text[i]); i++
                }
            }
            rest.startsWith("http://") || rest.startsWith("https://") -> {
                val end = rest.indexOfFirst { it.isWhitespace() || it == ')' || it == ']' || it == ',' || it == '،' || it == '؛' }
                val url = if (end == -1) rest else rest.substring(0, end)
                val link = LinkAnnotation.Url(
                    url = url,
                    styles = TextLinkStyles(style = SpanStyle(color = palette.blue, textDecoration = TextDecoration.Underline)),
                )
                withLink(link) { append(url) }
                i += url.length
            }
            (rest.startsWith("*") && !rest.startsWith("**")) ||
                (rest.startsWith("_") && !rest.startsWith("__") && (i == 0 || !text[i - 1].isLetterOrDigit())) -> {
                val marker = text[i]
                val end = text.indexOf(marker, i + 1)
                if (end > i + 1 && (end + 1 >= text.length || !text[end + 1].isLetterOrDigit() || marker == '*')) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(inlineMarkdown(text.substring(i + 1, end), palette, baseColor))
                    }
                    i = end + 1
                } else {
                    append(text[i]); i++
                }
            }
            else -> {
                append(text[i]); i++
            }
        }
    }
}
