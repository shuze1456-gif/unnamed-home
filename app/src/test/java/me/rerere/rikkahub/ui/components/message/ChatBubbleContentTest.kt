package me.rerere.rikkahub.ui.components.message

import me.rerere.bettertext.markdown.parseMarkdown
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBubbleContentTest {
    @Test
    fun ordinaryMessagesCanUseCompactBubbles() {
        for (text in listOf("你好", "One paragraph\n\nAnother **bold** paragraph.", "Inline `code`.")) {
            assertTrue(text, parseMarkdown(text).fitsChatBubble())
        }
    }

    @Test
    fun richContentRetainsTheWideMarkdownRenderer() {
        val richExamples = listOf(
            "Intro\n\n```kotlin\nprintln(1)\n```",
            "Intro\n\n    indented code",
            "| A | B |\n| --- | --- |\n| 1 | 2 |",
            "> Quoted text",
            "A source [citation,example.org](123).",
            "An **![image](https://example.org/a.jpg)**",
            "- A list item",
            "",
        )
        for (text in richExamples) {
            assertFalse(text, parseMarkdown(text).fitsChatBubble())
        }
        assertFalse(parseMarkdown("```kotlin\nprintln(1)", streaming = true).fitsChatBubble())
    }
}
