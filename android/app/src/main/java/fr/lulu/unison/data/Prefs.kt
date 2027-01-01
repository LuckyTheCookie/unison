package fr.lulu.unison.data

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import fr.lulu.unison.R
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.library.SPEED_DIAL_MAX_TRACKS
import fr.lulu.unison.model.Track
import fr.lulu.unison.session.GuestKey
import fr.lulu.unison.session.JoinRequests
import fr.lulu.unison.session.TrustedGuests
import fr.lulu.unison.youtube.Quality
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import fr.lulu.unison.ui.theme.AppFont
import fr.lulu.unison.ui.theme.TabBarStyle
import fr.lulu.unison.ui.theme.Look
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import java.util.UUID
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val speedDialJson = Json { ignoreUnknownKeys = true }

data class Profile(val deviceId: String, val name: String, val color: Int)

data class Settings(
    val quality: Quality = Quality.HIGH,
    val cacheMb: Int = 512,
    val normalizeVolume: Boolean = true,
    val animatedBackground: Boolean = true,
    /** Pochette du lecteur bord à bord ; sinon, centrée avec des marges. */
    val classicFullCover: Boolean = true,
    /** La même chose en Material 3, où la pochette est d'habitude découpée dans une forme. */
    val materialFullCover: Boolean = false,
    /** Les téléchargements attendent le Wi-Fi (ou un réseau non facturé). */
    val downloadWifiOnly: Boolean = true,
    /** La radio automatique glisse des titres des artistes suivis. */
    val preferMyArtists: Boolean = true,
    /** Speed dial YouTube Music sur l'accueil. */
    val speedDial: Boolean = true,
    /** Renfort des graves, propre à ce téléphone (jamais partagé en session). */
    val bassBoostOn: Boolean = false,
    /** Niveau du renfort, 1 à 5, gardé quand on le coupe. */
    val bassLevel: Int = 3,
    /** Choix d'une version où une seule source servait, à reprendre une fois (voir [clearActiveSource]) ; sinon null. */
    val activeSource: String? = null,
    /** Un titre absent des sources activées (ou en panne) se lit sur YouTube Music. */
    val fallbackToYouTube: Boolean = true,
    /** Réduire les animations du lecteur : pochette, barre, paroles et reflets passent sans transition. */
    val reduceMotion: Boolean = false,
    /** Habillage Material 3 Expressive, à la place de l'allure d'Unison. */
    val material3: Boolean = false,
    /** Police de toute l'app. */
    val font: AppFont = AppFont.THEME,
    /** Icônes grasses ; null : celles de l'habillage. */
    val boldIcons: Boolean? = null,
    /** Barre d'onglets en Material 3. */
    val tabBar: TabBarStyle = TabBarStyle.PILL,
    /** Dossiers du téléphone dont la musique apparaît dans « Mes fichiers » (« Music/ », « Download/Rap/ »…). */
    val localFolders: Set<String> = emptySet(),
    /** Compléter la pochette, l'artiste ou l'album qui manquent à un fichier d'après YouTube Music. */
    val enrichLocal: Boolean = true,
    /** Faux tant que les réglages enregistrés n'ont pas été lus : ce sont alors ceux d'origine. */
    val loaded: Boolean = false,
) {
    val look: Look get() = Look(material3, font, boldIcons)

    /** Pochette bord à bord dans l'habillage choisi : chacun garde son réglage. */
    val fullCover: Boolean get() = if (material3) materialFullCover else classicFullCover

    /** Niveau appliqué : 0 quand le renfort est coupé. */
    val bassBoost: Int get() = if (bassBoostOn) bassLevel.coerceIn(1, 5) else 0
}

private val Context.store by preferencesDataStore("profile")

/** Dernières recherches, montrées quand le champ est vide. */
object RecentSearches {
    private const val MAX = 8

    /** Ajoute [query] en tête, sans doublon (casse ignorée) ; les plus anciennes sortent de la liste. */
    fun add(list: List<String>, query: String): List<String> {
        val q = query.trim().replace(Regex("\\s+"), " ")
        return if (q.isEmpty()) list else (listOf(q) + list.filterNot { it.equals(q, ignoreCase = true) }).take(MAX)
    }
}

/** Profil (nom et couleur vus par les autres) et réglages de l'app. */
private const val GUEST_KEY = "unison_guest"

class Prefs(private val context: Context) : TrustedGuests {
    /** Ancien emplacement de l'identifiant : effacé à la première occasion (il partait avec les sauvegardes). */
    private val kId = stringPreferencesKey("device_id")

