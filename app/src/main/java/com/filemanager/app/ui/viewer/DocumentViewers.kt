package com.filemanager.app.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.TextDecrease
import androidx.compose.material.icons.rounded.TextIncrease
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.filemanager.app.R
import com.filemanager.app.data.document.DocBlock
import com.filemanager.app.data.document.Sheet
import com.filemanager.app.data.document.Slide
import com.filemanager.app.data.document.TextAlignment
import com.filemanager.app.domain.FileItem
import com.filemanager.app.ui.common.EmptyState
import com.filemanager.app.ui.common.container

// Documents are always shown on white paper, so that their own text colours stay readable in dark mode.
private val Paper = Color.White
private val Ink = Color(0xFF1C1B1F)
private val PaperLine = Color(0xFFC9CDD2)

@Composable
private fun rememberTextScale() = rememberSaveable { mutableFloatStateOf(1f) }

@Composable
private fun RowScope.TextSizeButtons(scale: MutableFloatState) {
    IconButton({ scale.floatValue = (scale.floatValue - 0.15f).coerceAtLeast(0.7f) }) {
        Icon(Icons.Rounded.TextDecrease, stringResource(R.string.text_smaller))
    }
    IconButton({ scale.floatValue = (scale.floatValue + 0.15f).coerceAtMost(2.5f) }) {
        Icon(Icons.Rounded.TextIncrease, stringResource(R.string.text_larger))
    }
}

@Composable
private fun EmptyDocument() = EmptyState(Icons.Rounded.Description, stringResource(R.string.empty_document))

@Composable
internal fun WordViewer(item: FileItem, onBack: () -> Unit) {
    val documents = LocalContext.current.container.documents
    val scale = rememberTextScale()
    ViewerScaffold(item.name, item, onBack, { TextSizeButtons(scale) }) {
        LoadContent(item, { documents.word(item.path) }) { document ->
            if (document.blocks.isEmpty()) return@LoadContent EmptyDocument()
            SelectionContainer {
                LazyColumn(
                    Modifier.fillMaxSize().background(Paper),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 24.dp),
                ) {
                    items(document.blocks) { Block(it, scale.floatValue) }
                }
            }
        }
    }
}

@Composable
private fun Block(block: DocBlock, scale: Float) {
    when (block) {
        is DocBlock.Paragraph -> ParagraphBlock(block, scale)
        is DocBlock.Table -> TableBlock(block, scale)
        is DocBlock.Image -> AsyncImage(
            block.bytes, null,
            Modifier.fillMaxWidth().padding(vertical = 8.dp).heightIn(max = 420.dp), contentScale = ContentScale.Fit,
        )
    }
}

@Composable
private fun ParagraphBlock(paragraph: DocBlock.Paragraph, scale: Float) {
    val size = when (paragraph.headingLevel) {
        0 -> 15.sp
        1 -> 25.sp
        2 -> 21.sp
        3 -> 18.sp
        else -> 16.sp
    } * scale
    val text = remember(paragraph, scale) { paragraph.annotated(scale) }
    val style = TextStyle(
        color = Ink, fontSize = size, lineHeight = size * 1.45f,
        fontWeight = if (paragraph.headingLevel > 0) FontWeight.Bold else FontWeight.Normal,
        textAlign = when (paragraph.alignment) {
            TextAlignment.START -> TextAlign.Start
            TextAlignment.CENTER -> TextAlign.Center
            TextAlignment.END -> TextAlign.End
            // Justified text leaves large gaps on a narrow screen.
            TextAlignment.JUSTIFY -> TextAlign.Start
        },
    )
    val top = if (paragraph.headingLevel > 0) 14.dp else 3.dp
    if (paragraph.listMarker == null) {
        Text(text, Modifier.fillMaxWidth().padding(top = top, bottom = 4.dp), style = style)
    } else {
        Row(Modifier.padding(start = (paragraph.indentLevel * 20).dp, top = top, bottom = 3.dp)) {
            Text(paragraph.listMarker, Modifier.widthIn(min = 26.dp).padding(end = 6.dp), style = style)
            Text(text, style = style)
        }
    }
}

