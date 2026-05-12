package com.studypur.quizx.api.auth

import com.studypur.quizx.auth.otp.VerifyOtp
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * Coroutine-friendly wrapper around [VerifyOtp]. ViewModels can `await` the
 * verified userId rather than juggle two callbacks.
 *
 * The Firestore-side user-doc creation/backfill happens inside
 * [VerifyOtp.execute], so callers don't have to do anything else after this
 * returns successfully.
 */
object VerifyOtpApi {

    suspend fun verify(
        code: String,
        verificationId: String,
        phoneNumber: String
    ): Result<String> = runCatching {
        suspendCoroutine<String> { cont ->
            VerifyOtp.execute(
                code = code,
                verificationId = verificationId,
                phoneNumber = phoneNumber,
                onSuccess = { userId -> cont.resume(userId) },
                onError = { e -> cont.resumeWithException(e) }
            )
        }
    }
}
