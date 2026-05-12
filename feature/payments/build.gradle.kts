// :feature:payments — Razorpay checkout flow.
//
// PaymentScreen drives the Razorpay SDK directly via RazorpayManager.
// The Razorpay key id is read from local.properties (same source as
// :app's BuildConfig field) and exposed through this module's own
// BuildConfig so the manager can stay self-contained.
//
// Server-side coupon resolution is the source of truth for billing;
// ApplyCoupon (in payment/coupon/) is a preview-only helper kept so
// the user sees the discounted price before tapping Pay. The server
// (`createRazorpayOrder` CF) refuses if its math disagrees.

import java.io.FileInputStream
import java.util.Properties

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.payments"

    defaultConfig {
        val properties = Properties()
        val localPropertiesFile = rootProject.file("local.properties")
        if (localPropertiesFile.exists()) {
            properties.load(FileInputStream(localPropertiesFile))
        }
        val razorpayKey = properties.getProperty("RAZORPAY_KEY_ID", "")
        buildConfigField("String", "RAZORPAY_KEY_ID", "\"$razorpayKey\"")
    }

    buildFeatures {
        // Needed for the BuildConfig.RAZORPAY_KEY_ID generated above.
        buildConfig = true
    }
}

dependencies {
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))
    implementation(project(":data:user"))
    implementation(project(":data:payment"))
    implementation(project(":data:gamification"))

    // Razorpay Checkout SDK.
    implementation("com.razorpay:checkout:1.6.38")

    // Both CreateOrderApi and VerifyPaymentApi are CF callables.
    implementation(platform("com.google.firebase:firebase-bom:34.7.0"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")

    // PaymentHandlerTest — pure interpretation of the verifyPayment CF
    // response shape. No Firebase / Razorpay mocking needed.
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.google.truth:truth:1.4.2")
}
