package com.app.shadetube.ui.collection

import org.junit.Test
import org.junit.Assert.*

class PlaylistCoverTest {
    @Test fun acceptsPlaylistUrisAndBareIdsOnly() {
        val id = "0123456789ABCDEFGHIJKL"
        assertEquals(id, playlistKey("spotify:playlist:$id"))
        assertEquals(id, playlistKey(id))
        for (bad in listOf("", "spotify:album:$id", "../$id", "$id?x", "local:playlist:1"))
            assertNull(playlistKey(bad))
    }
}
