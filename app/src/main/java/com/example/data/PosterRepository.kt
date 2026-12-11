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
import android.provider.OpenableColumns
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.CategoryCollection
import com.example.model.MediaCategory
import com.example.model.PosterCard
import com.example.model.PosterSettings
import com.example.model.RotationSpeed
import com.example.model.UserProfile
import com.example.model.WatchingCardSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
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
        val activeCategory: MediaCategory,
        val categories: Map<MediaCategory, CategoryCollection>,
        val favorites: List<PosterCard>,
        val watching: List<PosterCard>,
        val favoritesCenterIndex: Int,
        val watchingCenterIndex: Int,
        val settings: PosterSettings,
        val userProfile: UserProfile = UserProfile()
    )

    fun loadState(): PersistedState {
        return try {
            val raw = prefs.getString(KEY_STATE, null)
            if (raw.isNullOrBlank()) {
                defaultState()
            } else {
                val root = JSONObject(raw)
                val settings = parseSettings(root.optJSONObject("settings"))
                val activeCategory = runCatching {
                    MediaCategory.valueOf(root.optString("activeCategory", MediaCategory.ANIME.name))
                }.getOrDefault(MediaCategory.ANIME)

                val categoriesObj = root.optJSONObject("categories")
                val categoryMap = linkedMapOf<MediaCategory, CategoryCollection>()
                if (categoriesObj != null) {
                    MediaCategory.entries.forEach { category ->
                        val catJson = categoriesObj.optJSONObject(category.name)
                        categoryMap[category] = if (catJson != null) {
                            parseCategoryCollection(catJson)
                        } else {
                            defaultCategoryCollection()
                        }
                    }
                } else {
                    // Migrate legacy single-collection state into Option 1 (Anime) so existing cards are preserved
                    val legacyFavs = parseCards(root.optJSONArray("favorites"))
                        .filterNot { it.isPlaceholder }
                    val legacyWatch = parseCards(root.optJSONArray("watching"))
                    val legacyFavIdx = if (legacyFavs.isEmpty()) 0 else {
                        root.optInt("favoritesCenterIndex", 0).coerceIn(0, legacyFavs.lastIndex)
                    }
                    val legacyWatchIdx = if (legacyWatch.isEmpty()) 0 else {
                        root.optInt("watchingCenterIndex", 0).coerceIn(0, legacyWatch.lastIndex)
                    }
                    categoryMap[MediaCategory.ANIME] = CategoryCollection(
                        favorites = legacyFavs,
                        watching = legacyWatch,
                        favoritesCenterIndex = legacyFavIdx,
                        watchingCenterIndex = legacyWatchIdx
                    )
                    MediaCategory.entries.filter { it != MediaCategory.ANIME }.forEach { category ->
                        categoryMap[category] = defaultCategoryCollection()
                    }
                }

                val activeCollection = categoryMap[activeCategory] ?: defaultCategoryCollection()
                val userProfile = parseUserProfile(root.optJSONObject("userProfile"))
                PersistedState(
                    activeCategory = activeCategory,
                    categories = categoryMap,
                    favorites = activeCollection.favorites,
                    watching = activeCollection.watching,
                    favoritesCenterIndex = activeCollection.favoritesCenterIndex,
                    watchingCenterIndex = activeCollection.watchingCenterIndex,
                    settings = settings,
                    userProfile = userProfile
                )
            }
        } catch (_: Exception) {
            defaultState()
        }
    }

    fun saveState(
        activeCategory: MediaCategory,
        categories: Map<MediaCategory, CategoryCollection>,
        settings: PosterSettings,
        userProfile: UserProfile = UserProfile()
    ) {
        try {
            val activeCollection = categories[activeCategory] ?: CategoryCollection()
            val categoriesJson = JSONObject().apply {
                MediaCategory.entries.forEach { category ->
                    val col = categories[category] ?: defaultCategoryCollection()
                    put(category.name, serializeCategoryCollection(col))
                }
            }
            val root = JSONObject().apply {
                put("activeCategory", activeCategory.name)
                put("categories", categoriesJson)
                put("favorites", serializeCards(activeCollection.favorites))
                put("watching", serializeCards(activeCollection.watching))
                put("favoritesCenterIndex", activeCollection.favoritesCenterIndex)
                put("watchingCenterIndex", activeCollection.watchingCenterIndex)
                put("settings", serializeSettings(settings))
                put("userProfile", serializeUserProfile(userProfile))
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
        try {
            decoded = decodeBitmapWithOrientation(uri) ?: return@withContext null
            compressAndSaveBitmap(decoded, prefix)
        } catch (_: Exception) {
            null
        } finally {
            decoded?.recycle()
        }
    }

    /**
     * Decodes a gallery photo, center-crops it to an exact 1:1 square, scales it to 360x360,
     * and saves it as a local JPEG for the user's profile avatar.
     */
    suspend fun saveSquareAvatarImage(uri: Uri): String? = withContext(Dispatchers.IO) {
        var decoded: Bitmap? = null
        var squared: Bitmap? = null
        try {
            decoded = decodeBitmapWithOrientation(uri) ?: return@withContext null
            val srcW = decoded.width.coerceAtLeast(1)
            val srcH = decoded.height.coerceAtLeast(1)
            val side = minOf(srcW, srcH)
            val cropLeft = (srcW - side) / 2
            val cropTop = (srcH - side) / 2
            val targetSize = minOf(side, AVATAR_SQUARE_SIZE)

            squared = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888).also { bmp ->
                val canvas = Canvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(
                    decoded,
                    Rect(cropLeft, cropTop, cropLeft + side, cropTop + side),
                    Rect(0, 0, targetSize, targetSize),
                    paint
                )
            }

            val outFile = File(postersDir, "avatar_${UUID.randomUUID()}.jpg")
            FileOutputStream(outFile).use { stream ->
                squared.compress(Bitmap.CompressFormat.JPEG, AVATAR_JPEG_QUALITY, stream)
                stream.flush()
            }
            outFile.absolutePath
        } catch (_: Exception) {
            null
        } finally {
            squared?.recycle()
            decoded?.recycle()
        }
    }

    /**
     * Resolves a clean human-readable name from a picked photo URI, ignoring generic
     * camera/screenshot numeric filenames so UI can fall back to "Custom Poster".
     */
    suspend fun resolveDisplayName(uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            var rawName: String? = null
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        rawName = cursor.getString(idx)
                    }
                }
            }
            val candidate = rawName
                ?.substringBeforeLast('.')
                ?.replace(Regex("[_\\-]+"), " ")
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                .orEmpty()
            val isGenericDeviceName = candidate.matches(
                Regex("^(img|pxl|dsc|mvimg|vid|screenshot|image|photo|media|download)?[\\s\\d]+$", RegexOption.IGNORE_CASE)
            )
            if (candidate.isNotBlank() && !isGenericDeviceName) candidate else ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Downloads (or reads from Coil's disk cache) a poster image from an HTTPS URL, downsamples
     * large sources cleanly, resizes to max 600px height, and saves a local JPEG in internal storage.
     */
    suspend fun saveResizedImageFromUrl(
        imageUrl: String,
        prefix: String = "search"
    ): String? = withContext(Dispatchers.IO) {
        if (!imageUrl.startsWith("https://")) return@withContext null
        var connection: HttpURLConnection? = null
        var decoded: Bitmap? = null
        try {
            val bytes: ByteArray? = readBytesFromCoilDiskCache(imageUrl) ?: run {
                connection = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6_000
                    readTimeout = 8_000
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    )
                }
                if (connection!!.responseCode !in 200..299) return@run null
                connection!!.inputStream.use { input ->
                    val baos = ByteArrayOutputStream(32 * 1024)
                    val buf = ByteArray(16384)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        baos.write(buf, 0, read)
                    }
                    baos.toByteArray()
                }
            }
            if (bytes == null || bytes.isEmpty()) return@withContext null
            decoded = decodeSampledByteArray(bytes) ?: return@withContext null
            compressAndSaveBitmap(decoded, prefix)
        } catch (_: Exception) {
            null
        } finally {
            decoded?.recycle()
            connection?.disconnect()
        }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    private fun readBytesFromCoilDiskCache(imageUrl: String): ByteArray? {
        return runCatching {
            val snapshot = coil.Coil.imageLoader(context).diskCache?.openSnapshot(imageUrl)
                ?: return null
            snapshot.use { snap ->
                snap.data.toFile().readBytes().takeIf { it.isNotEmpty() }
            }
        }.getOrNull()
    }

    private fun decodeSampledByteArray(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sampleSize = calculateInSampleSize(bounds.outHeight, MAX_IMAGE_HEIGHT)
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun compressAndSaveBitmap(decoded: Bitmap, prefix: String): String? {
        var scaled: Bitmap? = null
        return try {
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
        } finally {
            if (scaled != null && scaled !== decoded) {
                scaled?.recycle()
            }
        }
    }

    /**
     * Deletes image files in internal storage that are no longer referenced by any category card.
     */
    suspend fun pruneUnusedImages(
        categories: Map<MediaCategory, CategoryCollection>,
        extraProtectedPaths: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        try {
            val activePaths = buildSet {
                addAll(extraProtectedPaths)
                categories.values.forEach { collection ->
                    collection.favorites.forEach { card ->
                        card.frontPath?.let(::add)
                        card.backPath?.let(::add)
                    }
                    collection.watching.forEach { card ->
                        card.frontPath?.let(::add)
                        card.backPath?.let(::add)
                    }
                }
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

    /**
     * Exports all cards (across Anime/Series/Movie categories or provided lists) and their
     * front/back image files into a portable ZIP backup at [destinationUri].
     * Returns the total number of exported cards, or -1 if export failed.
     */
    suspend fun exportBackup(
        destinationUri: Uri,
        favorites: List<PosterCard>,
        watching: List<PosterCard>,
        settings: PosterSettings,
        activeCategory: MediaCategory = MediaCategory.ANIME,
        categories: Map<MediaCategory, CategoryCollection>? = null
    ): Int = withContext(Dispatchers.IO) {
        try {
            val imageMap = linkedMapOf<String, String>() // localPath -> archiveEntryName
            fun registerImage(path: String?): String {
                if (path.isNullOrBlank()) return ""
                val file = File(path)
                if (!file.exists() || !file.isFile) return ""
                return imageMap.getOrPut(path) {
                    "images/img_${imageMap.size + 1}_${file.name}"
                }
            }

            fun serializeBackupCards(cards: List<PosterCard>): JSONArray {
                val array = JSONArray()
                cards.filterNot { it.isPlaceholder }.forEach { card ->
                    val obj = JSONObject().apply {
                        put("id", card.id)
                        put("title", card.title)
                        put("frontAsset", registerImage(card.frontPath))
                        put("backAsset", registerImage(card.backPath))
                        put("sourceWatchingId", card.sourceWatchingId ?: "")
                        put("sourceResultId", card.sourceResultId ?: "")
                        put("releaseYear", card.releaseYear)
                    }
                    array.put(obj)
                }
                return array
            }

            val categoriesJson = JSONObject()
            var totalExported = 0
            if (categories != null && categories.isNotEmpty()) {
                MediaCategory.entries.forEach { cat ->
                    val col = categories[cat] ?: CategoryCollection()
                    totalExported += col.favorites.count { !it.isPlaceholder } + col.watching.size
                    categoriesJson.put(
                        cat.name,
                        JSONObject().apply {
                            put("favorites", serializeBackupCards(col.favorites))
                            put("watching", serializeBackupCards(col.watching))
                        }
                    )
                }
            } else {
                totalExported = favorites.count { !it.isPlaceholder } + watching.size
            }

            val manifest = JSONObject().apply {
                put("format", BACKUP_FORMAT)
                put("schemaVersion", if (categories != null) 2 else BACKUP_SCHEMA_VERSION)
                put("exportedAt", System.currentTimeMillis())
                put("activeCategory", activeCategory.name)
                put("favorites", serializeBackupCards(favorites))
                put("watching", serializeBackupCards(watching))
                if (categoriesJson.length() > 0) {
                    put("categories", categoriesJson)
                }
            }

            val outputStream = context.contentResolver.openOutputStream(destinationUri)
                ?: return@withContext -1

            ZipOutputStream(BufferedOutputStream(outputStream)).use { zip ->
                zip.putNextEntry(ZipEntry(BACKUP_MANIFEST_NAME))
                zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()

                val buffer = ByteArray(16384)
                imageMap.forEach { (localPath, entryName) ->
                    val sourceFile = File(localPath)
                    if (sourceFile.exists() && sourceFile.isFile) {
                        zip.putNextEntry(ZipEntry(entryName))
                        BufferedInputStream(FileInputStream(sourceFile), buffer.size).use { input ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                zip.write(buffer, 0, read)
                            }
                        }
                        zip.closeEntry()
                    }
                }
                zip.finish()
            }

            totalExported
        } catch (_: Exception) {
            -1
        }
    }

    data class ImportedBackup(
        val favorites: List<PosterCard>,
        val watching: List<PosterCard>,
        val categories: Map<MediaCategory, CategoryCollection>? = null
    )

    /**
     * Imports a portable ZIP backup created by any version of MY EXP / Poster Box.
     * Extracts embedded images into internal storage and reconstructs all cards safely.
     */
    suspend fun importBackup(sourceUri: Uri): ImportedBackup? = withContext(Dispatchers.IO) {
        val extractedImages = mutableMapOf<String, String>() // zipEntryName -> newLocalPath
        var manifestJson: String? = null
        try {
            val inputStream = context.contentResolver.openInputStream(sourceUri)
                ?: return@withContext null

            ZipInputStream(BufferedInputStream(inputStream)).use { zip ->
                val buffer = ByteArray(16384)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val entryName = entry.name
                    if (!entry.isDirectory) {
                        if (entryName == BACKUP_MANIFEST_NAME) {
                            val baos = ByteArrayOutputStream()
                            while (true) {
                                val read = zip.read(buffer)
                                if (read <= 0) break
                                baos.write(buffer, 0, read)
                            }
                            manifestJson = baos.toString(Charsets.UTF_8.name())
                        } else if (entryName.startsWith("images/") && !entryName.contains("..")) {
                            val safeBase = File(entryName).name.ifBlank { "img.jpg" }
                            val outFile = File(postersDir, "imp_${UUID.randomUUID()}_$safeBase")
                            BufferedOutputStream(FileOutputStream(outFile)).use { out ->
                                while (true) {
                                    val read = zip.read(buffer)
                                    if (read <= 0) break
                                    out.write(buffer, 0, read)
                                }
                            }
                            extractedImages[entryName] = outFile.absolutePath
                        }
                    }
                    zip.closeEntry()
                }
            }

            val rawManifest = manifestJson ?: return@withContext null
            val root = JSONObject(rawManifest)
            if (root.optString("format") != BACKUP_FORMAT) {
                extractedImages.values.forEach { File(it).delete() }
                return@withContext null
            }

            fun resolveAssetPath(assetName: String): String? {
                if (assetName.isBlank()) return null
                return extractedImages[assetName]?.takeIf { File(it).exists() }
            }

            fun parseBackupCards(array: JSONArray?): List<PosterCard> {
                if (array == null) return emptyList()
                val result = ArrayList<PosterCard>(array.length())
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val frontAsset = obj.optString("frontAsset").ifBlank { obj.optString("frontPath") }
                    val backAsset = obj.optString("backAsset").ifBlank { obj.optString("backPath") }
                    result.add(
                        PosterCard(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            title = obj.optString("title", ""),
                            frontPath = resolveAssetPath(frontAsset),
                            backPath = resolveAssetPath(backAsset),
                            isPlaceholder = false,
                            sourceWatchingId = obj.optString("sourceWatchingId").takeIf { it.isNotBlank() },
                            sourceResultId = obj.optString("sourceResultId").takeIf { it.isNotBlank() },
                            releaseYear = obj.optString("releaseYear", "")
                        )
                    )
                }
                return result
            }

            val importedFavorites = parseBackupCards(root.optJSONArray("favorites"))
            val importedWatching = parseBackupCards(root.optJSONArray("watching"))
            val categoriesJson = root.optJSONObject("categories")
            val importedCategories = if (categoriesJson != null) {
                linkedMapOf<MediaCategory, CategoryCollection>().apply {
                    MediaCategory.entries.forEach { cat ->
                        val catJson = categoriesJson.optJSONObject(cat.name)
                        this[cat] = if (catJson != null) {
                            CategoryCollection(
                                favorites = parseBackupCards(catJson.optJSONArray("favorites")),
                                watching = parseBackupCards(catJson.optJSONArray("watching"))
                            )
                        } else {
                            CategoryCollection()
                        }
                    }
                }
            } else {
                null
            }

            ImportedBackup(
                favorites = importedFavorites,
                watching = importedWatching,
                categories = importedCategories
            )
        } catch (_: Exception) {
            extractedImages.values.forEach { runCatching { File(it).delete() } }
            null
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

    private fun defaultCategoryCollection(): CategoryCollection {
        return CategoryCollection(
            favorites = emptyList(),
            watching = List(INITIAL_WATCHING_CARDS) { PosterCard(isPlaceholder = false) },
            favoritesCenterIndex = 0,
            watchingCenterIndex = 0
        )
    }

    private fun defaultState(): PersistedState {
        val categoryMap = MediaCategory.entries.associateWith { defaultCategoryCollection() }
        val activeCollection = categoryMap.getValue(MediaCategory.ANIME)
        return PersistedState(
            activeCategory = MediaCategory.ANIME,
            categories = categoryMap,
            favorites = activeCollection.favorites,
            watching = activeCollection.watching,
            favoritesCenterIndex = activeCollection.favoritesCenterIndex,
            watchingCenterIndex = activeCollection.watchingCenterIndex,
            settings = PosterSettings()
        )
    }

    private fun parseCategoryCollection(obj: JSONObject): CategoryCollection {
        val favorites = parseCards(obj.optJSONArray("favorites"))
            .filterNot { it.isPlaceholder }
        val watching = parseCards(obj.optJSONArray("watching"))
        val favIdx = if (favorites.isEmpty()) 0 else {
            obj.optInt("favoritesCenterIndex", 0).coerceIn(0, favorites.lastIndex)
        }
        val watchIdx = if (watching.isEmpty()) 0 else {
            obj.optInt("watchingCenterIndex", 0).coerceIn(0, watching.lastIndex)
        }
        return CategoryCollection(
            favorites = favorites,
            watching = watching,
            favoritesCenterIndex = favIdx,
            watchingCenterIndex = watchIdx
        )
    }

    private fun serializeCategoryCollection(col: CategoryCollection): JSONObject {
        return JSONObject().apply {
            put("favorites", serializeCards(col.favorites))
            put("watching", serializeCards(col.watching))
            put("favoritesCenterIndex", col.favoritesCenterIndex)
            put("watchingCenterIndex", col.watchingCenterIndex)
        }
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
                    title = obj.optString("title", ""),
                    frontPath = frontPath,
                    backPath = backPath,
                    isPlaceholder = obj.optBoolean("isPlaceholder", false),
                    sourceWatchingId = obj.optString("sourceWatchingId").takeIf { it.isNotBlank() },
                    sourceResultId = obj.optString("sourceResultId").takeIf { it.isNotBlank() },
                    releaseYear = obj.optString("releaseYear", "")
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
                put("title", card.title)
                put("frontPath", card.frontPath ?: "")
                put("backPath", card.backPath ?: "")
                put("isPlaceholder", card.isPlaceholder)
                put("sourceWatchingId", card.sourceWatchingId ?: "")
                put("sourceResultId", card.sourceResultId ?: "")
                put("releaseYear", card.releaseYear)
            }
            array.put(obj)
        }
        return array
    }

    private fun parseSettings(obj: JSONObject?): PosterSettings {
        if (obj == null) return PosterSettings()
        val language = runCatching {
            AppLanguage.valueOf(obj.optString("language", AppLanguage.ENGLISH.name))
        }.getOrDefault(AppLanguage.ENGLISH)
        val themeMode = runCatching {
            AppThemeMode.valueOf(obj.optString("themeMode", AppThemeMode.DARK.name))
        }.getOrDefault(AppThemeMode.DARK)
        val speed = runCatching {
            RotationSpeed.valueOf(obj.optString("rotationSpeed", RotationSpeed.NORMAL.name))
        }.getOrDefault(RotationSpeed.NORMAL)
        val size = runCatching {
            WatchingCardSize.valueOf(obj.optString("watchingCardSize", WatchingCardSize.MEDIUM.name))
        }.getOrDefault(WatchingCardSize.MEDIUM)
        return PosterSettings(
            language = language,
            themeMode = themeMode,
            favoritesAutoRotate = obj.optBoolean("favoritesAutoRotate", true),
            rotationSpeed = speed,
            sideCardsBlur = obj.optBoolean("sideCardsBlur", true),
            glowRotation = obj.optBoolean("glowRotation", true),
            soundEffects = obj.optBoolean("soundEffects", true),
            watchingCardSize = size
        )
    }

    private fun serializeSettings(settings: PosterSettings): JSONObject {
        return JSONObject().apply {
            put("language", settings.language.name)
            put("themeMode", settings.themeMode.name)
            put("favoritesAutoRotate", settings.favoritesAutoRotate)
            put("rotationSpeed", settings.rotationSpeed.name)
            put("sideCardsBlur", settings.sideCardsBlur)
            put("glowRotation", settings.glowRotation)
            put("soundEffects", settings.soundEffects)
            put("watchingCardSize", settings.watchingCardSize.name)
        }
    }

    private fun parseUserProfile(obj: JSONObject?): UserProfile {
        if (obj == null) return UserProfile()
        val avatarPath = obj.optString("avatarPath").takeIf { it.isNotBlank() && File(it).exists() }
        val bannerCardId = obj.optString("bannerCardId").takeIf { it.isNotBlank() }
        val bannerImagePath = obj.optString("bannerImagePath").takeIf { it.isNotBlank() && File(it).exists() }
        return UserProfile(
            firstName = obj.optString("firstName", ""),
            lastName = obj.optString("lastName", ""),
            avatarPath = avatarPath,
            bannerCardId = bannerCardId,
            bannerImagePath = bannerImagePath,
            isRegistered = obj.optBoolean("isRegistered", false),
            hasPromptedRegister = obj.optBoolean("hasPromptedRegister", false)
        )
    }

    private fun serializeUserProfile(profile: UserProfile): JSONObject {
        return JSONObject().apply {
            put("firstName", profile.firstName)
            put("lastName", profile.lastName)
            put("avatarPath", profile.avatarPath ?: "")
            put("bannerCardId", profile.bannerCardId ?: "")
            put("bannerImagePath", profile.bannerImagePath ?: "")
            put("isRegistered", profile.isRegistered)
            put("hasPromptedRegister", profile.hasPromptedRegister)
        }
    }

    companion object {
        private const val PREFS_NAME = "poster_box_storage"
        private const val KEY_STATE = "poster_box_state_v1"
        private const val MAX_IMAGE_HEIGHT = 600
        private const val AVATAR_SQUARE_SIZE = 360
        private const val JPEG_QUALITY = 82
        private const val AVATAR_JPEG_QUALITY = 88
        private const val BACKUP_FORMAT = "my_exp_backup"
        private const val BACKUP_SCHEMA_VERSION = 1
        private const val BACKUP_MANIFEST_NAME = "manifest.json"
        const val INITIAL_WATCHING_CARDS = 6
    }
}
