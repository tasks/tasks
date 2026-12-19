package org.tasks.compose

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import com.mikepenz.markdown.compose.extendedspans.ExtendedSpanPainter
import com.mikepenz.markdown.compose.extendedspans.ExtendedSpans
import com.mikepenz.markdown.compose.extendedspans.SpanDrawInstructions
import com.mikepenz.markdown.model.MarkdownExtendedSpans
import com.mikepenz.markdown.model.markdownExtendedSpans
import org.tasks.data.db.SearchTerms

private val highlightColor: Color
    @Composable get() = MaterialTheme.colorScheme.primaryContainer

@Composable
fun highlighted(text: String, terms: SearchTerms?): AnnotatedString {
    val color = highlightColor
    return remember(text, terms, color) {
        AnnotatedString(
            text = text,
            spanStyles = terms?.find(text).orEmpty().map {
                AnnotatedString.Range(SpanStyle(background = color), it.first, it.last + 1)
            },
        )
    }
}

@Composable
fun markdownHighlights(terms: SearchTerms?): MarkdownExtendedSpans {
    val currentTerms by rememberUpdatedState(terms)
    val currentColor by rememberUpdatedState(highlightColor)
    return markdownExtendedSpans(
        if (terms == null) {
            null
        } else {
            { remember { ExtendedSpans(HighlightPainter({ currentTerms }, { currentColor })) } }
        }
    )
}

private class HighlightPainter(
    private val terms: () -> SearchTerms?,
    private val highlight: () -> Color,
) : ExtendedSpanPainter() {
    override fun decorate(
        span: SpanStyle,
        start: Int,
        end: Int,
        text: AnnotatedString,
        builder: AnnotatedString.Builder,
    ): SpanStyle = span

    override fun decorate(
        linkAnnotation: LinkAnnotation,
        start: Int,
        end: Int,
        text: AnnotatedString,
        builder: AnnotatedString.Builder,
    ): LinkAnnotation = linkAnnotation

    override fun drawInstructionsFor(layoutResult: TextLayoutResult, color: Color?) = SpanDrawInstructions {
        terms()?.find(layoutResult.layoutInput.text.text)?.forEach {
            drawPath(layoutResult.getPathForRange(it.first, it.last + 1), highlight())
        }
    }
}
