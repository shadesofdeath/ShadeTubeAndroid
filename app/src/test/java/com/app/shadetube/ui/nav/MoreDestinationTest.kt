package com.app.shadetube.ui.nav

import com.app.shadetube.library.CollectionKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoreDestinationTest {
    @Test
    fun moreMenuEntriesAndTheirSubpagesBelongToMore() {
        listOf(
            Screen.LocalFiles, Screen.TagEditor("local:1"), Screen.TagBatch(listOf("local:1")), Screen.Downloads,
            Screen.Broadcast(BroadcastTab.Radio), Screen.RadioList(RadioListKind.Top),
            Screen.Broadcast(BroadcastTab.Podcasts), Screen.PodcastShow("1"), Screen.PodcastEpisode("1"),
            Screen.Settings(), Screen.Settings(SettingsSection.Downloads), Screen.Equalizer, Screen.Blocklist,
        ).forEach { assertTrue("$it", it.isMoreDestination) }
    }

    /** These must survive a tab change: they are part of the tab's own back stack. */
    @Test
    fun tabContentDoesNotBelongToMore() {
        listOf(
            Screen.Home, Screen.Search, Screen.Library("folder"), Screen.Collection(CollectionKind.Album, "1"),
            Screen.Artist("1"), Screen.SmartList("1"), Screen.HomeSection("1"), Screen.Profile, Screen.Stats, Screen.Import(),
        ).forEach { assertFalse("$it", it.isMoreDestination) }
    }
}
