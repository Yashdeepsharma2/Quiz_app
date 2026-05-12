package com.studypur.quizx.config

import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.studypur.quizx.common.Logger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/**
 * Typed facade over [FirebaseRemoteConfig].
 *
 * Why this exists: feature code shouldn't touch the SDK directly because
 *   1. raw Remote Config returns nullable Strings — every caller would
 *      duplicate the same fallback ladder
 *   2. Remote Config keys are stringly-typed; centralising them here
 *      means a typo in a key name lights up at compile time
 *   3. fetch + activate is async and easy to call wrong; this wrapper
 *      hides the activation step behind a single suspend [refresh].
 *
 * Default values seed via [DEFAULTS] at first call to [initialize] so the
 * app behaves sensibly before any Remote Config round-trip completes.
 */
@Singleton
class RemoteConfigRepository @Inject constructor(
    private val rc: FirebaseRemoteConfig
) {
    /**
     * Seeds defaults and kicks off a background fetch+activate. Idempotent:
     * safe to call from MainActivity.onCreate every launch. The first
     * activate after install hits cold-cache, subsequent ones are quick.
     */
    suspend fun initialize() {
        runCatching { rc.setDefaultsAsync(DEFAULTS).await() }
            .onFailure { Logger.w("RemoteConfig", "setDefaultsAsync failed", it) }
        refresh()
    }

    /**
     * Force-refreshes from the server. The fetch interval set on the
     * SDK is honoured by the underlying client, so calling this often
     * is cheap — most calls return cached values without a network hit.
     */
    suspend fun refresh() {
        runCatching { rc.fetchAndActivate().await() }
            .onFailure { Logger.w("RemoteConfig", "fetchAndActivate failed", it) }
    }

    fun minSupportedVersionCode(): Int =
        rc.getLong(KEY_MIN_SUPPORTED_VERSION_CODE).toInt()

    fun forceUpdateMessage(): String =
        rc.getString(KEY_FORCE_UPDATE_MESSAGE).ifBlank {
            "A new version of QuizX is available. Please update to continue."
        }

    fun playStoreUrl(): String =
        rc.getString(KEY_PLAY_STORE_URL).ifBlank {
            "https://play.google.com/store/apps/details?id=com.studypur.quizx"
        }

    fun isFeatureEnabled(flagKey: String, default: Boolean = false): Boolean {
        // Remote Config returns false for any key that isn't a typed
        // boolean OR for missing keys. We read as string-then-coerce so
        // an unset key falls back to the caller's default rather than
        // a hard `false`.
        val raw = rc.getString(flagKey)
        return when {
            raw.isBlank() -> default
            raw.equals("true", ignoreCase = true) -> true
            raw.equals("false", ignoreCase = true) -> false
            else -> default
        }
    }

    companion object {
        const val KEY_MIN_SUPPORTED_VERSION_CODE = "min_supported_version_code"
        const val KEY_FORCE_UPDATE_MESSAGE = "force_update_message"
        const val KEY_PLAY_STORE_URL = "play_store_url"

        /**
         * Defaults applied on first launch before any network round-trip.
         * Setting `min_supported_version_code` to 0 means the client never
         * thinks it's out-of-date until the server says otherwise — the
         * safe default if the SDK fails to fetch entirely. Keeping these
         * permissive avoids a "users can't open the app because Remote
         * Config never reached them" failure mode.
         */
        val DEFAULTS: Map<String, Any> = mapOf(
            KEY_MIN_SUPPORTED_VERSION_CODE to 0L,
            KEY_FORCE_UPDATE_MESSAGE to "",
            KEY_PLAY_STORE_URL to ""
        )
    }
}
