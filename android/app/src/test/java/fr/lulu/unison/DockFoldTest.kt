package fr.lulu.unison

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import fr.lulu.unison.ui.screens.DockFold
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Quand la barre d'onglets « Pilule » se replie. */
class DockFoldTest {
    private val fold = DockFold(CoroutineScope(Dispatchers.Unconfined), slop = 50f).apply { reduce = true; enabled = true }

    private fun scroll(consumed: Float, available: Float = 0f) {
        fold.onPostScroll(Offset(0f, consumed), Offset(0f, available), NestedScrollSource.UserInput)
    }

    @Test fun foldsGoingDownAndUnfoldsGoingUp() {
        scroll(-30f); assertFalse(fold.folded)
        scroll(-30f); assertTrue(fold.folded); assertEquals(1f, fold.fraction)
        scroll(30f); assertTrue(fold.folded)
        scroll(30f); assertFalse(fold.folded); assertEquals(0f, fold.fraction)
    }

    @Test fun aTurnStartsTheCountAgain() {
        repeat(10) { scroll(-30f); scroll(10f) }
        assertFalse(fold.folded)
    }

    /** Une page trop courte ne défile pas ; un carrousel ne défile qu'en largeur. */
    @Test fun nothingScrolledMeansNoFold() {
        scroll(0f, available = -200f)
        fold.onPostScroll(Offset(-200f, 0f), Offset.Zero, NestedScrollSource.UserInput)
        assertFalse(fold.folded)
    }

    @Test fun pullingAtTheTopUnfolds() {
        scroll(-100f)
        scroll(0f, available = 60f)
        assertFalse(fold.folded)
    }

    @Test fun turnedOffItOpensAndStaysOpen() {
        scroll(-100f)
        fold.enabled = false
        assertFalse(fold.folded)
        scroll(-100f)
        assertFalse(fold.folded)
    }
}
