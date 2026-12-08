package com.example.data

import com.example.model.MediaCategory
import com.example.model.PosterSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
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
 * - ANIME: Only Anime (Anime Series, Anime Movies, OVAs, ONAs, Specials) via AniList + Jikan fallback.
 * - SERIES: Only non-anime TV Series via TVmaze + AniList cross-filter to strip dubbed/untagged anime.
 * - MOVIE: Only non-anime, non-cartoon feature Movies via IMDb Suggestion CDN + iTunes Search + AniList cross-filter.
 * - ANIMATED: Only non-anime Animated Movies & Cartoon Series via iTunes Animation + TVmaze Animation + AniList cross-filter.
 */
class PosterSearchService {

    internal data class AniListTitleEntry(
        val englishNorm: String?,
        val romajiNorm: String?,
        val seasonYear: Int
    )

    suspend fun searchPosters(
        query: String,
        category: MediaCategory
    ): Result<List<PosterSearchResult>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        try {
            val items = when (category) {
                MediaCategory.ANIME -> searchAnime(trimmed)
                MediaCategory.SERIES -> searchSeries(trimmed)
                MediaCategory.MOVIE -> searchMovies(trimmed)
                MediaCategory.ANIMATED -> searchAnimated(trimmed)
            }
            Result.success(items)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun searchAnime(query: String): List<PosterSearchResult> {
        val aniListItems = runCatching { queryAniList(query) }.getOrNull()
        if (!aniListItems.isNullOrEmpty()) return aniListItems
        return queryJikanAnime(query)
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

    private suspend fun searchSeries(query: String): List<PosterSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val responseText = httpGet("https://api.tvmaze.com/search/shows?q=$encoded")
        val array = JSONArray(responseText)

        // Check whether any result is marked Animation so we only cross-query AniList when needed
        var hasAnimationCandidate = false
        for (i in 0 until array.length()) {
            val show = array.optJSONObject(i)?.optJSONObject("show") ?: continue
            if (show.optString("type").equals("Animation", ignoreCase = true)) {
                hasAnimationCandidate = true
                break
            }
        }
        val aniListSeriesTitles = if (hasAnimationCandidate) {
            runCatching {
                fetchAniListTitleEntries(
                    query = query,
                    formats = listOf("TV", "TV_SHORT", "OVA", "ONA", "SPECIAL")
                )
            }.getOrDefault(emptyList())
        } else {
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
        return results
    }

    private suspend fun searchMovies(query: String): List<PosterSearchResult> = coroutineScope {
        val aniListDeferred = async {
            runCatching {
                fetchAniListTitleEntries(
                    query = query,
                    formats = listOf("MOVIE")
                )
            }.getOrDefault(emptyList())
        }
        val imdbDeferred = async {
            runCatching { queryImdbRawMovies(query) }
        }
        val itunesUsDeferred = async {
            runCatching { queryItunesRawMovies(query, "US") }
        }

        val imdbAttempt = imdbDeferred.await()
        val itunesUsAttempt = itunesUsDeferred.await()
        val imdbRaw = imdbAttempt.getOrNull().orEmpty()
        val itunesUsRaw = itunesUsAttempt.getOrNull().orEmpty()

        val itunesInAttempt = if (imdbRaw.size + itunesUsRaw.size < 8) {
            runCatching { queryItunesRawMovies(query, "IN") }
        } else {
            null
        }
        val itunesInRaw = itunesInAttempt?.getOrNull().orEmpty()

        if (imdbAttempt.isFailure &&
            itunesUsAttempt.isFailure &&
            (itunesInAttempt == null || itunesInAttempt.isFailure)
        ) {
            throw (imdbAttempt.exceptionOrNull()
                ?: itunesUsAttempt.exceptionOrNull()
                ?: IllegalStateException("Movie search failed"))
        }

        val aniListMovies = aniListDeferred.await()
        val animatedMovieTitles = (itunesUsRaw + itunesInRaw)
            .filter {
                it.primaryGenre.equals("Animation", ignoreCase = true) ||
                    (it.primaryGenre.equals("Kids & Family", ignoreCase = true) &&
                        hasAnimatedCue("${it.artistName} ${it.description}"))
            }
            .map { normalizeTitle(it.title) }
            .filter { it.isNotEmpty() }
            .toSet()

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
                    animatedMovieTitles = animatedMovieTitles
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
                        aniListAnimeMovies = aniListMovies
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
            runCatching {
                fetchAniListTitleEntries(
                    query = query,
                    formats = listOf("TV", "TV_SHORT", "MOVIE", "OVA", "ONA", "SPECIAL")
                )
            }.getOrDefault(emptyList())
        }
        val itunesUsDeferred = async {
            runCatching { queryItunesRawMovies(query, "US") }
        }
        val itunesInDeferred = async {
            runCatching { queryItunesRawMovies(query, "IN") }
        }
        val tvmazeDeferred = async {
            runCatching {
                val encoded = URLEncoder.encode(query, "UTF-8")
                JSONArray(httpGet("https://api.tvmaze.com/search/shows?q=$encoded"))
            }
        }

        val itunesUsAttempt = itunesUsDeferred.await()
        val itunesInAttempt = itunesInDeferred.await()
        val tvmazeAttempt = tvmazeDeferred.await()

        if (itunesUsAttempt.isFailure && itunesInAttempt.isFailure && tvmazeAttempt.isFailure) {
            throw (itunesUsAttempt.exceptionOrNull()
                ?: tvmazeAttempt.exceptionOrNull()
                ?: IllegalStateException("Animated search failed"))
        }

        val aniListEntries = aniListDeferred.await()
        val seenKeys = HashSet<String>()
        val results = ArrayList<PosterSearchResult>(18)

        val allItunes = itunesUsAttempt.getOrNull().orEmpty() + itunesInAttempt.getOrNull().orEmpty()
        for (candidate in allItunes) {
            if (!isAllowedAnimatedMovieItem(
                    kind = candidate.kind,
                    primaryGenreName = candidate.primaryGenre,
                    artistName = candidate.artistName,
                    title = candidate.title,
                    releaseYear = candidate.yearInt,
                    description = candidate.description,
                    aniListAnimeEntries = aniListEntries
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
                        id = "itunes_anim_${candidate.trackId}",
                        title = candidate.title,
                        subtitle = subtitle,
                        posterUrl = candidate.posterUrl,
                        category = MediaCategory.ANIMATED
                    )
                )
            }
            if (results.size >= 14) break
        }

        val tvArray = tvmazeAttempt.getOrNull()
        if (tvArray != null && results.size < 18) {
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
                if (results.size >= 18) break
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

    private fun queryItunesRawMovies(query: String, country: String): List<RawItunesMovie> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://itunes.apple.com/search?term=$encoded&country=$country&media=movie&entity=movie&limit=24"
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

            list.add(
                RawItunesMovie(
                    trackId = item.optLong("trackId", i.toLong()),
                    title = title,
                    artistName = item.optString("artistName"),
                    kind = item.optString("kind"),
                    primaryGenre = item.optString("primaryGenreName"),
                    description = item.optString("longDescription")
                        .ifBlank { item.optString("shortDescription") },
                    yearStr = yearStr,
                    yearInt = yearStr?.toIntOrNull(),
                    posterUrl = posterUrl
                )
            )
        }
        return list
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
        animatedMovieTitles: Set<String> = emptySet()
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
        aniListAnimeMovies: List<AniListTitleEntry>
    ): Boolean {
        if (kind.isNotBlank() && !kind.equals("feature-movie", ignoreCase = true)) {
            return false
        }
        if (primaryGenreName.equals("Anime", ignoreCase = true) ||
            primaryGenreName.equals("Animation", ignoreCase = true)
        ) {
            return false
        }
        if (primaryGenreName.equals("Kids & Family", ignoreCase = true) &&
            hasAnimatedCue("$artistName $description")
        ) {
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
            val normTitle = normalizeTitle(title)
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
        aniListAnimeEntries: List<AniListTitleEntry>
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
        if (ANIME_WORD_REGEX.containsMatchIn("$title $description")) {
            return false
        }
        val isAnimatedCandidate = primaryGenreName.equals("Animation", ignoreCase = true) ||
            (primaryGenreName.equals("Kids & Family", ignoreCase = true) &&
                hasAnimatedCue("$title $artistName $description")) ||
            hasAnimatedCue("$artistName $description")
        if (!isAnimatedCandidate) {
            return false
        }
        if (aniListAnimeEntries.isNotEmpty()) {
            val normTitle = normalizeTitle(title)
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

    private fun hasAnimatedCue(text: String): Boolean {
        val lower = text.lowercase()
        return ANIMATED_CUES.any { it in lower }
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

    private fun httpGet(urlString: String): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            setRequestProperty("User-Agent", USER_AGENT)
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
            connectTimeout = 10_000
            readTimeout = 12_000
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
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private val IMDB_IMAGE_SUFFIX_REGEX = Regex("\\._V1_[^.]*\\.")
        private val ANIME_WORD_REGEX = Regex("\\banime\\b", RegexOption.IGNORE_CASE)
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
        private val ANIMATED_CUES = listOf(
            "animated",
            "animation",
            "cartoon",
            "pixar",
            "dreamworks",
            "illumination",
            "blue sky",
            "sony pictures animation",
            "walt disney animation",
            "stop-motion"
        )
    }
}
