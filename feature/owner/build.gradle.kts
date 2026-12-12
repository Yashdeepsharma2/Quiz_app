// :feature:owner — platform-owner administration surface.
//
// Holds: OwnerDashboard, GetAdminAnalytics, ModerateContent +
// ManageCoupons + ManageUsers (with ChangeRole + UserDetails),
// Reports, Payouts + Transactions screens.
//
// Most owner actions go through Cloud Functions for authorization
// (updateUserRole, processPayoutApproval, processRefund). The data
// layer this surface reads is shared with creator/student paths.

plugins {
    id("quizx.android.feature")
}

android {
    namespace = "com.studypur.quizx.feature.owner"
}

dependencies {
    implementation(project(":data:test"))
    implementation(project(":feature:creator"))
    implementation(project(":common"))
    implementation(project(":core-ui"))
    implementation(project(":core-firebase"))

    // Data layer touched by owner screens.
    implementation(project(":data:user"))
    implementation(project(":data:batch"))
    implementation(project(":data:payment"))
    implementation(project(":data:gamification"))   // OperationsReportRepository
    implementation(project(":data:engagement"))     // HomepageBannerRepository

    implementation(platform(libs.firebase.bom))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")
    implementation("com.google.firebase:firebase-storage") // banner image upload
    implementation(libs.coroutines.play)
}
