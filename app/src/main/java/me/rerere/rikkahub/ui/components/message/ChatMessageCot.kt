package me.rerere.rikkahub.ui.components.message

import androidx.compose.ui.util.fastForEachIndexed
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.LIST_STICKERS
import me.rerere.rikkahub.data.ai.tools.SEND_STICKER
import me.rerere.rikkahub.utils.JsonInstant

internal const val CHART_DISPLAY_TOOL_NAME = "chart_display"

/**
 * 思考步骤类型，用于分组 Reasoning、客户端 Tool、ServerTool 和 Notice
 */
sealed interface ThinkingStep {
    data class ReasoningStep(
        val reasoning: UIMessagePart.Reasoning,
    ) : ThinkingStep

    data class ToolStep(
        val tool: UIMessagePart.Tool,
    ) : ThinkingStep

    data class ServerToolStep(
        val tool: UIMessagePart.ServerTool,
    ) : ThinkingStep

    data class NoticeStep(
        val notice: UIMessagePart.Notice,
    ) : ThinkingStep
}

/**
 * 消息部分块类型，用于保持渲染顺序
 */
sealed interface MessagePartBlock {
    data class ThinkingBlock(val steps: List<ThinkingStep>) : MessagePartBlock
    data class ContentBlock(val part: UIMessagePart, val index: Int) : MessagePartBlock

    /** 成功执行的 chart_display 工具调用, 在正文中以图表卡片展示 */
    data class ChartBlock(val tool: UIMessagePart.Tool, val index: Int) : MessagePartBlock
}

/**
 * 将 parts 分组成 ThinkingBlock 和 ContentBlock
 * 连续的 Reasoning、客户端 Tool、ServerTool 和 Notice 会被分组到一个 ThinkingBlock 中
 * 成功执行的 chart_display 原地替换为 ChartBlock (会切断所在的 ThinkingBlock);
 * 生成中或失败的调用仍作为普通 ToolStep 展示
 */
fun List<UIMessagePart>.groupMessageParts(): List<MessagePartBlock> =
    groupMessageParts(stickerCallInProgress = null)

internal fun List<UIMessagePart>.groupMessageParts(
    stickerCallInProgress: Boolean?,
): List<MessagePartBlock> {
    val result = mutableListOf<MessagePartBlock>()
    var currentThinkingSteps = mutableListOf<ThinkingStep>()
    val isStickerTurn = stickerCallInProgress != null && any { it is UIMessagePart.Tool && it.isLocalStickerTool }

    fun flushThinkingSteps() {
        if (currentThinkingSteps.isNotEmpty()) {
            result.add(MessagePartBlock.ThinkingBlock(currentThinkingSteps.toList()))
            currentThinkingSteps = mutableListOf()
        }
    }

    this.fastForEachIndexed { index, part ->
        when (part) {
            is UIMessagePart.Reasoning -> {
                currentThinkingSteps.add(ThinkingStep.ReasoningStep(part))
            }

            is UIMessagePart.Tool -> {
                when {
                    stickerCallInProgress != null && part.isLocalStickerTool && !part.isPending -> {
                        val state = part.stickerToolDisplayState(stickerCallInProgress)
                        if (state != StickerToolDisplayState.Hidden) {
                            flushThinkingSteps()
                            result.add(MessagePartBlock.ContentBlock(part, index))
                        }
                    }

                    part.isSuccessfulChartDisplay() -> {
                        flushThinkingSteps()
                        result.add(MessagePartBlock.ChartBlock(part, index))
                    }

                    else -> currentThinkingSteps.add(ThinkingStep.ToolStep(part))
                }
            }

            is UIMessagePart.ServerTool -> {
                currentThinkingSteps.add(ThinkingStep.ServerToolStep(part))
            }

            is UIMessagePart.Notice -> {
                currentThinkingSteps.add(ThinkingStep.NoticeStep(part))
            }

            // 只承载 thoughtSignature 等元数据的空文本不显示，也不打断思考块
            is UIMessagePart.Text if part.text.isEmpty() || (isStickerTurn && part.text.isBlank()) -> Unit

            else -> {
                flushThinkingSteps()
                result.add(MessagePartBlock.ContentBlock(part, index))
            }
        }
    }
    flushThinkingSteps()
    return result
}

private fun UIMessagePart.Tool.isSuccessfulChartDisplay(): Boolean {
    if (toolName != CHART_DISPLAY_TOOL_NAME || !isExecuted) return false
    val outputText = output.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }
    val result = runCatching { JsonInstant.parseToJsonElement(outputText) }.getOrNull() as? JsonObject
    return (result?.get("success") as? JsonPrimitive)?.booleanOrNull == true
}

internal val UIMessagePart.Tool.isLocalStickerTool: Boolean
    get() = toolName == LIST_STICKERS || toolName == SEND_STICKER

internal enum class StickerToolDisplayState {
    Hidden,
    AccessDisabled,
    StickerUnavailable,
    Failed,
}

/** Chat presentation only. The original tool part and output are kept for history and the model. */
internal fun UIMessagePart.Tool.stickerToolDisplayState(inProgress: Boolean): StickerToolDisplayState {
    if (!isExecuted && inProgress) return StickerToolDisplayState.Hidden
    val payload = (output.singleOrNull() as? UIMessagePart.Text)?.let {
        runCatching { JsonInstant.parseToJsonElement(it.text) }.getOrNull()
    }
    if (toolName == LIST_STICKERS && payload is JsonArray) return StickerToolDisplayState.Hidden
    if (toolName == SEND_STICKER && (payload as? JsonObject)?.get("sent") == JsonPrimitive(true)) {
        return StickerToolDisplayState.Hidden
    }
    return when ((payload as? JsonObject)?.get("error")) {
        JsonPrimitive("Sticker access is disabled.") -> StickerToolDisplayState.AccessDisabled
        JsonPrimitive("Sticker not found.") -> StickerToolDisplayState.StickerUnavailable
        else -> StickerToolDisplayState.Failed
    }
}
