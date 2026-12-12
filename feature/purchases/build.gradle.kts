// :feature:purchases — student-side enrolled-batch list and the
// enrollment helper used by free-batch sign-ups.
//
// EnrollBatch subscribes the user to the batch's FCM topic via
// NotificationHandler (now in :core-firebase). The actual enrolment
// write happens server-side via enrollFreeBatch CF; this client just
// invokes it and updates local UI state.

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.purchases"
}

dependencies {
    implementation(platform(libs.firebase.bom))
    implementation(libs.coroutines.play)
    implementation("com.google.firebase:firebase-functions")
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))
    implementation(project(":data:batch"))     // Content metadata for MyDownloads
    implementation(project(":data:test"))      // EnrollmentRepository
    implementation(project(":data:payment"))   // PaymentRepository, Payment, RefundRequest
    implementation(project(":data:user"))      // UserRepository for subscribe-time email/phone prefill
    implementation(project(":feature:content")) // SecureDownloadManager listings
    implementation(project(":feature:payments")) // RazorpayManager + PaymentState for subscription Checkout handover
}
