package com.app.shadetube.ui.nowplaying

import com.app.shadetube.playback.CurrentSource
import com.app.shadetube.playback.Status
import com.app.shadetube.youtube.Match
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceChipTest {
    private fun kind(src: CurrentSource, item: ItemKind = ItemKind.Song, status: Status = Status.Playing) =
        NowPlayingTexts.chipKind(src, status, item)

    private fun youtube(score: Double, manual: Boolean = false) = CurrentSource(match = Match("v", score = score, manual = manual), bitrateKbps = 320)

    @Test
    fun aMatchIsDoubtfulBelow70() {
        assertEquals(SourceChipKind.Normal, kind(youtube(94.0)))
        assertEquals(SourceChipKind.Normal, kind(youtube(70.0)))
        assertEquals(SourceChipKind.Normal, kind(youtube(69.6))) // the sheet shows 70 %
        assertEquals(SourceChipKind.Doubtful, kind(youtube(69.4)))
    }

    @Test
    fun aVersionTheUserChoseIsNeverDoubtful() {
        assertEquals(SourceChipKind.Normal, kind(youtube(12.0, manual = true)))
    }

    @Test
    fun aSongWithoutAMatchCanStillBeFixed() {
        assertEquals(SourceChipKind.Searching, kind(CurrentSource(), status = Status.Resolving))
        assertEquals(SourceChipKind.Choose, kind(CurrentSource(), status = Status.Paused))
    }

    @Test
    fun filesAndPodcastsOnlyShowTheirFormat() {
        assertEquals(SourceChipKind.Info, kind(CurrentSource(local = true)))
        assertEquals(SourceChipKind.Info, kind(CurrentSource(local = true, match = Match("v", score = 40.0))))
        assertEquals(SourceChipKind.Info, kind(CurrentSource(direct = true)))
        assertEquals(SourceChipKind.Info, kind(CurrentSource(), ItemKind.Episode))
    }

    @Test
    fun liveRadioHasNone() {
        assertNull(kind(CurrentSource(), ItemKind.Station))
        assertNull(kind(CurrentSource(live = true)))
    }
}
