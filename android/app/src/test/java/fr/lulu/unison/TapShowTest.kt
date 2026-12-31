package fr.lulu.unison

import fr.lulu.unison.ui.tap.TapDrops
import fr.lulu.unison.ui.tap.TapTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TapShowTest {
    @Test fun theCounterClimbsFasterAndFasterAndStopsOnTheScore() {
        for (score in listOf(0, 1, 42, 100)) {
            val seen = (0..700).map { TapTimeline.count(it / 100f, score) }
            assertEquals(0, seen.first())
            assertEquals(score, seen.last())
            assertEquals("ne recule jamais", seen.sorted(), seen)
            assertTrue("ne dépasse jamais", seen.max() == score)
        }
        val half = TapTimeline.count((TapTimeline.COUNT_FROM + TapTimeline.COUNT_TO) / 2, 100)
        assertTrue("lent au début : $half", half in 1..30)
    }

    @Test fun theApproachNeverPlaysTheTap() {
        assertTrue(TapTimeline.approach(0f) < -1.75f)
        assertTrue(TapTimeline.approach(1f) < 0f)
        assertEquals(TapTimeline.approach(1f), TapTimeline.approach(5f), 0f)
    }

    @Test fun theDropGrowsThenBurstsAndLeaves() {
        val drops = TapDrops()
        drops.update(TapTimeline.approach(0f), 1f, 0f)
        assertEquals("rien au bord tant que personne n'approche", 0f, drops.film, 0f)
        val far = drops.at[3]
        assertEquals("seule au milieu de l'écran", 1.1f, drops.at[1], 0.12f)
        drops.update(TapTimeline.approach(1f), 1f, 0f)
        assertTrue(drops.at[3] > far && drops.film > 0.5f)
        assertTrue("collée au bord haut", drops.at[1] < 0.2f)
        drops.update(0.6f, 1f, 0f)
        assertEquals("la grosse goutte a éclaté", 0f, drops.at[3], 1e-4f)
        assertTrue((2..11).all { drops.at[it * 4 + 3] > 0f })
        drops.update(1.5f, 1f, 0f)
        assertTrue(drops.at.all { it == 0f })
        for (i in -200..800) { drops.update(i / 100f, i / 50f, 1f); assertTrue(drops.at.all(Float::isFinite) && drops.melt > 0f) }
    }
}
