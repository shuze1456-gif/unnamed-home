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

internal data class ChatBubbleColors(val fill: Color, val text: Color, val outline: Color)

private const val MINIMUM_TEXT_CONTRAST = 4.5f

internal fun ChatBubbleStyle.colors(theme: ColorScheme, legacyOpacity: Float): ChatBubbleColors {
    val tint = palette.color(theme)
    val foreground = tint.copy(alpha = resolvedOpacity(legacyOpacity))
    // Keep the tint adjustable, but limit how much a photo or animated background can bleed through.
    // A single translucent fill avoids guessing the color of the current wallpaper pixel.
    var fill = foreground.compositeOver(theme.background.copy(alpha = 0.82f))
    val text = readableOnAnyBackdrop(theme.onBackground, fill) ?: run {
        // Unusual/custom color schemes can land in the narrow range where neither black nor white
        // works on both wallpaper extremes. Only then make the backing opaque.
        fill = foreground.compositeOver(theme.background)
        readableBubbleText(theme.onBackground, fill)
    }
    val outline = theme.onBackground.copy(alpha = 0.3f).compositeOver(tint)
    return ChatBubbleColors(fill, text, outline)
}

private fun readableOnAnyBackdrop(preferred: Color, fill: Color): Color? {
    val darkest = fill.compositeOver(Color.Black).luminance()
    val lightest = fill.compositeOver(Color.White).luminance()
    return listOf(preferred, Color.Black, Color.White).firstOrNull { candidate ->
        val luma = candidate.luminance()
        candidate.alpha == 1f && (luma <= darkest || luma >= lightest) &&
            contrastRatio(luma, darkest) >= MINIMUM_TEXT_CONTRAST &&
            contrastRatio(luma, lightest) >= MINIMUM_TEXT_CONTRAST
    }
}

internal fun readableBubbleText(preferred: Color, background: Color): Color {
    val backgroundLuminance = background.luminance()
    val foregroundLuminance = preferred.compositeOver(background).luminance()
    if (contrastRatio(backgroundLuminance, foregroundLuminance) >= MINIMUM_TEXT_CONTRAST) return preferred
    val blackContrast = contrastRatio(backgroundLuminance, 0f)
    val whiteContrast = contrastRatio(backgroundLuminance, 1f)
    return if (blackContrast >= whiteContrast) Color.Black else Color.White
}

private fun contrastRatio(a: Float, b: Float): Float =
    (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
