package fr.lulu.unison.ui.tap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import fr.lulu.unison.offline.OfflineArt
import fr.lulu.unison.youtube.YtParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** La planche de pochettes lue par le shader : huit à soi en haut, huit à l'autre en bas. */
internal object TapCovers {
    private const val TILE = 128
    private const val EACH = 8

    suspend fun sheet(context: Context, mine: List<String>, theirs: List<String>, rose: Boolean): BitmapShader = withContext(Dispatchers.Default) {
        coroutineScope {
            val (a, b) = listOf(mine, theirs).map { urls -> async { urls.take(EACH).map { async { load(context, it) } }.awaitAll().filterNotNull() } }.awaitAll()
            val sheet = createBitmap(TILE * 4, TILE * 4)
            val canvas = Canvas(sheet)
            half(canvas, a, 0, rose)
            half(canvas, b, 2, !rose)
            BitmapShader(sheet, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
        }
    }

    private fun half(canvas: Canvas, covers: List<Bitmap>, row: Int, rose: Boolean) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until EACH) {
            val x = i % 4 * TILE
            val y = (row + i / 4) * TILE
            val tile = Rect(x, y, x + TILE, y + TILE)
            if (covers.isEmpty()) {
                // Rien encore, ou pas de réseau : des dégradés aux couleurs de chacun.
                paint.shader = LinearGradient(x.toFloat(), y.toFloat(), x + TILE.toFloat(), y + TILE.toFloat(), tint(rose, i), tint(rose, i + 3), Shader.TileMode.CLAMP)
                canvas.drawRect(tile, paint)
            } else {
                val cover = covers[i % covers.size]
                val side = minOf(cover.width, cover.height)
                val left = (cover.width - side) / 2
                val top = (cover.height - side) / 2
                paint.shader = null
                canvas.drawBitmap(cover, Rect(left, top, left + side, top + side), tile, paint)
            }
        }
    }

    private fun tint(rose: Boolean, i: Int): Int =
        android.graphics.Color.HSVToColor(floatArrayOf(((if (rose) 330f else 205f) + i * 11) % 360, 0.72f, 0.35f + 0.09f * (i % 6)))

    private suspend fun load(context: Context, url: String): Bitmap? = withTimeoutOrNull(6_000) {
        val request = ImageRequest.Builder(context).data(OfflineArt[url] ?: YtParser.resize(url, 226)).size(TILE).allowHardware(false).build()
        ((SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image)?.toBitmap()
    }
}
