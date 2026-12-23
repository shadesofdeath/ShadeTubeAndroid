package com.app.shadetube.ui.nowplaying

import com.app.shadetube.playback.CurrentSource
import com.app.shadetube.playback.Status
import com.app.shadetube.youtube.Match
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceStateTest {
    private fun kind(src: CurrentSource, item: ItemKind = ItemKind.Song, status: Status = Status.Playing) =
        NowPlayingTexts.sourceState(src, status, item)

    private fun youtube(score: Double, manual: Boolean = false) = CurrentSource(match = Match("v", score = score, manual = manual), bitrateKbps = 320)

    @Test
    fun aMatchIsDoubtfulBelow70() {
        assertEquals(SourceState.Normal, kind(youtube(94.0)))
        assertEquals(SourceState.Normal, kind(youtube(70.0)))
        assertEquals(SourceState.Normal, kind(youtube(69.6))) // the sheet shows 70 %
        assertEquals(SourceState.Doubtful, kind(youtube(69.4)))
    }

    @Test
    fun aVersionTheUserChoseIsNeverDoubtful() {
        assertEquals(SourceState.Normal, kind(youtube(12.0, manual = true)))
    }

    @Test
    fun aSongWithoutAMatchCanStillBeFixed() {
        assertEquals(SourceState.Searching, kind(CurrentSource(), status = Status.Resolving))
        assertEquals(SourceState.Choose, kind(CurrentSource(), status = Status.Paused))
    }

    @Test
    fun filesOnlyShowTheirFormat() {
        assertEquals(SourceState.Info, kind(CurrentSource(local = true)))
        assertEquals(SourceState.Info, kind(CurrentSource(local = true, match = Match("v", score = 40.0))))
    }

    @Test
    fun podcastsAndLiveRadioHaveNone() {
        assertNull(kind(CurrentSource(direct = true)))
        assertNull(kind(CurrentSource(), ItemKind.Episode))
        assertNull(kind(CurrentSource(local = true), ItemKind.Episode))
        assertNull(kind(CurrentSource(), ItemKind.Station))
        assertNull(kind(CurrentSource(live = true)))
    }

    @Test
    fun lyricsButton() {
        assertEquals(LyricsButton.Available, lyricsButton(ItemKind.Song, LyricsUi.Loading))
        assertEquals(LyricsButton.Missing, lyricsButton(ItemKind.LocalFile, LyricsUi.NotFound))
        assertEquals(LyricsButton.Missing, lyricsButton(ItemKind.Song, LyricsUi.Disabled))
        assertEquals(LyricsButton.Hidden, lyricsButton(ItemKind.Episode, LyricsUi.NotFound))
        assertEquals(LyricsButton.Hidden, lyricsButton(ItemKind.Station, LyricsUi.Station))
    }
}
