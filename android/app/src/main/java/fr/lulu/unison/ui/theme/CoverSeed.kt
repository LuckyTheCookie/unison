package fr.lulu.unison.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import fr.lulu.unison.offline.OfflineArt
import fr.lulu.unison.youtube.YtParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** La couleur dominante d'une pochette, d'où vient toute la palette de l'habillage Material 3. */
object CoverSeed {
    private const val SIZE = 96

    /** Sous cette vivacité, la pochette est tenue pour grise. */
    private const val MIN_CHROMA = 14.0

    private val known = LruCache<String, Int>(64)

    /** La couleur la plus marquante de [pixels] (ARGB) ; le violet d'Unison s'il n'y a que du gris. */
    fun of(pixels: IntArray): Int {
        if (pixels.isEmpty()) return UNISON_SEED
        val best = Score.score(QuantizerCelebi.quantize(pixels, 64), desired = 1, fallbackColorArgb = UNISON_SEED).firstOrNull() ?: return UNISON_SEED
        return if (Hct.fromInt(best).chroma < MIN_CHROMA) UNISON_SEED else best
    }

    /** Celle de la pochette [url] ; le violet d'Unison si l'image manque. */
    suspend fun load(context: Context, url: String?): Int {
        if (url.isNullOrBlank()) return UNISON_SEED
        known[url]?.let { return it }
        return withContext(Dispatchers.Default) {
            // Même adresse que la petite pochette du mini-lecteur : l'image vient du cache.
            val request = ImageRequest.Builder(context).data(OfflineArt[url] ?: YtParser.resize(url, 120)).size(SIZE).allowHardware(false).build()
            val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image ?: return@withContext UNISON_SEED
            of(pixels(image.toBitmap())).also { known.put(url, it) }
        }
    }

    private fun pixels(bitmap: Bitmap): IntArray {
        val small = Bitmap.createScaledBitmap(bitmap, SIZE, SIZE, true)
        return IntArray(SIZE * SIZE).also { small.getPixels(it, 0, SIZE, 0, 0, SIZE, SIZE) }
    }
}

/** Choisit l'habillage d'après les réglages et la pochette en cours. */
class SkinController(private val context: Context, private val scope: CoroutineScope) {
    private val _ready = MutableStateFlow(false)

    /** Le réglage a été lu : l'app peut se montrer sans changer d'allure juste après. */
    val ready: StateFlow<Boolean> = _ready

    fun start(look: Flow<Look>, cover: Flow<String?>) {
        scope.launch {
            combine(look.distinctUntilChanged(), cover.distinctUntilChanged()) { a, b -> a to b }.collectLatest { (chosen, url) ->
                if (!chosen.material3) Skin.current = skinFor(chosen, UNISON_SEED)
                else {
                    // Tout de suite en Material 3 ; la couleur suit dès que la pochette est lue.
                    if (!Skin.current.expressive) Skin.current = skinFor(chosen, UNISON_SEED)
                    _ready.value = true
                    val seed = CoverSeed.load(context, url)
                    Skin.current = withContext(Dispatchers.Default) { skinFor(chosen, seed) }
                }
                _ready.value = true
            }
        }
    }
}