private fun DocBlock.Paragraph.annotated(scale: Float): AnnotatedString = buildAnnotatedString {
    for (run in runs) {
        val decorations = listOfNotNull(
            TextDecoration.Underline.takeIf { run.underline },
            TextDecoration.LineThrough.takeIf { run.strike },
        )
        withStyle(
            SpanStyle(
                fontWeight = if (run.bold) FontWeight.Bold else null,
                fontStyle = if (run.italic) FontStyle.Italic else null,
                textDecoration = if (decorations.isEmpty()) null else TextDecoration.combine(decorations),
                // White text usually sits on a coloured shape that is not drawn here.
                color = run.color?.takeIf { it != 0xFFFFFF }?.let { Color(0xFF000000 or it.toLong()) } ?: Color.Unspecified,
                fontSize = if (headingLevel == 0 && run.sizePt != null) (run.sizePt.coerceIn(7f, 40f) * 1.3f * scale).sp else TextUnit.Unspecified,
            ),
        ) { append(run.text) }
    }
}

@Composable
private fun TableBlock(table: DocBlock.Table, scale: Float) {
    val widths = remember(table, scale) { columnWidths(table.rows, scale) }
    Column(Modifier.padding(vertical = 10.dp).horizontalScroll(rememberScrollState()).border(1.dp, PaperLine)) {
        table.rows.forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min)) {
                widths.forEachIndexed { index, width ->
                    Text(
                        row.getOrElse(index) { "" },
                        Modifier.width(width).fillMaxHeight().border(0.5.dp, PaperLine).padding(8.dp),
                        style = TextStyle(color = Ink, fontSize = 13.sp * scale, lineHeight = 18.sp * scale),
                    )
                }
            }
        }
    }
}

/** Estimates widths from the longest line; exact measuring would be too slow for large tables. */
private fun columnWidths(rows: List<List<String>>, scale: Float, max: Int = 240): List<Dp> {
    val columns = rows.maxOfOrNull { it.size } ?: 0
    val longest = IntArray(columns)
    for (row in rows) row.forEachIndexed { i, cell -> longest[i] = maxOf(longest[i], cell.lineSequence().maxOf(String::length)) }
    return longest.map { ((it * 8 + 20).coerceIn(56, max) * scale).dp }
}

@Composable
internal fun SpreadsheetViewer(item: FileItem, onBack: () -> Unit) {
    val documents = LocalContext.current.container.documents
    val scale = rememberTextScale()
    ViewerScaffold(item.name, item, onBack, { TextSizeButtons(scale) }) {
        LoadContent(item, { documents.spreadsheet(item.path) }) { workbook ->
            if (workbook.sheets.isEmpty()) return@LoadContent EmptyDocument()
            var selected by rememberSaveable { mutableIntStateOf(0) }
            val index = selected.coerceIn(workbook.sheets.indices)
            Column {
                if (workbook.sheets.size > 1) {
                    PrimaryScrollableTabRow(index, edgePadding = 8.dp) {
                        workbook.sheets.forEachIndexed { i, sheet -> Tab(i == index, { selected = i }, text = { Text(sheet.name) }) }
                    }
                }
                val sheet = workbook.sheets[index]
                if (sheet.truncated) Notice(stringResource(R.string.truncated))
                androidx.compose.runtime.key(index) { SheetGrid(sheet, scale.floatValue) }
            }
        }
    }
}

@Composable
private fun SheetGrid(sheet: Sheet, scale: Float) {
    if (sheet.rows.all { it.isEmpty() }) return EmptyDocument()
    val widths = remember(sheet, scale) { columnWidths(sheet.rows, scale) }
    val numberWidth = (sheet.rows.size.toString().length * 9 + 18).dp * scale
    val header = Color(0xFFEDF1F3)
    val style = TextStyle(color = Ink, fontSize = 13.sp * scale)
    val headerStyle = style.copy(color = Color(0xFF5B6166), textAlign = TextAlign.Center)
    val cell = Modifier.border(0.5.dp, PaperLine).padding(horizontal = 8.dp, vertical = 7.dp)
    Box(Modifier.fillMaxSize().background(Paper).horizontalScroll(rememberScrollState())) {
        LazyColumn(Modifier.width(widths.fold(numberWidth) { sum, width -> sum + width }).fillMaxHeight()) {
            stickyHeader {
                Row(Modifier.background(header)) {
                    Text("", Modifier.width(numberWidth).then(cell), style = headerStyle)
                    widths.forEachIndexed { i, width -> Text(columnName(i), Modifier.width(width).then(cell), style = headerStyle) }
                }
            }
            itemsIndexed(sheet.rows) { index, row ->
                Row(Modifier.height(IntrinsicSize.Min)) {
                    Text("${index + 1}", Modifier.width(numberWidth).fillMaxHeight().background(header).then(cell), style = headerStyle)
                    widths.forEachIndexed { i, width ->
                        val text = row.getOrElse(i) { "" }
                        val numeric = text.isNotEmpty() && text.removeSuffix("%").toDoubleOrNull() != null
                        Text(
                            text, Modifier.width(width).fillMaxHeight().then(cell), maxLines = 6, overflow = TextOverflow.Ellipsis,
                            style = if (numeric) style.copy(textAlign = TextAlign.End) else style,
                        )
                    }
                }
            }
        }
    }
}

