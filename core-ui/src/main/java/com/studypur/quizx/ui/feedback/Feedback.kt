package com.studypur.quizx.ui.feedback

import android.content.Context
import android.media.AudioManager
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/**
 * Tactile + audio feedback helpers used by quiz / battle / live
 * screens. Both layers are kept narrow on purpose — we don't ship
 * a SoundPool with custom audio assets in v1; the system tones are
 * recognisable to users and have no licensing or asset-size cost.
 *
 * Haptics go through Compose's [HapticFeedback] CompositionLocal so
 * the platform picks the right implementation (vibrator on phones,
 * watch motor on Wear OS, etc).
 *
 * Sounds go through [AudioManager.playSoundEffect] which respects the
 * user's "Touch sounds" system setting — silenced if they've turned
 * it off, played at the right volume otherwise. No audio focus
 * juggling needed for the short tones we use.
 */
object Feedback {

    /**
     * Light tick when a user makes a primary selection (option tap,
     * answer chosen). Don't overuse — heavy haptics on every tap
     * fatigue the user.
     */
    fun lightTick(haptics: HapticFeedback) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    /**
     * Stronger pulse for confirm-style actions: quiz submit, battle
     * answer commit, payment proceed. Maps to LongPress haptic which
     * is the strongest one Compose exposes on stable APIs.
     */
    fun confirmPulse(haptics: HapticFeedback) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    /**
     * Plays the system "key click" tone. Use sparingly — typically
     * paired with [confirmPulse] on an answer commit. Respects user's
     * "Touch sounds" preference.
     */
    fun playClick(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        am.playSoundEffect(AudioManager.FX_KEY_CLICK)
    }

    /**
     * Plays the system "navigation up" tone — distinct enough from
     * key-click to mean "correct answer" without us shipping a real
     * chime asset. Pair with [confirmPulse] on a correct reveal.
     */
    fun playSuccess(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        am.playSoundEffect(AudioManager.FX_KEYPRESS_RETURN)
    }

    /**
     * Plays the system "navigation down" tone for incorrect answers.
     * Subtler than a real failure chime so we don't punish users on
     * every miss — the visual red-card already does the heavy work.
     */
    fun playFailure(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        am.playSoundEffect(AudioManager.FX_KEYPRESS_INVALID)
    }
}
