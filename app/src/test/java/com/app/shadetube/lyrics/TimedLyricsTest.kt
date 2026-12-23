package com.app.shadetube.lyrics

import org.junit.Assert.*
import org.junit.Test

class TimedLyricsTest {
    @Test fun timedLines() {
        val xml = """<tt><body dur="3:10"><p begin="0:03.2"><span>Hello</span> there</p><p begin="10s">Again</p></body></tt>"""
        val lines = TimedFallback.parse(xml, 190)!!.lines
        assertEquals("Hello there", lines.first().text)
        assertEquals(3200, lines.first().timeMs)
        assertNull(TimedFallback.parse(xml, 250))
        assertNull(TimedFallback.parse("<!DOCTYPE tt>" + xml, 190))
    }
}
