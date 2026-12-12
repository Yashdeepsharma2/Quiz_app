package com.studypur.quizx.auth.login

import com.studypur.quizx.auth.session.UserRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** No credentials, contact details or verification codes in observable/saved state. */
enum class Access { CHECKING, SIGNED_OUT, ACTIVE, BLOCKED, UNAVAILABLE, EXPIRED }
data class AuthState(val access: Access, val busy: Boolean = false, val role: UserRole? = null)

object AuthInput {
    fun email(text: String) = text.length <= 254 && Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+").matches(text)
    fun phone(prefix: String, digits: String) = digits.length in 6..15 &&
        Regex("\\+[1-9][0-9]{5,14}").matches(prefix + digits)
    fun otp(text: String) = Regex("[0-9]{6}").matches(text)
}

/** Main-thread state machine. Restoration and first login share exactly one gate. */
class AuthFlow {
    private val mutable = MutableStateFlow(AuthState(Access.CHECKING))
    val state = mutable.asStateFlow()
    private var revision = 0

    fun reset(access: Access) {
        require(access != Access.ACTIVE)
        revision++
        mutable.value = AuthState(access)
    }

    fun begin(): Boolean {
        if (mutable.value != AuthState(Access.SIGNED_OUT)) return false
        mutable.value = AuthState(Access.SIGNED_OUT, busy = true)
        return true
    }

    /** The Firebase operation never opens protected navigation on its own. */
    suspend fun authenticate(provider: suspend () -> Unit, onFailure: (Exception) -> Unit): Boolean {
        if (!begin()) return false
        val attempt = revision
        try {
            provider()
            if (attempt != revision) return false
            reset(Access.CHECKING)
            return true
        } catch (e: CancellationException) {
            if (attempt == revision) reset(Access.SIGNED_OUT)
            throw e
        } catch (e: Exception) {
            if (attempt == revision) {
                reset(Access.SIGNED_OUT)
                onFailure(e)
            }
            return false
        }
    }

    suspend fun verify(check: suspend () -> UserRole, failure: (Exception) -> Access) {
        reset(Access.CHECKING)
        val attempt = revision
        try {
            val role = check()
            if (revision == attempt) mutable.value = AuthState(Access.ACTIVE, role = role)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (revision == attempt) reset(failure(e))
        }
    }
}
