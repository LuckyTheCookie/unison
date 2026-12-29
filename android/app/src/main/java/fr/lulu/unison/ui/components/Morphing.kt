package fr.lulu.unison.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import fr.lulu.unison.ui.LocalReduceMotion
import fr.lulu.unison.ui.kawarp.rememberPowerSave
import kotlinx.coroutines.delay

/** [morph] à mi-chemin ([progress] de 0 à 1) entre ses deux formes, étirée à la taille de ce qu'elle découpe. */
class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(morph.scaledTo(size, progress))

    // Un calque ne refait son découpage que si la forme change vraiment.
    override fun equals(other: Any?) = other is MorphShape && other.morph === morph && other.progress == progress
    override fun hashCode() = 31 * System.identityHashCode(morph) + progress.hashCode()
}

private fun Morph.scaledTo(size: Size, progress: Float): Path =
    toPath(progress, Path()).apply { transform(Matrix().apply { scale(size.width, size.height) }) }

/**
 * Angle qui avance d'un tour toutes les [periodMs], tant que [running] et que l'écran est visible. À lire dans un
 * `graphicsLayer` : la rotation ne redessine rien, elle ne fait que tourner un calque.
 */
@Composable
fun rememberSpin(running: Boolean, periodMs: Int): State<Float> {
    val angle = remember { mutableFloatStateOf(0f) }
    val on = running && !LocalReduceMotion.current && !rememberPowerSave()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(on, periodMs) {
        if (!on) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                // Entre -180 et 180 : à l'arrêt, le retour à plat prend le chemin le plus court.
                val next = angle.floatValue + (now - last) / 1_000_000f * 360f / periodMs
                angle.floatValue = if (next > 180f) next - 360f else next
                last = now
            }
        }
    }
    return angle
}

/**
 * Vitesse de la vague d'une barre ondulée. Material la fait avancer sans fin, même plate : elle redessinerait l'écran
 * en pause pour rien. On l'arrête donc, une fois la vague aplatie.
 */
@Composable
fun waveSpeed(flat: Boolean, speed: Dp): Dp {
    var moving by remember { mutableStateOf(!flat) }
    LaunchedEffect(flat) {
        if (flat) delay(900)
        moving = !flat
    }
    return if (moving) speed else 0.dp
}

/** Une forme pleine qui se change en la suivante quand [shape] change, et que [turn] fait tourner. */
@Composable
fun MorphingShape(shape: RoundedPolygon, color: () -> Color, modifier: Modifier = Modifier, turn: () -> Float = { 0f }) {
    val reduce = LocalReduceMotion.current
    var morph by remember { mutableStateOf(Morph(shape, shape)) }
    var shown by remember { mutableStateOf(shape) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(shape) {
        if (shape === shown) return@LaunchedEffect
        morph = Morph(shown, shape)
        shown = shape
        if (reduce) { progress.snapTo(1f); return@LaunchedEffect }
        progress.snapTo(0f)
        progress.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 90f))
    }
    Canvas(modifier.graphicsLayer { rotationZ = turn() }) { drawPath(morph.scaledTo(size, progress.value), color()) }
}
