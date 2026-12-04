package com.example.data

import com.example.model.MediaCategory
import com.example.model.PosterSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Fetches real 2:3 portrait posters from public HTTPS APIs without requiring an API key:
 * - ANIME: AniList GraphQL API (with Jikan v4 fallback)
 * - SERIES: TVmaze API
 * - MOVIE: iTunes Search API (US + IN stores for global & Bollywood/regional coverage)
 */
class PosterSearchService {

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
              Page(page: 1, perPage: 16) {
                media(search: ${'$'}search, type: ANIME, isAdult: false, sort: [SEARCH_MATCH, POPULARITY_DESC]) {
                  id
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
            val year = item.optInt("seasonYear", 0)
            val subtitle = if (year > 0) "Anime • $year" else "Anime"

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
        val responseText = httpGet("https://api.jikan.moe/v4/anime?q=$encoded&limit=16&sfw=true")
        val root = JSONObject(responseText)
        val data = root.optJSONArray("data") ?: return emptyList()

        val results = ArrayList<PosterSearchResult>(data.length())
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val jpg = item.optJSONObject("images")?.optJSONObject("jpg") ?: continue
            val posterUrl = jpg.optString("large_image_url").ifBlank { jpg.optString("image_url") }
            if (!posterUrl.startsWith("https://")) continue

            val title = item.optString("title_english")
                .takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("title").takeIf { it.isNotBlank() }
                ?: continue
            val year = item.optInt("year", 0)
            val subtitle = if (year > 0) "Anime • $year" else "Anime"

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

    private fun searchSeries(query: String): List<PosterSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val responseText = httpGet("https://api.tvmaze.com/search/shows?q=$encoded")
        val array = JSONArray(responseText)

        val results = ArrayList<PosterSearchResult>(array.length())
        for (i in 0 until array.length()) {
            val wrapper = array.optJSONObject(i) ?: continue
            val show = wrapper.optJSONObject("show") ?: continue
            val imageObj = show.optJSONObject("image") ?: continue
            val rawUrl = imageObj.optString("original").ifBlank { imageObj.optString("medium") }
            val posterUrl = rawUrl.replace("http://", "https://")
            if (!posterUrl.startsWith("https://")) continue

            val title = show.optString("name").takeIf { it.isNotBlank() } ?: continue
            val year = show.optString("premiered").takeIf { it.length >= 4 }?.substring(0, 4)
            val subtitle = if (year != null) "Series • $year" else "Series"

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

    private fun searchMovies(query: String): List<PosterSearchResult> {
        val usResults = runCatching { queryItunesMovies(query, "US") }.getOrDefault(emptyList())
        if (usResults.size >= 8) return usResults

        val inResults = runCatching { queryItunesMovies(query, "IN") }.getOrDefault(emptyList())
        if (usResults.isEmpty() && inResults.isEmpty()) {
            // Re-throw if both failed via direct call to surface network error cleanly
            return queryItunesMovies(query, "US")
        }
        val seenKeys = HashSet<String>()
        val merged = ArrayList<PosterSearchResult>(usResults.size + inResults.size)
        (usResults + inResults).forEach { item ->
            val key = "${item.title.lowercase()}_${item.subtitle}"
            if (seenKeys.add(key)) {
                merged.add(item)
            }
        }
        return merged.take(16)
    }

    private fun queryItunesMovies(query: String, country: String): List<PosterSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://itunes.apple.com/search?term=$encoded&country=$country&media=movie&entity=movie&limit=16"
        val responseText = httpGet(url)
        val root = JSONObject(responseText)
        val array = root.optJSONArray("results") ?: return emptyList()

        val results = ArrayList<PosterSearchResult>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val rawArtwork = item.optString("artworkUrl100").ifBlank { item.optString("artworkUrl60") }
            if (rawArtwork.isBlank()) continue
            val posterUrl = rawArtwork
                .replace("http://", "https://")
                .replace(Regex("\\d+x\\d+bb"), "600x900bb")
            if (!posterUrl.startsWith("https://")) continue

            val title = item.optString("trackName").takeIf { it.isNotBlank() } ?: continue
            val releaseYear = item.optString("releaseDate").takeIf { it.length >= 4 }?.substring(0, 4)
            val subtitle = if (releaseYear != null) "Movie • $releaseYear" else "Movie"

            results.add(
                PosterSearchResult(
                    id = "itunes_${item.optLong("trackId", i.toLong())}",
                    title = title,
                    subtitle = subtitle,
                    posterUrl = posterUrl,
                    category = MediaCategory.MOVIE
                )
            )
        }
        return results
    }

    private fun httpGet(urlString: String): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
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
            val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            body
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val USER_AGENT = "MYEXP-Android/1.0"
    }
}
