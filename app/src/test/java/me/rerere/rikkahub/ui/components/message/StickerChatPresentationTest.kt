package me.rerere.rikkahub.ui.components.message

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import me.rerere.ai.ui.LOCAL_STICKER_KEY
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.LIST_STICKERS
import me.rerere.rikkahub.data.ai.tools.SEND_STICKER
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StickerChatPresentationTest {
    @Test
    fun successfulStickerListDoesNotProduceAnyChatBlock() {
        val list = tool(LIST_STICKERS, """[{"id":"sticker-id","name":"Wave","tags":[]}]""")
        assertTrue(listOf(list).groupMessageParts(stickerCallInProgress = false).isEmpty())
        assertTrue(listOf(tool(LIST_STICKERS)).groupMessageParts(stickerCallInProgress = true).isEmpty())
        assertTrue(listOf(tool(LIST_STICKERS, "[]")).groupMessageParts(stickerCallInProgress = false).isEmpty())
    }

    @Test
    fun successfulStickerSendLeavesExactlyOneImageAndDoesNotChangeStoredToolData() {
        val list = tool(LIST_STICKERS, """[{"id":"sticker-id","name":"Wave","tags":[]}]""")
        val image = UIMessagePart.Image(
            url = "file:///sticker.png",
            metadata = buildJsonObject { put(LOCAL_STICKER_KEY, JsonPrimitive(true)) },
        )
        val send = tool(SEND_STICKER, """{"sent":true}""")
        val parts = listOf(list, UIMessagePart.Text("  \n"), image, send)

        assertEquals(listOf(MessagePartBlock.ContentBlock(image, 2)), parts.groupMessageParts(false))
        assertEquals("""{"id":"sticker-id"}""", send.input)
        assertEquals(listOf(UIMessagePart.Text("""{"sent":true}""")), send.output)
        assertEquals(2, parts.filterIsInstance<UIMessagePart.Tool>().size)
    }

    @Test
    fun stickerFailuresBecomeInlineErrorsAndNeverBecomeToolCards() {
        val cases = listOf(
            """{"error":"Sticker access is disabled."}""" to StickerToolDisplayState.AccessDisabled,
            """{"error":"Sticker not found."}""" to StickerToolDisplayState.StickerUnavailable,
            """{"error":"Invalid sticker request or local file unavailable."}""" to StickerToolDisplayState.Failed,
            """{"error":"Exception: secret path or raw trace"}""" to StickerToolDisplayState.Failed,
            """{"sent":false}""" to StickerToolDisplayState.Failed,
        )

        cases.forEach { (output, state) ->
            val send = tool(SEND_STICKER, output)
            assertEquals(listOf(MessagePartBlock.ContentBlock(send, 0)), listOf(send).groupMessageParts(false))
            assertEquals(state, send.stickerToolDisplayState(false))
        }

        val list = tool(LIST_STICKERS, """{"error":"Sticker access is disabled."}""")
        assertEquals(listOf(MessagePartBlock.ContentBlock(list, 0)), listOf(list).groupMessageParts(false))
        assertEquals(StickerToolDisplayState.AccessDisabled, list.stickerToolDisplayState(false))
    }

    @Test
    fun unrelatedToolsAndDefaultGroupingKeepTheirExistingBehavior() {
        val sticker = tool(SEND_STICKER, """{"sent":true}""")
        val other = tool("another_tool", """{"sent":true}""")
        val chart = tool(CHART_DISPLAY_TOOL_NAME, """{"success":true}""")

        assertEquals(
            listOf(
                MessagePartBlock.ThinkingBlock(listOf(ThinkingStep.ToolStep(other))),
                MessagePartBlock.ChartBlock(chart, 2),
            ),
            listOf(sticker, other, chart).groupMessageParts(false),
        )
        assertEquals(
            listOf(MessagePartBlock.ThinkingBlock(listOf(ThinkingStep.ToolStep(sticker)))),
            listOf(sticker).groupMessageParts(),
        )
    }

    private fun tool(name: String, result: String? = null): UIMessagePart.Tool =
        UIMessagePart.Tool(
            toolCallId = name,
            toolName = name,
            input = """{"id":"sticker-id"}""",
            output = result?.let { listOf(UIMessagePart.Text(it)) }.orEmpty(),
        )
}
