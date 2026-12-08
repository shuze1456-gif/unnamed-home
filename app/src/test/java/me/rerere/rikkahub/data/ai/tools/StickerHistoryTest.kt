package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.LOCAL_STICKER_KEY
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test

class StickerHistoryTest {
    private val image = UIMessagePart.Image(
        url = "file:///upload/sticker.png",
        metadata = buildJsonObject { put(LOCAL_STICKER_KEY, true) },
    )

    @Test
    fun revokedPermissionRemovesOldCatalogAndSelectionFromOutgoingHistory() {
        val list = UIMessagePart.Tool(
            toolCallId = "list",
            toolName = LIST_STICKERS,
            input = "{}",
            output = listOf(UIMessagePart.Text("""[{"id":"id-1","name":"private name","tags":["private tag"]}]""")),
        )
        val send = UIMessagePart.Tool(
            toolCallId = "send",
            toolName = SEND_STICKER,
            input = """{"id":"id-1"}""",
            output = listOf(UIMessagePart.Text("""{"sent":true}""")),
        )
        val assistant = UIMessage(role = MessageRole.ASSISTANT, parts = listOf(list, image, send))
        val filtered = listOf(assistant).withoutPrivateStickers(aiAllowed = false).single()
        assertEquals(assistant.id, filtered.id)
        assertEquals(listOf("{}", "{}"), filtered.getTools().map { it.input })
        assertFalse(filtered.toString().contains("private name"))
        assertFalse(filtered.toString().contains("id-1"))
        assertFalse(filtered.parts.any { it is UIMessagePart.Image })
        assertEquals(image, assistant.parts[1])
    }

    @Test
    fun enablingToolsDoesNotUploadStickerImageAndDoesNotAffectOrdinaryChat() {
        val ordinary = UIMessage(
            role = MessageRole.USER,
            parts = listOf(UIMessagePart.Text("Hello"), UIMessagePart.Image("file:///upload/photo.png")),
        )
        val sticker = UIMessage(role = MessageRole.USER, parts = listOf(image))
        val messages = listOf(ordinary, sticker).withoutPrivateStickers(aiAllowed = true)
        assertSame(ordinary, messages.first())
        assertEquals(listOf(UIMessagePart.Text("[Local sticker displayed in chat]")), messages.last().parts)
    }
}
