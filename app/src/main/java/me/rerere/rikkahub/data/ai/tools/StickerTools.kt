package me.rerere.rikkahub.data.ai.tools

import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.LOCAL_STICKER_KEY
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.files.saveUploadFromUri
import me.rerere.rikkahub.data.sticker.StickerAccessDeniedException
import me.rerere.rikkahub.data.sticker.StickerNotFoundException
import me.rerere.rikkahub.data.sticker.StickerRepository

internal const val LIST_STICKERS = "list_stickers"
internal const val SEND_STICKER = "send_sticker"

class StickerMessageSender(
    private val library: StickerRepository,
    private val files: FilesManager,
) {
    suspend fun createImage(id: String, fromAi: Boolean): UIMessagePart.Image =
        library.withStickerForSend(id, fromAi) { source, sticker ->
            // A sent message owns its own copy so deleting a library entry does not break chat history.
            val copy = files.saveUploadFromUri(
                source.toUri(),
                displayName = "sticker",
                mimeType = sticker.mimeType,
            )
            check(files.getFile(copy).length() == source.length())
            UIMessagePart.Image(
                url = files.getFile(copy).toUri().toString(),
                metadata = buildJsonObject { put(LOCAL_STICKER_KEY, true) },
            )
        }

    suspend fun tools(): List<Tool> {
        if (!isAllowed()) return emptyList()
        return listOf(
            Tool(
                name = LIST_STICKERS,
                description = "List local stickers by ID, name and tags. The sticker images are not shared with you.",
                parameters = { InputSchema.Obj(buildJsonObject {}) },
                execute = { args ->
                    stickerToolResult {
                        require(args is JsonObject && args.isEmpty())
                        val entries = library.listForAi()
                        val result = buildJsonArray {
                            entries.forEach { sticker ->
                                addJsonObject {
                                    put("id", sticker.id)
                                    put("name", sticker.name)
                                    putJsonArray("tags") { sticker.tags.forEach { add(it) } }
                                }
                            }
                        }
                        listOf(UIMessagePart.Text(result.toString()))
                    }
                },
            ),
            Tool(
                name = SEND_STICKER,
                description = "Send a local sticker as an image in this chat. Use only an ID returned by list_stickers.",
                parameters = {
                    InputSchema.Obj(
                        properties = buildJsonObject { putJsonObject("id") { put("type", "string") } },
                        required = listOf("id"),
                    )
                },
                execute = { args ->
                    stickerToolResult {
                        val obj = args as? JsonObject ?: error("Expected an object")
                        val id = obj["id"] as? JsonPrimitive
                        require(obj.size == 1 && id != null && id.isString)
                        listOf(createImage(id.content, fromAi = true), UIMessagePart.Text("""{"sent":true}"""))
                    }
                },
            ),
        )
    }

    suspend fun isAllowed(): Boolean = try {
        library.refresh()
        library.state.value.aiAllowed
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }
}

private suspend fun stickerToolResult(body: suspend () -> List<UIMessagePart>): List<UIMessagePart> = try {
    body()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: StickerAccessDeniedException) {
    listOf(UIMessagePart.Text("""{"error":"Sticker access is disabled."}"""))
} catch (_: StickerNotFoundException) {
    listOf(UIMessagePart.Text("""{"error":"Sticker not found."}"""))
} catch (_: Exception) {
    listOf(UIMessagePart.Text("""{"error":"Invalid sticker request or local file unavailable."}"""))
}

internal fun List<UIMessage>.withoutPrivateStickers(aiAllowed: Boolean): List<UIMessage> = map { message ->
    val parts = message.parts.map { part ->
        when {
            part is UIMessagePart.Image && part.metadata?.get(LOCAL_STICKER_KEY) == JsonPrimitive(true) ->
                UIMessagePart.Text("[Local sticker displayed in chat]")

            !aiAllowed && part is UIMessagePart.Tool && part.toolName in setOf(LIST_STICKERS, SEND_STICKER) ->
                part.copy(
                    input = "{}",
                    output = if (part.isExecuted) {
                        listOf(UIMessagePart.Text("""{"error":"Sticker access is disabled."}"""))
                    } else {
                        emptyList()
                    },
                )

            else -> part
        }
    }
    if (parts == message.parts) message else message.copy(parts = parts)
}
