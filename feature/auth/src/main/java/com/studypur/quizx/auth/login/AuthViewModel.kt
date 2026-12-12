package com.studypur.quizx.auth.login

import android.app.Activity
import android.app.Application
import android.net.Uri
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.*
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.functions.FirebaseFunctionsException
import com.studypur.quizx.auth.email.SendEmailLink
import com.studypur.quizx.auth.otp.SendOtp
import com.studypur.quizx.auth.session.CreatorStatus
import com.studypur.quizx.auth.session.Logout
import com.studypur.quizx.auth.session.SessionManager
import com.studypur.quizx.common.SecurePrefs
import com.studypur.quizx.config.AuthRedirects
import com.studypur.quizx.core.ui.R
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.tasks.await

class AuthViewModel(private val app: Application) : AndroidViewModel(app) {
    private val auth = FirebaseAuth.getInstance()
    private val gate = AuthFlow()
    val state = gate.state
    private val applicationStatus = MutableStateFlow<CreatorStatus?>(null)
    val creatorStatus = applicationStatus.asStateFlow()
    private val notices = Channel<Int>(Channel.BUFFERED)
    val messages = notices.receiveAsFlow()
    private var verification: Job? = null
    private var watch: ListenerRegistration? = null
    private var expiry: Job? = null
    private var phoneAttempt = 0
    private var smsTimeout: Job? = null
    private var verificationId: String? = null
    private var rememberPhone = true
    private val number = MutableStateFlow<String?>(null)
    val phone = number.asStateFlow()
    private val resendTick = MutableStateFlow(0)
    val sent = resendTick.asStateFlow()
    private var signingIn = false
    private var signingOut = false
    private var pendingLink: String? = null
    private var processingLink = false

    private val tokenListener = FirebaseAuth.IdTokenListener { firebase ->
        if (!signingIn && !signingOut && !processingLink) {
            val user = firebase.currentUser
            if (user == null) {
                if (state.value.access !in setOf(Access.SIGNED_OUT, Access.BLOCKED, Access.EXPIRED)) {
                    if (state.value.access == Access.ACTIVE) {
                        viewModelScope.launch {
                            runCatching {
                                androidx.credentials.CredentialManager.create(app)
                                    .clearCredentialState(androidx.credentials.ClearCredentialStateRequest())
                            }
                        }
                    }
                    closeGate(Access.SIGNED_OUT)
                }
                consumeLink()
            } else if (verification?.isActive != true) verify()
        }
    }

    init { auth.addIdTokenListener(tokenListener) }

    private fun closeGate(access: Access) {
        verification?.cancel()
        watch?.remove()
        expiry?.cancel()
        SessionManager.invalidate()
        if (access != Access.CHECKING) applicationStatus.value = null
        gate.reset(access)
    }

    private fun accountFailure(error: Exception): Access {
        val reason = ((error as? FirebaseFunctionsException)?.details as? Map<*, *>)?.get("reason")
        return when {
            reason == "BLOCKED" || (error as? FirebaseAuthException)?.errorCode == "ERROR_USER_DISABLED" -> Access.BLOCKED
            reason == "EXPIRED" || error is SessionManager.Expired || error is FirebaseAuthInvalidUserException ||
                (error as? FirebaseFunctionsException)?.code == FirebaseFunctionsException.Code.UNAUTHENTICATED -> Access.EXPIRED
            else -> Access.UNAVAILABLE
        }
    }

    fun connectionLost() {
        if (state.value.access == Access.ACTIVE) closeGate(Access.UNAVAILABLE)
    }

