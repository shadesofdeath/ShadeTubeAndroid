package com.app.shadetube.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverBackdropTest {
    private val covers = mapOf(
        "white" to Color.White, "black" to Color.Black, "grey" to Color(0xFF808080), "light grey" to Color(0xFFD0D0D0),
        "red" to Color.Red, "yellow" to Color.Yellow, "blue" to Color.Blue, "green" to Color.Green, "pink" to Color(0xFFFFB0D0),
    )
    private val accents = listOf(null, Color.Red, Color.Yellow, Color(0xFF2A8C86), Color(0xFF6A58C2), Color(0xFFF0B35A))

    private fun check(dark: Boolean) {
        val surface = if (dark) ShadeDark.surface0 else ShadeLight.surface0
        val text = if (dark) ShadeDark.text2 else ShadeLight.text2
        val fallback = if (dark) ShadeDark.accentFallback else ShadeLight.accentFallback
        for (raw in accents) for (base in listOf(0.70f, 0.78f)) {
            val glow = clampAccent(raw, dark, fallback).copy(alpha = 0.35f)
            val sets = covers.mapValues { listOf(it.value) } + mapOf("none" to emptyList(), "unknown" to CoverBackdrop.UNKNOWN)
            for ((name, tones) in sets) {
                val levels = CoverBackdrop.levels(tones, surface, glow, text, base)
                assertTrue("$name $levels", levels.scrim >= base && levels.glow in 0f..1f)
                for (tone in tones.ifEmpty { listOf(surface) }) {
                    val c = contrastRatio(text, CoverBackdrop.behindText(tone, surface, glow, levels))
                    assertTrue("dark=$dark cover=$name accent=$raw: $c at $levels", c >= CoverBackdrop.MIN_CONTRAST)
                }
            }
        }
    }

    @Test
    fun secondaryTextIsReadableOnEveryCoverInTheDarkTheme() = check(dark = true)

    @Test
    fun secondaryTextIsReadableOnEveryCoverInTheLightTheme() = check(dark = false)

    @Test
    fun coversThatAreFineKeepTheUsualLook() {
        val glow = clampAccent(null, true, ShadeDark.accentFallback).copy(alpha = 0.10f)
        assertEquals(
            BackdropLevels(0.70f, 1f),
            CoverBackdrop.levels(listOf(Color.Black), ShadeDark.surface0, glow, ShadeDark.text2, 0.70f),
        )
    }

    @Test
    fun averagesEachPartOfTheCover() {
        val b = 0xFF000000.toInt()
        val w = 0xFFFFFFFF.toInt()
        // left half black, right half white
        val px = IntArray(16) { if (it % 4 < 2) b else w }
        assertEquals(listOf(Color.Black, Color.White, Color.Black, Color.White), CoverBackdrop.average(px, 4, 4, 2))
        assertEquals(1, CoverBackdrop.average(intArrayOf(w), 1, 1, 8).size)
    }
}
