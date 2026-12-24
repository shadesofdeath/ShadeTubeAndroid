package com.app.shadetube.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RomanizerTest {
    private fun r(s: String) = Romanizer.line(s)

    @Test
    fun cyrillic() {
        assertEquals("Privet, mir", r("Привет, мир"))
        assertEquals("Ya tebya lyublyu", r("Я тебя люблю"))
        assertEquals("Shchuka", r("Щука"))
        assertEquals("SHCHI", r("ЩИ"))
        assertEquals("Yizhak", r("Їжак"))
        assertEquals("Obyavlenie", r("Объявление"))
    }

    @Test
    fun greek() {
        assertEquals("Kalimera", r("Καλημέρα"))
        assertEquals("S' agapo", r("Σ' αγαπώ"))
        assertEquals("Efcharisto", r("Ευχαριστώ"))
        assertEquals("avrio", r("αύριο"))
        assertEquals("bira", r("μπίρα"))
    }

    @Test
    fun hangul() {
        assertEquals("annyeonghaseyo", r("안녕하세요"))
        assertEquals("saranghae", r("사랑해"))
        assertEquals("hangugeo", r("한국어"))
        assertEquals("gamsahamnida", r("감사합니다"))
        assertEquals("silla", r("신라"))
        assertEquals("jota", r("좋다"))
        assertEquals("dongnip", r("독립"))
        assertEquals("kkochi", r("꽃이"))
        assertEquals("neol saranghae baby", r("널 사랑해 baby"))
    }

    @Test
    fun kana() {
        assertEquals("arigatou", r("ありがとう"))
        assertEquals("kyou", r("きょう"))
        assertEquals("shashin", r("しゃしん"))
        assertEquals("gakkou", r("がっこう"))
        assertEquals("matcha", r("まっちゃ"))
        assertEquals("raamen", r("ラーメン"))
        assertEquals("faito", r("ファイト"))
        assertEquals("paatii", r("パーティー"))
        assertEquals("kin'youbi", r("きんようび"))
        assertEquals("wisukii", r("ウィスキー"))
        assertEquals("chenji", r("チェンジ"))
    }

    @Test
    fun kanjiStaysAndGetsSpaced() {
        assertEquals("君 no 名 ha", r("君の名は"))
    }

    @Test
    fun nothingToDo() {
        assertNull(r("Hello world"))
        assertNull(r("你好 世界"))
        assertNull(r(""))
        assertFalse(Romanizer.applies("Just Latin, 123"))
        assertTrue(Romanizer.applies("Latin and кириллица"))
        val l = Lyrics(lines = listOf(LyricLine(text = "one"), LyricLine(text = "два")))
        assertTrue(Romanizer.applies(l))
    }
}
