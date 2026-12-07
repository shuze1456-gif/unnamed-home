package me.rerere.rikkahub.ui.components.message

import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import me.rerere.rikkahub.R

internal enum class BubblePalette(@StringRes val label: Int, private val light: Color, private val dark: Color) {
    SAKURA(R.string.chat_bubble_sakura, Color(0xFFF8E2ED), Color(0xFF492C3C)),
    LILAC(R.string.chat_bubble_lilac, Color(0xFFEEE8FA), Color(0xFF332A49)),
    MINT(R.string.chat_bubble_mint, Color(0xFFDDF2E8), Color(0xFF243D36)),
    THEME(R.string.chat_bubble_theme, Color.Unspecified, Color.Unspecified);

    fun color(theme: ColorScheme): Color = when {
        this == THEME -> theme.primaryContainer
        theme.background.luminance() < 0.5f -> dark
        else -> light
    }
}

internal data class ChatBubbleStyle(val palette: BubblePalette, val opacity: Float? = null, val radius: Int = 24) {
    fun resolvedOpacity(legacyOpacity: Float): Float =
        (opacity ?: legacyOpacity).takeIf { it.isFinite() }?.coerceIn(0.1f, 1f) ?: 1f

    fun resolvedRadius(): Int = radius.coerceIn(0, 32)

    companion object {
        val userDefault = ChatBubbleStyle(BubblePalette.SAKURA)
        val assistantDefault = ChatBubbleStyle(BubblePalette.LILAC)
    }
}

internal fun readableBubbleText(preferred: Color, background: Color): Color {
    val backgroundLuminance = background.luminance()
    val foregroundLuminance = preferred.compositeOver(background).luminance()
    val contrast = (maxOf(backgroundLuminance, foregroundLuminance) + 0.05f) /
        (minOf(backgroundLuminance, foregroundLuminance) + 0.05f)
    if (contrast >= 4.5f) return preferred
    val blackContrast = (backgroundLuminance + 0.05f) / 0.05f
    val whiteContrast = 1.05f / (backgroundLuminance + 0.05f)
    return if (blackContrast >= whiteContrast) Color.Black else Color.White
}