    /**
     * Identifiant de ce téléphone dans les sessions. Gardé hors de la sauvegarde Android : deux téléphones
     * restaurés depuis la même sauvegarde ne doivent pas se présenter sous la même identité.
     */
    val deviceId: String by lazy {
        val file = File(context.noBackupFilesDir, "device_id")
        runCatching { file.readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: UUID.randomUUID().toString().take(12).also { id -> runCatching { file.writeText(id) } }
    }

    /** Fait reconnaître ce téléphone par ceux qui l'ont déjà laissé entrer. La clé privée ne sort pas du coffre d'Android ; sans lui, on redemande. */
    val guestKey: GuestKey? by lazy {
        runCatching {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (!store.containsAlias(GUEST_KEY)) KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
                initialize(
                    KeyGenParameterSpec.Builder(GUEST_KEY, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256).build(),
                )
                generateKeyPair()
            }
            GuestKey(Base64.getEncoder().encodeToString(store.getCertificate(GUEST_KEY).publicKey.encoded), store.getKey(GUEST_KEY, null) as PrivateKey)
        }.onFailure { Log.w("UnisonPrefs", "clé d'invité", it) }.getOrNull()
    }

    private val kTrusted = stringSetPreferencesKey("trusted_guests")
    override suspend fun knows(print: String) = print in context.store.data.first()[kTrusted].orEmpty()
    override suspend fun trust(print: String) { context.store.edit { it[kTrusted] = it[kTrusted].orEmpty() + print } }
    /** Nombre de téléphones qui entrent sans demander. */
    val trustedGuests: Flow<Int> = context.store.data.map { it[kTrusted].orEmpty().size }.distinctUntilChanged()
    suspend fun forgetTrustedGuests() { context.store.edit { it.remove(kTrusted) } }

    /** Proposer le mode voiture à la connexion Bluetooth : l'option, et les adresses des voitures choisies. */
    data class CarSuggestion(val on: Boolean = false, val cars: Set<String> = emptySet())

    private val kCarOn = booleanPreferencesKey("car_suggest")
    private val kCars = stringSetPreferencesKey("car_devices")
    val carSuggestion: Flow<CarSuggestion> = context.store.data.map { CarSuggestion(it[kCarOn] ?: false, it[kCars].orEmpty()) }.distinctUntilChanged()
    suspend fun setCarSuggestion(on: Boolean) { context.store.edit { it[kCarOn] = on } }
    suspend fun toggleCar(address: String) {
        context.store.edit { val now = it[kCars].orEmpty(); it[kCars] = if (address in now) now - address else now + address }
    }

    private val kName = stringPreferencesKey("name")
    private val kColor = intPreferencesKey("color")
    private val kQuality = stringPreferencesKey("quality")
    private val kCacheMb = intPreferencesKey("cache_mb")
    private val kNormalize = booleanPreferencesKey("normalize")
    private val kAnimated = booleanPreferencesKey("animated_bg")
    private val kFullCover = booleanPreferencesKey("full_cover")
    private val kMaterialFullCover = booleanPreferencesKey("material_full_cover")
    private val kWifiOnly = booleanPreferencesKey("download_wifi_only")
    private val kMyArtists = booleanPreferencesKey("prefer_my_artists")
    private val kSpeedDial = booleanPreferencesKey("speed_dial")
    private val kSpeedDialTracks = stringPreferencesKey("speed_dial_tracks")
    private val kBassOn = booleanPreferencesKey("bass_boost_on")
    private val kBassLevel = intPreferencesKey("bass_boost_level")
    private val kSource = stringPreferencesKey("active_source")
    private val kFallback = booleanPreferencesKey("fallback_youtube")
    private val kReduceMotion = booleanPreferencesKey("reduce_motion")
    private val kMaterial3 = booleanPreferencesKey("material3")
    private val kFont = stringPreferencesKey("app_font")
    private val kBoldIcons = booleanPreferencesKey("bold_icons")
    private val kTabBar = stringPreferencesKey("tab_bar")
    private val kNewsSeen = intPreferencesKey("news_seen")
    private val kLocalFolders = stringSetPreferencesKey("local_folders")
    private val kEnrichLocal = booleanPreferencesKey("enrich_local")
    private val kWrappedSeen = stringSetPreferencesKey("wrapped_seen")
    private val kRecentSearches = stringPreferencesKey("recent_searches")
    private val kOnboarding = booleanPreferencesKey("onboarding_done")
    private val kDevMode = booleanPreferencesKey("dev_mode")
    private val kAutoUpdate = booleanPreferencesKey("auto_update")
    private val kDevNoMin = booleanPreferencesKey("dev_wrapped_no_min")

