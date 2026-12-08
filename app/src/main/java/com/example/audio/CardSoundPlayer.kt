package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.R
import kotlin.random.Random

/**
 * Low-latency SoundPool manager for tactile card sound effects:
 * - CardScrolling (scrolling / swiping / tapping cards in Favorites or Experience carousels)
 * - ChangingSection (switching Anime / Series / Movie / Animated sections)
 * - SwipeToExperience (completing Swipe to Experience in poster search)
 * - SwipeToFavorite (completing Swipe to Favorite on an Experience card)
 * - Flip (3D card turn)
 * - Shuffle (removing cards or restoring backup decks)
 */
class CardSoundPlayer(context: Context) {

    private val soundPool: SoundPool?
    private val loadedIds = HashSet<Int>()

    private var cardScrollSoundId: Int = 0
    private var sectionChangeSoundId: Int = 0
    private var swipeToExperienceSoundId: Int = 0
    private var swipeToFavoriteSoundId: Int = 0
    private var flipSoundId: Int = 0
    private var shuffleSoundId: Int = 0

    init {
        soundPool = runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            SoundPool.Builder()
                .setMaxStreams(6)
                .setAudioAttributes(attrs)
                .build().apply {
                    setOnLoadCompleteListener { _, sampleId, status ->
                        if (status == 0) {
                            loadedIds.add(sampleId)
                        }
                    }
                    cardScrollSoundId = load(context, R.raw.sfx_card_scrolling, 1)
                    sectionChangeSoundId = load(context, R.raw.sfx_changing_section, 1)
                    swipeToExperienceSoundId = load(context, R.raw.sfx_swipe_to_experience, 1)
                    swipeToFavoriteSoundId = load(context, R.raw.sfx_swipe_to_favorite, 1)
                    flipSoundId = load(context, R.raw.sfx_card_flip, 1)
                    shuffleSoundId = load(context, R.raw.sfx_card_shuffle, 1)
                }
        }.getOrNull()
    }

    fun playCardScroll() {
        playInternal(cardScrollSoundId, volume = 0.76f, pitchJitter = 0.015f)
    }

    fun playSectionChange() {
        playInternal(sectionChangeSoundId, volume = 0.80f, pitchJitter = 0f)
    }

    fun playSwipeToExperience() {
        playInternal(swipeToExperienceSoundId, volume = 0.84f, pitchJitter = 0f)
    }

    fun playSwipeToFavorite() {
        playInternal(swipeToFavoriteSoundId, volume = 0.84f, pitchJitter = 0f)
    }

    fun playFlip() {
        playInternal(flipSoundId, volume = 0.60f, pitchJitter = 0.03f)
    }

    fun playShuffle() {
        playInternal(shuffleSoundId, volume = 0.72f, pitchJitter = 0.02f)
    }

    private fun playInternal(soundId: Int, volume: Float, pitchJitter: Float) {
        if (soundId == 0) return
        val pool = soundPool ?: return
        runCatching {
            val rate = if (pitchJitter > 0f) {
                1f + (Random.nextFloat() * 2f - 1f) * pitchJitter
            } else {
                1f
            }
            // SoundPool silently ignores if still loading or plays immediately once ready
            if (loadedIds.isEmpty() || soundId in loadedIds) {
                pool.play(soundId, volume, volume, 1, 0, rate)
            }
        }
    }

    fun release() {
        runCatching {
            soundPool?.release()
            loadedIds.clear()
        }
    }
}
