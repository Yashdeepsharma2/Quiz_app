# =====================================================================
# QuizX ProGuard / R8 rules
# Release builds run with isMinifyEnabled = true + isShrinkResources = true.
# These rules keep the symbols that runtime reflection (Firestore, Gson,
# Razorpay, Agora, Hilt-generated, Media3) needs.
# =====================================================================

# ---- App data models ----
# Firestore deserialises documents by reading no-arg constructors and
# matching property names to field names. R8 will rename them and the
# Toolchain does not know to keep them. Keep every data class in the
# packages that hold Firestore / API / Cloud-Functions models.
-keep class com.studypur.quizx.api.** { *; }
-keep class com.studypur.quizx.creator.batch.** { *; }
-keep class com.studypur.quizx.creator.content.Content { *; }
-keep class com.studypur.quizx.creator.content.ContentType { *; }
-keep class com.studypur.quizx.creator.questions.Question { *; }
-keep class com.studypur.quizx.creator.questions.QuestionPrivate { *; }
-keep class com.studypur.quizx.creator.questions.ReportedQuestion { *; }
-keep class com.studypur.quizx.creator.quiz.TestModel { *; }
-keep class com.studypur.quizx.creator.earnings.** { *; }
-keep class com.studypur.quizx.notification.Announcement { *; }
-keep class com.studypur.quizx.notification.UserNotification { *; }
-keep class com.studypur.quizx.payment.Coupon { *; }
-keep class com.studypur.quizx.payment.Payment { *; }
-keep class com.studypur.quizx.result.ResultModel { *; }
-keep class com.studypur.quizx.result.ReviewEntry { *; }
-keep class com.studypur.quizx.student.gamification.GamificationData { *; }
-keep class com.studypur.quizx.student.gamification.LeaderboardItem { *; }
-keep class com.studypur.quizx.test_engine.TestAttempt { *; }
-keep class com.studypur.quizx.student.battle.Battle { *; }
-keep class com.studypur.quizx.student.battle.BattlePlayer { *; }
-keep class com.studypur.quizx.student.battle.BattleQueueEntry { *; }
-keep class com.studypur.quizx.live.LiveSession { *; }
-keep class com.studypur.quizx.live.LiveParticipant { *; }
-keep class com.studypur.quizx.student.bookmarks.Bookmark { *; }
-keep class com.studypur.quizx.student.notes.Note { *; }
-keep class com.studypur.quizx.creator.analytics.CreatorAnalytics { *; }
-keep class com.studypur.quizx.creator.analytics.TopTest { *; }
-keep class com.studypur.quizx.owner.analytics.AdminAnalytics { *; }

# Room entities — Room generates code via KSP and the entity class itself
# must keep its no-arg constructor + fields.
-keep class com.studypur.quizx.offline.db.** { *; }

# Keep Kotlin metadata so Firestore can find no-arg synthetic constructors
# emitted for `data class` types with default parameters.
-keepattributes Signature, *Annotation*, EnclosingMethod, InnerClasses, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepclassmembers class * {
    @com.google.firebase.firestore.PropertyName <fields>;
    @com.google.firebase.firestore.PropertyName <methods>;
}

# ---- Firebase / Firestore ----
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.firebase.**

# Firestore reflection needs default + parameter constructors visible.
-keepclassmembers class * {
    public <init>(...);
}

# ---- Gson ----
# We use Gson in QuestionParser for AI-generated JSON. Gson uses reflection
# on field names; protect any class that Gson serialises/deserialises.
-keepattributes Signature
-keep class com.google.gson.** { *; }
-dontwarn com.google.gson.**
-keep class com.studypur.quizx.creator.questions.QuestionParser$FlexibleJsonQuestion { *; }
-keep class com.studypur.quizx.creator.questions.ParsedQuestion { *; }

# ---- Hilt / Dagger ----
# Hilt's generated classes use reflection at runtime when retrieving
# component bindings. The generated names live in `hilt_aggregated_deps`
# packages and dagger.hilt.* packages.
-keep class dagger.hilt.** { *; }
-keep class hilt_aggregated_deps.** { *; }
-keep class * extends dagger.hilt.android.internal.lifecycle.HiltViewModelFactory { *; }
-keep class **_HiltModules { *; }
-keep class **_HiltModules$* { *; }
-keep class **_GeneratedInjector { *; }

# ---- Razorpay Checkout ----
# Razorpay's checkout SDK uses reflection-based JS bridges and Kotlin/Java
# interop callbacks.
-keepattributes JavascriptInterface
-keep class com.razorpay.** { *; }
-keep interface com.razorpay.** { *; }
-dontwarn com.razorpay.**
-keepclassmembers class com.razorpay.** {
    *;
}
# Keep the Razorpay listener interfaces our MainActivity implements.
-keep class * implements com.razorpay.PaymentResultListener { *; }
-keep class * implements com.razorpay.PaymentResultWithDataListener { *; }

# Razorpay pulls in proguard's annotation library transitively.
-dontwarn proguard.annotation.**
-keep class proguard.annotation.** { *; }

# ---- Agora RTC ----
-keep class io.agora.** { *; }
-dontwarn io.agora.**

# ---- Media3 / ExoPlayer ----
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# ---- Gemini / Generative AI ----
# Removed: AI runs server-side now (solveAIDoubt / generateAIQuestions).
# (no SDK to ignore)

# ---- AndroidX Security (EncryptedSharedPreferences) ----
-keep class androidx.security.crypto.** { *; }
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**

# ---- Coroutines ----
# kotlinx.coroutines uses ServiceLoader for the main dispatcher.
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.android.AndroidExceptionPreHandler {
    <init>();
}
-keepclassmembers class kotlinx.coroutines.android.AndroidDispatcherFactory {
    <init>();
}

# ---- Kotlin reflection ----
# Used by Firestore's KotlinDataClassDeserializer and also our enum parsers.
-keepclassmembers class kotlin.Metadata {
    public <methods>;
}
-keep class kotlin.reflect.** { *; }
-keep class kotlin.Metadata { *; }

# ---- Enum safety ----
# Keep `values()` and `valueOf()` on enums so reflective lookups (UserRole,
# ContentType) work after R8 renaming.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ---- Logging ----
# Strip noisy debug Log.d/v calls from release output. Crashlytics breadcrumbs
# in Logger.kt go through FirebaseCrashlytics.log(...) which is kept above.
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
}
