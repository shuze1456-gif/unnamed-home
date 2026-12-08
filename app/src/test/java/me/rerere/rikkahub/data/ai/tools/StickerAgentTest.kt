package me.rerere.rikkahub.data.ai.tools

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.agent.AgentEvent
import me.rerere.ai.agent.AgentHooks
import me.rerere.ai.agent.AgentRequest
import me.rerere.ai.agent.StepRequest
import me.rerere.ai.agent.runAgent
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.Provider
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.TextGenerationResult
import me.rerere.ai.ui.LOCAL_STICKER_KEY
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StickerAgentTest {
    @Test
    fun stickerToolCreatesAssistantImageWithoutSendingBytesOrAdvertisingRevokedTools() = runTest {
        val model = Model(modelId = "test-model")
        val received = mutableListOf<Pair<List<UIMessage>, TextGenerationParams>>()
        val provider = object : Provider<ProviderSetting> {
            override suspend fun listModels(providerSetting: ProviderSetting): List<Model> = emptyList()

            override suspend fun generateText(
                providerSetting: ProviderSetting,
                messages: List<UIMessage>,
                params: TextGenerationParams,
            ): TextGenerationResult {
                received += messages to params
                val part = if (received.size == 1) {
                    UIMessagePart.Tool("call-id", SEND_STICKER, """{"id":"valid-id"}""")
                } else {
                    UIMessagePart.Text("Sent")
                }
                return TextGenerationResult(
                    id = "test",
                    model = model.modelId,
                    message = UIMessage(role = MessageRole.ASSISTANT, parts = listOf(part)),
                    usage = null,
                )
            }

            override suspend fun streamText(
                providerSetting: ProviderSetting,
                messages: List<UIMessage>,
                params: TextGenerationParams,
            ): Flow<StreamChunk> = error("Non-streaming test")
        }
        val sticker = UIMessagePart.Image(
            url = "file:///upload/sticker.png",
            metadata = buildJsonObject { put(LOCAL_STICKER_KEY, true) },
        )
        val result = UIMessagePart.Text("""{"sent":true}""")
        val send = Tool(name = SEND_STICKER, description = "Send sticker") { listOf(sticker, result) }
        val request = AgentRequest(
            provider = provider,
            providerSetting = ProviderSetting.OpenAI(),
            messages = listOf(UIMessage.user("Send me a sticker")),
            tools = listOf(send),
            stream = false,
        )
        val hooks = object : AgentHooks {
            override suspend fun prepareStep(messages: List<UIMessage>): StepRequest = StepRequest(
                messages = messages,
                params = TextGenerationParams(model = model),
                excludeTools = if (received.isEmpty()) emptySet() else setOf(SEND_STICKER),
            )
        }
        val events = runAgent(request, hooks).toList()
        val final = (events.last() as AgentEvent.Finished).message
        assertEquals(MessageRole.ASSISTANT, final.role)
        assertEquals(listOf(sticker), final.parts.filterIsInstance<UIMessagePart.Image>())
        assertEquals(listOf(result), final.getTools().single().output)
        assertFalse(received[1].first.last().parts.any { it is UIMessagePart.Image })
        assertEquals(listOf(SEND_STICKER), received.first().second.tools.map { it.name })
        assertEquals(emptyList<Tool>(), received[1].second.tools)
    }
}
