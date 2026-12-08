package me.rerere.rikkahub.ui.components.message

import androidx.compose.ui.graphics.Color
import me.rerere.bettertext.markdown.MarkdownBlock
import me.rerere.bettertext.markdown.MarkdownDocument
import me.rerere.bettertext.markdown.MarkdownInline

/** Use the renderer's own parse, so newly received fences, tables and other rich blocks stay full-width. */
internal fun MarkdownDocument.fitsChatBubble(): Boolean =
    blocks.isNotEmpty() && blocks.all { block ->
        block is MarkdownBlock.Paragraph && (block.style == null || block.style?.color == Color.Unspecified) && block.content.all { it.fitsChatBubble() }
    }

private fun MarkdownInline.fitsChatBubble(): Boolean = when (this) {
    is MarkdownInline.Text, is MarkdownInline.Code -> true
    is MarkdownInline.Styled ->
        style.color == Color.Unspecified && children.all { it.fitsChatBubble() }
    // Links include citation widgets; images and formulas can have custom measurements.
    is MarkdownInline.Link, is MarkdownInline.Image, is MarkdownInline.Math -> false
}