    fun verify() {
        if (verification?.isActive == true || signingOut) return
        val user = auth.currentUser ?: return closeGate(Access.SIGNED_OUT)
        watch?.remove()
        expiry?.cancel()
        SessionManager.invalidate()
        verification = viewModelScope.launch {
            gate.verify({
                user.getIdToken(false).await()
                SessionManager.verify(app, user.uid)
            }, ::accountFailure)
            if (state.value.access != Access.ACTIVE) return@launch
            val prefs = SecurePrefs.get(app)
            val id = prefs.getString("session_id", null)
            val until = prefs.getLong("session_expires_at", 0L)
            if (until != Long.MAX_VALUE) expiry = viewModelScope.launch {
                delay((until - System.currentTimeMillis()).coerceAtLeast(1))
                closeGate(Access.EXPIRED)
            }
            var serverSeen = false
            watch = FirebaseFirestore.getInstance().collection("users").document(user.uid)
                .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { doc, error ->
                    if (auth.currentUser?.uid != user.uid || state.value.access != Access.ACTIVE || signingOut) return@addSnapshotListener
                    if (error != null || doc == null) {
                        // A block also revokes self-read. Ask the server for the safe reason.
                        closeGate(Access.UNAVAILABLE)
                        if (error?.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                            verification = viewModelScope.launch {
                                try {
                                    // Only classify the error. Never reopen the gate from a failed watch.
                                    SessionManager.checkMembership(id ?: throw SessionManager.Expired())
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    gate.reset(accountFailure(e))
                                }
                            }
                        }
                    } else if (doc.metadata.isFromCache) {
                        if (serverSeen) connectionLost()
                    } else if (!doc.metadata.hasPendingWrites()) {
                        serverSeen = true
                        val status = CreatorStatus.entries.firstOrNull { it.name == doc.get("creatorRequestStatus") }
                        if (applicationStatus.value != status) {
                            applicationStatus.value = status
                            if (status == CreatorStatus.APPROVED) notices.trySend(R.string.application_approved)
                            if (status == CreatorStatus.REJECTED) notices.trySend(R.string.application_rejected)
                        }
                        when {
                            doc.get("isBlocked") == true || doc.get("accountStatus") == "BLOCKED" -> closeGate(Access.BLOCKED)
                            doc.get("isBlocked") != false || (doc.contains("accountStatus") && doc.get("accountStatus") != "ACTIVE") -> closeGate(Access.UNAVAILABLE)
                            (doc.get("activeSessions") as? List<*>)?.contains(id) != true -> closeGate(Access.EXPIRED)
                            doc.get("role") != state.value.role?.name -> verify()
                        }
                    }
                }
            consumeLink()
        }
    }

    fun logout() {
        if (signingOut) return
        signingOut = true
        pendingLink = null
        clearPhone()
        closeGate(Access.CHECKING)
        viewModelScope.launch {
            Logout.execute(app)
            signingOut = false
            gate.reset(Access.SIGNED_OUT)
        }
    }

    private fun failure(error: Exception, password: Boolean = false) {
        val code = (error as? FirebaseAuthException)?.errorCode
        gate.reset(Access.SIGNED_OUT)
        notices.trySend(when {
            error is FirebaseNetworkException -> R.string.auth_offline_safe
            error is FirebaseTooManyRequestsException -> R.string.auth_throttled
            error is GetCredentialCancellationException -> R.string.auth_cancelled
            password -> R.string.auth_failed_safe
            code == "ERROR_USER_DISABLED" -> R.string.auth_blocked
            error is FirebaseAuthUserCollisionException -> R.string.auth_other_provider
            else -> R.string.auth_failed_safe
        })
    }

    private fun login(remember: Boolean, password: Boolean = false, operation: suspend () -> AuthResult) {
        if (signingIn || state.value != AuthState(Access.SIGNED_OUT)) return
        signingIn = true
        viewModelScope.launch {
            try {
                gate.authenticate({
                    SessionManager.prepare(app, remember)
                    checkNotNull(operation().user)
                    clearPhone()
                    SendEmailLink.clearPendingEmail(app)
                }, { error -> if (auth.currentUser == null) failure(error, password) })
            } finally {
                signingIn = false
            }
            if (auth.currentUser != null) verify()
        }
    }

    fun google(activity: Activity, remember: Boolean) = login(remember) {
        auth.signInWithCredential(GoogleAuth.credential(activity)).await()
    }

    fun password(email: String, password: String, remember: Boolean) {
        if (!AuthInput.email(email) || password.isBlank()) { notices.trySend(R.string.auth_failed_safe); return }
        login(remember, password = true) { auth.signInWithEmailAndPassword(email, password).await() }
    }

    fun mail(email: String, remember: Boolean, reset: Boolean = false, onSent: () -> Unit = {}) {
        if (!AuthInput.email(email)) { notices.trySend(R.string.recovery_invalid_email); return }
        if (!gate.begin()) return
        viewModelScope.launch {
            val notice = try {
                if (reset) auth.sendPasswordResetEmail(email).await()
                else SendEmailLink.send(app, email, remember)
                R.string.auth_mail_safe
            } catch (e: CancellationException) {
                gate.reset(Access.SIGNED_OUT)
                throw e
            } catch (e: Exception) {
                if (e is FirebaseNetworkException) R.string.auth_offline_safe else R.string.auth_mail_safe
            }
            notices.trySend(notice)
            gate.reset(Access.SIGNED_OUT)
            if (notice == R.string.auth_mail_safe) onSent()
            consumeLink()
        }
    }

