package com.example.data

import com.example.model.MediaCategory
import com.example.model.PosterSearchResult
import com.example.model.PosterVariant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/**
 * Fetches strictly separated 2:3 portrait posters from public HTTPS APIs without requiring an API key:
 * - ANIME: Only Anime (Anime Series, Anime Movies, OVAs, ONAs, Specials) via AniList + Jikan/Kitsu fallback.
 * - SERIES: Only non-anime TV Series via TVmaze + AniList cross-filter to strip dubbed/untagged anime.
 * - MOVIE: Only non-anime, non-cartoon live-action feature Movies via IMDb + iTunes + Wikipedia/AniList cross-filter.
 * - ANIMATED: Non-anime Animated/Cartoon Movies & Series via iTunes + IMDb + Wikipedia + TVmaze + AniList cross-filter.
 */
class PosterSearchService {

    internal data class AniListTitleEntry(
        val englishNorm: String?,
        val romajiNorm: String?,
        val seasonYear: Int
    )

    internal data class AnimatedTitleEntry(
        val titleNorm: String,
        val releaseYear: Int?
    )

    private data class CachedEntry<T>(
        val value: T,
        val storedAtMs: Long
    )

    private val networkPoolScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cacheLock = Any()

    private val searchCache = object : LinkedHashMap<String, CachedEntry<List<PosterSearchResult>>>(
        32, 0.75f, true
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, CachedEntry<List<PosterSearchResult>>>
        ): Boolean = size > MAX_SEARCH_CACHE_ENTRIES
    }

    private val variantsCache = object : LinkedHashMap<String, CachedEntry<List<PosterVariant>>>(
        32, 0.75f, true
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, CachedEntry<List<PosterVariant>>>
        ): Boolean = size > MAX_VARIANTS_CACHE_ENTRIES
    }

    internal fun clearCaches() {
        synchronized(cacheLock) {
            searchCache.clear()
            variantsCache.clear()
        }
    }

    private suspend fun <T> withBoundedIo(
        timeoutMs: Long,
        fallback: T,
        block: () -> T
    ): T {
        val deferred = networkPoolScope.async {
            runCatching { block() }.getOrDefault(fallback)
        }
        return withTimeoutOrNull(timeoutMs) { deferred.await() } ?: fallback
    }

    suspend fun searchPosters(
        query: String,
        category: MediaCategory
    ): Result<List<PosterSearchResult>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        val cacheKey = "${category.name}|${trimmed.lowercase()}"
        val now = System.currentTimeMillis()
        synchronized(cacheLock) {
            val cached = searchCache[cacheKey]
            if (cached != null && now - cached.storedAtMs < SEARCH_CACHE_TTL_MS) {
                return@withContext Result.success(cached.value)
            }
        }

        try {
            val rawItems = when (category) {
                MediaCategory.ANIME -> searchAnime(trimmed)
                MediaCategory.SERIES -> searchSeries(trimmed)
                MediaCategory.MOVIE -> searchMovies(trimmed)
                MediaCategory.ANIMATED -> searchAnimated(trimmed)
            }
            val items = rawItems.distinctBy { it.id }
            if (items.isNotEmpty()) {
                synchronized(cacheLock) {
                    searchCache[cacheKey] = CachedEntry(items, System.currentTimeMillis())
                }
            }
            Result.success(items)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchPosterVariants(
        result: PosterSearchResult,
        onProgress: ((List<PosterVariant>) -> Unit)? = null
    ): List<PosterVariant> = withContext(Dispatchers.IO) {
        val cacheKey = "${result.category.name}|${result.id}|${result.title.lowercase()}|${result.posterUrl}"
        val now = System.currentTimeMillis()
        synchronized(cacheLock) {
            val cached = variantsCache[cacheKey]
            if (cached != null && now - cached.storedAtMs < VARIANTS_CACHE_TTL_MS) {
                onProgress?.invoke(cached.value)
                return@withContext cached.value
            }
        }

        val variantLock = Any()
        val variants = ArrayList<PosterVariant>(16)
        val seenImageKeys = HashSet<String>()

        fun addVariant(id: String, label: String, rawUrl: String): Boolean {
            val httpsUrl = rawUrl.trim().replace("http://", "https://")
            if (!httpsUrl.startsWith("https://")) return false
            val dedupeKey = normalizePosterDedupeKey(httpsUrl)
            return synchronized(variantLock) {
                if (variants.size < 14 && seenImageKeys.add(dedupeKey)) {
                    variants.add(PosterVariant(id = id, label = label, posterUrl = httpsUrl))
                    true
                } else {
                    false
                }
            }
        }

        fun addAllAndNotify(items: List<PosterVariant>) {
            var changed = false
            for (v in items) {
                if (addVariant(v.id, v.label, v.posterUrl)) {
                    changed = true
                }
            }
            if (changed) {
                val snap = synchronized(variantLock) { variants.take(12) }
                onProgress?.invoke(snap)
            }
        }

        fun snapshot(): List<PosterVariant> = synchronized(variantLock) { variants.take(12) }

        addVariant(id = "default", label = "Default", rawUrl = result.posterUrl)

        val targetNorm = normalizeTitle(result.title)
        val targetYear = YEAR_REGEX.find(result.subtitle)?.value?.toIntOrNull()
        val isShowType = result.category == MediaCategory.SERIES ||
            result.id.startsWith("tvmaze_") ||
            result.subtitle.contains("Series", ignoreCase = true)

        runCatching {
            coroutineScope {
                val justWatchDeferred = async {
                    withBoundedIo(3_000L, emptyList()) {
                        queryJustWatchPosterVariants(
                            title = result.title,
                            expectedYear = targetYear,
                            preferShow = isShowType,
                            preferMovie = !isShowType && result.category != MediaCategory.ANIME
                        )
                    }.also { addAllAndNotify(it) }
                }

                when (result.category) {
                    MediaCategory.ANIME -> {
                        val directMalId = result.id.removePrefix("jikan_")
                            .takeIf { result.id.startsWith("jikan_") }
                            ?.toIntOrNull()
                        val directAniListId = result.id.removePrefix("anilist_")
                            .takeIf { result.id.startsWith("anilist_") }
                            ?.toIntOrNull()

                        val aniListMediaDeferred = if (directAniListId != null) {
                            async {
                                withBoundedIo(2_200L, null) { queryAniListMediaById(directAniListId) }
                            }
                        } else {
                            null
                        }
                        val aniListSearchDeferred = async {
                            withBoundedIo(2_400L, emptyList()) { queryAniList(result.title) }
                        }
                        val wikiDeferred = async {
                            runCatching {
                                queryWikipediaPosterVariants(
                                    title = result.title,
                                    expectedYear = targetYear,
                                    searchSuffix = "anime"
                                )
                            }.getOrDefault(emptyList()).also { addAllAndNotify(it) }
                        }
                        val jikanSearchDeferred = async {
                            withBoundedIo(2_600L, emptyList()) { queryJikanAnime(result.title) }
                        }
                        val directPicturesDeferred = if (directMalId != null) {
                            async {
                                withBoundedIo(2_400L, emptyList()) { queryJikanAnimePictures(directMalId) }
                            }
                        } else {
                            null
                        }

                        // Resolve AniList metadata first (~150ms) to get romajiTitle, idMal & relations
                        val aniListMedia = aniListMediaDeferred?.await()
                        if (aniListMedia != null) {
                            val list = buildList {
                                if (!aniListMedia.posterUrl.isNullOrBlank()) {
                                    add(PosterVariant("anilist_main_${directAniListId}", "AniList HD", aniListMedia.posterUrl))
                                }
                                addAll(aniListMedia.relationPosters)
                            }
                            addAllAndNotify(list)
                        }

                        val romajiTitle = aniListMedia?.romajiTitle
                            ?.takeIf { it.isNotBlank() && !it.equals(result.title, ignoreCase = true) }
                        val targetNorms = buildSet {
                            if (targetNorm.isNotBlank()) add(targetNorm)
                            aniListMedia?.englishTitle?.let(::normalizeTitle)?.takeIf { it.isNotBlank() }?.let(::add)
                            aniListMedia?.romajiTitle?.let(::normalizeTitle)?.takeIf { it.isNotBlank() }?.let(::add)
                        }

                        val resolvedMalDirect = directMalId ?: aniListMedia?.malId
                        val kitsuPrimaryDef = async {
                            withBoundedIo(2_400L, emptyList()) {
                                queryKitsuAnimePosters(result.title, targetNorms, targetYear)
                            }.also { addAllAndNotify(it) }
                        }
                        val kitsuRomajiDef = if (romajiTitle != null) {
                            async {
                                withBoundedIo(2_400L, emptyList()) {
                                    queryKitsuAnimePosters(romajiTitle, targetNorms, targetYear)
                                }.also { addAllAndNotify(it) }
                            }
                        } else {
                            null
                        }
                        val shikimoriPrimaryDef = async {
                            withBoundedIo(2_400L, emptyList()) {
                                queryShikimoriAnimePosters(result.title, targetNorms)
                            }.also { addAllAndNotify(it) }
                        }
                        val shikimoriRomajiDef = if (romajiTitle != null) {
                            async {
                                withBoundedIo(2_400L, emptyList()) {
                                    queryShikimoriAnimePosters(romajiTitle, targetNorms)
                                }.also { addAllAndNotify(it) }
                            }
                        } else {
                            null
                        }
                        val shikimoriDirectDef = if (resolvedMalDirect != null) {
                            async {
                                withBoundedIo(2_200L, null) {
                                    queryShikimoriAnimeById(resolvedMalDirect)
                                }?.also { addAllAndNotify(listOf(it)) }
                            }
                        } else {
                            null
                        }
                        val justWatchRomajiDef = if (romajiTitle != null) {
                            async {
                                withBoundedIo(2_600L, emptyList()) {
                                    queryJustWatchPosterVariants(
                                        title = romajiTitle,
                                        expectedYear = targetYear,
                                        preferShow = isShowType,
                                        preferMovie = false,
                                        targetNormsOverride = targetNorms
                                    )
                                }.also { addAllAndNotify(it) }
                            }
                        } else {
                            null
                        }
                        val tvMazeAnimeDef = async {
                            runCatching {
                                queryTvMazeAnimePosters(
                                    queries = listOfNotNull(result.title, romajiTitle).distinct(),
                                    targetNorms = targetNorms,
                                    targetYear = targetYear
                                )
                            }.getOrDefault(emptyList()).also { addAllAndNotify(it) }
                        }
                        val aniListPicturesDef = if (resolvedMalDirect != null && directPicturesDeferred == null) {
                            async {
                                withBoundedIo(2_400L, emptyList()) { queryJikanAnimePictures(resolvedMalDirect) }
                            }
                        } else {
                            null
                        }

                        justWatchDeferred.await()
                        justWatchRomajiDef?.await()
                        tvMazeAnimeDef.await()
                        kitsuPrimaryDef.await()
                        kitsuRomajiDef?.await()
                        shikimoriPrimaryDef.await()
                        shikimoriRomajiDef?.await()
                        shikimoriDirectDef?.await()
                        wikiDeferred.await()

                        val aniListSearchMatches = aniListSearchDeferred.await()
                            .filter { item ->
                                val itemNorm = normalizeTitle(item.title)
                                targetNorms.any { norm -> titlesLooseMatch(itemNorm, norm) }
                            }
                            .mapIndexed { idx, item ->
                                PosterVariant("anilist_var_${idx}_${item.id}", "AniList Poster", item.posterUrl)
                            }
                        addAllAndNotify(aniListSearchMatches)

                        val jikanMatches = jikanSearchDeferred.await()
                            .filter { item ->
                                val itemNorm = normalizeTitle(item.title)
                                targetNorms.any { norm -> titlesLooseMatch(itemNorm, norm) }
                            }
                        addAllAndNotify(
                            jikanMatches.mapIndexed { idx, item ->
                                PosterVariant("jikan_var_${idx}_${item.id}", "MAL Key Art", item.posterUrl)
                            }
                        )

                        val jikanPictures = directPicturesDeferred?.await()
                            ?: aniListPicturesDef?.await()
                            ?: jikanMatches.firstOrNull()
                                ?.id
                                ?.removePrefix("jikan_")
                                ?.toIntOrNull()
                                ?.takeIf { snapshot().size < 10 }
                                ?.let { fallbackMal ->
                                    withBoundedIo(2_200L, emptyList()) { queryJikanAnimePictures(fallbackMal) }
                                }
                            ?: emptyList()
                        addAllAndNotify(
                            jikanPictures.mapIndexed { idx, variant ->
                                variant.copy(label = "Official Art ${idx + 1}")
                            }
                        )
                    }

                    MediaCategory.SERIES -> {
                        val directShowId = result.id.removePrefix("tvmaze_")
                            .takeIf { result.id.startsWith("tvmaze_") }
                            ?.toIntOrNull()
                        val imdbDeferred = async {
                            withBoundedIo(2_400L, emptyList()) { queryImdbRawMovies(result.title) }
                        }
                        val tvMazeDirectDef = if (directShowId != null) {
                            async {
                                val imgDef = async { withBoundedIo(2_200L, emptyList()) { queryTvMazePosterImages(directShowId) } }
                                val seaDef = async { withBoundedIo(2_200L, emptyList()) { queryTvMazeSeasonPosters(directShowId) } }
                                (imgDef.await() + seaDef.await()).also { addAllAndNotify(it) }
                            }
                        } else {
                            null
                        }
                        val showIdDeferred = if (directShowId == null) {
                            async {
                                withBoundedIo(2_400L, null) {
                                    val encoded = URLEncoder.encode(result.title, "UTF-8")
                                    val arr = JSONArray(httpGet("https://api.tvmaze.com/search/shows?q=$encoded"))
                                    var foundId: Int? = null
                                    for (i in 0 until arr.length()) {
                                        val show = arr.optJSONObject(i)?.optJSONObject("show") ?: continue
                                        if (titlesLooseMatch(normalizeTitle(show.optString("name")), targetNorm)) {
                                            foundId = show.optInt("id", 0).takeIf { it > 0 }
                                            break
                                        }
                                    }
                                    foundId
                                }
                            }
                        } else {
                            null
                        }

                        justWatchDeferred.await()
                        tvMazeDirectDef?.await()

                        val resolvedShowId = showIdDeferred?.await()
                        if (resolvedShowId != null) {
                            val imagesDef = async {
                                withBoundedIo(2_200L, emptyList()) { queryTvMazePosterImages(resolvedShowId) }
                            }
                            val seasonsDef = async {
                                withBoundedIo(2_200L, emptyList()) { queryTvMazeSeasonPosters(resolvedShowId) }
                            }
                            addAllAndNotify(imagesDef.await() + seasonsDef.await())
                        }

                        val imdbMatches = imdbDeferred.await()
                            .filter { item ->
                                (item.qid.equals("tvSeries", true) ||
                                    item.qid.equals("tvMiniSeries", true) ||
                                    item.q.contains("series", ignoreCase = true)) &&
                                    (item.width == 0 || item.height == 0 || item.height > item.width) &&
                                    titlesLooseMatch(normalizeTitle(item.title), targetNorm) &&
                                    yearsClose(item.yearInt, targetYear)
                            }
                        addAllAndNotify(
                            imdbMatches.map { item ->
                                PosterVariant("imdb_var_${item.imdbId}", "IMDb Poster", item.posterUrl)
                            }
                        )
                        val metahubId = imdbMatches.firstOrNull()?.imdbId
                        if (!metahubId.isNullOrBlank()) {
                            val metahubUrl = "https://images.metahub.space/poster/large/$metahubId/img"
                            if (withBoundedIo(1_800L, false) { isImageUrlReachable(metahubUrl) }) {
                                addAllAndNotify(listOf(PosterVariant("metahub_$metahubId", "HD Poster", metahubUrl)))
                            }
                        }
                    }

                    MediaCategory.MOVIE -> {
                        val directImdbId = result.id.removePrefix("imdb_")
                            .takeIf { result.id.startsWith("imdb_") && it.startsWith("tt") }
                        val directMetahubDef = if (!directImdbId.isNullOrBlank()) {
                            async {
                                val metahubUrl = "https://images.metahub.space/poster/large/$directImdbId/img"
                                if (withBoundedIo(1_800L, false) { isImageUrlReachable(metahubUrl) }) {
                                    addAllAndNotify(listOf(PosterVariant("metahub_$directImdbId", "HD Poster", metahubUrl)))
                                }
                            }
                        } else {
                            null
                        }
                        val imdbDeferred = async {
                            withBoundedIo(2_400L, emptyList()) { queryImdbRawMovies(result.title) }
                        }
                        val wikiDeferred = async {
                            runCatching { queryWikipediaPosterVariants(result.title, targetYear) }
                                .getOrDefault(emptyList())
                                .also { addAllAndNotify(it) }
                        }
                        val regionJobs = VARIANT_ITUNES_REGIONS.map { (country, _) ->
                            country to async {
                                withBoundedIo(2_400L, emptyList()) {
                                    queryItunesRawMovies(result.title, country, limit = 10)
                                }.also { raw ->
                                    addAllAndNotify(
                                        raw.filter { item ->
                                            !item.primaryGenre.equals("Animation", ignoreCase = true) &&
                                                !item.primaryGenre.equals("Anime", ignoreCase = true) &&
                                                titlesLooseMatch(normalizeTitle(item.title), targetNorm) &&
                                                yearsClose(item.yearInt, targetYear)
                                        }.map { item ->
                                            PosterVariant(
                                                id = "itunes_${country}_${item.trackId}",
                                                label = labelForRegion(country),
                                                posterUrl = item.posterUrl
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        justWatchDeferred.await()

                        val imdbMatches = imdbDeferred.await()
                            .filter { item ->
                                (item.qid.equals("movie", true) || item.qid.equals("tvMovie", true)) &&
                                    (item.width == 0 || item.height == 0 || item.height > item.width) &&
                                    titlesLooseMatch(normalizeTitle(item.title), targetNorm) &&
                                    yearsClose(item.yearInt, targetYear)
                            }
                        addAllAndNotify(
                            imdbMatches.map { item ->
                                val yrLabel = item.yearStr?.let { "IMDb ($it)" } ?: "IMDb Poster"
                                PosterVariant("imdb_var_${item.imdbId}", yrLabel, item.posterUrl)
                            }
                        )

                        directMetahubDef?.await()
                        if (directImdbId.isNullOrBlank()) {
                            val fallbackImdbId = imdbMatches.firstOrNull()?.imdbId
                            if (!fallbackImdbId.isNullOrBlank()) {
                                val metahubUrl = "https://images.metahub.space/poster/large/$fallbackImdbId/img"
                                if (withBoundedIo(1_800L, false) { isImageUrlReachable(metahubUrl) }) {
                                    addAllAndNotify(listOf(PosterVariant("metahub_$fallbackImdbId", "HD Poster", metahubUrl)))
                                }
                            }
                        }

                        wikiDeferred.await()
                        regionJobs.forEach { (_, deferred) -> deferred.await() }
                    }

                    MediaCategory.ANIMATED -> {
                        if (isShowType) {
                            val showId = result.id.removePrefix("tvmaze_anim_").toIntOrNull()
                            val imagesDef = if (showId != null) {
                                async {
                                    withBoundedIo(2_200L, emptyList()) { queryTvMazePosterImages(showId) }
                                        .also { addAllAndNotify(it) }
                                }
                            } else {
                                null
                            }
                            val seasonsDef = if (showId != null) {
                                async {
                                    withBoundedIo(2_200L, emptyList()) { queryTvMazeSeasonPosters(showId) }
                                        .also { addAllAndNotify(it) }
                                }
                            } else {
                                null
                            }
                            val imdbDef = async {
                                withBoundedIo(2_400L, emptyList()) { queryImdbRawMovies(result.title) }
                            }

                            justWatchDeferred.await()
                            imagesDef?.await()
                            seasonsDef?.await()
                            val imdbMatches = imdbDef.await()
                                .filter { item ->
                                    (item.qid.equals("tvSeries", true) || item.qid.equals("tvMiniSeries", true)) &&
                                        (item.width == 0 || item.height == 0 || item.height > item.width) &&
                                        titlesLooseMatch(normalizeTitle(item.title), targetNorm) &&
                                        yearsClose(item.yearInt, targetYear)
                                }
                            addAllAndNotify(
                                imdbMatches.map { item ->
                                    PosterVariant("imdb_var_${item.imdbId}", "IMDb Poster", item.posterUrl)
                                }
                            )
                        } else {
                            val directImdbId = result.id.removePrefix("imdb_anim_")
                                .takeIf { result.id.startsWith("imdb_anim_") && it.startsWith("tt") }
                            val directMetahubDef = if (!directImdbId.isNullOrBlank()) {
                                async {
                                    val metahubUrl = "https://images.metahub.space/poster/large/$directImdbId/img"
                                    if (withBoundedIo(1_800L, false) { isImageUrlReachable(metahubUrl) }) {
                                        addAllAndNotify(listOf(PosterVariant("metahub_anim_$directImdbId", "HD Poster", metahubUrl)))
                                    }
                                }
                            } else {
                                null
                            }
                            val imdbDeferred = async {
                                withBoundedIo(2_400L, emptyList()) { queryImdbRawMovies(result.title) }
                            }
                            val wikiDeferred = async {
                                runCatching { queryWikipediaPosterVariants(result.title, targetYear) }
                                    .getOrDefault(emptyList())
                                    .also { addAllAndNotify(it) }
                            }
                            val regionJobs = VARIANT_ITUNES_REGIONS.map { (country, _) ->
                                country to async {
                                    withBoundedIo(2_400L, emptyList()) {
                                        queryItunesRawMovies(result.title, country, limit = 10)
                                    }.also { raw ->
                                        addAllAndNotify(
                                            raw.filter { item ->
                                                !item.primaryGenre.equals("Anime", ignoreCase = true) &&
                                                    titlesLooseMatch(normalizeTitle(item.title), targetNorm) &&
                                                    yearsClose(item.yearInt, targetYear)
                                            }.map { item ->
                                                PosterVariant(
                                                    id = "itunes_anim_${country}_${item.trackId}",
                                                    label = labelForRegion(country),
                                                    posterUrl = item.posterUrl
                                                )
                                            }
                                        )
                                    }
                                }
                            }

                            justWatchDeferred.await()

                            val imdbMatches = imdbDeferred.await()
                                .filter { item ->
                                    (item.qid.equals("movie", true) || item.qid.equals("tvMovie", true)) &&
                                        (item.width == 0 || item.height == 0 || item.height > item.width) &&
                                        titlesLooseMatch(normalizeTitle(item.title), targetNorm) &&
                                        yearsClose(item.yearInt, targetYear)
                                }
                            addAllAndNotify(
                                imdbMatches.map { item ->
                                    PosterVariant("imdb_anim_var_${item.imdbId}", "IMDb Poster", item.posterUrl)
                                }
                            )

                            directMetahubDef?.await()
                            if (directImdbId.isNullOrBlank()) {
                                val fallbackImdbId = imdbMatches.firstOrNull()?.imdbId
                                if (!fallbackImdbId.isNullOrBlank()) {
                                    val metahubUrl = "https://images.metahub.space/poster/large/$fallbackImdbId/img"
                                    if (withBoundedIo(1_800L, false) { isImageUrlReachable(metahubUrl) }) {
                                        addAllAndNotify(listOf(PosterVariant("metahub_anim_$fallbackImdbId", "HD Poster", metahubUrl)))
                                    }
                                }
                            }

                            wikiDeferred.await()
                            regionJobs.forEach { (_, deferred) -> deferred.await() }
                        }
                    }
                }
            }
        }
        val finalList = snapshot()
        if (finalList.size > 1) {
            synchronized(cacheLock) {
                variantsCache[cacheKey] = CachedEntry(finalList, System.currentTimeMillis())
            }
        }
        finalList
    }

    private suspend fun searchAnime(query: String): List<PosterSearchResult> = coroutineScope {
        val aniListItems = withBoundedIo(3_000L, emptyList()) { queryAniList(query) }
        if (aniListItems.isNotEmpty()) return@coroutineScope aniListItems
        val jikanDeferred = async {
            withBoundedIo(3_200L, emptyList()) { queryJikanAnime(query) }
        }
        val kitsuDeferred = async {
            withBoundedIo(3_200L, emptyList()) { queryKitsuAnimeSearch(query) }
        }
        val jikanItems = jikanDeferred.await()
        if (jikanItems.isNotEmpty()) return@coroutineScope jikanItems
        kitsuDeferred.await()
    }

    private fun queryAniList(query: String): List<PosterSearchResult> {
        val graphqlQuery = """
            query (${'$'}search: String) {
              Page(page: 1, perPage: 18) {
                media(
                  search: ${'$'}search,
                  type: ANIME,
                  format_in: [TV, TV_SHORT, MOVIE, SPECIAL, OVA, ONA],
                  isAdult: false,
                  sort: [SEARCH_MATCH, POPULARITY_DESC]
                ) {
                  id
                  format
                  title {
                    english
                    romaji
                  }
                  seasonYear
                  coverImage {
                    extraLarge
                    large
                  }
                }
              }
            }
        """.trimIndent()

        val payload = JSONObject().apply {
            put("query", graphqlQuery)
            put("variables", JSONObject().apply { put("search", query) })
        }

        val responseText = httpPostJson("https://graphql.anilist.co", payload.toString())
        val root = JSONObject(responseText)
        val mediaArray = root.optJSONObject("data")
            ?.optJSONObject("Page")
            ?.optJSONArray("media") ?: return emptyList()

        val results = ArrayList<PosterSearchResult>(mediaArray.length())
        for (i in 0 until mediaArray.length()) {
            val item = mediaArray.optJSONObject(i) ?: continue
            val coverObj = item.optJSONObject("coverImage") ?: continue
            val posterUrl = coverObj.optString("extraLarge").ifBlank { coverObj.optString("large") }
            if (!posterUrl.startsWith("https://")) continue

            val titleObj = item.optJSONObject("title")
            val title = titleObj?.optString("english")
                ?.takeIf { it.isNotBlank() && it != "null" }
                ?: titleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
                ?: continue
            val format = item.optString("format")
            val typeLabel = if (format.equals("MOVIE", ignoreCase = true)) {
                "Anime Movie"
            } else {
                "Anime Series"
            }
            val year = item.optInt("seasonYear", 0)
            val subtitle = if (year > 0) "$typeLabel • $year" else typeLabel

            results.add(
                PosterSearchResult(
                    id = "anilist_${item.optInt("id", i)}",
                    title = title,
                    subtitle = subtitle,
                    posterUrl = posterUrl,
                    category = MediaCategory.ANIME
                )
            )
        }
        return results
    }

    private fun queryJikanAnime(query: String): List<PosterSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val responseText = httpGet("https://api.jikan.moe/v4/anime?q=$encoded&limit=18&sfw=true")
        val root = JSONObject(responseText)
        val data = root.optJSONArray("data") ?: return emptyList()

        val results = ArrayList<PosterSearchResult>(data.length())
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val jikanType = item.optString("type")
            if (jikanType.equals("Music", ignoreCase = true) ||
                jikanType.equals("CM", ignoreCase = true) ||
                jikanType.equals("PV", ignoreCase = true)
            ) {
                continue
            }
            val jpg = item.optJSONObject("images")?.optJSONObject("jpg") ?: continue
            val posterUrl = jpg.optString("large_image_url").ifBlank { jpg.optString("image_url") }
            if (!posterUrl.startsWith("https://")) continue

            val title = item.optString("title_english")
                .takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("title").takeIf { it.isNotBlank() }
                ?: continue
            val typeLabel = if (jikanType.equals("Movie", ignoreCase = true)) {
                "Anime Movie"
            } else {
                "Anime Series"
            }
            val year = item.optInt("year", 0)
            val subtitle = if (year > 0) "$typeLabel • $year" else typeLabel

            results.add(
                PosterSearchResult(
                    id = "jikan_${item.optInt("mal_id", i)}",
                    title = title,
                    subtitle = subtitle,
                    posterUrl = posterUrl,
                    category = MediaCategory.ANIME
                )
            )
        }
        return results
    }

    private suspend fun searchSeries(query: String): List<PosterSearchResult> = coroutineScope {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val aniListDeferred = async {
            withBoundedIo(2_200L, emptyList()) {
                fetchAniListTitleEntries(
                    query = query,
                    formats = listOf("TV", "TV_SHORT", "OVA", "ONA", "SPECIAL")
                )
            }
        }
        val responseText = httpGet("https://api.tvmaze.com/search/shows?q=$encoded")
        val array = JSONArray(responseText)

        var hasAnimationCandidate = false
        for (i in 0 until array.length()) {
            val show = array.optJSONObject(i)?.optJSONObject("show") ?: continue
            if (show.optString("type").equals("Animation", ignoreCase = true)) {
                hasAnimationCandidate = true
                break
            }
        }
        val aniListSeriesTitles = if (hasAnimationCandidate) {
            aniListDeferred.await()
        } else {
            aniListDeferred.cancel()
            emptyList()
        }

        val results = ArrayList<PosterSearchResult>(array.length())
        for (i in 0 until array.length()) {
            val wrapper = array.optJSONObject(i) ?: continue
            val show = wrapper.optJSONObject("show") ?: continue
            val imageObj = show.optJSONObject("image") ?: continue
            val rawUrl = imageObj.optString("original").ifBlank { imageObj.optString("medium") }
            val posterUrl = rawUrl.replace("http://", "https://")
            if (!posterUrl.startsWith("https://")) continue

            val title = show.optString("name").takeIf { it.isNotBlank() } ?: continue
            val type = show.optString("type")
            val language = show.optString("language")
            val genresArray = show.optJSONArray("genres")
            val genres = buildList {
                if (genresArray != null) {
                    for (g in 0 until genresArray.length()) {
                        val genre = genresArray.optString(g)
                        if (genre.isNotBlank()) add(genre)
                    }
                }
            }
            val yearStr = show.optString("premiered").takeIf { it.length >= 4 }?.substring(0, 4)
            val yearInt = yearStr?.toIntOrNull()

            if (!isAllowedSeriesShow(
                    type = type,
                    language = language,
                    genres = genres,
                    title = title,
                    premieredYear = yearInt,
                    aniListAnimeSeries = aniListSeriesTitles
                )
            ) {
                continue
            }

            val subtitle = if (yearStr != null) "Series • $yearStr" else "Series"

            results.add(
                PosterSearchResult(
                    id = "tvmaze_${show.optInt("id", i)}",
                    title = title,
                    subtitle = subtitle,
                    posterUrl = posterUrl,
                    category = MediaCategory.SERIES
                )
            )
            if (results.size >= 16) break
        }
        results
    }

    private suspend fun searchMovies(query: String): List<PosterSearchResult> = coroutineScope {
        val aniListDeferred = async {
            withBoundedIo(2_400L, emptyList()) {
                fetchAniListTitleEntries(
                    query = query,
                    formats = listOf("MOVIE")
                )
            }
        }
        val imdbDeferred = async {
            runCatching { queryImdbRawMovies(query) }
        }
        val itunesUsDeferred = async {
            runCatching { queryItunesRawMovies(query, "US", limit = 25) }
        }
        val itunesInDeferred = async {
            runCatching { queryItunesRawMovies(query, "IN", limit = 20) }
        }
        val itunesAnimatedProbeDeferred = if (!hasAnimatedCue(query)) {
            async {
                withBoundedIo(2_400L, emptyList()) {
                    queryItunesRawMovies("$query animated", "US", limit = 18)
                }
            }
        } else {
            null
        }
        val wikiAnimDeferred = async {
            withBoundedIo(2_400L, emptyList()) { queryWikipediaAnimatedFilms(query) }
        }

        val imdbAttempt = imdbDeferred.await()
        val itunesUsAttempt = itunesUsDeferred.await()
        val imdbRaw = imdbAttempt.getOrNull().orEmpty()
        val itunesUsRaw = itunesUsAttempt.getOrNull().orEmpty()
        val itunesAnimatedProbeRaw = itunesAnimatedProbeDeferred?.await().orEmpty()
        val itunesInAttempt = itunesInDeferred.await()
        val itunesInRaw = itunesInAttempt.getOrNull().orEmpty()

        if (imdbAttempt.isFailure &&
            itunesUsAttempt.isFailure &&
            itunesInAttempt.isFailure
        ) {
            throw (imdbAttempt.exceptionOrNull()
                ?: itunesUsAttempt.exceptionOrNull()
                ?: IllegalStateException("Movie search failed"))
        }

        val aniListMovies = aniListDeferred.await()
        val wikiAnimEntries = wikiAnimDeferred.await()
        val itunesAnimatedEntries = (itunesUsRaw + itunesInRaw + itunesAnimatedProbeRaw)
            .filter { item ->
                isAnimatedMovieMetadata(
                    primaryGenreName = item.primaryGenre,
                    artistName = item.artistName,
                    title = item.title,
                    releaseYear = item.yearInt,
                    description = item.description
                )
            }
            .mapNotNull { item ->
                val norm = normalizeTitle(item.title)
                if (norm.isEmpty()) null else AnimatedTitleEntry(norm, item.yearInt)
            }
        val animatedMovieEntries = (itunesAnimatedEntries + wikiAnimEntries).distinct()

        val seenKeys = HashSet<String>()
        val results = ArrayList<PosterSearchResult>(20)

        for (candidate in imdbRaw) {
            if (!isAllowedImdbMovie(
                    qid = candidate.qid,
                    q = candidate.q,
                    title = candidate.title,
                    castSubtitle = candidate.castSubtitle,
                    releaseYear = candidate.yearInt,
                    width = candidate.width,
                    height = candidate.height,
                    aniListAnimeMovies = aniListMovies,
                    animatedMovieEntries = animatedMovieEntries
                )
            ) {
                continue
            }

            val key = "${normalizeTitle(candidate.title)}_${candidate.yearStr ?: ""}"
            if (seenKeys.add(key)) {
                val subtitle = if (candidate.yearStr != null) "Movie • ${candidate.yearStr}" else "Movie"
                results.add(
                    PosterSearchResult(
                        id = "imdb_${candidate.imdbId}",
                        title = candidate.title,
                        subtitle = subtitle,
                        posterUrl = candidate.posterUrl,
                        category = MediaCategory.MOVIE
                    )
                )
            }
            if (results.size >= 18) break
        }

        if (results.size < 18) {
            for (candidate in (itunesUsRaw + itunesInRaw)) {
                if (!isAllowedMovieItem(
                        kind = candidate.kind,
                        primaryGenreName = candidate.primaryGenre,
                        artistName = candidate.artistName,
                        title = candidate.title,
                        releaseYear = candidate.yearInt,
                        description = candidate.description,
                        aniListAnimeMovies = aniListMovies,
                        animatedMovieEntries = animatedMovieEntries
                    )
                ) {
                    continue
                }

                val key = "${normalizeTitle(candidate.title)}_${candidate.yearStr ?: ""}"
                if (seenKeys.add(key)) {
                    val subtitle = if (candidate.yearStr != null) "Movie • ${candidate.yearStr}" else "Movie"
                    results.add(
                        PosterSearchResult(
                            id = "itunes_${candidate.trackId}",
                            title = candidate.title,
                            subtitle = subtitle,
                            posterUrl = candidate.posterUrl,
                            category = MediaCategory.MOVIE
                        )
                    )
                }
                if (results.size >= 18) break
            }
        }
        results
    }

    private suspend fun searchAnimated(query: String): List<PosterSearchResult> = coroutineScope {
        val aniListDeferred = async {
            withBoundedIo(2_400L, emptyList()) {
                fetchAniListTitleEntries(
                    query = query,
                    formats = listOf("TV", "TV_SHORT", "MOVIE", "OVA", "ONA", "SPECIAL")
                )
            }
        }
        val itunesUsDeferred = async {
            runCatching { queryItunesRawMovies(query, "US", limit = 24) }
        }
        val itunesInDeferred = async {
            runCatching { queryItunesRawMovies(query, "IN", limit = 18) }
        }
        val hasAnimWord = hasAnimatedCue(query)
        val itunesAnimatedQueryDeferred = if (!hasAnimWord) {
            async {
                runCatching { queryItunesRawMovies("$query animated", "US", limit = 16) }
            }
        } else {
            null
        }
        val itunesCartoonQueryDeferred = if (!hasAnimWord) {
            async {
                withBoundedIo(2_600L, emptyList()) {
                    queryItunesRawMovies("$query cartoon", "US", limit = 14)
                }
            }
        } else {
            null
        }
        val imdbDirectDeferred = async {
            runCatching { queryImdbRawMovies(query) }
        }
        val imdbAnimDeferred = if (!hasAnimWord) {
            async {
                withBoundedIo(2_600L, emptyList()) { queryImdbRawMovies("$query animated") }
            }
        } else {
            null
        }
        val imdbCartoonDeferred = if (!hasAnimWord) {
            async {
                withBoundedIo(2_600L, emptyList()) { queryImdbRawMovies("$query cartoon") }
            }
        } else {
            null
        }
        val wikiAnimDeferred = async {
            withBoundedIo(2_400L, emptyList()) { queryWikipediaAnimatedFilms(query) }
        }
        val tvmazeDeferred = async {
            withBoundedIo<JSONArray?>(2_800L, null) {
                val encoded = URLEncoder.encode(query, "UTF-8")
                JSONArray(httpGet("https://api.tvmaze.com/search/shows?q=$encoded"))
            }
        }

        val itunesUsAttempt = itunesUsDeferred.await()
        val itunesInAttempt = itunesInDeferred.await()
        val itunesAnimAttempt = itunesAnimatedQueryDeferred?.await()
        val itunesCartoonAttempt = itunesCartoonQueryDeferred?.await()?.let { Result.success(it) }
        val imdbDirectAttempt = imdbDirectDeferred.await()
        val imdbAnimAttempt = imdbAnimDeferred?.await()?.let { Result.success(it) }
        val imdbCartoonAttempt = imdbCartoonDeferred?.await()?.let { Result.success(it) }
        val wikiAnimEntries = wikiAnimDeferred.await()
        val tvmazeArray = tvmazeDeferred.await()
        val tvmazeAttempt = if (tvmazeArray != null) Result.success(tvmazeArray) else Result.failure(IllegalStateException("TVmaze empty"))

        val allSourcesFailed = itunesUsAttempt.isFailure &&
            itunesInAttempt.isFailure &&
            (itunesAnimAttempt == null || itunesAnimAttempt.isFailure) &&
            (itunesCartoonAttempt == null || itunesCartoonAttempt.isFailure) &&
            imdbDirectAttempt.isFailure &&
            tvmazeAttempt.isFailure
        if (allSourcesFailed) {
            throw (itunesUsAttempt.exceptionOrNull()
                ?: imdbDirectAttempt.exceptionOrNull()
                ?: tvmazeAttempt.exceptionOrNull()
                ?: IllegalStateException("Animated search failed"))
        }

        val aniListEntries = aniListDeferred.await()
        val seenKeys = HashSet<String>()
        val results = ArrayList<PosterSearchResult>(22)

        val directItunes = itunesUsAttempt.getOrNull().orEmpty() + itunesInAttempt.getOrNull().orEmpty()
        val animQueryItunes = itunesAnimAttempt?.getOrNull().orEmpty() +
            itunesCartoonAttempt?.getOrNull().orEmpty()
        val animatedQueryTrackIds = animQueryItunes.mapTo(HashSet()) { it.trackId }

        val allowedItunesAnimated = ArrayList<RawItunesMovie>()
        for (candidate in (directItunes + animQueryItunes)) {
            if (!isAllowedAnimatedMovieItem(
                    kind = candidate.kind,
                    primaryGenreName = candidate.primaryGenre,
                    artistName = candidate.artistName,
                    title = candidate.title,
                    releaseYear = candidate.yearInt,
                    description = candidate.description,
                    aniListAnimeEntries = aniListEntries,
                    fromAnimatedQuery = candidate.trackId in animatedQueryTrackIds,
                    verifiedAnimatedEntries = wikiAnimEntries
                )
            ) {
                continue
            }
            allowedItunesAnimated.add(candidate)
        }

        val itunesAnimatedEntries = allowedItunesAnimated.mapNotNull { item ->
            val norm = normalizeTitle(item.title)
            if (norm.isEmpty()) null else AnimatedTitleEntry(norm, item.yearInt)
        }
        val verifiedAnimatedEntries = (itunesAnimatedEntries + wikiAnimEntries).distinct()

        for (candidate in allowedItunesAnimated) {
            val key = "${normalizeTitle(candidate.title)}_${candidate.yearStr ?: ""}"
            if (seenKeys.add(key)) {
                val subtitle = if (candidate.yearStr != null) {
                    "Animated Movie • ${candidate.yearStr}"
                } else {
                    "Animated Movie"
                }
                results.add(
                    PosterSearchResult(
                        id = "itunes_anim_${candidate.trackId}",
                        title = candidate.title,
                        subtitle = subtitle,
                        posterUrl = candidate.posterUrl,
                        category = MediaCategory.ANIMATED
                    )
                )
            }
            if (results.size >= 16) break
        }

        val allImdbAnimatedCandidates = imdbDirectAttempt.getOrNull().orEmpty() +
            imdbAnimAttempt?.getOrNull().orEmpty() +
            imdbCartoonAttempt?.getOrNull().orEmpty()
        if (results.size < 16) {
            for (candidate in allImdbAnimatedCandidates) {
                if (!isAllowedAnimatedImdbMovie(
                        qid = candidate.qid,
                        q = candidate.q,
                        title = candidate.title,
                        castSubtitle = candidate.castSubtitle,
                        releaseYear = candidate.yearInt,
                        width = candidate.width,
                        height = candidate.height,
                        aniListAnimeEntries = aniListEntries,
                        verifiedAnimatedEntries = verifiedAnimatedEntries
                    )
                ) {
                    continue
                }
                val key = "${normalizeTitle(candidate.title)}_${candidate.yearStr ?: ""}"
                if (seenKeys.add(key)) {
                    val subtitle = if (candidate.yearStr != null) {
                        "Animated Movie • ${candidate.yearStr}"
                    } else {
                        "Animated Movie"
                    }
                    results.add(
                        PosterSearchResult(
                            id = "imdb_anim_${candidate.imdbId}",
                            title = candidate.title,
                            subtitle = subtitle,
                            posterUrl = candidate.posterUrl,
                            category = MediaCategory.ANIMATED
                        )
                    )
                }
                if (results.size >= 16) break
            }
        }

        val tvArray = tvmazeAttempt.getOrNull()
        if (tvArray != null && results.size < 22) {
            for (i in 0 until tvArray.length()) {
                val show = tvArray.optJSONObject(i)?.optJSONObject("show") ?: continue
                val imageObj = show.optJSONObject("image") ?: continue
                val rawUrl = imageObj.optString("original").ifBlank { imageObj.optString("medium") }
                val posterUrl = rawUrl.replace("http://", "https://")
                if (!posterUrl.startsWith("https://")) continue

                val title = show.optString("name").takeIf { it.isNotBlank() } ?: continue
                val type = show.optString("type")
                val language = show.optString("language")
                val genresArray = show.optJSONArray("genres")
                val genres = buildList {
                    if (genresArray != null) {
                        for (g in 0 until genresArray.length()) {
                            val genre = genresArray.optString(g)
                            if (genre.isNotBlank()) add(genre)
                        }
                    }
                }
                val yearStr = show.optString("premiered").takeIf { it.length >= 4 }?.substring(0, 4)
                val yearInt = yearStr?.toIntOrNull()

                if (!isAllowedAnimatedShow(
                        type = type,
                        language = language,
                        genres = genres,
                        title = title,
                        premieredYear = yearInt,
                        aniListAnimeEntries = aniListEntries
                    )
                ) {
                    continue
                }

                val key = "${normalizeTitle(title)}_${yearStr ?: ""}"
                if (seenKeys.add(key)) {
                    val subtitle = if (yearStr != null) {
                        "Animated Series • $yearStr"
                    } else {
                        "Animated Series"
                    }
                    results.add(
                        PosterSearchResult(
                            id = "tvmaze_anim_${show.optInt("id", i)}",
                            title = title,
                            subtitle = subtitle,
                            posterUrl = posterUrl,
                            category = MediaCategory.ANIMATED
                        )
                    )
                }
                if (results.size >= 22) break
            }
        }
        results
    }

    internal data class RawImdbMovie(
        val imdbId: String,
        val title: String,
        val qid: String,
        val q: String,
        val castSubtitle: String,
        val yearStr: String?,
        val yearInt: Int?,
        val width: Int,
        val height: Int,
        val posterUrl: String
    )

    private fun queryImdbRawMovies(query: String): List<RawImdbMovie> {
        val cleaned = query.trim()
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
            .ifBlank { query.trim().lowercase() }
        val encodedPath = URLEncoder.encode(cleaned, "UTF-8").replace("+", "%20")
        val url = "https://v3.sg.media-imdb.com/suggestion/x/$encodedPath.json?includeVideos=0"
        val responseText = httpGet(url)
        return parseImdbRawMovies(responseText)
    }

    internal fun parseImdbRawMovies(responseText: String): List<RawImdbMovie> {
        val root = JSONObject(responseText)
        val array = root.optJSONArray("d") ?: return emptyList()

        val list = ArrayList<RawImdbMovie>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val imdbId = item.optString("id")
            if (!imdbId.startsWith("tt")) continue

            val imageObj = item.optJSONObject("i") ?: continue
            val rawUrl = imageObj.optString("imageUrl")
            val posterUrl = formatImdbPosterUrl(rawUrl)
            if (!posterUrl.startsWith("https://")) continue

            val title = item.optString("l").takeIf { it.isNotBlank() } ?: continue
            val yearInt = item.optInt("y", 0).takeIf { it > 0 }
            val yearStr = yearInt?.toString()
                ?: item.optString("yr").takeIf { it.length >= 4 }?.substring(0, 4)?.takeIf { yr ->
                    yr.all { it.isDigit() }
                }

            list.add(
                RawImdbMovie(
                    imdbId = imdbId,
                    title = title,
                    qid = item.optString("qid"),
                    q = item.optString("q"),
                    castSubtitle = item.optString("s"),
                    yearStr = yearStr,
                    yearInt = yearInt ?: yearStr?.toIntOrNull(),
                    width = imageObj.optInt("width", 0),
                    height = imageObj.optInt("height", 0),
                    posterUrl = posterUrl
                )
            )
        }
        return list
    }

    internal fun formatImdbPosterUrl(rawUrl: String): String {
        val httpsUrl = rawUrl.trim().replace("http://", "https://")
        if (!httpsUrl.startsWith("https://")) return ""
        return httpsUrl.replace(IMDB_IMAGE_SUFFIX_REGEX, "._V1_UX600_.")
    }

    private data class RawItunesMovie(
        val trackId: Long,
        val title: String,
        val artistName: String,
        val kind: String,
        val primaryGenre: String,
        val description: String,
        val yearStr: String?,
        val yearInt: Int?,
        val posterUrl: String
    )

    private fun queryItunesRawMovies(
        query: String,
        country: String,
        limit: Int = 50
    ): List<RawItunesMovie> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://itunes.apple.com/search?term=$encoded&country=$country&media=movie&entity=movie&limit=$limit"
        val responseText = httpGet(url)
        val root = JSONObject(responseText)
        val array = root.optJSONArray("results") ?: return emptyList()

        val list = ArrayList<RawItunesMovie>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val rawArtwork = item.optString("artworkUrl100").ifBlank { item.optString("artworkUrl60") }
            if (rawArtwork.isBlank()) continue
            val posterUrl = rawArtwork
                .replace("http://", "https://")
                .replace(Regex("\\d+x\\d+bb"), "600x900bb")
            if (!posterUrl.startsWith("https://")) continue

            val title = item.optString("trackName").takeIf { it.isNotBlank() } ?: continue
            val yearStr = item.optString("releaseDate").takeIf { it.length >= 4 }?.substring(0, 4)

            val shortDesc = item.optString("shortDescription")
            val longDesc = item.optString("longDescription")
            val combinedDesc = listOf(shortDesc, longDesc)
                .filter { it.isNotBlank() }
                .joinToString(" ")

            list.add(
                RawItunesMovie(
                    trackId = item.optLong("trackId", i.toLong()),
                    title = title,
                    artistName = item.optString("artistName"),
                    kind = item.optString("kind"),
                    primaryGenre = item.optString("primaryGenreName"),
                    description = combinedDesc,
                    yearStr = yearStr,
                    yearInt = yearStr?.toIntOrNull(),
                    posterUrl = posterUrl
                )
            )
        }
        return list
    }

    private fun queryTvMazeSeasonPosters(showId: Int): List<PosterVariant> {
        val responseText = httpGet("https://api.tvmaze.com/shows/$showId/seasons")
        return parseTvMazeSeasonPosters(responseText)
    }

    internal fun parseTvMazeSeasonPosters(responseText: String): List<PosterVariant> {
        val array = JSONArray(responseText)
        val list = ArrayList<PosterVariant>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val imageObj = item.optJSONObject("image") ?: continue
            val rawUrl = imageObj.optString("original").ifBlank { imageObj.optString("medium") }
            val httpsUrl = rawUrl.replace("http://", "https://")
            if (!httpsUrl.startsWith("https://")) continue
            val num = item.optInt("number", i + 1)
            list.add(
                PosterVariant(
                    id = "tvmaze_season_${item.optInt("id", num)}",
                    label = "Season $num",
                    posterUrl = httpsUrl
                )
            )
        }
        return list
    }

    private data class AniListMediaExtra(
        val malId: Int?,
        val englishTitle: String?,
        val romajiTitle: String?,
        val posterUrl: String?,
        val relationPosters: List<PosterVariant>
    )

    private fun queryAniListMediaById(id: Int): AniListMediaExtra? {
        val graphqlQuery = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                idMal
                title {
                  english
                  romaji
                }
                coverImage {
                  extraLarge
                  large
                }
                relations {
                  edges {
                    relationType
                    node {
                      id
                      type
                      format
                      coverImage {
                        extraLarge
                        large
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().apply {
            put("query", graphqlQuery)
            put("variables", JSONObject().apply { put("id", id) })
        }
        val responseText = httpPostJson("https://graphql.anilist.co", payload.toString())
        val media = JSONObject(responseText).optJSONObject("data")?.optJSONObject("Media") ?: return null
        val malId = media.optInt("idMal", 0).takeIf { it > 0 }
        val titleObj = media.optJSONObject("title")
        val englishTitle = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
        val romajiTitle = titleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
        val cover = media.optJSONObject("coverImage")
        val poster = cover?.optString("extraLarge")?.takeIf { it.startsWith("https://") }
            ?: cover?.optString("large")?.takeIf { it.startsWith("https://") }

        val allowedRelTypes = setOf("SEQUEL", "PREQUEL", "PARENT", "SIDE_STORY", "SUMMARY", "ALTERNATIVE")
        val relEdges = media.optJSONObject("relations")?.optJSONArray("edges")
        val relationPosters = ArrayList<PosterVariant>(8)
        if (relEdges != null) {
            for (i in 0 until relEdges.length()) {
                val edge = relEdges.optJSONObject(i) ?: continue
                val relType = edge.optString("relationType")
                if (relType !in allowedRelTypes) continue
                val node = edge.optJSONObject("node") ?: continue
                if (!node.optString("type").equals("ANIME", ignoreCase = true)) continue
                val relCover = node.optJSONObject("coverImage") ?: continue
                val relUrl = relCover.optString("extraLarge")
                    .ifBlank { relCover.optString("large") }
                if (!relUrl.startsWith("https://")) continue
                val fmtLabel = when (node.optString("format").uppercase()) {
                    "MOVIE" -> "Anime Movie"
                    "OVA", "ONA", "SPECIAL" -> node.optString("format")
                    else -> "Related Season"
                }
                relationPosters.add(
                    PosterVariant(
                        id = "anilist_rel_${node.optInt("id", i)}",
                        label = fmtLabel,
                        posterUrl = relUrl
                    )
                )
                if (relationPosters.size >= 8) break
            }
        }
        return AniListMediaExtra(
            malId = malId,
            englishTitle = englishTitle,
            romajiTitle = romajiTitle,
            posterUrl = poster,
            relationPosters = relationPosters
        )
    }

    private fun queryKitsuAnimeSearch(query: String): List<PosterSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val responseText = httpGet(
            "https://kitsu.io/api/edge/anime?filter[text]=$encoded&page[limit]=16",
            accept = "application/vnd.api+json"
        )
        val data = JSONObject(responseText).optJSONArray("data") ?: return emptyList()
        val results = ArrayList<PosterSearchResult>(data.length())
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val attrs = item.optJSONObject("attributes") ?: continue
            val posterObj = attrs.optJSONObject("posterImage") ?: continue
            val posterUrl = posterObj.optString("original")
                .ifBlank { posterObj.optString("large") }
                .ifBlank { posterObj.optString("medium") }
                .replace("http://", "https://")
            if (!posterUrl.startsWith("https://")) continue
            val titlesObj = attrs.optJSONObject("titles")
            val title = titlesObj?.optString("en")?.takeIf { it.isNotBlank() }
                ?: attrs.optString("canonicalTitle").takeIf { it.isNotBlank() }
                ?: continue
            val subtype = attrs.optString("subtype")
            val typeLabel = if (subtype.equals("movie", ignoreCase = true)) "Anime Movie" else "Anime Series"
            val yearStr = attrs.optString("startDate").takeIf { it.length >= 4 }?.substring(0, 4)
            val subtitle = if (yearStr != null) "$typeLabel • $yearStr" else typeLabel
            results.add(
                PosterSearchResult(
                    id = "kitsu_${item.optString("id", i.toString())}",
                    title = title,
                    subtitle = subtitle,
                    posterUrl = posterUrl,
                    category = MediaCategory.ANIME
                )
            )
        }
        return results
    }

    private fun queryKitsuAnimePosters(
        query: String,
        targetNorms: Set<String>,
        targetYear: Int?
    ): List<PosterVariant> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val responseText = httpGet(
            "https://kitsu.io/api/edge/anime?filter[text]=$encoded&page[limit]=10",
            accept = "application/vnd.api+json"
        )
        return parseKitsuPosters(responseText, targetNorms, targetYear)
    }

    internal fun parseKitsuPosters(
        responseText: String,
        targetNorm: String,
        targetYear: Int?
    ): List<PosterVariant> = parseKitsuPosters(responseText, setOf(targetNorm), targetYear)

    internal fun parseKitsuPosters(
        responseText: String,
        targetNorms: Set<String>,
        targetYear: Int?
    ): List<PosterVariant> {
        val data = JSONObject(responseText).optJSONArray("data") ?: return emptyList()
        val list = ArrayList<PosterVariant>(data.length())
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val attrs = item.optJSONObject("attributes") ?: continue
            val titlesObj = attrs.optJSONObject("titles")
            val candidates = buildList {
                attrs.optString("canonicalTitle").takeIf { it.isNotBlank() }?.let(::add)
                if (titlesObj != null) {
                    val keys = titlesObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        titlesObj.optString(k).takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
            }
            val titleMatched = candidates.any { cand ->
                val cNorm = normalizeTitle(cand)
                targetNorms.any { norm -> titlesLooseMatch(cNorm, norm) }
            }
            if (!titleMatched) continue

            val startYear = attrs.optString("startDate").takeIf { it.length >= 4 }?.substring(0, 4)?.toIntOrNull()
            if (!yearsClose(startYear, targetYear)) continue

            val posterObj = attrs.optJSONObject("posterImage") ?: continue
            val url = posterObj.optString("original")
                .ifBlank { posterObj.optString("large") }
                .ifBlank { posterObj.optString("medium") }
                .replace("http://", "https://")
            if (!url.startsWith("https://")) continue

            list.add(
                PosterVariant(
                    id = "kitsu_${item.optString("id", i.toString())}",
                    label = if (list.isEmpty()) "Kitsu Poster" else "Kitsu Art ${list.size + 1}",
                    posterUrl = url
                )
            )
        }
        return list
    }

    private fun queryShikimoriAnimePosters(
        query: String,
        targetNorms: Set<String>
    ): List<PosterVariant> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val responseText = httpGet("https://shikimori.one/api/animes?search=$encoded&limit=8")
        return parseShikimoriPosters(responseText, targetNorms)
    }

    private fun queryShikimoriAnimeById(malId: Int): PosterVariant? {
        val responseText = httpGet("https://shikimori.one/api/animes/$malId")
        val obj = JSONObject(responseText)
        val rawOriginal = obj.optJSONObject("image")?.optString("original").orEmpty()
        if (rawOriginal.isBlank() || "missing_" in rawOriginal.lowercase()) return null
        val fullUrl = when {
            rawOriginal.startsWith("https://") -> rawOriginal
            rawOriginal.startsWith("http://") -> rawOriginal.replace("http://", "https://")
            rawOriginal.startsWith("/") -> "https://shikimori.one$rawOriginal"
            else -> return null
        }
        return PosterVariant(
            id = "shikimori_direct_$malId",
            label = "Shikimori Art",
            posterUrl = fullUrl
        )
    }

    internal fun parseShikimoriPosters(
        responseText: String,
        targetNorm: String
    ): List<PosterVariant> = parseShikimoriPosters(responseText, setOf(targetNorm))

    internal fun parseShikimoriPosters(
        responseText: String,
        targetNorms: Set<String>
    ): List<PosterVariant> {
        val array = JSONArray(responseText)
        val list = ArrayList<PosterVariant>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val names = listOf(
                item.optString("name"),
                item.optString("english")
            ).filter { it.isNotBlank() && it != "null" }
            val matched = names.any { n ->
                val norm = normalizeTitle(n)
                targetNorms.any { target -> titlesLooseMatch(norm, target) }
            }
            if (!matched) continue
            val rawOriginal = item.optJSONObject("image")?.optString("original").orEmpty()
            if (rawOriginal.isBlank() || "missing_" in rawOriginal.lowercase()) continue
            val fullUrl = when {
                rawOriginal.startsWith("https://") -> rawOriginal
                rawOriginal.startsWith("http://") -> rawOriginal.replace("http://", "https://")
                rawOriginal.startsWith("/") -> "https://shikimori.one$rawOriginal"
                else -> continue
            }
            list.add(
                PosterVariant(
                    id = "shikimori_${item.optInt("id", i)}",
                    label = if (list.isEmpty()) "Shikimori Art" else "Shikimori ${list.size + 1}",
                    posterUrl = fullUrl
                )
            )
        }
        return list
    }

    private suspend fun queryTvMazeAnimePosters(
        queries: List<String>,
        targetNorms: Set<String>,
        targetYear: Int?
    ): List<PosterVariant> = coroutineScope {
        var matchedShowId: Int? = null
        for (query in queries) {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val arr = runCatching {
                JSONArray(httpGet("https://api.tvmaze.com/search/shows?q=$encoded"))
            }.getOrNull() ?: continue

            for (i in 0 until arr.length()) {
                val show = arr.optJSONObject(i)?.optJSONObject("show") ?: continue
                val showNorm = normalizeTitle(show.optString("name"))
                if (targetNorms.none { titlesLooseMatch(showNorm, it) }) continue
                val type = show.optString("type")
                val language = show.optString("language")
                val genres = show.optJSONArray("genres")?.let { gArr ->
                    (0 until gArr.length()).map { idx -> gArr.optString(idx) }
                }.orEmpty()
                val looksAnime = type.equals("Animation", ignoreCase = true) ||
                    genres.any { it.equals("Anime", ignoreCase = true) } ||
                    language.equals("Japanese", ignoreCase = true)
                if (!looksAnime) continue

                val yearInt = show.optString("premiered").takeIf { it.length >= 4 }?.substring(0, 4)?.toIntOrNull()
                if (!yearsClose(yearInt, targetYear)) continue

                matchedShowId = show.optInt("id", 0).takeIf { it > 0 }
                if (matchedShowId != null) break
            }
            if (matchedShowId != null) break
        }
        val showId = matchedShowId ?: return@coroutineScope emptyList()
        val imagesDef = async { runCatching { queryTvMazePosterImages(showId) }.getOrDefault(emptyList()) }
        val seasonsDef = async { runCatching { queryTvMazeSeasonPosters(showId) }.getOrDefault(emptyList()) }
        imagesDef.await() + seasonsDef.await()
    }

    private fun queryJustWatchPosterVariants(
        title: String,
        expectedYear: Int?,
        preferShow: Boolean,
        preferMovie: Boolean,
        targetNormsOverride: Set<String>? = null
    ): List<PosterVariant> {
        val norms = targetNormsOverride ?: setOf(normalizeTitle(title))
        val responseUs = queryJustWatchCountrySearch(title = title, country = "US")
        val usVariants = parseJustWatchPosterVariants(
            responseText = responseUs,
            targetNorms = norms,
            expectedYear = expectedYear,
            preferShow = preferShow,
            preferMovie = preferMovie
        )
        if (usVariants.size >= 3) return usVariants

        val responseIn = runCatching {
            queryJustWatchCountrySearch(title = title, country = "IN")
        }.getOrNull() ?: return usVariants
        val inVariants = parseJustWatchPosterVariants(
            responseText = responseIn,
            targetNorms = norms,
            expectedYear = expectedYear,
            preferShow = preferShow,
            preferMovie = preferMovie
        )
        return (usVariants + inVariants).distinctBy { normalizePosterDedupeKey(it.posterUrl) }
    }

    private fun queryJustWatchCountrySearch(title: String, country: String): String {
        val graphqlQuery = """
            query MultiPosters(${'$'}search: String!, ${'$'}cc: Country!) {
              popularTitles(country: ${'$'}cc, first: 6, filter: { searchQuery: ${'$'}search }) {
                edges {
                  node {
                    id
                    objectType
                    main: content(country: ${'$'}cc, language: en) { title originalReleaseYear posterUrl }
                    us: content(country: US, language: en) { posterUrl }
                    gb: content(country: GB, language: en) { posterUrl }
                    ind: content(country: IN, language: en) { posterUrl }
                    jp: content(country: JP, language: ja) { posterUrl }
                    fr: content(country: FR, language: fr) { posterUrl }
                    de: content(country: DE, language: de) { posterUrl }
                    kr: content(country: KR, language: ko) { posterUrl }
                    br: content(country: BR, language: pt) { posterUrl }
                    es: content(country: ES, language: es) { posterUrl }
                    it: content(country: IT, language: it) { posterUrl }
                    pl: content(country: PL, language: pl) { posterUrl }
                    tr: content(country: TR, language: tr) { posterUrl }
                    mx: content(country: MX, language: es) { posterUrl }
                    ru: content(country: RU, language: ru) { posterUrl }
                    ... on Show {
                      seasons {
                        content(country: ${'$'}cc, language: en) {
                          title
                          posterUrl
                        }
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().apply {
            put("query", graphqlQuery)
            put("variables", JSONObject().apply {
                put("search", title)
                put("cc", country)
            })
        }
        return httpPostJson("https://apis.justwatch.com/graphql", payload.toString())
    }

    internal fun parseJustWatchPosterVariants(
        responseText: String,
        targetNorm: String,
        expectedYear: Int?,
        preferShow: Boolean,
        preferMovie: Boolean
    ): List<PosterVariant> = parseJustWatchPosterVariants(
        responseText = responseText,
        targetNorms = setOf(targetNorm),
        expectedYear = expectedYear,
        preferShow = preferShow,
        preferMovie = preferMovie
    )

    internal fun parseJustWatchPosterVariants(
        responseText: String,
        targetNorms: Set<String>,
        expectedYear: Int?,
        preferShow: Boolean,
        preferMovie: Boolean
    ): List<PosterVariant> {
        val edges = JSONObject(responseText)
            .optJSONObject("data")
            ?.optJSONObject("popularTitles")
            ?.optJSONArray("edges") ?: return emptyList()

        data class ScoredNode(val score: Int, val node: JSONObject)
        val matched = ArrayList<ScoredNode>(edges.length())

        for (i in 0 until edges.length()) {
            val node = edges.optJSONObject(i)?.optJSONObject("node") ?: continue
            val main = node.optJSONObject("main") ?: continue
            val nodeTitle = main.optString("title")
            val nodeNorm = normalizeTitle(nodeTitle)
            val titleHit = targetNorms.any { target ->
                titlesLooseMatch(nodeNorm, target) ||
                    (minOf(nodeNorm.length, target.length) >= 8 &&
                        (nodeNorm.contains(target) || target.contains(nodeNorm)))
            }
            if (!titleHit) continue

            val releaseYear = main.optInt("originalReleaseYear", 0).takeIf { it > 0 }
            if (!yearsClose(releaseYear, expectedYear)) continue

            val objType = node.optString("objectType")
            if (preferShow && objType == "MOVIE") continue
            if (preferMovie && objType == "SHOW") continue

            var score = 0
            if (nodeNorm in targetNorms) score += 10
            if (expectedYear != null && releaseYear == expectedYear) score += 8
            if (preferShow && objType == "SHOW") score += 4
            if (preferMovie && objType == "MOVIE") score += 4
            matched.add(ScoredNode(score, node))
        }

        val bestNode = matched.maxByOrNull { it.score }?.node ?: return emptyList()
        val list = ArrayList<PosterVariant>(14)

        val regions = listOf(
            "us" to "US Poster",
            "jp" to "Japan Poster",
            "fr" to "France Poster",
            "de" to "Germany Poster",
            "kr" to "Korea Poster",
            "br" to "Brazil Poster",
            "es" to "Spain Poster",
            "it" to "Italy Poster",
            "pl" to "Poland Poster",
            "tr" to "Turkey Poster",
            "mx" to "Mexico Poster",
            "ru" to "Russia Poster",
            "gb" to "UK Poster",
            "ind" to "India Poster"
        )
        for ((field, label) in regions) {
            val template = bestNode.optJSONObject(field)?.optString("posterUrl").orEmpty()
            val fullUrl = formatJustWatchPosterUrl(template)
            if (fullUrl.isNotEmpty()) {
                list.add(PosterVariant(id = "jw_${field}_${list.size}", label = label, posterUrl = fullUrl))
            }
        }

        val seasons = bestNode.optJSONArray("seasons")
        if (seasons != null) {
            for (s in 0 until seasons.length()) {
                val content = seasons.optJSONObject(s)?.optJSONObject("content") ?: continue
                val fullUrl = formatJustWatchPosterUrl(content.optString("posterUrl"))
                if (fullUrl.isNotEmpty()) {
                    list.add(
                        PosterVariant(
                            id = "jw_season_$s",
                            label = "Season ${s + 1}",
                            posterUrl = fullUrl
                        )
                    )
                }
            }
        }
        return list
    }

    private fun formatJustWatchPosterUrl(template: String): String {
        if (template.isBlank() || template == "null") return ""
        val path = template
            .replace("{profile}", "s718")
            .replace("{format}", "jpg")
        return when {
            path.startsWith("https://") -> path
            path.startsWith("/") -> "https://images.justwatch.com$path"
            else -> ""
        }
    }

    private suspend fun queryWikipediaPosterVariants(
        title: String,
        expectedYear: Int?,
        searchSuffix: String = "film"
    ): List<PosterVariant> = withTimeoutOrNull(3_000L) {
        val searchTerm = if (expectedYear != null) "$title $expectedYear $searchSuffix" else "$title $searchSuffix"
        val encodedSearch = URLEncoder.encode(searchTerm, "UTF-8")
        val searchJson = withBoundedIo(1_500L, "") {
            httpGet(
                "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encodedSearch&srlimit=3&format=json&utf8=1",
                userAgent = WIKIMEDIA_USER_AGENT
            )
        }
        if (searchJson.isBlank()) return@withTimeoutOrNull emptyList()
        val searchHits = JSONObject(searchJson).optJSONObject("query")?.optJSONArray("search")
            ?: return@withTimeoutOrNull emptyList()
        val pageTitle = searchHits.optJSONObject(0)?.optString("title")?.takeIf { it.isNotBlank() }
            ?: return@withTimeoutOrNull emptyList()

        val encodedPage = URLEncoder.encode(pageTitle, "UTF-8")
        val pageJson = withBoundedIo(1_500L, "") {
            httpGet(
                "https://en.wikipedia.org/w/api.php?action=query&titles=$encodedPage&prop=pageimages|langlinks&pilicense=any&piprop=original|thumbnail&pithumbsize=700&lllimit=40&format=json",
                userAgent = WIKIMEDIA_USER_AGENT
            )
        }
        if (pageJson.isBlank()) return@withTimeoutOrNull emptyList()
        val pages = JSONObject(pageJson).optJSONObject("query")?.optJSONObject("pages")
            ?: return@withTimeoutOrNull emptyList()
        val firstKey = pages.keys().asSequence().firstOrNull() ?: return@withTimeoutOrNull emptyList()
        val pageObj = pages.optJSONObject(firstKey) ?: return@withTimeoutOrNull emptyList()

        val results = ArrayList<PosterVariant>(6)
        extractWikipediaPosterUrl(pageObj)?.let { url ->
            results.add(PosterVariant(id = "wiki_en", label = "Wikipedia EN", posterUrl = url))
        }

        val langLinks = pageObj.optJSONArray("langlinks") ?: return@withTimeoutOrNull results
        val targetLangs = setOf("fr", "ru", "pt", "es", "it")
        val langLabels = mapOf(
            "fr" to "France (Wiki)",
            "ru" to "Russia (Wiki)",
            "pt" to "Brazil (Wiki)",
            "es" to "Spain (Wiki)",
            "it" to "Italy (Wiki)"
        )
        val tasks = buildList {
            for (i in 0 until langLinks.length()) {
                val link = langLinks.optJSONObject(i) ?: continue
                val lang = link.optString("lang")
                if (lang !in targetLangs) continue
                val localizedTitle = link.optString("*").takeIf { it.isNotBlank() } ?: continue
                add(lang to localizedTitle)
            }
        }
        val intlVariants = coroutineScope {
            tasks.map { (lang, localizedTitle) ->
                async {
                    withBoundedIo<PosterVariant?>(1_600L, null) {
                        val encLoc = URLEncoder.encode(localizedTitle, "UTF-8")
                        val locJson = httpGet(
                            "https://$lang.wikipedia.org/w/api.php?action=query&titles=$encLoc&prop=pageimages&pilicense=any&piprop=original|thumbnail&pithumbsize=700&format=json",
                            userAgent = WIKIMEDIA_USER_AGENT
                        )
                        val locPages = JSONObject(locJson).optJSONObject("query")?.optJSONObject("pages")
                            ?: return@withBoundedIo null
                        val locKey = locPages.keys().asSequence().firstOrNull() ?: return@withBoundedIo null
                        val locPage = locPages.optJSONObject(locKey) ?: return@withBoundedIo null
                        extractWikipediaPosterUrl(locPage)?.let { url ->
                            PosterVariant(
                                id = "wiki_$lang",
                                label = langLabels[lang] ?: "Intl Poster",
                                posterUrl = url
                            )
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        results.addAll(intlVariants)
        results
    } ?: emptyList()

    private fun extractWikipediaPosterUrl(pageObj: JSONObject): String? {
        val original = pageObj.optJSONObject("original")
        val thumb = pageObj.optJSONObject("thumbnail")
        val picked = original ?: thumb ?: return null
        val url = picked.optString("source").ifBlank { thumb?.optString("source").orEmpty() }
        if (!url.startsWith("https://")) return null
        val pathOnly = url.substringBefore("?").lowercase()
        if (pathOnly.endsWith(".svg") || pathOnly.endsWith(".svg.png")) return null
        val w = picked.optInt("width", 0)
        val h = picked.optInt("height", 0)
        if (w > 0 && h > 0 && w >= h) return null
        return url
    }

    private fun isImageUrlReachable(urlString: String): Boolean {
        return runCatching {
            val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 5_000
                readTimeout = 5_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            try {
                val code = connection.responseCode
                val contentType = connection.contentType.orEmpty()
                code in 200..299 && contentType.startsWith("image/", ignoreCase = true)
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(false)
    }

    private fun queryJikanAnimePictures(malId: Int): List<PosterVariant> {
        val responseText = httpGet("https://api.jikan.moe/v4/anime/$malId/pictures")
        return parseJikanPictures(responseText)
    }

    internal fun parseJikanPictures(responseText: String): List<PosterVariant> {
        val root = JSONObject(responseText)
        val data = root.optJSONArray("data") ?: return emptyList()
        val list = ArrayList<PosterVariant>(data.length())
        for (i in 0 until data.length()) {
            val jpg = data.optJSONObject(i)?.optJSONObject("jpg") ?: continue
            val url = jpg.optString("large_image_url").ifBlank { jpg.optString("image_url") }
            if (!url.startsWith("https://")) continue
            list.add(
                PosterVariant(
                    id = "jikan_pic_$i",
                    label = "Official Art ${i + 1}",
                    posterUrl = url
                )
            )
        }
        return list
    }

    private fun queryTvMazePosterImages(showId: Int): List<PosterVariant> {
        val responseText = httpGet("https://api.tvmaze.com/shows/$showId/images")
        return parseTvMazePosterImages(responseText)
    }

    internal fun parseTvMazePosterImages(responseText: String): List<PosterVariant> {
        val array = JSONArray(responseText)
        val list = ArrayList<PosterVariant>(array.length())
        var posterCount = 0
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (!item.optString("type").equals("poster", ignoreCase = true)) continue
            val original = item.optJSONObject("resolutions")?.optJSONObject("original") ?: continue
            val w = original.optInt("width", 0)
            val h = original.optInt("height", 0)
            if (w > 0 && h > 0 && w >= h) continue
            val rawUrl = original.optString("url")
            val httpsUrl = rawUrl.replace("http://", "https://")
            if (!httpsUrl.startsWith("https://")) continue
            posterCount += 1
            val isMain = item.optBoolean("main", false)
            val label = if (isMain) "Main Poster" else "Poster #$posterCount"
            list.add(
                PosterVariant(
                    id = "tvmaze_img_${item.optInt("id", i)}",
                    label = label,
                    posterUrl = httpsUrl
                )
            )
        }
        return list
    }

    private fun queryWikipediaAnimatedFilms(query: String): List<AnimatedTitleEntry> {
        val searchTerm = if (hasAnimatedCue(query)) "$query film" else "$query animated film"
        val encoded = URLEncoder.encode(searchTerm, "UTF-8")
        val url = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=12&format=json&utf8=1"
        val responseText = httpGet(url)
        return parseWikipediaAnimatedFilms(responseText)
    }

    internal fun parseWikipediaAnimatedFilms(responseText: String): List<AnimatedTitleEntry> {
        val root = JSONObject(responseText)
        val searchArray = root.optJSONObject("query")
            ?.optJSONArray("search") ?: return emptyList()
        val entries = ArrayList<AnimatedTitleEntry>(searchArray.length())
        for (i in 0 until searchArray.length()) {
            val item = searchArray.optJSONObject(i) ?: continue
            val rawTitle = item.optString("title")
            if (rawTitle.isBlank()) continue
            val rawSnippet = item.optString("snippet")
            val cleanSnippet = HTML_TAG_REGEX.replace(rawSnippet, " ")
            if (!WIKI_ANIMATED_SNIPPET_REGEX.containsMatchIn(cleanSnippet)) continue
            if (WIKI_LIVE_ACTION_REGEX.containsMatchIn(cleanSnippet)) continue

            val titleWithoutParens = rawTitle.replace(WIKI_PAREN_SUFFIX_REGEX, "").trim()
            val normTitle = normalizeTitle(titleWithoutParens)
            if (normTitle.isEmpty()) continue

            val yearInt = YEAR_REGEX.find(rawTitle)?.value?.toIntOrNull()
                ?: YEAR_REGEX.find(cleanSnippet)?.value?.toIntOrNull()
            entries.add(AnimatedTitleEntry(titleNorm = normTitle, releaseYear = yearInt))
        }
        return entries.distinct()
    }

    private fun fetchAniListTitleEntries(
        query: String,
        formats: List<String>
    ): List<AniListTitleEntry> {
        val formatLiteral = formats.joinToString(", ")
        val graphqlQuery = """
            query (${'$'}search: String) {
              Page(page: 1, perPage: 18) {
                media(
                  search: ${'$'}search,
                  type: ANIME,
                  format_in: [$formatLiteral],
                  sort: [SEARCH_MATCH, POPULARITY_DESC]
                ) {
                  seasonYear
                  startDate {
                    year
                  }
                  title {
                    english
                    romaji
                  }
                }
              }
            }
        """.trimIndent()

        val payload = JSONObject().apply {
            put("query", graphqlQuery)
            put("variables", JSONObject().apply { put("search", query) })
        }
        val responseText = httpPostJson("https://graphql.anilist.co", payload.toString())
        val mediaArray = JSONObject(responseText)
            .optJSONObject("data")
            ?.optJSONObject("Page")
            ?.optJSONArray("media") ?: return emptyList()

        val entries = ArrayList<AniListTitleEntry>(mediaArray.length())
        for (i in 0 until mediaArray.length()) {
            val item = mediaArray.optJSONObject(i) ?: continue
            val titleObj = item.optJSONObject("title") ?: continue
            val eng = titleObj.optString("english").takeIf { it.isNotBlank() && it != "null" }
            val rom = titleObj.optString("romaji").takeIf { it.isNotBlank() && it != "null" }
            val seasonYear = item.optInt("seasonYear", 0).takeIf { it > 0 }
                ?: item.optJSONObject("startDate")?.optInt("year", 0)
                ?: 0
            entries.add(
                AniListTitleEntry(
                    englishNorm = eng?.let(::normalizeTitle)?.takeIf { it.isNotEmpty() },
                    romajiNorm = rom?.let(::normalizeTitle)?.takeIf { it.isNotEmpty() },
                    seasonYear = seasonYear
                )
            )
        }
        return entries
    }

    internal fun isAllowedSeriesShow(
        type: String,
        language: String,
        genres: List<String>,
        title: String,
        premieredYear: Int?,
        aniListAnimeSeries: List<AniListTitleEntry>
    ): Boolean {
        if (genres.any { it.equals("Anime", ignoreCase = true) }) return false
        if (type.equals("Animation", ignoreCase = true) &&
            language.equals("Japanese", ignoreCase = true)
        ) {
            return false
        }
        if (EXCLUDED_TV_TYPES.any { it.equals(type, ignoreCase = true) }) {
            return false
        }
        if (type.equals("Animation", ignoreCase = true) && aniListAnimeSeries.isNotEmpty()) {
            val normTitle = normalizeTitle(title)
            val matchedAnime = aniListAnimeSeries.any { entry ->
                val titleHit = titlesMatch(normTitle, entry.englishNorm) ||
                    titlesMatch(normTitle, entry.romajiNorm)
                val yearClose = entry.seasonYear <= 0 ||
                    premieredYear == null ||
                    abs(premieredYear - entry.seasonYear) <= 2
                titleHit && yearClose
            }
            if (matchedAnime) return false
        }
        return true
    }

    internal fun isAllowedImdbMovie(
        qid: String,
        q: String,
        title: String,
        castSubtitle: String,
        releaseYear: Int?,
        width: Int,
        height: Int,
        aniListAnimeMovies: List<AniListTitleEntry>,
        animatedMovieTitles: Set<String> = emptySet(),
        animatedMovieEntries: List<AnimatedTitleEntry> = emptyList()
    ): Boolean {
        val isMovieKind = qid.equals("movie", ignoreCase = true) ||
            qid.equals("tvMovie", ignoreCase = true) ||
            (qid.isBlank() && (q.equals("feature", ignoreCase = true) ||
                q.equals("TV movie", ignoreCase = true) ||
                q.equals("movie", ignoreCase = true)))
        if (!isMovieKind) return false

        // Reject landscape stills so only portrait 2:3-style movie posters appear
        if (width > 0 && height > 0 && height <= width) {
            return false
        }

        val combinedText = "$title $castSubtitle"
        if (ANIME_WORD_REGEX.containsMatchIn(combinedText)) {
            return false
        }
        val subtitleLower = castSubtitle.lowercase()
        if (ANIME_CREATOR_KEYWORDS.any { it in subtitleLower }) {
            return false
        }

        val normTitle = normalizeTitle(title)
        if (animatedMovieTitles.isNotEmpty() && normTitle in animatedMovieTitles) {
            return false
        }
        if (matchesAnimatedEntry(normTitle, releaseYear, animatedMovieEntries)) {
            return false
        }
        if (isKnownAnimatedTitle(title, releaseYear) || TITLE_ANIMATED_REGEX.containsMatchIn(title)) {
            return false
        }
        if (ANIMATION_CAST_OR_CREATOR_CUES.any { it in subtitleLower }) {
            return false
        }

        if (aniListAnimeMovies.isNotEmpty()) {
            val matchesAnimeMovie = aniListAnimeMovies.any { entry ->
                val titleHit = titlesMatch(normTitle, entry.englishNorm) ||
                    titlesMatch(normTitle, entry.romajiNorm)
                if (!titleHit) return@any false
                if (releaseYear != null && entry.seasonYear > 0) {
                    abs(releaseYear - entry.seasonYear) <= 2
                } else {
                    entry.seasonYear > 0
                }
            }
            if (matchesAnimeMovie) return false
        }
        return true
    }

    internal fun isAllowedMovieItem(
        kind: String,
        primaryGenreName: String,
        artistName: String,
        title: String,
        releaseYear: Int?,
        description: String,
        aniListAnimeMovies: List<AniListTitleEntry>,
        animatedMovieEntries: List<AnimatedTitleEntry> = emptyList()
    ): Boolean {
        if (kind.isNotBlank() && !kind.equals("feature-movie", ignoreCase = true)) {
            return false
        }
        if (primaryGenreName.equals("Anime", ignoreCase = true) ||
            primaryGenreName.equals("Animation", ignoreCase = true)
        ) {
            return false
        }
        if (isAnimatedMovieMetadata(
                primaryGenreName = primaryGenreName,
                artistName = artistName,
                title = title,
                releaseYear = releaseYear,
                description = description
            )
        ) {
            return false
        }
        val normTitle = normalizeTitle(title)
        if (matchesAnimatedEntry(normTitle, releaseYear, animatedMovieEntries)) {
            return false
        }
        val artistLower = artistName.lowercase()
        if (ANIME_CREATOR_KEYWORDS.any { it in artistLower }) {
            return false
        }
        val isAnimationLikeGenre = primaryGenreName.equals("Kids & Family", ignoreCase = true) ||
            primaryGenreName.equals("Foreign", ignoreCase = true) ||
            primaryGenreName.equals("Action & Adventure", ignoreCase = true) ||
            primaryGenreName.equals("Sci-Fi & Fantasy", ignoreCase = true) ||
            primaryGenreName.equals("Drama", ignoreCase = true)

        if (isAnimationLikeGenre && ANIME_WORD_REGEX.containsMatchIn(description)) {
            return false
        }
        if (aniListAnimeMovies.isNotEmpty()) {
            val matchesAnimeMovie = aniListAnimeMovies.any { entry ->
                val titleHit = titlesMatch(normTitle, entry.englishNorm) ||
                    titlesMatch(normTitle, entry.romajiNorm)
                if (!titleHit) return@any false
                val yearClose = entry.seasonYear <= 0 ||
                    releaseYear == null ||
                    abs(releaseYear - entry.seasonYear) <= 2
                yearClose || primaryGenreName.equals("Kids & Family", ignoreCase = true)
            }
            if (matchesAnimeMovie) return false
        }
        return true
    }

    internal fun isAllowedAnimatedMovieItem(
        kind: String,
        primaryGenreName: String,
        artistName: String,
        title: String,
        releaseYear: Int?,
        description: String,
        aniListAnimeEntries: List<AniListTitleEntry>,
        fromAnimatedQuery: Boolean = false,
        verifiedAnimatedEntries: List<AnimatedTitleEntry> = emptyList()
    ): Boolean {
        if (kind.isNotBlank() && !kind.equals("feature-movie", ignoreCase = true)) {
            return false
        }
        if (primaryGenreName.equals("Anime", ignoreCase = true)) {
            return false
        }
        val artistLower = artistName.lowercase()
        if (ANIME_CREATOR_KEYWORDS.any { it in artistLower }) {
            return false
        }
        if (ANIME_WORD_REGEX.containsMatchIn(title)) {
            return false
        }
        val normTitle = normalizeTitle(title)
        val isAnimatedCandidate = primaryGenreName.equals("Animation", ignoreCase = true) ||
            matchesAnimatedEntry(normTitle, releaseYear, verifiedAnimatedEntries) ||
            (primaryGenreName.equals("Kids & Family", ignoreCase = true) &&
                (fromAnimatedQuery ||
                    hasAnimatedCue("$title $artistName $description") ||
                    isKnownAnimatedTitle(title, releaseYear))) ||
            isAnimatedMovieMetadata(
                primaryGenreName = primaryGenreName,
                artistName = artistName,
                title = title,
                releaseYear = releaseYear,
                description = description
            )
        if (!isAnimatedCandidate) {
            return false
        }
        if (aniListAnimeEntries.isNotEmpty()) {
            val matchesAnime = aniListAnimeEntries.any { entry ->
                val titleHit = titlesMatch(normTitle, entry.englishNorm) ||
                    titlesMatch(normTitle, entry.romajiNorm)
                if (!titleHit) return@any false
                val yearClose = entry.seasonYear <= 0 ||
                    releaseYear == null ||
                    abs(releaseYear - entry.seasonYear) <= 2
                yearClose || primaryGenreName.equals("Animation", ignoreCase = true)
            }
            if (matchesAnime) return false
        }
        return true
    }

    internal fun isAllowedAnimatedImdbMovie(
        qid: String,
        q: String,
        title: String,
        castSubtitle: String,
        releaseYear: Int?,
        width: Int,
        height: Int,
        aniListAnimeEntries: List<AniListTitleEntry>,
        verifiedAnimatedEntries: List<AnimatedTitleEntry> = emptyList()
    ): Boolean {
        val isMovieKind = qid.equals("movie", ignoreCase = true) ||
            qid.equals("tvMovie", ignoreCase = true) ||
            (qid.isBlank() && (q.equals("feature", ignoreCase = true) ||
                q.equals("TV movie", ignoreCase = true) ||
                q.equals("movie", ignoreCase = true)))
        if (!isMovieKind) return false

        if (width > 0 && height > 0 && height <= width) {
            return false
        }
        if (ANIME_WORD_REGEX.containsMatchIn("$title $castSubtitle")) {
            return false
        }
        val subtitleLower = castSubtitle.lowercase()
        if (ANIME_CREATOR_KEYWORDS.any { it in subtitleLower }) {
            return false
        }

        val normTitle = normalizeTitle(title)
        if (aniListAnimeEntries.isNotEmpty()) {
            val matchesAnime = aniListAnimeEntries.any { entry ->
                val titleHit = titlesMatch(normTitle, entry.englishNorm) ||
                    titlesMatch(normTitle, entry.romajiNorm)
                if (!titleHit) return@any false
                if (releaseYear != null && entry.seasonYear > 0) {
                    abs(releaseYear - entry.seasonYear) <= 2
                } else {
                    entry.seasonYear > 0
                }
            }
            if (matchesAnime) return false
        }

        return matchesAnimatedEntry(normTitle, releaseYear, verifiedAnimatedEntries) ||
            isKnownAnimatedTitle(title, releaseYear) ||
            TITLE_ANIMATED_REGEX.containsMatchIn(title) ||
            ANIMATION_CAST_OR_CREATOR_CUES.any { it in subtitleLower }
    }

    internal fun isAllowedAnimatedShow(
        type: String,
        language: String,
        genres: List<String>,
        title: String,
        premieredYear: Int?,
        aniListAnimeEntries: List<AniListTitleEntry>
    ): Boolean {
        if (!type.equals("Animation", ignoreCase = true)) return false
        if (genres.any { it.equals("Anime", ignoreCase = true) }) return false
        if (language.equals("Japanese", ignoreCase = true)) return false
        if (ANIME_WORD_REGEX.containsMatchIn(title)) return false
        if (aniListAnimeEntries.isNotEmpty()) {
            val normTitle = normalizeTitle(title)
            val matchedAnime = aniListAnimeEntries.any { entry ->
                val titleHit = titlesMatch(normTitle, entry.englishNorm) ||
                    titlesMatch(normTitle, entry.romajiNorm)
                val yearClose = entry.seasonYear <= 0 ||
                    premieredYear == null ||
                    abs(premieredYear - entry.seasonYear) <= 2
                titleHit && yearClose
            }
            if (matchedAnime) return false
        }
        return true
    }

    private fun isAnimatedMovieMetadata(
        primaryGenreName: String,
        artistName: String,
        title: String,
        releaseYear: Int? = null,
        description: String
    ): Boolean {
        if (primaryGenreName.equals("Animation", ignoreCase = true)) return true
        if (isKnownAnimatedTitle(title, releaseYear) || TITLE_ANIMATED_REGEX.containsMatchIn(title)) return true
        val artistAndDesc = "$artistName $description".lowercase()
        if (ANIMATION_STUDIO_OR_DIRECTOR_CUES.any { it in artistAndDesc }) return true
        if (primaryGenreName.equals("Kids & Family", ignoreCase = true) &&
            hasAnimatedCue("$title $artistAndDesc")
        ) {
            return true
        }
        return ANIMATED_FEATURE_DESC_REGEX.containsMatchIn(description)
    }

    private fun matchesAnimatedEntry(
        normTitle: String,
        releaseYear: Int?,
        animatedEntries: List<AnimatedTitleEntry>
    ): Boolean {
        if (normTitle.isEmpty() || animatedEntries.isEmpty()) return false
        return animatedEntries.any { entry ->
            if (entry.titleNorm != normTitle) return@any false
            entry.releaseYear == null ||
                releaseYear == null ||
                abs(entry.releaseYear - releaseYear) <= 1
        }
    }

    private fun isKnownAnimatedTitle(title: String, releaseYear: Int? = null): Boolean {
        val norm = normalizeTitle(title)
        if (norm.isEmpty()) return false
        val exactYear = EXACT_ANIMATED_TITLE_YEARS[norm]
        if (exactYear != null && (releaseYear == null || abs(releaseYear - exactYear) <= 1)) {
            return true
        }
        return KNOWN_ANIMATED_FRANCHISES.any { franchise ->
            norm == franchise || (franchise.length >= 6 && norm.contains(franchise))
        }
    }

    private fun hasAnimatedCue(text: String): Boolean {
        val lower = text.lowercase()
        return ANIMATED_CUES.any { it in lower }
    }

    internal fun normalizePosterDedupeKey(url: String): String {
        val lower = url.trim().lowercase()
        if ("mzstatic.com/image/thumb/" in lower) {
            return "mzstatic:" + lower.substringAfter("/image/thumb/").substringBeforeLast("/")
        }
        if ("/images/m/" in lower) {
            return "imdb:" + lower.substringAfter("/images/m/").substringBefore("._v1_")
        }
        if ("images.justwatch.com/poster/" in lower) {
            return "justwatch:" + lower.substringAfter("/poster/").substringBefore("/")
        }
        if ("upload.wikimedia.org/wikipedia/" in lower) {
            return "wiki:" + lower.substringAfter("upload.wikimedia.org/wikipedia/")
                .substringBefore("?")
                .substringAfterLast("/")
        }
        return lower.substringAfter("://").substringBefore("?")
    }

    private fun titlesLooseMatch(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        if (a == b) return true
        return minOf(a.length, b.length) >= 4 && (a.startsWith(b) || b.startsWith(a))
    }

    private fun yearsClose(a: Int?, b: Int?): Boolean {
        return a == null || b == null || abs(a - b) <= 2
    }

    private fun labelForRegion(countryCode: String): String {
        return VARIANT_ITUNES_REGIONS.firstOrNull { it.first == countryCode }?.second ?: "Store Poster"
    }

    private fun titlesMatch(a: String, b: String?): Boolean {
        if (b.isNullOrBlank() || a.isBlank()) return false
        if (a == b) return true
        if (minOf(a.length, b.length) >= 6 && (a.startsWith(b) || b.startsWith(a))) {
            return true
        }
        return false
    }

    private fun normalizeTitle(value: String): String {
        return value.lowercase().replace(Regex("[^a-z0-9]"), "")
    }

    private fun httpGet(
        urlString: String,
        userAgent: String = USER_AGENT,
        accept: String = "application/json"
    ): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4_200
            readTimeout = 5_200
            setRequestProperty("Accept", accept)
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            setRequestProperty("User-Agent", userAgent)
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader -> reader.readText() }
            } ?: ""
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            body
        } finally {
            connection.disconnect()
        }
    }

    private fun httpPostJson(urlString: String, jsonBody: String): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 4_200
            readTimeout = 5_200
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        return try {
            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody)
                writer.flush()
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader -> reader.readText() }
            } ?: ""
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            body
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val SEARCH_CACHE_TTL_MS = 5 * 60_000L
        private const val VARIANTS_CACHE_TTL_MS = 10 * 60_000L
        private const val MAX_SEARCH_CACHE_ENTRIES = 48
        private const val MAX_VARIANTS_CACHE_ENTRIES = 64
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private const val WIKIMEDIA_USER_AGENT =
            "MyExpAndroid/1.1 (https://github.com/raghavji2025ram-design/Cardley)"
        private val IMDB_IMAGE_SUFFIX_REGEX = Regex("\\._V1_[^.]*\\.")
        private val ANIME_WORD_REGEX = Regex("\\banime\\b", RegexOption.IGNORE_CASE)
        private val VARIANT_ITUNES_REGIONS = listOf(
            "US" to "US Poster",
            "GB" to "UK Poster",
            "IN" to "India Poster",
            "JP" to "Japan Poster",
            "FR" to "France Poster",
            "DE" to "Germany Poster"
        )
        private val EXCLUDED_TV_TYPES = setOf(
            "News",
            "Talk Show",
            "Game Show",
            "Sports",
            "Award Show",
            "Panel Show"
        )
        private val ANIME_CREATOR_KEYWORDS = listOf(
            "hayao miyazaki",
            "makoto shinkai",
            "mamoru hosoda",
            "hideaki anno",
            "satoshi kon",
            "katsuhiro otomo",
            "studio ghibli",
            "toei animation",
            "ufotable",
            "mappa",
            "comix wave",
            "kyoto animation",
            "madhouse",
            "wit studio",
            "cloverworks",
            "a-1 pictures"
        )
        private val YEAR_REGEX = Regex("\\b(19|20)\\d{2}\\b")
        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val WIKI_PAREN_SUFFIX_REGEX = Regex("\\s*\\([^)]*\\)\\s*$")
        private val WIKI_ANIMATED_SNIPPET_REGEX = Regex(
            "\\b(animated|computer-animated|cg-animated|stop-motion|2d animated|3d animated|cartoon)\\b.{0,45}\\b(film|movie|feature|short|musical|comedy|adventure|superhero|sci-fi|fantasy)\\b",
            RegexOption.IGNORE_CASE
        )
        private val WIKI_LIVE_ACTION_REGEX = Regex(
            "\\bis (?:a|an) .{0,45}\\blive-action\\b",
            RegexOption.IGNORE_CASE
        )
        private val ANIMATED_FEATURE_DESC_REGEX = Regex(
            "\\b(animated feature|animated film|animated movie|animated adventure|animated comedy|animated fantasy|animated musical|computer-animated|cg-animated|3d[- ]animated|stop-motion|claymation|hand-drawn)\\b",
            RegexOption.IGNORE_CASE
        )
        private val TITLE_ANIMATED_REGEX = Regex(
            "\\b(spider-verse|lego|animated|cartoon|mask of the phantasm|under the red hood|flashpoint paradox|killing joke|mutant mayhem|clone wars|ultimate avengers|next avengers|planet hulk|hulk vs|tom and jerry|tom & jerry|ben 10|looney tunes|chhota bheem|motu patlu)\\b",
            RegexOption.IGNORE_CASE
        )
        private val ANIMATION_STUDIO_OR_DIRECTOR_CUES = listOf(
            "pixar",
            "dreamworks animation",
            "dreamworks",
            "illumination",
            "blue sky studios",
            "sony pictures animation",
            "walt disney animation",
            "warner bros. animation",
            "dc animated",
            "laika",
            "aardman",
            "cartoon saloon",
            "nickelodeon movies",
            "cartoon network",
            "john lasseter",
            "brad bird",
            "rich moore",
            "chris buck",
            "jennifer lee",
            "phil lord",
            "christopher miller",
            "pete docter",
            "andrew stanton",
            "lee unkrich",
            "pierre coffin",
            "kyle balda",
            "chris renaud",
            "chris wedge",
            "carlos saldanha",
            "genndy tartakovsky",
            "eric darnell",
            "mark osborne",
            "henry selick",
            "nick park",
            "ron clements",
            "john musker",
            "enrico casarosa",
            "domee shi",
            "dean deblois",
            "chris sanders",
            "jennifer yuh nelson",
            "byron howard",
            "jared bush",
            "bob persichetti",
            "peter ramsey",
            "joaquim dos santos",
            "kemp powers",
            "rob minkoff",
            "roger allers",
            "gary trousdale",
            "kirk wise",
            "chris williams",
            "don hall",
            "josh cooley",
            "dan scanlon",
            "kelsey mann",
            "joel crawford",
            "tom mcgrath",
            "tim johnson",
            "kris pearn",
            "conrad vernon",
            "kelly asbury",
            "jeff rowe",
            "stephen hillenburg",
            "bruce timm",
            "jay oliva",
            "sam liu",
            "don bluth",
            "ralph bakshi"
        )
        private val ANIMATION_CAST_OR_CREATOR_CUES = listOf(
            "bruce timm",
            "jay oliva",
            "sam liu",
            "genndy tartakovsky",
            "pete docter",
            "andrew stanton",
            "lee unkrich",
            "pierre coffin",
            "kyle balda",
            "nick park",
            "henry selick",
            "john lasseter",
            "brad bird",
            "chris buck",
            "kevin conroy",
            "mark hamill"
        )
        private val EXACT_ANIMATED_TITLE_YEARS = mapOf(
            "coco" to 2017,
            "cars" to 2006,
            "cars2" to 2011,
            "cars3" to 2017,
            "up" to 2009,
            "brave" to 2012,
            "luca" to 2021,
            "soul" to 2020,
            "bolt" to 2008,
            "onward" to 2020,
            "elemental" to 2023,
            "moana" to 2016,
            "moana2" to 2024,
            "rio" to 2011,
            "rio2" to 2014,
            "sing" to 2016,
            "sing2" to 2021,
            "klaus" to 2019,
            "nimona" to 2023,
            "aladdin" to 1992,
            "mulan" to 1998,
            "cinderella" to 1950,
            "pinocchio" to 1940,
            "thelionking" to 1994,
            "beautyandthebeast" to 1991,
            "thelittlemermaid" to 1989,
            "thejunglebook" to 1967,
            "peterpan" to 1953,
            "hanuman" to 2005
        )
        private val KNOWN_ANIMATED_FRANCHISES = listOf(
            "toystory",
            "findingnemo",
            "findingdory",
            "theincredibles",
            "incredibles2",
            "monstersinc",
            "monstersuniversity",
            "ratatouille",
            "walle",
            "insideout",
            "zootopia",
            "zootropolis",
            "encanto",
            "frozen",
            "tangled",
            "wreckitralph",
            "ralphbreakstheinternet",
            "bighero6",
            "abugslife",
            "thegooddinosaur",
            "liloandstitch",
            "lilostitch",
            "emperorsnewgroove",
            "atlantisthelostempire",
            "treasureplanet",
            "brotherbear",
            "princessandthefrog",
            "rayaandthelastdragon",
            "shrek",
            "pussinboots",
            "kungfupanda",
            "madagascar",
            "megamind",
            "howtotrainyourdragon",
            "despicableme",
            "minions",
            "hoteltransylvania",
            "iceage",
            "thecroods",
            "riseoftheguardians",
            "thebadguys",
            "thewildrobot",
            "turningred",
            "coraline",
            "paranorman",
            "kuboandthetwostrings",
            "theirongiant",
            "mitchellsvsthemachines",
            "theseabeast",
            "spiderverse",
            "intothespiderverse",
            "acrossthespiderverse",
            "thelegomovie",
            "thelegobatmanmovie",
            "thelegoninjagomovie",
            "thesupermariobrosmovie",
            "transformersone",
            "ultimateavengers",
            "nextavengers",
            "planethulk",
            "thortalesofasgard",
            "dcleagueofsuperpets",
            "tmntmutantmayhem",
            "chhotabheem",
            "motupatlu",
            "returnofhanuman",
            "krishnaaurkans",
            "balganesh",
            "roadsideromeo",
            "delhisafari",
            "bossbaby",
            "pawpatrol",
            "thesecretlifeofpets",
            "fantasticmrfox",
            "isleofdogs",
            "chickenrun",
            "shaunthesheep"
        )
        private val ANIMATED_CUES = (listOf(
            "animated",
            "animation",
            "cartoon",
            "voiced by",
            "voices of",
            "voice of",
            "voice cast",
            "stop-motion",
            "claymation"
        ) + ANIMATION_STUDIO_OR_DIRECTOR_CUES).distinct()
    }
}