private fun columnName(index: Int): String {
    var rest = index + 1
    var name = ""
    while (rest > 0) {
        rest--
        name = ('A' + rest % 26) + name
        rest /= 26
    }
    return name
}

@Composable
internal fun PresentationViewer(item: FileItem, onBack: () -> Unit) {
    val documents = LocalContext.current.container.documents
    val scale = rememberTextScale()
    ViewerScaffold(item.name, item, onBack, { TextSizeButtons(scale) }) {
        LoadContent(item, { documents.presentation(item.path) }) { deck ->
            if (deck.slides.isEmpty()) return@LoadContent EmptyDocument()
            LazyColumn(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item { Notice(stringResource(R.string.slides_note)) }
                itemsIndexed(deck.slides) { index, slide -> SlideCard(slide, index + 1, deck.slides.size, scale.floatValue) }
            }
        }
    }
}

@Composable
private fun SlideCard(slide: Slide, number: Int, count: Int, scale: Float) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp), colors = CardDefaults.cardColors(Paper, Ink),
        elevation = CardDefaults.cardElevation(2.dp),
    ) {
        Column(Modifier.fillMaxWidth().heightIn(min = 190.dp).padding(20.dp)) {
            SelectionContainer {
                Column {
                    slide.title?.let {
                        Text(
                            it, Modifier.padding(bottom = 10.dp),
                            style = TextStyle(color = Ink, fontSize = 21.sp * scale, lineHeight = 27.sp * scale, fontWeight = FontWeight.Bold),
                        )
                    }
                    slide.blocks.forEach { Block(it, scale) }
                }
            }
            Text(
                stringResource(R.string.page_of, number, count), Modifier.align(Alignment.End).padding(top = 8.dp),
                style = MaterialTheme.typography.labelSmall, color = Color(0xFF5B6166),
            )
        }
    }
}

@Composable
internal fun TextViewer(item: FileItem, onBack: () -> Unit) {
    val documents = LocalContext.current.container.documents
    val scale = rememberTextScale()
    var wrap by rememberSaveable { mutableStateOf(true) }
    ViewerScaffold(
        item.name, item, onBack,
        actions = {
            IconButton({ wrap = !wrap }) {
                Icon(
                    Icons.AutoMirrored.Rounded.WrapText, stringResource(R.string.wrap_lines),
                    tint = if (wrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextSizeButtons(scale)
        },
    ) {
        LoadContent(item, { documents.text(item.path) }) { content ->
            if (content.lines.all(String::isEmpty)) return@LoadContent EmptyDocument()
            Column {
                if (content.truncated) Notice(stringResource(R.string.truncated))
                val style = TextStyle(
                    color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp * scale.floatValue, lineHeight = 19.sp * scale.floatValue,
                )
                val numberWidth = (content.lines.size.toString().length * 9 + 8).dp * scale.floatValue
                Box(if (wrap) Modifier else Modifier.horizontalScroll(rememberScrollState())) {
                    SelectionContainer {
                        LazyColumn(contentPadding = PaddingValues(12.dp)) {
                            itemsIndexed(content.lines) { index, line ->
                                Row {
                                    androidx.compose.foundation.text.selection.DisableSelection {
                                        Text(
                                            "${index + 1}", Modifier.width(numberWidth).padding(end = 8.dp), softWrap = false,
                                            style = style.copy(color = MaterialTheme.colorScheme.outline, textAlign = TextAlign.End),
                                        )
                                    }
                                    Text(line, style = style, softWrap = wrap)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
