package com.verto.ui.tasks

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration

private val Url = Regex("""https?://\S+""")

// Sentence punctuation right after a link belongs to the sentence, not the address.
private const val TRAILING = ".,;:!?)]}\"'"

/** Where the http(s) links sit in [text]; only those, since a bare "www." could be anything. */
fun linkRanges(text: String): List<IntRange> = Url.findAll(text).mapNotNull { match ->
    val trimmed = match.value.trimEnd { it in TRAILING }
    if (trimmed.length <= "https://".length) null else match.range.first until match.range.first + trimmed.length
}.toList()

/** The notes with their links tappable; the platform opens them in the browser. */
fun notesWithLinks(text: String, linkColor: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    val style = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
    linkRanges(text).forEach { range ->
        addLink(LinkAnnotation.Url(text.substring(range), style), range.first, range.last + 1)
    }
}
