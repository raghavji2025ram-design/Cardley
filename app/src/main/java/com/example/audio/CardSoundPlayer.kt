package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.R
import kotlin.random.Random

/**
 * Low-latency SoundPool manager for tactile card sound effects:
 * - Move (sliding a card into center focus / dot tap)
 * - Swipe (flicking a carousel card or completing Swipe-to-Favorite / Swipe-to-Watching)
 * - Flip (3D card turn)
 * - Shuffle (switching Anime/Series/Movie decks or deck updates)
 */
class CardSoundPlayer(context: Context) {

    private val soundPool: SoundPool?
    private val loadedIds = HashSet<Int>()

    private var moveSoundId: Int = 0
    private var swipeSoundId: Int = 0
    private var flipSoundId: Int = 0
    private var shuffleSoundId: Int = 0

    init {
        soundPool = runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(attrs)
                .build().apply {
                    setOnLoadCompleteListener { _, sampleId, status ->
                        if (status == 0) {
                            loadedIds.add(sampleId)
                        }
                    }
                    moveSoundId = load(context, R.raw.sfx_card_move, 1)
                    swipeSoundId = load(context, R.raw.sfx_card_swipe, 1)
                    flipSoundId = load(context, R.raw.sfx_card_flip, 1)
                    shuffleSoundId = load(context, R.raw.sfx_card_shuffle, 1)
                }
        }.getOrNull()
    }

    fun playMove() {
        playInternal(moveSoundId, volume = 0.56f, pitchJitter = 0.04f)
    }

    fun playSwipe() {
        playInternal(swipeSoundId, volume = 0.66f, pitchJitter = 0.04f)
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
            val rate = 1f + (Random.nextFloat() * 2f - 1f) * pitchJitter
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