    val profile: Flow<Profile> = context.store.data.map { p ->
        Profile(deviceId, p[kName]?.ifBlank { null } ?: defaultName(), p[kColor] ?: AvatarColors[5])
    }.flowOn(Dispatchers.IO)

    val settings: Flow<Settings> = context.store.data.map { p ->
        Settings(
            quality = runCatching { Quality.valueOf(p[kQuality] ?: "") }.getOrDefault(Quality.HIGH),
            cacheMb = p[kCacheMb] ?: 512,
            normalizeVolume = p[kNormalize] ?: true,
            animatedBackground = p[kAnimated] ?: true,
            classicFullCover = p[kFullCover] ?: true,
            materialFullCover = p[kMaterialFullCover] ?: false,
            downloadWifiOnly = p[kWifiOnly] ?: true,
            preferMyArtists = p[kMyArtists] ?: true,
            speedDial = p[kSpeedDial] ?: true,
            bassBoostOn = p[kBassOn] ?: false,
            bassLevel = (p[kBassLevel] ?: 3).coerceIn(1, 5),
            activeSource = p[kSource]?.ifBlank { null },
            fallbackToYouTube = p[kFallback] ?: true,
            reduceMotion = p[kReduceMotion] ?: false,
            material3 = p[kMaterial3] ?: false,
            font = AppFont.entries.firstOrNull { it.name == p[kFont] } ?: AppFont.THEME,
            boldIcons = p[kBoldIcons],
            loaded = true,
            tabBar = TabBarStyle.entries.firstOrNull { it.name == p[kTabBar] } ?: TabBarStyle.PILL,
            localFolders = p[kLocalFolders] ?: emptySet(),
            enrichLocal = p[kEnrichLocal] ?: true,
        )
    }

    /** Wrapped déjà ouverts (clés de période) : ceux qui n'y sont pas sont signalés comme nouveaux. */
    val wrappedSeen: Flow<Set<String>> = context.store.data.map { it[kWrappedSeen] ?: emptySet() }

    /** La présentation de l'app a été vue, passée, ou jugée inutile (bibliothèque déjà remplie). */
    val onboardingDone: Flow<Boolean> = context.store.data.map { it[kOnboarding] ?: false }
    suspend fun setOnboardingDone() { context.store.edit { it[kOnboarding] = true } }

    /** Dernière nouveauté présentée à l'ouverture, voir [fr.lulu.unison.onboarding.News]. */
    val newsSeen: Flow<Int> = context.store.data.map { it[kNewsSeen] ?: 0 }
    suspend fun setNewsSeen(version: Int) { context.store.edit { it[kNewsSeen] = version } }

    /** Version FOSS seulement : les mises à jour depuis GitHub, coupées tant qu'on ne les a pas acceptées. */
    val autoUpdate: Flow<Boolean> = context.store.data.map { it[kAutoUpdate] ?: false }
    suspend fun setAutoUpdate(on: Boolean) { context.store.edit { it[kAutoUpdate] = on } }

    /** Dernières recherches, la plus récente d'abord : une par ligne, sur ce téléphone seulement. */
    val recentSearches: Flow<List<String>> = context.store.data.map { p -> p[kRecentSearches].orEmpty().lines().filter { it.isNotBlank() } }.distinctUntilChanged()

    suspend fun addRecentSearch(query: String) = editRecentSearches { RecentSearches.add(it, query) }
    suspend fun removeRecentSearch(query: String) = editRecentSearches { it - query }
    suspend fun clearRecentSearches() { context.store.edit { it.remove(kRecentSearches) } }

    private suspend fun editRecentSearches(change: (List<String>) -> List<String>) {
        context.store.edit { p -> p[kRecentSearches] = change(p[kRecentSearches].orEmpty().lines().filter { it.isNotBlank() }).joinToString("\n") }
    }

    suspend fun resetWrappedSeen() { context.store.edit { it.remove(kWrappedSeen) } }

    /** Menu développeur, débloqué en appuyant plusieurs fois sur le numéro de version. */
    val devMode: Flow<Boolean> = context.store.data.map { it[kDevMode] ?: false }
    suspend fun setDevMode(on: Boolean) { context.store.edit { it[kDevMode] = on; if (!on) it.remove(kDevNoMin) } }

    /** Développeur : un Wrapped s'ouvre même sans le minimum d'écoutes. */
    val devWrappedNoMin: Flow<Boolean> = context.store.data.map { it[kDevNoMin] ?: false }
    suspend fun setDevWrappedNoMin(on: Boolean) { context.store.edit { it[kDevNoMin] = on } }

