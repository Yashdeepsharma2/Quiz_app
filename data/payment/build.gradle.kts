// :data:payment — billing / earnings domain.
//
// Owns: coupons, earningsLedger, payoutRequests, creatorPayoutDetails
// collections plus model classes (Coupon, EarningsLedger,
// PayoutRequest, CreatorPayoutDetails). Repositories: Coupon and
// Earnings.

plugins {
    id("quizx.android.library")
    id("quizx.android.hilt")
}

android {
    namespace = "com.studypur.quizx.data.payment"
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-firebase"))

    implementation(platform(libs.firebase.bom))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")

    implementation(libs.coroutines.play)

    // CouponMathTest is a pure JVM test — no Android instrumentation needed.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
