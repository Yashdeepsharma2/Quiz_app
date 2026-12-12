package com.studypur.quizx.api.auth

import android.app.Activity
import com.studypur.quizx.auth.otp.SendOtp
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * Coroutine-friendly wrapper around the callback-based phone-OTP flow in
 * [SendOtp]. Use this from ViewModels that prefer suspend + Result.
 *
 * Intentionally narrow surface — the auto-retrieved credential path
 * (Google Play Services SMS auto-verify) still goes through SendOtp's
 * callback shape because suspending across an async credential delivery
 * with a Continuation is awkward and racy. Use [SendOtp] directly when
 * you need that path.
 */
object LoginApi {

    /**
     * Starts SMS verification and suspends until either [SendOtp] reports
     * `onCodeSent` (success → returns the verificationId) or
     * `onVerificationFailed` (failure → throws). Auto-retrieved credentials
     * cause the suspending call to throw `AutoRetrieveException` so callers
     * can fall back to the existing callback API for auto sign-in.
     */
    suspend fun sendOtp(activity: Activity, phoneNumber: String): Result<String> = runCatching {
        suspendCoroutine<String> { cont ->
            val completed = java.util.concurrent.atomic.AtomicBoolean()
            SendOtp.execute(
                activity = activity,
                phoneNumber = phoneNumber,
                onCodeSent = { verificationId -> if (completed.compareAndSet(false, true)) cont.resume(verificationId) },
                onVerificationCompleted = { _ ->
                    if (completed.compareAndSet(false, true)) cont.resumeWithException(AutoRetrieveException())
                },
                onVerificationFailed = { e -> if (completed.compareAndSet(false, true)) cont.resumeWithException(e) }
            )
        }
    }

    class AutoRetrieveException :
        RuntimeException("Credential auto-retrieved; use SendOtp callback path instead.")
}
