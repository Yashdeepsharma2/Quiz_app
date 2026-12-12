package com.studypur.quizx.app

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.BuildConfig

/** Staging only: fail closed before Firebase can initialize from a real client config. */
internal fun configureFirebase(context: Context) {
    val options = checkNotNull(FirebaseOptions.fromResource(context))
    check(options.projectId == "demo-quizx") { "Staging requires demo-quizx client resources" }
    FirebaseApp.initializeApp(context, options)
    val host = BuildConfig.EMULATOR_HOST
    FirebaseAuth.getInstance().useEmulator(host, 9099)
    FirebaseFirestore.getInstance().useEmulator(host, 8080)
    FirebaseFunctions.getInstance().useEmulator(host, 5001)
}
