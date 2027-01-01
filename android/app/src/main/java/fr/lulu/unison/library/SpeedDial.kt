package fr.lulu.unison.library

import fr.lulu.unison.model.Track

const val SPEED_DIAL_MAX_TRACKS = 26

/** Three 3×3 pages; the first page reserves its final cell for shuffle. */
fun speedDialPages(pinned: List<Track>, suggested: List<Track>): List<List<Track?>> {
    val tracks = (pinned + suggested).distinctBy { it.id }.take(SPEED_DIAL_MAX_TRACKS)
    return List(3) { page ->
        val start = if (page == 0) 0 else 8 + (page - 1) * 9
        val cells: List<Track?> = if (page == 0) tracks.take(8) + listOf(null) else tracks.drop(start).take(9)
        (cells + List(9 - cells.size) { null })
    }
}

/** Rotation portion of Metrolist's GPL-3.0 SpeedDialRollMotion. */
fun speedDialRollRotation(progress: Float, enabled: Boolean = true): Float =
    if (enabled) progress * 360f else 0f

fun speedDialRollScale(progress: Float, enabled: Boolean = true): Float {
    if (!enabled) return 1f
    val progress = progress.coerceIn(0f, 1f)
    return if (progress <= 0.5f) 1f + progress * 18f else 19f - progress * 18f
}

/** Pip positions use the same 3×3 layout as a standard die. */
fun speedDialDicePips(face: Int): List<Int> = when (face) {
    1 -> listOf(4)
    2 -> listOf(0, 8)
    3 -> listOf(0, 4, 8)
    4 -> listOf(0, 2, 6, 8)
    5 -> listOf(0, 2, 4, 6, 8)
    6 -> listOf(0, 2, 3, 5, 6, 8)
    else -> listOf(4)
}
