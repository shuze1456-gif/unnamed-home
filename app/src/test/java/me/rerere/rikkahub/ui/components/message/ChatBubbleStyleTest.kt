package me.rerere.rikkahub.ui.components.message

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBubbleStyleTest {
    @Test
    fun roleOverridesAreIndependentAndInheritExistingOpacity() {
        val user = ChatBubbleStyle.userDefault.copy(opacity = 0.6f, radius = 12)
        val assistant = ChatBubbleStyle.assistantDefault

        assertEquals(0.6f, user.resolvedOpacity(0.8f), 0.0001f)
        assertEquals(0.8f, assistant.resolvedOpacity(0.8f), 0.0001f)
        assertEquals(12, user.resolvedRadius())
        assertEquals(24, assistant.resolvedRadius())
        assertNotEquals(user.palette, assistant.palette)
    }

    @Test
    fun malformedStoredValuesAreConstrained() {
        val style = ChatBubbleStyle.userDefault.copy(opacity = 2f, radius = -3)
        assertEquals(1f, style.resolvedOpacity(0.8f), 0.0001f)
        assertEquals(0, style.resolvedRadius())
        assertEquals(1f, style.copy(opacity = Float.NaN).resolvedOpacity(0.8f), 0.0001f)
    }

    @Test
    fun everyPaletteKeepsReadableTextAtEachOpacityInLightAndDarkThemes() {
        for (scheme in listOf(lightColorScheme(), darkColorScheme())) {
            for (palette in BubblePalette.entries) {
                for (step in 1..10) {
                    val background = palette.color(scheme).copy(alpha = step / 10f).compositeOver(scheme.background)
                    val text = readableBubbleText(scheme.onBackground, background)
                    val a = text.luminance()
                    val b = background.luminance()
                    val contrast = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
                    assertTrue("$palette at $step:1 opacity has $contrast contrast", contrast >= 4.5f)
                }
            }
        }
        assertEquals(Color.Black, readableBubbleText(Color.White, Color.White))
        assertEquals(Color.White, readableBubbleText(Color.Black, Color.Black))
    }
}
