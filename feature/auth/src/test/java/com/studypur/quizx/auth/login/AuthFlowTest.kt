package com.studypur.quizx.auth.login

import com.studypur.quizx.auth.session.UserRole
import com.studypur.quizx.auth.session.SessionResponse
import kotlinx.coroutines.*
import org.junit.Test

class AuthFlowTest {
    @Test fun formValidation() {
        check(AuthInput.email("example@example.invalid"))
        listOf("", "a@", "a@b", "a @b.com", "a@@b.com").forEach { check(!AuthInput.email(it)) }
        check(AuthInput.phone("+91", "1234567890"))
        check(!AuthInput.phone("+91", "12345"))
        check(!AuthInput.phone("+91", "12345678901234"))
        check(AuthInput.otp("012345"))
        listOf("", "12345", "1234567", "12a456").forEach { check(!AuthInput.otp(it)) }
    }

    @Test fun strictStatusParsing() {
        for (status in listOf(null, "BLOCKED", "PENDING", "active", false, 1)) {
            check(runCatching { SessionResponse.verifiedRole(mapOf("role" to "OWNER", "status" to status)) }.isFailure)
        }
        for (invalid in listOf(null, emptyMap<String, String>(), mapOf("role" to "OWNER"),
            mapOf("status" to "ACTIVE"), mapOf("status" to "ACTIVE", "role" to "UNKNOWN"))) {
            check(runCatching { SessionResponse.verifiedRole(invalid) }.isFailure)
        }
        check(SessionResponse.verifiedRole(mapOf("status" to "ACTIVE", "role" to "OWNER")) == UserRole.OWNER)
    }

    @Test fun signupWaitsForBootstrapAndRetryDoesNotRepeatProvider() = runBlocking {
        val flow = AuthFlow()
        var calls = 0
        flow.reset(Access.SIGNED_OUT)
        check(flow.authenticate({ calls++ }, { error("unexpected") }))
        check(flow.state.value.access == Access.CHECKING)
        flow.verify({ error("offline") }, { Access.UNAVAILABLE })
        check(flow.state.value.access == Access.UNAVAILABLE && !flow.begin())
        flow.verify({ UserRole.STUDENT }, { Access.UNAVAILABLE })
        check(flow.state.value == AuthState(Access.ACTIVE, role = UserRole.STUDENT))
        check(calls == 1)
    }

    @Test fun restoredRoleIsNeverTrustedUntilServerAnswers() = runBlocking {
        val flow = AuthFlow()
        val server = CompletableDeferred<UserRole>()
        val checkJob = launch(start = CoroutineStart.UNDISPATCHED) {
            flow.verify({ server.await() }, { Access.UNAVAILABLE })
        }
        check(flow.state.value == AuthState(Access.CHECKING))
        server.complete(UserRole.OWNER)
        checkJob.join()
        check(flow.state.value.role == UserRole.OWNER)
        for (reason in listOf(Access.BLOCKED, Access.EXPIRED, Access.UNAVAILABLE)) {
            flow.verify({ error("invalid session") }, { reason })
            check(flow.state.value == AuthState(reason))
        }
    }

    @Test fun providerFailureAndCancellationAreRetryable() = runBlocking {
        val flow = AuthFlow()
        flow.reset(Access.SIGNED_OUT)
        check(!flow.authenticate({ error("provider rejected") }, {}))
        check(flow.state.value == AuthState(Access.SIGNED_OUT))
        try {
            flow.authenticate({ throw CancellationException() }, {})
            error("cancellation swallowed")
        } catch (_: CancellationException) {
            check(flow.state.value == AuthState(Access.SIGNED_OUT))
        }
    }

    @Test fun duplicateSubmissionAndLateResultAfterLogoutAreIgnored() = runBlocking {
        val flow = AuthFlow()
        flow.reset(Access.SIGNED_OUT)
        val provider = CompletableDeferred<Unit>()
        val first = async(start = CoroutineStart.UNDISPATCHED) { flow.authenticate({ provider.await() }, {}) }
        check(!flow.authenticate({ error("duplicate") }, { error("duplicate") }))
        provider.complete(Unit)
        check(first.await())
        val response = CompletableDeferred<UserRole>()
        val checkJob = launch(start = CoroutineStart.UNDISPATCHED) { flow.verify({ response.await() }, { Access.UNAVAILABLE }) }
        flow.reset(Access.SIGNED_OUT)
        response.complete(UserRole.CREATOR)
        checkJob.join()
        check(flow.state.value == AuthState(Access.SIGNED_OUT))
    }
}
