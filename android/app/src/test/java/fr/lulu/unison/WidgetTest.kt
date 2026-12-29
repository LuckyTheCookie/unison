package fr.lulu.unison

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import fr.lulu.unison.ui.theme.Look
import fr.lulu.unison.widget.WidgetColors
import fr.lulu.unison.library.SmartPlaylist
import fr.lulu.unison.model.PlayAnchor
import fr.lulu.unison.model.QueueItem
import fr.lulu.unison.model.SessionSnapshot
import fr.lulu.unison.model.Track
import fr.lulu.unison.widget.ListTile
import fr.lulu.unison.widget.PlayerWidgetState
import fr.lulu.unison.widget.WidgetArt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetTest {
    private fun item(id: String) = QueueItem("u$id", Track(id, "Titre $id", "Artiste"), "me")

    @Test fun showsTheTrackAndWhatFollows() {
        val s = SessionSnapshot(queue = (1..8).map { item("$it") }, anchor = PlayAnchor(item = item("now"), playing = true))
        val state = PlayerWidgetState.of(s, setOf("now"))
        assertEquals("now", state.track?.id)
        assertTrue(state.playing && state.favorite && state.canSkip)
        assertEquals(listOf("u1", "u2", "u3", "u4"), state.next.map { it.uid })
        assertFalse(PlayerWidgetState.of(s.copy(queue = emptyList()), emptySet()).canSkip)
        assertNull(PlayerWidgetState.of(SessionSnapshot(queue = s.queue), emptySet()).track)
    }

    @Test fun tilesFollowWhatExists() {
        assertTrue(ListTile.all(false, emptySet()).isEmpty())
        assertEquals(listOf("favorites", "month", "night"), ListTile.all(true, listOf(SmartPlaylist.Month, SmartPlaylist.Night)).map { it.key })
    }

    /** Le texte blanc doit rester lisible, même sur une pochette toute blanche. */
    @Test fun backdropStaysDark() {
        val white = IntArray(64) { -1 }.also(WidgetArt::darken)
        assertTrue(white.all { WidgetArt.luma(it) <= WidgetArt.MAX_LUMA + 0.01f })
        val mixed = IntArray(64) { if (it % 2 == 0) -1 else 0xFF102040.toInt() }.also(WidgetArt::darken)
        assertTrue(mixed.map(WidgetArt::luma).average() <= WidgetArt.MEAN_LUMA + 0.02)
        val black = IntArray(4) { 0xFF000000.toInt() }.also(WidgetArt::darken)
        assertTrue(black.all { it == 0xFF000000.toInt() })
    }

    /** Material 3 : du texte lisible quelle que soit la pochette ; rien de tout ça dans l'habillage d'Unison. */
    @Test fun materialColorsStayReadable() {
        assertNull(WidgetColors.of(Look(material3 = false), 0))
        fun contrast(a: Int, b: Int) = (Color(a).luminance() to Color(b).luminance()).let { (x, y) -> (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f) }
        for (hue in 0 until 360 step 15) {
            val c = WidgetColors.of(Look(material3 = true), Color.hsv(hue.toFloat(), 0.8f, 0.8f).toArgb())!!
            for ((fill, on) in c.tiles + (c.background to c.text) + (c.decor to c.text) + (c.panel to c.onPanel)) assertTrue("teinte $hue : ${contrast(fill, on)}", contrast(fill, on) >= 4.5f)
        }
    }

    @Test fun blurKeepsAFlatColor() {
        val n = 8
        val flat = IntArray(n * n) { 0xFF336699.toInt() }.also { WidgetArt.blur(it, n, 3) }
        assertTrue(flat.all { it == 0xFF336699.toInt() })
    }
}
