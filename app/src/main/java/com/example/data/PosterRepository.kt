package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import com.example.model.PosterCard
import com.example.model.PosterSettings
import com.example.model.RotationSpeed
import com.example.model.WatchingCardSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Local persistence repository backed by SharedPreferences (JSON) and resized JPEG files
 * in internal storage. Every storage read/write is wrapped in try/catch for resilience.
 */
class PosterRepository(private val context: Context) {

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val postersDir: File by lazy {
        File(context.filesDir, "posters").apply { if (!exists()) mkdirs() }
    }

    data class PersistedState(
        val favorites: List<PosterCard>,
        val watching: List<PosterCard>,
        val favoritesCenterIndex: Int,
        val watchingCenterIndex: Int,
        val settings: PosterSettings
    )

    fun loadState(): PersistedState {
        return try {
            val raw = prefs.getString(KEY_STATE, null)
            if (raw.isNullOrBlank()) {
                defaultState()
            } else {
                val root = JSONObject(raw)
                val favorites = parseCards(root.optJSONArray("favorites"))
                    .let { ensureMinimumFavorites(it) }
                val watching = parseCards(root.optJSONArray("watching"))
                val settings = parseSettings(root.optJSONObject("settings"))
                val favIdx = root.optInt("favoritesCenterIndex", 0)
                    .coerceIn(0, (favorites.size - 1).coerceAtLeast(0))
                val watchIdx = if (watching.isEmpty()) 0 else {
                    root.optInt("watchingCenterIndex", 0).coerceIn(0, watching.size - 1)
                }
                PersistedState(
                    favorites = favorites,
                    watching = watching,
                    favoritesCenterIndex = favIdx,
                    watchingCenterIndex = watchIdx,
                    settings = settings
                )
            }
        } catch (_: Exception) {
            defaultState()
        }
    }

    fun saveState(
        favorites: List<PosterCard>,
        watching: List<PosterCard>,
        favoritesCenterIndex: Int,
        watchingCenterIndex: Int,
        settings: PosterSettings
    ) {
        try {
            val root = JSONObject().apply {
                put("favorites", serializeCards(favorites))
                put("watching", serializeCards(watching))
                put("favoritesCenterIndex", favoritesCenterIndex)
                put("watchingCenterIndex", watchingCenterIndex)
                put("settings", serializeSettings(settings))
            }
            prefs.edit().putString(KEY_STATE, root.toString()).apply()
        } catch (_: Exception) {
            // Gracefully ignore storage quota / serialization errors
        }
    }

    /**
     * Loads an image from a gallery Uri, draws/resizes it via Canvas to max 600px height,
     * and encodes it as JPEG (quality 82) in internal storage.
     */
    suspend fun saveResizedImage(uri: Uri, prefix: String): String? = withContext(Dispatchers.IO) {
        var decoded: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            decoded = decodeBitmapWithOrientation(uri) ?: return@withContext null

            val srcW = decoded.width.coerceAtLeast(1)
            val srcH = decoded.height.coerceAtLeast(1)
            val targetH = if (srcH > MAX_IMAGE_HEIGHT) MAX_IMAGE_HEIGHT else srcH
            val targetW = ((srcW.toFloat() / srcH.toFloat()) * targetH).roundToInt().coerceAtLeast(1)

            val outputBitmap = if (targetH != srcH || targetW != srcW) {
                Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).also { canvasBmp ->
                    val canvas = Canvas(canvasBmp)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(
                        decoded,
                        Rect(0, 0, srcW, srcH),
                        Rect(0, 0, targetW, targetH),
                        paint
                    )
                    scaled = canvasBmp
                }
            } else {
                decoded
            }