    fun acceptLink(url: String) {
        if (AuthRedirects.isAllowed(url) && !processingLink) { pendingLink = url; consumeLink() }
    }

    private fun consumeLink() {
        val link = pendingLink ?: return
        if (state.value.busy || state.value.access !in setOf(Access.ACTIVE, Access.SIGNED_OUT)) return
        pendingLink = null
        val outer = Uri.parse(link)
        val uri = outer.getQueryParameter("link")?.let { Uri.parse(it) } ?: outer
        if (uri !== outer && (!uri.isHierarchical || uri.scheme != "https" || uri.userInfo != null ||
                uri.host !in setOf(AuthRedirects.HOST, "${com.google.firebase.FirebaseApp.getInstance().options.projectId}.firebaseapp.com") ||
                uri.port !in setOf(-1, 443) || uri.path != "/__/auth/action")) {
            notices.trySend(R.string.auth_link_failed)
            return
        }
        val code = uri.getQueryParameter("oobCode")
        if (uri.getQueryParameter("mode") == "verifyAndChangeEmail" && !code.isNullOrBlank() && auth.currentUser != null) {
            processingLink = true
            closeGate(Access.CHECKING)
            viewModelScope.launch {
                try {
                    val action = auth.checkActionCode(code).await()
                    check(action.operation == ActionCodeResult.VERIFY_BEFORE_CHANGE_EMAIL)
                    auth.applyActionCode(code).await()
                    auth.currentUser?.reload()?.await()
                    auth.currentUser?.getIdToken(true)?.await()
                    com.google.firebase.functions.FirebaseFunctions.getInstance()
                        .getHttpsCallable("syncVerifiedEmail").call().await()
                    notices.trySend(R.string.auth_linked)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    notices.trySend(R.string.auth_link_failed)
                } finally {
                    processingLink = false
                }
                verify()
            }
            return
        }
        val email = SendEmailLink.getPendingEmail(app)
        if (email == null || auth.currentUser != null || !auth.isSignInWithEmailLink(link)) {
            notices.trySend(R.string.auth_link_failed); return
        }
        login(SendEmailLink.getPendingRememberMe(app)) { auth.signInWithEmailLink(email, link).await() }
    }

    fun clearPhone() {
        phoneAttempt++
        smsTimeout?.cancel()
        number.value = null
        verificationId = null
    }

    fun sendOtp(activity: Activity, prefix: String, digits: String, remember: Boolean) {
        if (!AuthInput.phone(prefix, digits)) { notices.trySend(R.string.auth_bad_phone); return }
        requestSms(activity, prefix + digits, remember, false)
    }

    fun resend(activity: Activity) { number.value?.let { requestSms(activity, it, rememberPhone, true) } }

    private fun requestSms(activity: Activity, target: String, remember: Boolean, resend: Boolean) {
        if (!gate.begin()) return
        val attempt = ++phoneAttempt
        rememberPhone = remember
        fun failed(e: Exception) {
            if (attempt != phoneAttempt || signingIn) return
            phoneAttempt++
            smsTimeout?.cancel()
            failure(e)
        }
        smsTimeout = viewModelScope.launch { delay(65_000); failed(IllegalStateException()) }
        try {
            SendOtp.execute(activity, target, onCodeSent = { id ->
                if (attempt == phoneAttempt && !signingIn) {
                    smsTimeout?.cancel()
                    verificationId = id
                    number.value = target
                    resendTick.value++
                    gate.reset(Access.SIGNED_OUT)
                }
            }, onVerificationCompleted = { credential ->
                if (attempt == phoneAttempt && !signingIn) {
                    phoneAttempt++
                    smsTimeout?.cancel()
                    gate.reset(Access.SIGNED_OUT)
                    login(remember) { auth.signInWithCredential(credential).await() }
                }
            }, onVerificationFailed = ::failed, forceResend = resend)
        } catch (e: Exception) { failed(e) }
    }

    fun otp(code: String) {
        val id = verificationId ?: return
        if (!AuthInput.otp(code) || state.value.busy) return
        phoneAttempt++
        login(rememberPhone) { auth.signInWithCredential(PhoneAuthProvider.getCredential(id, code)).await() }
    }

    override fun onCleared() {
        phoneAttempt++
        auth.removeIdTokenListener(tokenListener)
        watch?.remove()
    }
}
