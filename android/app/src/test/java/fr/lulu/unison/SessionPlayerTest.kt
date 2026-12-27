package fr.lulu.unison

import androidx.media3.common.C
import androidx.media3.common.Player
import fr.lulu.unison.model.PlayAnchor
import fr.lulu.unison.model.QueueItem
import fr.lulu.unison.model.SessionSnapshot
import fr.lulu.unison.model.Track
import fr.lulu.unison.playback.SessionPlayer
import fr.lulu.unison.session.Cmd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionPlayerTest {
    private fun item(id: String) = QueueItem(uid = id, track = Track(id = id, title = id, artist = "", cover = "", durationMs = 1000), addedBy = "")
    private fun session(n: Int) = SessionSnapshot(anchor = PlayAnchor(item = item("now")), queue = (1..n).map { item("q$it") })

    @Test fun theWholeQueueIsShownUpToALimit() {
        assertEquals((1..40).map { "q$it" }, SessionPlayer.upcoming(session(40)).map { it.uid })
        assertEquals(SessionPlayer.MAX_SHOWN, SessionPlayer.upcoming(session(300)).size)
        // Deux lignes de même identifiant feraient planter le lecteur.
        val twice = session(2).let { it.copy(queue = it.queue + it.queue + item("now")) }
        assertEquals(listOf("q1", "q2"), SessionPlayer.upcoming(twice).map { it.uid })
    }

    @Test fun touchingAQueuedTrackPlaysIt() {
        val s = session(3)
        assertEquals(Cmd.PlayNow("q2"), SessionPlayer.seek(s, 2, C.TIME_UNSET, Player.COMMAND_SEEK_TO_MEDIA_ITEM))
        assertNull(SessionPlayer.seek(s, 9, 0, Player.COMMAND_SEEK_TO_MEDIA_ITEM))
        assertEquals(Cmd.Seek(5_000), SessionPlayer.seek(s, 0, 5_000, Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
        assertEquals(Cmd.Skip, SessionPlayer.seek(s, 1, 0, Player.COMMAND_SEEK_TO_NEXT))
        assertEquals(Cmd.Previous, SessionPlayer.seek(s, C.INDEX_UNSET, 0, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
    }
}