    suspend fun markWrappedSeen(key: String) { context.store.edit { it[kWrappedSeen] = (it[kWrappedSeen] ?: emptySet()) + key } }

    /** Profil avec l'identifiant de ce téléphone. */
    suspend fun current(): Profile {
        context.store.edit { if (it.contains(kId)) it.remove(kId) }
        return profile.first()
    }

    suspend fun saveProfile(name: String, color: Int) {
        context.store.edit {
            it[kName] = name.trim().take(24)
            it[kColor] = color
        }
    }

    suspend fun setQuality(q: Quality) { context.store.edit { it[kQuality] = q.name } }
    suspend fun setCacheMb(mb: Int) { context.store.edit { it[kCacheMb] = mb } }
    suspend fun setNormalize(on: Boolean) { context.store.edit { it[kNormalize] = on } }
    suspend fun setAnimatedBackground(on: Boolean) { context.store.edit { it[kAnimated] = on } }
    /** Pour l'habillage en cours, voir [Settings.fullCover]. */
    suspend fun setFullCover(on: Boolean) { context.store.edit { it[if (it[kMaterial3] == true) kMaterialFullCover else kFullCover] = on } }
    suspend fun setDownloadWifiOnly(on: Boolean) { context.store.edit { it[kWifiOnly] = on } }
    suspend fun setPreferMyArtists(on: Boolean) { context.store.edit { it[kMyArtists] = on } }
    val speedDialTracks: Flow<List<Track>> = context.store.data.map { p ->
        runCatching { speedDialJson.decodeFromString(ListSerializer(Track.serializer()), p[kSpeedDialTracks].orEmpty()) }.getOrDefault(emptyList())
    }.distinctUntilChanged()
    suspend fun setSpeedDial(on: Boolean) { context.store.edit { it[kSpeedDial] = on } }
    suspend fun setSpeedDialTrack(track: Track, on: Boolean): Boolean {
        var accepted = true
        context.store.edit { p ->
            val tracks = runCatching { speedDialJson.decodeFromString(ListSerializer(Track.serializer()), p[kSpeedDialTracks].orEmpty()) }.getOrDefault(emptyList())
            val next = if (on) {
                if (tracks.any { it.id == track.id }) tracks
                else if (tracks.size >= SPEED_DIAL_MAX_TRACKS) { accepted = false; tracks }
                else listOf(track) + tracks
            } else tracks.filterNot { it.id == track.id }
            p[kSpeedDialTracks] = speedDialJson.encodeToString(ListSerializer(Track.serializer()), next)
        }
        return accepted
    }
    suspend fun setBassBoost(on: Boolean) { context.store.edit { it[kBassOn] = on } }
    suspend fun setBassLevel(level: Int) { context.store.edit { it[kBassLevel] = level.coerceIn(1, 5); it[kBassOn] = true } }
    suspend fun clearActiveSource() { context.store.edit { it.remove(kSource) } }
    suspend fun setFallbackToYouTube(on: Boolean) { context.store.edit { it[kFallback] = on } }
    suspend fun setReduceMotion(on: Boolean) { context.store.edit { it[kReduceMotion] = on } }
    suspend fun setMaterial3(on: Boolean) { context.store.edit { it[kMaterial3] = on } }
    suspend fun setFont(font: AppFont) { context.store.edit { it[kFont] = font.name } }
    suspend fun setBoldIcons(on: Boolean?) { context.store.edit { if (on == null) it.remove(kBoldIcons) else it[kBoldIcons] = on } }
    suspend fun setTabBar(style: TabBarStyle) { context.store.edit { it[kTabBar] = style.name } }
    suspend fun setLocalFolders(folders: Set<String>) { context.store.edit { it[kLocalFolders] = folders } }
    suspend fun setEnrichLocal(on: Boolean) { context.store.edit { it[kEnrichLocal] = on } }

    private fun defaultName(): String = Build.MODEL?.take(24)?.ifBlank { null } ?: tr(R.string.default_phone_name)
}

/** Palette des avatars (ARGB). */
val AvatarColors = listOf(
    0xFFFF5E8A.toInt(), // rose
    0xFFFF9F43.toInt(), // orange
    0xFFFFD93D.toInt(), // jaune
    0xFF4CD9A0.toInt(), // menthe
    0xFF3EC5FF.toInt(), // ciel
    0xFF7C6CFF.toInt(), // indigo
    0xFFC86BFF.toInt(), // lilas
    0xFFFFFFFF.toInt(), // blanc
)
