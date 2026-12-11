package com.example

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.MediaCategory
import com.example.model.RotationSpeed
import com.example.model.WatchingCardSize
import com.example.ui.PosterViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModelStore: ViewModelStore

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        viewModelStore = ViewModelStore()
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("poster_box_storage", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    private fun createViewModel(): PosterViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        return ViewModelProvider(
            viewModelStore,
            ViewModelProvider.AndroidViewModelFactory.getInstance(app)
        )[PosterViewModel::class.java]
    }

    @Test
    fun `app name matches MY EXP`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("MY EXP", appName)
    }

    @Test
    fun `initial state has 0 favorites and 6 watching cards`() {
        val viewModel = createViewModel()
        val state = viewModel.uiState.value

        assertEquals(0, state.favorites.size)
        assertEquals(0, state.realFavoritesCount)
        assertEquals(6, state.watching.size)
    }

    @Test
    fun `swipe to favorite copies card into favorites and removes from watching`() {
        val viewModel = createViewModel()
        val targetCard = viewModel.uiState.value.watching.first()

        viewModel.favoriteWatchingCard(targetCard.id)

        // Immediately copied into Favorites and jumped to center
        val afterCopy = viewModel.uiState.value
        assertEquals(1, afterCopy.realFavoritesCount)
        assertEquals(1, afterCopy.favorites.size)
        assertEquals(0, afterCopy.favoritesCenterIndex)
        assertFalse(afterCopy.favorites.first().isPlaceholder)

        // After 600ms card disappears from Watching
        testDispatcher.scheduler.advanceTimeBy(650L)
        testDispatcher.scheduler.runCurrent()

        val afterDelay = viewModel.uiState.value
        assertEquals(5, afterDelay.watching.size)
        assertFalse(afterDelay.watching.any { it.id == targetCard.id })
    }

    @Test
    fun `remove watching card also removes linked favorite`() {
        val viewModel = createViewModel()
        val card = viewModel.uiState.value.watching.first()

        viewModel.favoriteWatchingCard(card.id)
        viewModel.removeCenterWatchingCard()

        val state = viewModel.uiState.value
        assertEquals(5, state.watching.size)
        assertEquals(0, state.realFavoritesCount)
        assertTrue(state.favorites.isEmpty())
        assertEquals("Card removed", state.activeToast?.message)
    }

    @Test
    fun `settings persist across viewmodel reloads`() {
        val vm1 = createViewModel()
        vm1.setThemeMode(AppThemeMode.LIGHT)
        vm1.setLanguage(AppLanguage.HINGLISH)
        vm1.setAutoRotate(false)
        vm1.setRotationSpeed(RotationSpeed.FAST)
        vm1.setWatchingCardSize(WatchingCardSize.LARGE)
        vm1.setSideCardsBlur(false)
        vm1.setGlowRotation(false)
        vm1.setSoundEffects(false)

        viewModelStore.clear()
        viewModelStore = ViewModelStore()
        val vm2 = createViewModel()
        val settings = vm2.uiState.value.settings
        assertEquals(AppThemeMode.LIGHT, settings.themeMode)
        assertEquals(AppLanguage.HINGLISH, settings.language)
        assertFalse(settings.favoritesAutoRotate)
        assertEquals(RotationSpeed.FAST, settings.rotationSpeed)
        assertEquals(WatchingCardSize.LARGE, settings.watchingCardSize)
        assertFalse(settings.sideCardsBlur)
        assertFalse(settings.glowRotation)
        assertFalse(settings.soundEffects)
    }

    @Test
    fun `remove center favorite card deletes favorite and leaves list empty`() {
        val viewModel = createViewModel()
        val card = viewModel.uiState.value.watching.first()

        viewModel.favoriteWatchingCard(card.id)
        testDispatcher.scheduler.advanceTimeBy(650L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(1, viewModel.uiState.value.realFavoritesCount)

        viewModel.removeCenterFavoriteCard()
        val state = viewModel.uiState.value
        assertEquals(0, state.realFavoritesCount)
        assertTrue(state.favorites.isEmpty())
        assertEquals("Card removed", state.activeToast?.message)
    }

    @Test
    fun `switching language to Hinglish updates toast copy`() {
        val viewModel = createViewModel()
        viewModel.setLanguage(AppLanguage.HINGLISH)
        viewModel.removeCenterWatchingCard()

        assertEquals("Card hata diya", viewModel.uiState.value.activeToast?.message)
    }

    @Test
    fun `export and import backup restores all favorites and watching cards with images`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.PosterRepository(context)

        val imgDir = java.io.File(context.filesDir, "posters").apply { mkdirs() }
        val frontFile = java.io.File(imgDir, "test_front.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val backFile = java.io.File(imgDir, "test_back.jpg").apply { writeBytes(byteArrayOf(5, 6, 7, 8)) }

        val favCard = com.example.model.PosterCard(
            id = "fav1",
            frontPath = frontFile.absolutePath,
            backPath = backFile.absolutePath
        )
        val watchCard = com.example.model.PosterCard(
            id = "watch1",
            frontPath = frontFile.absolutePath
        )

        val backupFile = java.io.File(context.cacheDir, "test_backup.zip")
        val uri = android.net.Uri.fromFile(backupFile)
        val exportedCount = repo.exportBackup(
            destinationUri = uri,
            favorites = listOf(favCard),
            watching = listOf(watchCard),
            settings = com.example.model.PosterSettings()
        )
        assertEquals(2, exportedCount)
        assertTrue(backupFile.exists() && backupFile.length() > 0)

        // Simulate app reinstall (delete original files)
        frontFile.delete()
        backFile.delete()

        val imported = repo.importBackup(uri)
        assertTrue(imported != null)
        assertEquals(1, imported!!.favorites.size)
        assertEquals(1, imported.watching.size)
        assertTrue(java.io.File(imported.favorites.first().frontPath!!).exists())
        assertTrue(java.io.File(imported.favorites.first().backPath!!).exists())
        assertTrue(java.io.File(imported.watching.first().frontPath!!).exists())
    }

    @Test
    fun `switching between Anime, Series, and Movie keeps collections separate and persists`() {
        val vm1 = createViewModel()
        assertFalse(vm1.uiState.value.isCategoryMenuOpen)
        assertEquals(MediaCategory.ANIME, vm1.uiState.value.activeCategory)

        vm1.toggleCategoryMenu()
        assertTrue(vm1.uiState.value.isCategoryMenuOpen)

        val animeCard = vm1.uiState.value.watching.first()
        vm1.favoriteWatchingCard(animeCard.id)
        testDispatcher.scheduler.advanceTimeBy(650L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(1, vm1.uiState.value.realFavoritesCount)

        vm1.selectCategory(MediaCategory.SERIES)
        assertEquals(MediaCategory.SERIES, vm1.uiState.value.activeCategory)
        assertEquals(0, vm1.uiState.value.realFavoritesCount)
        assertEquals(6, vm1.uiState.value.watching.size)

        vm1.selectCategory(MediaCategory.MOVIE)
        assertEquals(MediaCategory.MOVIE, vm1.uiState.value.activeCategory)
        assertEquals(0, vm1.uiState.value.realFavoritesCount)
        assertEquals(6, vm1.uiState.value.watching.size)

        // Reload ViewModel and verify active category + Anime favorite persisted
        viewModelStore.clear()
        viewModelStore = ViewModelStore()
        val vm2 = createViewModel()
        assertEquals(MediaCategory.MOVIE, vm2.uiState.value.activeCategory)
        vm2.selectCategory(MediaCategory.ANIME)
        assertEquals(1, vm2.uiState.value.realFavoritesCount)
        assertEquals(5, vm2.uiState.value.watching.size)
    }

    @Test
    fun `search opens with active category, switches tabs, and resets to idle on clear`() {
        val vm = createViewModel()
        vm.selectCategory(MediaCategory.SERIES)
        vm.toggleCategoryMenu()
        assertTrue(vm.uiState.value.isCategoryMenuOpen)

        vm.openSearch()
        assertTrue(vm.uiState.value.isSearchOpen)
        assertFalse(vm.uiState.value.isCategoryMenuOpen)
        assertEquals(MediaCategory.SERIES, vm.uiState.value.searchCategory)
        assertEquals(com.example.model.SearchResultsState.Idle, vm.uiState.value.searchResultsState)

        vm.setSearchCategory(MediaCategory.MOVIE)
        assertEquals(MediaCategory.MOVIE, vm.uiState.value.searchCategory)

        vm.onSearchQueryChange("   ")
        assertEquals(com.example.model.SearchResultsState.Idle, vm.uiState.value.searchResultsState)

        vm.closeSearch()
        assertFalse(vm.uiState.value.isSearchOpen)
    }

    @Test
    fun `series filter excludes anime shows and allows non-anime series`() {
        val service = com.example.data.PosterSearchService()
        val aniListSeries = listOf(
            com.example.data.PosterSearchService.AniListTitleEntry(
                englishNorm = "attackontitan",
                romajiNorm = "shingekinokyojin",
                seasonYear = 2013
            )
        )

        assertFalse(
            service.isAllowedSeriesShow(
                type = "Animation",
                language = "Japanese",
                genres = listOf("Action", "Anime"),
                title = "Naruto",
                premieredYear = 2002,
                aniListAnimeSeries = emptyList()
            )
        )
        assertFalse(
            service.isAllowedSeriesShow(
                type = "Animation",
                language = "English",
                genres = listOf("Action", "Fantasy"),
                title = "Attack on Titan",
                premieredYear = 2013,
                aniListAnimeSeries = aniListSeries
            )
        )
        assertTrue(
            service.isAllowedSeriesShow(
                type = "Scripted",
                language = "English",
                genres = listOf("Drama", "Crime"),
                title = "Breaking Bad",
                premieredYear = 2008,
                aniListAnimeSeries = aniListSeries
            )
        )
    }

    @Test
    fun `movie filter excludes anime films and allows regular feature movies`() {
        val service = com.example.data.PosterSearchService()
        val aniListMovies = listOf(
            com.example.data.PosterSearchService.AniListTitleEntry(
                englishNorm = "yourname",
                romajiNorm = "kiminonawa",
                seasonYear = 2016
            )
        )

        assertFalse(
            service.isAllowedMovieItem(
                kind = "feature-movie",
                primaryGenreName = "Anime",
                artistName = "Haruo Sotozaki",
                title = "Demon Slayer Mugen Train",
                releaseYear = 2020,
                description = "Tanjiro boards the Mugen Train.",
                aniListAnimeMovies = emptyList()
            )
        )
        assertFalse(
            service.isAllowedMovieItem(
                kind = "feature-movie",
                primaryGenreName = "Animation",
                artistName = "Makoto Shinkai",
                title = "Your Name.",
                releaseYear = 2016,
                description = "Two teenagers share a profound connection.",
                aniListAnimeMovies = aniListMovies
            )
        )
        assertTrue(
            service.isAllowedMovieItem(
                kind = "feature-movie",
                primaryGenreName = "Sci-Fi & Fantasy",
                artistName = "Christopher Nolan",
                title = "Interstellar",
                releaseYear = 2014,
                description = "A team of explorers travel through a wormhole in space.",
                aniListAnimeMovies = aniListMovies
            )
        )
    }

    @Test
    fun `imdb movie parser and filter keep portrait movies and drop tv series, stills, and anime`() {
        val service = com.example.data.PosterSearchService()
        val sampleJson = """
            {
              "d": [
                {
                  "id": "tt1375666",
                  "l": "Inception",
                  "q": "feature",
                  "qid": "movie",
                  "s": "Leonardo DiCaprio, Joseph Gordon-Levitt",
                  "y": 2010,
                  "i": {
                    "height": 1200,
                    "imageUrl": "https://m.media-amazon.com/images/M/test_poster._V1_.jpg",
                    "width": 810
                  }
                },
                {
                  "id": "tt0903747",
                  "l": "Breaking Bad",
                  "q": "TV series",
                  "qid": "tvSeries",
                  "s": "Bryan Cranston, Aaron Paul",
                  "y": 2008,
                  "i": {
                    "height": 1500,
                    "imageUrl": "https://m.media-amazon.com/images/M/series_poster._V1_.jpg",
                    "width": 1000
                  }
                },
                {
                  "id": "tt9999999",
                  "l": "Landscape Still Movie",
                  "q": "feature",
                  "qid": "movie",
                  "s": "Cast A, Cast B",
                  "y": 2024,
                  "i": {
                    "height": 720,
                    "imageUrl": "https://m.media-amazon.com/images/M/landscape._V1_.jpg",
                    "width": 1280
                  }
                },
                {
                  "id": "tt5311514",
                  "l": "Your Name.",
                  "q": "feature",
                  "qid": "movie",
                  "s": "Ryunosuke Kamiki, Mone Kamishiraishi",
                  "y": 2016,
                  "i": {
                    "height": 1500,
                    "imageUrl": "https://m.media-amazon.com/images/M/your_name._V1_.jpg",
                    "width": 1000
                  }
                },
                {
                  "id": "nm0000138",
                  "l": "Leonardo DiCaprio",
                  "q": "actor",
                  "qid": "name",
                  "i": {
                    "height": 900,
                    "imageUrl": "https://m.media-amazon.com/images/M/actor._V1_.jpg",
                    "width": 600
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = service.parseImdbRawMovies(sampleJson)
        assertEquals(4, parsed.size)
        assertEquals(
            "https://m.media-amazon.com/images/M/test_poster._V1_UX600_.jpg",
            parsed.first().posterUrl
        )

        val aniListMovies = listOf(
            com.example.data.PosterSearchService.AniListTitleEntry(
                englishNorm = "yourname",
                romajiNorm = "kiminonawa",
                seasonYear = 2016
            )
        )

        val allowed = parsed.filter { item ->
            service.isAllowedImdbMovie(
                qid = item.qid,
                q = item.q,
                title = item.title,
                castSubtitle = item.castSubtitle,
                releaseYear = item.yearInt,
                width = item.width,
                height = item.height,
                aniListAnimeMovies = aniListMovies
            )
        }
        assertEquals(1, allowed.size)
        assertEquals("Inception", allowed.first().title)
    }

    @Test
    fun `section themes match Anime sky blue, Series purple, Movie black, and Animated orange while settings stay shared`() {
        val animeTheme = com.example.ui.theme.sectionThemeFor(MediaCategory.ANIME)
        val seriesTheme = com.example.ui.theme.sectionThemeFor(MediaCategory.SERIES)
        val movieTheme = com.example.ui.theme.sectionThemeFor(MediaCategory.MOVIE)
        val animatedTheme = com.example.ui.theme.sectionThemeFor(MediaCategory.ANIMATED)

        assertEquals(com.example.ui.theme.AnimeSkyOutlineLight, animeTheme.cardOutline)
        assertEquals(com.example.ui.theme.AnimeSkyOutlineDeep, animeTheme.cardOutlineSecondary)
        assertEquals(com.example.ui.theme.AnimeSkyBlue, animeTheme.accentFill)
        assertEquals(com.example.ui.theme.SeriesPurpleOutline, seriesTheme.cardOutline)
        assertEquals(com.example.ui.theme.MovieBlackOutline, movieTheme.cardOutline)
        assertEquals(com.example.ui.theme.SeriesPurple, seriesTheme.accentFill)
        assertEquals(com.example.ui.theme.MovieJetBlack, movieTheme.accentFill)
        assertEquals(com.example.ui.theme.AnimatedOrangeOutline, animatedTheme.cardOutline)
        assertEquals(com.example.ui.theme.AnimatedOrangeDeepGlow, animatedTheme.cardOutlineSecondary)
        assertEquals(com.example.ui.theme.AnimatedOrange, animatedTheme.accentFill)

        val vm = createViewModel()
        vm.selectCategory(MediaCategory.SERIES)
        vm.setLanguage(AppLanguage.HINGLISH)
        vm.setSoundEffects(false)
        vm.setWatchingCardSize(WatchingCardSize.LARGE)

        vm.selectCategory(MediaCategory.MOVIE)
        assertEquals(AppLanguage.HINGLISH, vm.uiState.value.settings.language)
        assertFalse(vm.uiState.value.settings.soundEffects)
        assertEquals(WatchingCardSize.LARGE, vm.uiState.value.settings.watchingCardSize)

        vm.selectCategory(MediaCategory.ANIMATED)
        assertEquals(AppLanguage.HINGLISH, vm.uiState.value.settings.language)
        assertFalse(vm.uiState.value.settings.soundEffects)
        assertEquals(WatchingCardSize.LARGE, vm.uiState.value.settings.watchingCardSize)

        vm.selectCategory(MediaCategory.ANIME)
        assertEquals(AppLanguage.HINGLISH, vm.uiState.value.settings.language)
        assertFalse(vm.uiState.value.settings.soundEffects)
        assertEquals(WatchingCardSize.LARGE, vm.uiState.value.settings.watchingCardSize)
    }

    @Test
    fun `white and dark theme palettes adapt surface colors per section and stay shared`() {
        val animeLight = com.example.ui.theme.sectionThemeFor(MediaCategory.ANIME, AppThemeMode.LIGHT)
        val seriesLight = com.example.ui.theme.sectionThemeFor(MediaCategory.SERIES, AppThemeMode.LIGHT)
        val movieLight = com.example.ui.theme.sectionThemeFor(MediaCategory.MOVIE, AppThemeMode.LIGHT)
        val animatedLight = com.example.ui.theme.sectionThemeFor(MediaCategory.ANIMATED, AppThemeMode.LIGHT)
        val animeDark = com.example.ui.theme.sectionThemeFor(MediaCategory.ANIME, AppThemeMode.DARK)

        assertTrue(animeLight.isLight)
        assertTrue(seriesLight.isLight)
        assertTrue(movieLight.isLight)
        assertTrue(animatedLight.isLight)
        assertFalse(animeDark.isLight)

        assertEquals(com.example.ui.theme.LightAnimeScreenBg, animeLight.screenBg)
        assertEquals(com.example.ui.theme.LightSeriesScreenBg, seriesLight.screenBg)
        assertEquals(com.example.ui.theme.LightMovieScreenBg, movieLight.screenBg)
        assertEquals(com.example.ui.theme.LightAnimatedScreenBg, animatedLight.screenBg)

        assertEquals(com.example.ui.theme.AnimeSkyOutlineLight, animeLight.cardOutline)
        assertEquals(com.example.ui.theme.AnimeSkyOutlineDeep, animeLight.cardOutlineSecondary)
        assertEquals(com.example.ui.theme.SeriesPurpleOutline, seriesLight.cardOutline)
        assertEquals(com.example.ui.theme.MovieBlackOutline, movieLight.cardOutline)
        assertEquals(com.example.ui.theme.AnimatedOrangeOutline, animatedLight.cardOutline)
        assertEquals(com.example.ui.theme.AnimatedOrangeDeepGlow, animatedLight.cardOutlineSecondary)

        val vm = createViewModel()
        vm.selectCategory(MediaCategory.SERIES)
        vm.setThemeMode(AppThemeMode.LIGHT)

        vm.selectCategory(MediaCategory.ANIMATED)
        assertEquals(AppThemeMode.LIGHT, vm.uiState.value.settings.themeMode)

        vm.selectCategory(MediaCategory.MOVIE)
        assertEquals(AppThemeMode.LIGHT, vm.uiState.value.settings.themeMode)

        vm.selectCategory(MediaCategory.ANIME)
        assertEquals(AppThemeMode.LIGHT, vm.uiState.value.settings.themeMode)
    }

    @Test
    fun `poster title persists across repository save, load, backup export and import`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.PosterRepository(context)

        val imgDir = java.io.File(context.filesDir, "posters").apply { mkdirs() }
        val frontFile = java.io.File(imgDir, "titled_front.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

        val favCard = com.example.model.PosterCard(
            id = "fav_titled",
            title = "Attack on Titan",
            frontPath = frontFile.absolutePath
        )
        val watchCard = com.example.model.PosterCard(
            id = "watch_titled",
            title = "Dark",
            frontPath = frontFile.absolutePath
        )

        repo.saveState(
            activeCategory = MediaCategory.ANIME,
            categories = mapOf(
                MediaCategory.ANIME to com.example.model.CategoryCollection(
                    favorites = listOf(favCard),
                    watching = listOf(watchCard)
                )
            ),
            settings = com.example.model.PosterSettings()
        )
        val loaded = repo.loadState()
        assertEquals("Attack on Titan", loaded.favorites.first().title)
        assertEquals("Dark", loaded.watching.first().title)

        val backupFile = java.io.File(context.cacheDir, "titled_backup.zip")
        val uri = android.net.Uri.fromFile(backupFile)
        repo.exportBackup(
            destinationUri = uri,
            favorites = listOf(favCard),
            watching = listOf(watchCard),
            settings = com.example.model.PosterSettings()
        )
        val imported = repo.importBackup(uri)!!
        assertEquals("Attack on Titan", imported.favorites.first().title)
        assertEquals("Dark", imported.watching.first().title)
    }

    @Test
    fun `swipe to favorite preserves poster title from experience card`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.PosterRepository(context)
        val watchCard = com.example.model.PosterCard(
            id = "exp_titled_1",
            title = "Solo Leveling",
            frontPath = "/tmp/solo.jpg"
        )
        repo.saveState(
            activeCategory = MediaCategory.ANIME,
            categories = mapOf(
                MediaCategory.ANIME to com.example.model.CategoryCollection(
                    favorites = emptyList(),
                    watching = listOf(watchCard)
                )
            ),
            settings = com.example.model.PosterSettings()
        )

        val vm = createViewModel()
        vm.favoriteWatchingCard("exp_titled_1")

        val copiedFav = vm.uiState.value.favorites.first()
        assertEquals("Solo Leveling", copiedFav.title)
        assertEquals("exp_titled_1", copiedFav.sourceWatchingId)
    }

    @Test
    fun `short tap on experience remove shows hold hint without removing card`() {
        val vm = createViewModel()
        val initialCount = vm.uiState.value.watching.size
        assertTrue(initialCount > 0)

        vm.showHoldToRemoveHint()
        assertEquals(initialCount, vm.uiState.value.watching.size)
        assertEquals("Press & hold Remove to delete card", vm.uiState.value.activeToast?.message)

        vm.setLanguage(AppLanguage.HINGLISH)
        vm.showHoldToRemoveHint()
        assertEquals("Card hatane ke liye Remove press & hold karo", vm.uiState.value.activeToast?.message)
    }

    @Test
    fun `animated filter keeps cartoons separated from anime and live-action movies`() {
        val service = com.example.data.PosterSearchService()
        val aniListEntries = listOf(
            com.example.data.PosterSearchService.AniListTitleEntry(
                englishNorm = "yourname",
                romajiNorm = "kiminonawa",
                seasonYear = 2016
            )
        )

        assertTrue(
            service.isAllowedAnimatedMovieItem(
                kind = "feature-movie",
                primaryGenreName = "Animation",
                artistName = "Bob Persichetti",
                title = "Spider-Man: Into the Spider-Verse",
                releaseYear = 2018,
                description = "Teen Miles Morales becomes the Spider-Man of his universe.",
                aniListAnimeEntries = aniListEntries
            )
        )
        assertFalse(
            service.isAllowedAnimatedMovieItem(
                kind = "feature-movie",
                primaryGenreName = "Action & Adventure",
                artistName = "Anthony Russo",
                title = "Avengers: Endgame",
                releaseYear = 2019,
                description = "The Avengers assemble once more.",
                aniListAnimeEntries = aniListEntries
            )
        )
        assertFalse(
            service.isAllowedAnimatedMovieItem(
                kind = "feature-movie",
                primaryGenreName = "Animation",
                artistName = "Makoto Shinkai",
                title = "Your Name.",
                releaseYear = 2016,
                description = "Two teenagers share a profound connection.",
                aniListAnimeEntries = aniListEntries
            )
        )
        assertFalse(
            service.isAllowedMovieItem(
                kind = "feature-movie",
                primaryGenreName = "Animation",
                artistName = "Bob Persichetti",
                title = "Spider-Man: Into the Spider-Verse",
                releaseYear = 2018,
                description = "Animated superhero adventure.",
                aniListAnimeMovies = aniListEntries
            )
        )
        assertTrue(
            service.isAllowedAnimatedShow(
                type = "Animation",
                language = "English",
                genres = listOf("Action", "Adventure"),
                title = "Ben 10",
                premieredYear = 2005,
                aniListAnimeEntries = aniListEntries
            )
        )
        assertFalse(
            service.isAllowedAnimatedShow(
                type = "Animation",
                language = "Japanese",
                genres = listOf("Action", "Anime"),
                title = "Naruto",
                premieredYear = 2002,
                aniListAnimeEntries = aniListEntries
            )
        )
        assertTrue(
            service.isAllowedAnimatedMovieItem(
                kind = "feature-movie",
                primaryGenreName = "Kids & Family",
                artistName = "John Lasseter",
                title = "Toy Story",
                releaseYear = 1995,
                description = "A cowboy doll is profoundly threatened when a new spaceman figure supplants him.",
                aniListAnimeEntries = aniListEntries
            )
        )
        assertTrue(
            service.isAllowedAnimatedMovieItem(
                kind = "feature-movie",
                primaryGenreName = "Kids & Family",
                artistName = "Chris Buck",
                title = "Frozen",
                releaseYear = 2013,
                description = "Fearless optimist Anna sets off on an epic journey.",
                aniListAnimeEntries = aniListEntries
            )
        )
        assertFalse(
            service.isAllowedMovieItem(
                kind = "feature-movie",
                primaryGenreName = "Kids & Family",
                artistName = "John Lasseter",
                title = "Toy Story",
                releaseYear = 1995,
                description = "A cowboy doll is profoundly threatened when a new spaceman figure supplants him.",
                aniListAnimeMovies = aniListEntries
            )
        )
        assertFalse(
            service.isAllowedImdbMovie(
                qid = "movie",
                q = "feature",
                title = "Toy Story",
                castSubtitle = "Tom Hanks, Tim Allen",
                releaseYear = 1995,
                width = 800,
                height = 1200,
                aniListAnimeMovies = aniListEntries,
                animatedMovieEntries = listOf(
                    com.example.data.PosterSearchService.AnimatedTitleEntry("toystory", 1995)
                )
            )
        )
        assertTrue(
            service.isAllowedImdbMovie(
                qid = "movie",
                q = "feature",
                title = "The Batman",
                castSubtitle = "Robert Pattinson, Zoë Kravitz",
                releaseYear = 2022,
                width = 800,
                height = 1200,
                aniListAnimeMovies = aniListEntries,
                animatedMovieEntries = listOf(
                    com.example.data.PosterSearchService.AnimatedTitleEntry("thebatmanvdracula", 2005)
                )
            )
        )
    }

    @Test
    fun `duplicate card detection blocks existing watching or favorite cards and unlocks after removal`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.PosterRepository(context)
        val existingWatch = com.example.model.PosterCard(
            id = "watch_dup_1",
            title = "Toy Story",
            sourceResultId = "itunes_anim_101",
            releaseYear = "1995"
        )
        val existingFav = com.example.model.PosterCard(
            id = "fav_dup_2",
            title = "Spider-Man: Into the Spider-Verse",
            sourceResultId = "itunes_anim_202",
            releaseYear = "2018"
        )
        repo.saveState(
            activeCategory = MediaCategory.ANIMATED,
            categories = mapOf(
                MediaCategory.ANIMATED to com.example.model.CategoryCollection(
                    favorites = listOf(existingFav),
                    watching = listOf(existingWatch)
                )
            ),
            settings = com.example.model.PosterSettings()
        )

        val vm = createViewModel()
        val toyStoryResult = com.example.model.PosterSearchResult(
            id = "itunes_anim_101",
            title = "Toy Story",
            subtitle = "Animated Movie • 1995",
            posterUrl = "https://example.com/toy.jpg",
            category = MediaCategory.ANIMATED
        )
        val spiderVerseOtherProvider = com.example.model.PosterSearchResult(
            id = "other_provider_999",
            title = "Spider-Man: Into the Spider-Verse",
            subtitle = "Animated Movie • 2018",
            posterUrl = "https://example.com/sv.jpg",
            category = MediaCategory.ANIMATED
        )

        val colBefore = com.example.model.CategoryCollection(
            favorites = vm.uiState.value.favorites,
            watching = vm.uiState.value.watching
        )
        assertTrue(vm.isResultAlreadyInCollection(toyStoryResult, colBefore))
        assertTrue(vm.isResultAlreadyInCollection(spiderVerseOtherProvider, colBefore))

        // Trying to add duplicate shows duplicate toast and leaves count unchanged
        vm.addSearchPosterToWatching(toyStoryResult)
        assertEquals(1, vm.uiState.value.watching.size)
        assertEquals("Card already exists in this section", vm.uiState.value.activeToast?.message)

        // Removing from Experience unlocks Toy Story for re-adding
        vm.removeCenterWatchingCard()
        val colAfterWatchRemove = com.example.model.CategoryCollection(
            favorites = vm.uiState.value.favorites,
            watching = vm.uiState.value.watching
        )
        assertFalse(vm.isResultAlreadyInCollection(toyStoryResult, colAfterWatchRemove))
        assertTrue(vm.isResultAlreadyInCollection(spiderVerseOtherProvider, colAfterWatchRemove))

        // Removing from Favorites unlocks Spider-Verse for re-adding
        vm.removeCenterFavoriteCard()
        val colAfterFavRemove = com.example.model.CategoryCollection(
            favorites = vm.uiState.value.favorites,
            watching = vm.uiState.value.watching
        )
        assertFalse(vm.isResultAlreadyInCollection(spiderVerseOtherProvider, colAfterFavRemove))
    }

    @Test
    fun `animated imdb and wikipedia parser include cartoon movies and reject live action`() {
        val service = com.example.data.PosterSearchService()
        val wikiSampleJson = """
            {
              "query": {
                "search": [
                  {
                    "title": "Klaus (film)",
                    "snippet": "Klaus is a 2019 <span class=\"searchmatch\">animated</span> Christmas comedy <span class=\"searchmatch\">film</span> written and directed by Sergio Pablos."
                  },
                  {
                    "title": "Aladdin (2019 film)",
                    "snippet": "Aladdin is a 2019 American musical fantasy film directed by Guy Ritchie and is a live-action adaptation of Disney's 1992 <span class=\"searchmatch\">animated film</span>."
                  },
                  {
                    "title": "Motu Patlu: King of Kings",
                    "snippet": "Motu Patlu: King of Kings is a 2016 Indian computer-<span class=\"searchmatch\">animated</span> adventure comedy <span class=\"searchmatch\">film</span>."
                  }
                ]
              }
            }
        """.trimIndent()

        val wikiEntries = service.parseWikipediaAnimatedFilms(wikiSampleJson)
        assertEquals(2, wikiEntries.size)
        assertTrue(wikiEntries.any { it.titleNorm == "klaus" && it.releaseYear == 2019 })
        assertTrue(wikiEntries.any { it.titleNorm == "motupatlukingofkings" && it.releaseYear == 2016 })

        val aniListEntries = listOf(
            com.example.data.PosterSearchService.AniListTitleEntry(
                englishNorm = "yourname",
                romajiNorm = "kiminonawa",
                seasonYear = 2016
            )
        )

        assertTrue(
            service.isAllowedAnimatedImdbMovie(
                qid = "movie",
                q = "feature",
                title = "Klaus",
                castSubtitle = "Jason Schwartzman, J.K. Simmons",
                releaseYear = 2019,
                width = 800,
                height = 1200,
                aniListAnimeEntries = aniListEntries,
                verifiedAnimatedEntries = wikiEntries
            )
        )
        assertTrue(
            service.isAllowedAnimatedImdbMovie(
                qid = "movie",
                q = "feature",
                title = "Cars",
                castSubtitle = "Owen Wilson, Paul Newman",
                releaseYear = 2006,
                width = 800,
                height = 1200,
                aniListAnimeEntries = aniListEntries,
                verifiedAnimatedEntries = wikiEntries
            )
        )
        assertTrue(
            service.isAllowedAnimatedImdbMovie(
                qid = "movie",
                q = "feature",
                title = "Planet Hulk",
                castSubtitle = "Rick D. Wasserman",
                releaseYear = 2010,
                width = 800,
                height = 1200,
                aniListAnimeEntries = aniListEntries,
                verifiedAnimatedEntries = wikiEntries
            )
        )
        assertFalse(
            service.isAllowedAnimatedImdbMovie(
                qid = "movie",
                q = "feature",
                title = "Aladdin",
                castSubtitle = "Mena Massoud, Naomi Scott",
                releaseYear = 2019,
                width = 800,
                height = 1200,
                aniListAnimeEntries = aniListEntries,
                verifiedAnimatedEntries = wikiEntries
            )
        )
        assertFalse(
            service.isAllowedAnimatedImdbMovie(
                qid = "movie",
                q = "feature",
                title = "Avengers: Endgame",
                castSubtitle = "Robert Downey Jr., Chris Evans",
                releaseYear = 2019,
                width = 800,
                height = 1200,
                aniListAnimeEntries = aniListEntries,
                verifiedAnimatedEntries = wikiEntries
            )
        )
        assertFalse(
            service.isAllowedAnimatedImdbMovie(
                qid = "movie",
                q = "feature",
                title = "Your Name.",
                castSubtitle = "Ryunosuke Kamiki",
                releaseYear = 2016,
                width = 800,
                height = 1200,
                aniListAnimeEntries = aniListEntries,
                verifiedAnimatedEntries = wikiEntries
            )
        )
    }

    @Test
    fun `poster variant parsers and url deduplication work accurately`() {
        val service = com.example.data.PosterSearchService()

        // iTunes regional CDN mirrors sharing the same UUID dedupe to identical keys
        val usMirror = "https://is1-ssl.mzstatic.com/image/thumb/Music115/v4/aa/bb/cc/12345-uuid/600x900bb.jpg"
        val jpMirror = "https://is3-ssl.mzstatic.com/image/thumb/Music115/v4/aa/bb/cc/12345-uuid/600x900bb.jpg"
        val altArt = "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/dd/ee/ff/99999-uuid/600x900bb.jpg"
        assertEquals(
            service.normalizePosterDedupeKey(usMirror),
            service.normalizePosterDedupeKey(jpMirror)
        )
        assertTrue(
            service.normalizePosterDedupeKey(usMirror) !=
                service.normalizePosterDedupeKey(altArt)
        )

        // IMDb variants with different _V1_ sizing tokens map to the same base asset
        val imdbSmall = "https://m.media-amazon.com/images/M/MV5BMTk3NDE2NzI4NF5BMl5BanBnXkFtZTgw._V1_UX300_.jpg"
        val imdbLarge = "https://m.media-amazon.com/images/M/MV5BMTk3NDE2NzI4NF5BMl5BanBnXkFtZTgw._V1_UX600_.jpg"
        assertEquals(
            service.normalizePosterDedupeKey(imdbSmall),
            service.normalizePosterDedupeKey(imdbLarge)
        )

        // TVmaze parser keeps portrait posters and skips landscape/banners
        val tvmazeImagesJson = """
            [
              {
                "id": 10,
                "type": "poster",
                "main": true,
                "resolutions": {
                  "original": { "url": "http://static.tvmaze.com/uploads/images/original_untouched/1/10.jpg", "width": 680, "height": 1000 }
                }
              },
              {
                "id": 11,
                "type": "poster",
                "main": false,
                "resolutions": {
                  "original": { "url": "https://static.tvmaze.com/uploads/images/original_untouched/1/11.jpg", "width": 1200, "height": 675 }
                }
              },
              {
                "id": 12,
                "type": "background",
                "main": false,
                "resolutions": {
                  "original": { "url": "https://static.tvmaze.com/uploads/images/original_untouched/1/12.jpg", "width": 1920, "height": 1080 }
                }
              },
              {
                "id": 13,
                "type": "poster",
                "main": false,
                "resolutions": {
                  "original": { "url": "https://static.tvmaze.com/uploads/images/original_untouched/1/13.jpg", "width": 800, "height": 1200 }
                }
              }
            ]
        """.trimIndent()
        val tvVariants = service.parseTvMazePosterImages(tvmazeImagesJson)
        assertEquals(2, tvVariants.size)
        assertEquals("Main Poster", tvVariants[0].label)
        assertEquals("https://static.tvmaze.com/uploads/images/original_untouched/1/10.jpg", tvVariants[0].posterUrl)
        assertEquals("https://static.tvmaze.com/uploads/images/original_untouched/1/13.jpg", tvVariants[1].posterUrl)

        // Jikan pictures parser
        val jikanPicsJson = """
            {
              "data": [
                { "jpg": { "image_url": "https://cdn.myanimelist.net/images/anime/1/1.jpg", "large_image_url": "https://cdn.myanimelist.net/images/anime/1/1l.jpg" } },
                { "jpg": { "image_url": "https://cdn.myanimelist.net/images/anime/1/2.jpg" } }
              ]
            }
        """.trimIndent()
        val jikanVariants = service.parseJikanPictures(jikanPicsJson)
        assertEquals(2, jikanVariants.size)
        assertEquals("https://cdn.myanimelist.net/images/anime/1/1l.jpg", jikanVariants[0].posterUrl)
        assertEquals("https://cdn.myanimelist.net/images/anime/1/2.jpg", jikanVariants[1].posterUrl)
    }

    @Test
    fun `viewModel selects and closes poster variants cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = PosterViewModel(app)

        val target = com.example.model.PosterSearchResult(
            id = "imdb_tt0848228",
            title = "The Avengers",
            subtitle = "Movie • 2012",
            posterUrl = "https://example.com/poster_default.jpg",
            category = MediaCategory.MOVIE
        )

        // Selecting while no target is open is a no-op
        vm.selectPosterVariant("https://example.com/ignored.jpg")
        assertTrue(vm.uiState.value.selectedVariantTarget == null)
        assertEquals("", vm.uiState.value.selectedPosterVariantUrl)

        vm.openPosterVariants(target)
        assertEquals(target, vm.uiState.value.selectedVariantTarget)
        assertEquals("https://example.com/poster_default.jpg", vm.uiState.value.selectedPosterVariantUrl)

        vm.selectPosterVariant("https://example.com/poster_alt_2.jpg")
        assertEquals("https://example.com/poster_alt_2.jpg", vm.uiState.value.selectedPosterVariantUrl)

        vm.closePosterVariants()
        assertTrue(vm.uiState.value.selectedVariantTarget == null)
        assertTrue(vm.uiState.value.posterVariants.isEmpty())
        assertEquals("", vm.uiState.value.selectedPosterVariantUrl)
        assertFalse(vm.uiState.value.isLoadingPosterVariants)
    }

    @Test
    fun `justWatch, tvmaze seasons, kitsu, and shikimori variant parsers produce clean multi-poster lists`() {
        val service = com.example.data.PosterSearchService()

        // JustWatch dedupe normalizes across different slugs/sizes with same poster id
        val jw1 = "https://images.justwatch.com/poster/118339636/s718/avengers-endgame.jpg"
        val jw2 = "https://images.justwatch.com/poster/118339636/s592/avengers-4.jpg"
        val jwDiff = "https://images.justwatch.com/poster/240293309/s718/abenziyazu-endogemu.jpg"
        assertEquals(service.normalizePosterDedupeKey(jw1), service.normalizePosterDedupeKey(jw2))
        assertTrue(service.normalizePosterDedupeKey(jw1) != service.normalizePosterDedupeKey(jwDiff))

        // JustWatch regional + seasons parser
        val jwJson = """
            {
              "data": {
                "popularTitles": {
                  "edges": [
                    {
                      "node": {
                        "id": "ts100",
                        "objectType": "SHOW",
                        "main": { "title": "Breaking Bad", "originalReleaseYear": 2008, "posterUrl": "/poster/101/{profile}/breaking-bad.{format}" },
                        "us": { "posterUrl": "/poster/101/{profile}/breaking-bad.{format}" },
                        "jp": { "posterUrl": "/poster/202/{profile}/breaking-bad-jp.{format}" },
                        "fr": { "posterUrl": "/poster/303/{profile}/breaking-bad-fr.{format}" },
                        "seasons": [
                          { "content": { "posterUrl": "/poster/401/{profile}/season-1.{format}" } },
                          { "content": { "posterUrl": "/poster/402/{profile}/season-2.{format}" } }
                        ]
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val jwVariants = service.parseJustWatchPosterVariants(
            responseText = jwJson,
            targetNorm = "breakingbad",
            expectedYear = 2008,
            preferShow = true,
            preferMovie = false
        )
        assertEquals(5, jwVariants.size)
        assertEquals("https://images.justwatch.com/poster/101/s718/breaking-bad.jpg", jwVariants[0].posterUrl)
        assertEquals("https://images.justwatch.com/poster/202/s718/breaking-bad-jp.jpg", jwVariants[1].posterUrl)
        assertEquals("Season 2", jwVariants[4].label)

        // TVmaze seasons parser
        val seasonsJson = """
            [
              { "id": 1, "number": 1, "image": { "original": "http://static.tvmaze.com/uploads/images/original_untouched/1/s1.jpg" } },
              { "id": 2, "number": 2, "image": { "original": "https://static.tvmaze.com/uploads/images/original_untouched/1/s2.jpg" } }
            ]
        """.trimIndent()
        val seasonVariants = service.parseTvMazeSeasonPosters(seasonsJson)
        assertEquals(2, seasonVariants.size)
        assertEquals("Season 1", seasonVariants[0].label)
        assertEquals("https://static.tvmaze.com/uploads/images/original_untouched/1/s1.jpg", seasonVariants[0].posterUrl)

        // Kitsu parser
        val kitsuJson = """
            {
              "data": [
                {
                  "id": "1555",
                  "attributes": {
                    "canonicalTitle": "Naruto Shippuden",
                    "startDate": "2007-02-15",
                    "titles": { "en": "Naruto: Shippuden" },
                    "posterImage": { "original": "https://media.kitsu.app/anime/poster_images/1555/original.jpg" }
                  }
                }
              ]
            }
        """.trimIndent()
        val kitsuVariants = service.parseKitsuPosters(kitsuJson, targetNorm = "narutoshippuden", targetYear = 2007)
        assertEquals(1, kitsuVariants.size)
        assertEquals("https://media.kitsu.app/anime/poster_images/1555/original.jpg", kitsuVariants[0].posterUrl)

        // Shikimori parser skips missing placeholder and matches english field
        val shikimoriJson = """
            [
              { "id": 20, "name": "Naruto", "image": { "original": "/system/animes/original/20.jpg" } },
              { "id": 52299, "name": "Ore dake Level Up na Ken", "english": "Solo Leveling", "image": { "original": "/system/animes/original/52299.jpg" } },
              { "id": 59841, "name": "Ore dake Level Up na Ken: ReAwakening", "image": { "original": "/assets/globals/missing_original.jpg" } }
            ]
        """.trimIndent()
        val shikimoriVariants = service.parseShikimoriPosters(shikimoriJson, targetNorm = "naruto")
        assertEquals(1, shikimoriVariants.size)
        assertEquals("https://shikimori.one/system/animes/original/20.jpg", shikimoriVariants[0].posterUrl)

        val soloVariants = service.parseShikimoriPosters(
            responseText = shikimoriJson,
            targetNorms = setOf("sololeveling", "oredakelevelupnaken")
        )
        assertEquals(1, soloVariants.size)
        assertEquals("https://shikimori.one/system/animes/original/52299.jpg", soloVariants[0].posterUrl)

        // JustWatch matches anime indexed under Romaji title via substring/multi-title targetNorms
        val jwAnimeJson = """
            {
              "data": {
                "popularTitles": {
                  "edges": [
                    {
                      "node": {
                        "id": "ts500",
                        "objectType": "SHOW",
                        "main": { "title": "Kimetsu no Yaiba", "originalReleaseYear": 2019, "posterUrl": "/poster/801/{profile}/kimetsu.{format}" },
                        "us": { "posterUrl": "/poster/801/{profile}/kimetsu.{format}" },
                        "jp": { "posterUrl": "/poster/802/{profile}/kimetsu-jp.{format}" },
                        "seasons": [
                          { "content": { "posterUrl": "/poster/803/{profile}/kimetsu-s1.{format}" } }
                        ]
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val jwAnimeVariants = service.parseJustWatchPosterVariants(
            responseText = jwAnimeJson,
            targetNorms = setOf("demonslayerkimetsunoyaiba"),
            expectedYear = 2019,
            preferShow = true,
            preferMovie = false
        )
        assertEquals(3, jwAnimeVariants.size)
    }

    @Test
    fun `unwrapped carousel step never jumps backwards on 2, 3, or 4 card wrap-arounds`() {
        // N = 2: auto-rotate / swipe left keeps stepping +1, explicit swipe right steps -1
        assertEquals(1, com.example.ui.components.computeUnwrappedStep(prevCenter = 0, newCenter = 1, count = 2, stepHint = 1))
        assertEquals(1, com.example.ui.components.computeUnwrappedStep(prevCenter = 1, newCenter = 0, count = 2, stepHint = 1))
        assertEquals(-1, com.example.ui.components.computeUnwrappedStep(prevCenter = 0, newCenter = 1, count = 2, stepHint = -1))
        assertEquals(-1, com.example.ui.components.computeUnwrappedStep(prevCenter = 1, newCenter = 0, count = 2, stepHint = -1))

        // N = 3: wrapping 2 -> 0 moves forward (+1) and 0 -> 2 moves backward (-1)
        assertEquals(1, com.example.ui.components.computeUnwrappedStep(prevCenter = 0, newCenter = 1, count = 3))
        assertEquals(1, com.example.ui.components.computeUnwrappedStep(prevCenter = 1, newCenter = 2, count = 3))
        assertEquals(1, com.example.ui.components.computeUnwrappedStep(prevCenter = 2, newCenter = 0, count = 3))
        assertEquals(-1, com.example.ui.components.computeUnwrappedStep(prevCenter = 0, newCenter = 2, count = 3))
        assertEquals(-1, com.example.ui.components.computeUnwrappedStep(prevCenter = 2, newCenter = 1, count = 3))

        // N = 4: wrapping 3 -> 0 moves +1, wrapping 0 -> 3 moves -1, 2-step dot jump stays minimal
        assertEquals(1, com.example.ui.components.computeUnwrappedStep(prevCenter = 3, newCenter = 0, count = 4))
        assertEquals(-1, com.example.ui.components.computeUnwrappedStep(prevCenter = 0, newCenter = 3, count = 4))
        assertEquals(2, kotlin.math.abs(com.example.ui.components.computeUnwrappedStep(prevCenter = 0, newCenter = 2, count = 4)))

        // N = 5 & degenerate counts
        assertEquals(1, com.example.ui.components.computeUnwrappedStep(prevCenter = 4, newCenter = 0, count = 5))
        assertEquals(-1, com.example.ui.components.computeUnwrappedStep(prevCenter = 0, newCenter = 4, count = 5))
        assertEquals(0, com.example.ui.components.computeUnwrappedStep(prevCenter = 0, newCenter = 0, count = 1))

        // N = 2 visible slots never render duplicate copy on opposite side or pop at end
        assertEquals(
            listOf(0, 1),
            com.example.ui.components.computeTwoCardVisibleSlots(
                prevRestSlots = listOf(0, 1),
                targetRestSlots = listOf(0, 1),
                animPos = 0.5f,
                isMoving = true
            )
        )
        assertEquals(
            listOf(0, 1, 2),
            com.example.ui.components.computeTwoCardVisibleSlots(
                prevRestSlots = listOf(0, 1),
                targetRestSlots = listOf(1, 2),
                animPos = 1.4f,
                isMoving = true
            )
        )
        assertEquals(
            listOf(1, 2),
            com.example.ui.components.computeTwoCardVisibleSlots(
                prevRestSlots = listOf(0, 1),
                targetRestSlots = listOf(1, 2),
                animPos = 1.9f,
                isMoving = true
            )
        )
        assertEquals(
            listOf(1, 2),
            com.example.ui.components.computeTwoCardVisibleSlots(
                prevRestSlots = listOf(0, 1),
                targetRestSlots = listOf(1, 2),
                animPos = 2.0f,
                isMoving = false
            )
        )
    }

    @Test
    fun `search query debounce clears stale search when emptied and clears caches safely`() = kotlinx.coroutines.test.runTest {
        val service = com.example.data.PosterSearchService()
        val emptyResult = service.searchPosters("   ", MediaCategory.MOVIE)
        assertTrue(emptyResult.isSuccess)
        assertTrue(emptyResult.getOrThrow().isEmpty())
        service.clearCaches()

        val vm = createViewModel()
        vm.openSearch()
        vm.onSearchQueryChange("Avengers")
        vm.onSearchQueryChange("")
        assertEquals(com.example.model.SearchResultsState.Idle, vm.uiState.value.searchResultsState)
    }

    @Test
    fun `first launch prompts registration, persists profile, and skips prompt on reload`() {
        val vm1 = createViewModel()
        assertTrue(vm1.uiState.value.isRegisterDialogOpen)
        assertFalse(vm1.uiState.value.userProfile.isRegistered)

        // Blank names are ignored
        vm1.completeRegistration("   ", "Sharma")
        assertTrue(vm1.uiState.value.isRegisterDialogOpen)
        assertFalse(vm1.uiState.value.userProfile.isRegistered)

        // Valid first + last name completes registration
        vm1.completeRegistration("Raghav", "Garg")
        val state1 = vm1.uiState.value
        assertFalse(state1.isRegisterDialogOpen)
        assertTrue(state1.userProfile.isRegistered)
        assertEquals("Raghav Garg", state1.userProfile.fullName)
        assertEquals("RG", state1.userProfile.initials)

        // Reloading ViewModel keeps registered profile and does not re-open registration
        viewModelStore.clear()
        viewModelStore = ViewModelStore()
        val vm2 = createViewModel()
        assertFalse(vm2.uiState.value.isRegisterDialogOpen)
        assertTrue(vm2.uiState.value.userProfile.isRegistered)
        assertEquals("Raghav Garg", vm2.uiState.value.userProfile.fullName)

        // Re-opening manually allows editing and closing cleanly
        vm2.openRegisterDialog()
        assertTrue(vm2.uiState.value.isRegisterDialogOpen)
        vm2.dismissRegisterDialog()
        assertFalse(vm2.uiState.value.isRegisterDialogOpen)
    }

    @Test
    fun `square avatar crop produces 1x1 JPEG and survives image pruning`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.PosterRepository(context)

        // Create a non-square 400x200 source JPEG in cache
        val rawFile = java.io.File(context.cacheDir, "rect_avatar.jpg")
        val bmp = android.graphics.Bitmap.createBitmap(400, 200, android.graphics.Bitmap.Config.ARGB_8888)
        java.io.FileOutputStream(rawFile).use { stream ->
            bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, stream)
        }
        bmp.recycle()

        val savedPath = repo.saveSquareAvatarImage(android.net.Uri.fromFile(rawFile))
        assertTrue(savedPath != null && java.io.File(savedPath).exists())

        val decoded = android.graphics.BitmapFactory.decodeFile(savedPath)
        assertEquals(decoded.width, decoded.height)
        assertEquals(200, decoded.width)
        decoded.recycle()

        // Orphan file is pruned while protected avatar file remains
        val orphan = java.io.File(java.io.File(context.filesDir, "posters").apply { mkdirs() }, "orphan_temp.jpg")
            .apply { writeBytes(byteArrayOf(1, 2, 3)) }
        repo.pruneUnusedImages(
            categories = emptyMap(),
            extraProtectedPaths = setOf(savedPath!!)
        )
        assertTrue(java.io.File(savedPath).exists())
        assertFalse(orphan.exists())

        // Verify About creator Instagram URL matches user request
        assertEquals(
            "https://www.instagram.com/raghav15rg?evlk=MWpleDNmNW4zZ2w3Zw==",
            com.example.ui.components.CREATOR_INSTAGRAM_URL
        )
    }
}
