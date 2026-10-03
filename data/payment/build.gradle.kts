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

    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")

    // CouponMathTest is a pure JVM test — no Android instrumentation needed.
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.google.truth:truth:1.4.2")
}
