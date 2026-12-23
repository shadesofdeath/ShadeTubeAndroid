package com.app.shadetube.localfiles.tags

import com.app.shadetube.localfiles.LocalEntry
import com.app.shadetube.localfiles.LocalTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagDraftTest {
    private val tags = LocalTags(title = "Song", artists = listOf("A", "B"), album = "Album", trackNumber = 3, year = 1999, genre = "Rock")
    private val shown = TagDraft.of(tags)

    @Test
    fun onlyChangedFieldsAreWritten() {
        assertEquals("A; B", shown.artists)
        assertEquals("", shown.disc)
        assertTrue(shown.editFrom(shown).isEmpty)
        // Spaces and separators that mean the same are no change.
        assertTrue(shown.copy(title = " Song ", artists = "A;B ;", track = "03").editFrom(shown).isEmpty)
        assertEquals(TagEdit(title = "New"), shown.copy(title = "New").editFrom(shown))
        assertEquals(TagEdit(artists = listOf("C")), shown.copy(artists = "C").editFrom(shown))
        assertEquals(TagEdit(artists = emptyList(), year = 0), shown.copy(artists = "", year = "").editFrom(shown))
        assertEquals(TagEdit(cover = CoverEdit.Remove), shown.editFrom(shown, CoverEdit.Remove))
    }

    @Test
    fun yearNeedsFourDigits() {
        assertTrue(shown.yearValid)
        assertTrue(shown.copy(year = "").yearValid)
        assertFalse(shown.copy(year = "19").yearValid)
        assertFalse(shown.copy(year = "0199").yearValid)
    }

    @Test
    fun fileNameIsOnlyAHint() {
        val g = TagDraft.guess(LocalEntry(path = "/m/01 - Artist - Title.mp3", name = "01 - Artist - Title.mp3", title = "ignored"))
        assertEquals("Title", g.title)
        assertEquals("Artist", g.artists)
        assertEquals("1", g.track)
    }

    @Test
    fun rebaseKeepsTheUsersChanges() {
        val now = shown.copy(title = "Other", album = "Other album")
        assertEquals(now.copy(title = "Mine"), shown.copy(title = "Mine").rebase(shown, now))
    }
}
