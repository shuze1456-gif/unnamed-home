package me.rerere.rikkahub.ui.context

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import me.rerere.rikkahub.ui.components.message.BubblePalette
import me.rerere.rikkahub.ui.components.message.ChatBubbleStyle

internal val LocalChatBubbleStyles = staticCompositionLocalOf<ChatBubbleStyles?> { null }

/** Device-local appearance settings, deliberately outside Settings and its backup format. */
internal class ChatBubbleStyles(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("chat_bubble_styles", Context.MODE_PRIVATE)

    var user by mutableStateOf(read("user", ChatBubbleStyle.userDefault))
        private set
    var assistant by mutableStateOf(read("assistant", ChatBubbleStyle.assistantDefault))
        private set

    fun update(isUser: Boolean, style: ChatBubbleStyle) {
        val role = if (isUser) "user" else "assistant"
        if (isUser) user = style else assistant = style
        val editor = prefs.edit()
            .putString("${role}_palette", style.palette.name)
            .putInt("${role}_radius", style.radius)
        if (style.opacity == null) {
            editor.remove("${role}_opacity")
        } else {
            editor.putFloat("${role}_opacity", style.opacity)
        }
        editor.apply()
    }

    private fun read(role: String, default: ChatBubbleStyle): ChatBubbleStyle {
        val palette = prefs.getString("${role}_palette", null)
        return ChatBubbleStyle(
            palette = BubblePalette.entries.firstOrNull { it.name == palette } ?: default.palette,
            opacity = prefs.getFloat("${role}_opacity", Float.NaN).takeIf { it.isFinite() },
            radius = prefs.getInt("${role}_radius", default.radius),
        )
    }
}
