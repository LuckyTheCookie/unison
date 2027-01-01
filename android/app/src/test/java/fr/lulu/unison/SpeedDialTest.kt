package fr.lulu.unison

import fr.lulu.unison.library.speedDialPages
import fr.lulu.unison.library.speedDialDicePips
import fr.lulu.unison.library.speedDialRollRotation
import fr.lulu.unison.library.speedDialRollScale
import fr.lulu.unison.data.Settings
import fr.lulu.unison.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedDialTest {
    private fun track(id: Int) = Track("$id", "Track $id", "Artist")

    @Test
    fun `pinned tracks lead, duplicates are removed, and shuffle is last on page one`() {
        val pinned = track(1)
        val pages = speedDialPages(listOf(pinned), listOf(pinned, track(2)))

        assertSame(pinned, pages.first().first())
        assertEquals("2", pages.first()[1]?.id)
        assertNull(pages.first()[8])
        assertEquals(9, pages.first().size)
    }

    @Test
    fun `suggestions fill up to three fixed 3 by 3 pages`() {
        val pages = speedDialPages(emptyList(), (1..20).map(::track))

        assertEquals(3, pages.size)
        assertTrue(pages.all { it.size == 9 })
        assertEquals("9", pages[1][0]?.id)
        assertEquals("18", pages[2][0]?.id)
        assertEquals("20", pages[2][2]?.id)
        assertNull(pages[2][3])
    }

    @Test
    fun `dial always has three fixed 3 by 3 pages`() {
        assertTrue(Settings().speedDial)
        assertEquals(3, speedDialPages(emptyList(), emptyList()).size)
        assertEquals(3, speedDialPages(emptyList(), (1..40).map(::track)).size)
        assertEquals(26, speedDialPages((1..30).map(::track), emptyList()).flatten().filterNotNull().size)
    }

    @Test
    fun `dice pip rotation follows roll progress`() {
        assertEquals(90f, speedDialRollRotation(0.25f), 0.001f)
        assertEquals(0f, speedDialRollRotation(0.25f, enabled = false), 0f)
    }

    @Test
    fun `dice pips zoom out of view then return`() {
        assertEquals(1f, speedDialRollScale(0f), 0f)
        assertEquals(5.5f, speedDialRollScale(0.25f), 0.001f)
        assertEquals(10f, speedDialRollScale(0.5f), 0f)
        assertEquals(5.5f, speedDialRollScale(0.75f), 0.001f)
        assertEquals(1f, speedDialRollScale(1f), 0f)
        assertEquals(1f, speedDialRollScale(0.5f, enabled = false), 0f)
    }

    @Test
    fun `dice faces use standard pip layouts`() {
        assertEquals(listOf(4), speedDialDicePips(1))
        assertEquals(listOf(0, 8), speedDialDicePips(2))
        assertEquals(listOf(0, 4, 8), speedDialDicePips(3))
        assertEquals(listOf(0, 2, 6, 8), speedDialDicePips(4))
        assertEquals(listOf(0, 2, 4, 6, 8), speedDialDicePips(5))
        assertEquals(listOf(0, 2, 3, 5, 6, 8), speedDialDicePips(6))
    }
}
