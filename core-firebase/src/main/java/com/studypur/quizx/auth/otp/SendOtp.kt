package com.studypur.quizx.auth.otp

import android.app.Activity
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object SendOtp {
    private val resendTokens = ConcurrentHashMap<String, PhoneAuthProvider.ForceResendingToken>()

    fun execute(
        activity: Activity,
        phoneNumber: String,
        onCodeSent: (verificationId: String) -> Unit,
        onVerificationCompleted: (credential: PhoneAuthCredential) -> Unit,
        onVerificationFailed: (Exception) -> Unit,
        forceResend: Boolean = false
    ) {
        val completed = onVerificationCompleted
        val failed = onVerificationFailed
        val auth = FirebaseAuth.getInstance()

        val builder = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(phoneNumber)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                    completed(credential)
                }

                override fun onVerificationFailed(e: FirebaseException) {
                    failed(e)
                }

                override fun onCodeSent(
                    verificationId: String,
                    token: PhoneAuthProvider.ForceResendingToken
                ) {
                    resendTokens[phoneNumber] = token
                    onCodeSent(verificationId)
                }
            })

        if (forceResend) {
            resendTokens[phoneNumber]?.let { builder.setForceResendingToken(it) }
        }

        val options = builder.build()

        PhoneAuthProvider.verifyPhoneNumber(options)
    }
}
