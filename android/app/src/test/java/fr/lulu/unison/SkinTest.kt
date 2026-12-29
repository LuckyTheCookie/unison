package fr.lulu.unison

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.materialkolor.hct.Hct
import fr.lulu.unison.ui.theme.CoverSeed
import fr.lulu.unison.ui.theme.Skin
import fr.lulu.unison.ui.theme.Symbols
import fr.lulu.unison.ui.theme.UNISON_SEED
import fr.lulu.unison.ui.theme.expressiveSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class SkinTest {
    /** L'identité d'Unison : ces valeurs ne changent pas parce qu'un autre habillage existe. */
    @Test
    fun classicSkinIsUnchanged() {
        val s = Skin.Classic
        assertFalse(s.expressive)
        assertEquals(
            listOf(
                0xFF000000, 0xFF0A0A0A, 0xFF141414, 0xFF1A1A1A, 0xFFFFFFFF, 0xB3FFFFFF, 0x8CFFFFFF, 0x0AFFFFFF, 0x12FFFFFF, 0x1AFFFFFF,
                0x24FFFFFF, 0x14FFFFFF, 0xC7161618, 0xF2121214, 0xFFC9A5FF, 0xFF000000, 0xFFFF6B6B, 0xFFE6E6EA, 0xFF000000,
            ).map { Color(it) },
            with(s.ink) {
                listOf(
                    canvas, surface, elevated, panel, primary, secondary, tertiary, fillSubtle, fill, fillHover,
                    fillStrong, hairline, glass, sheet, accent, onAccent, danger, buttonBg, buttonText,
                )
            },
        )
        with(s.radius) { assertEquals(listOf(10, 12, 16, 20).map { RoundedCornerShape(it.dp) }, listOf(control, item, art, panel)) }
        with(s.type) {
            assertEquals(
                listOf(12, 14, 14, 15, 17, 20, 22, 30, 15, 22, 15, 26, 12).map { it.sp },
                listOf(caption, body, label, row, title, heading, section, hero, button, playerTitle, playerArtist, lyric, time).map { it.fontSize },
            )
        }
    }

    @Test
    fun classicIsTheDefault() {
        assertFalse(fr.lulu.unison.data.Settings().material3)
        assertEquals(Skin.Classic, Skin.current)
    }

    /** Quelle que soit la pochette, tout texte se lit : au moins 4,5:1 sur chaque fond où l'app le pose. */
    @Test
    fun textStaysReadableForEveryCover() {
        val seeds = (0 until 360 step 15).flatMap { hue -> listOf(16.0, 40.0, 100.0).flatMap { c -> listOf(25.0, 60.0, 90.0).map { t -> Hct.from(hue.toDouble(), c, t).toInt() } } } + UNISON_SEED
        val failures = seeds.flatMap { seed ->
            val skin = expressiveSkin(seed)
            val i = skin.ink
            val c = skin.scheme
            val surfaces = listOf(i.canvas, i.surface, i.elevated, i.panel, i.fill, i.fillHover, i.fillStrong, i.sheet, i.glass)
            val pairs = surfaces.flatMap { bg -> listOf(i.primary, i.secondary, i.tertiary, i.accent, i.danger).map { it to bg } } + listOf(
                i.buttonText to i.buttonBg, i.onAccent to i.accent, c.onPrimaryContainer to c.primaryContainer,
                c.onSecondaryContainer to c.secondaryContainer, c.onTertiaryContainer to c.tertiaryContainer, c.onTertiary to c.tertiary, c.onSecondary to c.secondary,
            )
            pairs.mapNotNull { (fg, bg) -> contrast(fg.compositeOver(bg), bg).takeIf { it < 4.5f }?.let { "%08X : %.2f".format(seed, it) } }
        }
        assertTrue("${failures.size} couples illisibles, dont ${failures.take(5)}", failures.isEmpty())
    }

    @Test
    fun aGreyCoverFallsBackToUnisonPurple() {
        assertEquals(UNISON_SEED, CoverSeed.of(IntArray(0)))
        assertEquals(UNISON_SEED, CoverSeed.of(IntArray(4096) { val g = it % 256; (0xFF shl 24) or (g shl 16) or (g shl 8) or g }))
    }

    @Test
    fun aColorfulCoverGivesItsColor() {
        val seed = CoverSeed.of(IntArray(4096) { if (it % 3 == 0) 0xFF101010.toInt() else 0xFFE0322B.toInt() })
        assertTrue("teinte ${Hct.fromInt(seed).hue}", Hct.fromInt(seed).hue.let { it < 45 || it > 345 })
    }

    @Test
    fun everyIconHasABoldVersion() {
        val icons = R.drawable::class.java.fields.filter { it.name.startsWith("ic_") && it.name !in setOf("ic_launcher_background", "ic_launcher_foreground", "ic_notification") }
        assertTrue(icons.size > 60)
        icons.forEach { assertNotEquals("${it.name} n'a pas d'équivalent dans Symbols.kt", it.getInt(null), Symbols.bold(it.getInt(null))) }
    }

    private fun contrast(a: Color, b: Color): Float = (max(a.luminance(), b.luminance()) + 0.05f) / (min(a.luminance(), b.luminance()) + 0.05f)
}
