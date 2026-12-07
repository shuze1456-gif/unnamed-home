package me.rerere.rikkahub.ui.components.message

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.rerere.ai.provider.Model
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.ui.components.ui.AutoAIIcon
import me.rerere.rikkahub.ui.components.ui.UIAvatar
import me.rerere.rikkahub.ui.context.LocalSettings

internal data class ChatMessageAvatar(
    val name: String,
    val showLabel: Boolean,
    val avatar: (@Composable () -> Unit)?,
)

@Composable
internal fun userMessageIdentity(): ChatMessageAvatar {
    val display = LocalSettings.current.displaySetting
    val name = display.userNickname.ifBlank { stringResource(R.string.user_default_name) }
    return ChatMessageAvatar(
        name = name,
        showLabel = false,
        avatar = if (display.showUserAvatar) {
            { UIAvatar(name = name, value = display.userAvatar, modifier = avatarModifier(name)) }
        } else {
            null
        },
    )
}

@Composable
internal fun assistantMessageIdentity(
    assistant: Assistant?,
    model: Model?,
    loading: Boolean,
): ChatMessageAvatar {
    val display = LocalSettings.current.displaySetting
    val fallbackName = stringResource(R.string.assistant_page_default_assistant)
    val useAssistantAvatar = assistant?.useAssistantAvatar == true
    val name = if (!useAssistantAvatar && model != null) {
        model.displayName.ifBlank { fallbackName }
    } else {
        assistant?.name.orEmpty().ifBlank { fallbackName }
    }
    return ChatMessageAvatar(
        name = name,
        showLabel = display.showModelName,
        avatar = if (display.showModelIcon) {
            {
                if (!useAssistantAvatar && model != null) {
                    AutoAIIcon(name = model.modelId, modifier = avatarModifier(name), loading = loading)
                } else {
                    UIAvatar(
                        name = name,
                        value = assistant?.avatar ?: Avatar.Dummy,
                        modifier = avatarModifier(name),
                        loading = loading,
                    )
                }
            }
        } else {
            null
        },
    )
}

private fun avatarModifier(name: String): Modifier = Modifier.size(28.dp).semantics { contentDescription = name }