            val outFile = File(postersDir, "${prefix}_${UUID.randomUUID()}.jpg")
            FileOutputStream(outFile).use { stream ->
                outputBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
                stream.flush()
            }
            outFile.absolutePath
        } catch (_: Exception) {
            null
        } finally {
            if (scaled != null && scaled !== decoded) {
                scaled?.recycle()
            }
            decoded?.recycle()
        }
    }

    /**
     * Deletes image files in internal storage that are no longer referenced by any card or setting.
     */
    suspend fun pruneUnusedImages(
        favorites: List<PosterCard>,
        watching: List<PosterCard>,
        settings: PosterSettings
    ) = withContext(Dispatchers.IO) {
        try {
            val activePaths = buildSet {
                favorites.forEach { card ->
                    card.frontPath?.let(::add)
                    card.backPath?.let(::add)
                }
                watching.forEach { card ->
                    card.frontPath?.let(::add)
                    card.backPath?.let(::add)
                }
                settings.favoritesBgPath?.let(::add)
                settings.watchingBgPath?.let(::add)
            }
            postersDir.listFiles()?.forEach { file ->
                if (file.isFile && file.absolutePath !in activePaths) {
                    file.delete()
                }
            }
        } catch (_: Exception) {
            // Safe ignore
        }
    }

    private fun decodeBitmapWithOrientation(uri: Uri): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val h = info.size.height
                val w = info.size.width
                if (h > MAX_IMAGE_HEIGHT && h > 0) {
                    val targetW = ((w.toFloat() / h.toFloat()) * MAX_IMAGE_HEIGHT).roundToInt().coerceAtLeast(1)
                    decoder.setTargetSize(targetW, MAX_IMAGE_HEIGHT)
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val sampleSize = calculateInSampleSize(bounds.outHeight, MAX_IMAGE_HEIGHT)
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }
    }

    private fun calculateInSampleSize(height: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (height > reqHeight) {
            val halfHeight = height / 2
            while (halfHeight / inSampleSize >= reqHeight) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun defaultState(): PersistedState {
        val initialFavorites = List(MIN_FAVORITES_CARDS) {
            PosterCard(isPlaceholder = true)
        }
        val initialWatching = List(INITIAL_WATCHING_CARDS) {
            PosterCard(isPlaceholder = false)
        }
        return PersistedState(
            favorites = initialFavorites,
            watching = initialWatching,
            favoritesCenterIndex = 0,
            watchingCenterIndex = 0,
            settings = PosterSettings()
        )
    }

    private fun ensureMinimumFavorites(cards: List<PosterCard>): List<PosterCard> {
        if (cards.size >= MIN_FAVORITES_CARDS) return cards
        val result = cards.toMutableList()
        while (result.size < MIN_FAVORITES_CARDS) {
            result.add(PosterCard(isPlaceholder = true))
        }
        return result
    }

    private fun parseCards(array: JSONArray?): List<PosterCard> {
        if (array == null) return emptyList()
        val list = ArrayList<PosterCard>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val frontPath = obj.optString("frontPath").takeIf { it.isNotBlank() && File(it).exists() }
            val backPath = obj.optString("backPath").takeIf { it.isNotBlank() && File(it).exists() }
            list.add(
                PosterCard(
                    id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                    frontPath = frontPath,
                    backPath = backPath,
                    isPlaceholder = obj.optBoolean("isPlaceholder", false),
                    sourceWatchingId = obj.optString("sourceWatchingId").takeIf { it.isNotBlank() }
                )
            )
        }
        return list
    }

    private fun serializeCards(cards: List<PosterCard>): JSONArray {
        val array = JSONArray()
        cards.forEach { card ->
            val obj = JSONObject().apply {
                put("id", card.id)
                put("frontPath", card.frontPath ?: "")
                put("backPath", card.backPath ?: "")
                put("isPlaceholder", card.isPlaceholder)
                put("sourceWatchingId", card.sourceWatchingId ?: "")
            }
            array.put(obj)
        }
        return array
    }

    private fun parseSettings(obj: JSONObject?): PosterSettings {
        if (obj == null) return PosterSettings()
        val speed = runCatching {
            RotationSpeed.valueOf(obj.optString("rotationSpeed", RotationSpeed.NORMAL.name))
        }.getOrDefault(RotationSpeed.NORMAL)
        val size = runCatching {
            WatchingCardSize.valueOf(obj.optString("watchingCardSize", WatchingCardSize.MEDIUM.name))
        }.getOrDefault(WatchingCardSize.MEDIUM)
        val favBg = obj.optString("favoritesBgPath").takeIf { it.isNotBlank() && File(it).exists() }
        val watchBg = obj.optString("watchingBgPath").takeIf { it.isNotBlank() && File(it).exists() }
        return PosterSettings(
            favoritesAutoRotate = obj.optBoolean("favoritesAutoRotate", true),
            rotationSpeed = speed,
            sideCardsBlur = obj.optBoolean("sideCardsBlur", true),
            glowRotation = obj.optBoolean("glowRotation", true),
            watchingCardSize = size,
            favoritesBgPath = favBg,
            watchingBgPath = watchBg
        )
    }

    private fun serializeSettings(settings: PosterSettings): JSONObject {
        return JSONObject().apply {
            put("favoritesAutoRotate", settings.favoritesAutoRotate)
            put("rotationSpeed", settings.rotationSpeed.name)
            put("sideCardsBlur", settings.sideCardsBlur)
            put("glowRotation", settings.glowRotation)
            put("watchingCardSize", settings.watchingCardSize.name)
            put("favoritesBgPath", settings.favoritesBgPath ?: "")
            put("watchingBgPath", settings.watchingBgPath ?: "")
        }
    }

    companion object {
        private const val PREFS_NAME = "poster_box_storage"
        private const val KEY_STATE = "poster_box_state_v1"
        private const val MAX_IMAGE_HEIGHT = 600
        private const val JPEG_QUALITY = 82
        const val MIN_FAVORITES_CARDS = 5
        const val INITIAL_WATCHING_CARDS = 6
    }
}
