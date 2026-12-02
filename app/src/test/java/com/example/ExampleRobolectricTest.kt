package com.example

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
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
    fun `app name matches Poster Box`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Poster Box", appName)
    }

    @Test
    fun `initial state has 5 favorite placeholders and 6 watching cards`() {
        val viewModel = createViewModel()
        val state = viewModel.uiState.value

        assertEquals(5, state.favorites.size)
        assertEquals(0, state.realFavoritesCount)
        assertEquals(6, state.watching.size)
    }

    @Test
    fun `swipe to favorite copies card replaces placeholder and removes from watching`() {
        val viewModel = createViewModel()
        val targetCard = viewModel.uiState.value.watching.first()

        viewModel.favoriteWatchingCard(targetCard.id)

        // Immediately copied into Favorites first placeholder slot and jumped to center
        val afterCopy = viewModel.uiState.value
        assertEquals(1, afterCopy.realFavoritesCount)
        assertEquals(5, afterCopy.favorites.size)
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
    fun `remove watching card also removes linked favorite and refills placeholders`() {
        val viewModel = createViewModel()
        val card = viewModel.uiState.value.watching.first()

        viewModel.favoriteWatchingCard(card.id)
        viewModel.removeCenterWatchingCard()

        val state = viewModel.uiState.value
        assertEquals(5, state.watching.size)
        assertEquals(0, state.realFavoritesCount)
        assertEquals(5, state.favorites.size)
        assertTrue(state.favorites.all { it.isPlaceholder })
        assertEquals("Card hata diya", state.activeToast?.message)
    }

    @Test
    fun `settings persist across viewmodel reloads`() {
        val vm1 = createViewModel()
        vm1.setAutoRotate(false)
        vm1.setRotationSpeed(RotationSpeed.FAST)
        vm1.setWatchingCardSize(WatchingCardSize.LARGE)
        vm1.setSideCardsBlur(false)
        vm1.setGlowRotation(false)

        viewModelStore.clear()
        viewModelStore = ViewModelStore()
        val vm2 = createViewModel()
        val settings = vm2.uiState.value.settings
        assertFalse(settings.favoritesAutoRotate)
        assertEquals(RotationSpeed.FAST, settings.rotationSpeed)
        assertEquals(WatchingCardSize.LARGE, settings.watchingCardSize)
        assertFalse(settings.sideCardsBlur)
        assertFalse(settings.glowRotation)
    }
}
