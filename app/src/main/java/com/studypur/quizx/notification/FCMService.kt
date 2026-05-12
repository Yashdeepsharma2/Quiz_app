package com.studypur.quizx.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.studypur.quizx.app.MainActivity
import com.studypur.quizx.auth.session.GetSession
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class FCMService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        saveTokenToFirestore(token)
    }

    private fun saveTokenToFirestore(token: String) {
        val userId = GetSession.getUserId(applicationContext) ?: return
        val db = FirebaseFirestore.getInstance()

        // Best-effort: if the write fails (offline, rules error, network),
        // FCM re-fires onNewToken on next process start so we get another
        // chance. Surface the failure to Crashlytics via Logger.w so we
        // can correlate "user never receives push" reports with token-
        // write errors.
        db.collection("users").document(userId)
            .update("fcmTokens", FieldValue.arrayUnion(token))
            .addOnFailureListener { e ->
                com.studypur.quizx.common.Logger.w(
                    "FCMService",
                    "Failed to save FCM token for $userId; will retry on next onNewToken",
                    e
                )
            }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)

        // Single send-path so a payload that has BOTH `notification` and
        // `data` blocks (typical for owner broadcasts that want auto-display
        // + deep-link) doesn't fire two posts. We pull data routing fields
        // off `data`, falling back to the `notification` block for title /
        // body if the data block doesn't carry them.
        val data = remoteMessage.data
        val n = remoteMessage.notification
        val hasContent = data.isNotEmpty() || n != null
        if (!hasContent) return

        val title = data["title"] ?: n?.title ?: "New Notification"
        val body = data["body"] ?: n?.body ?: ""
        sendNotification(title, body, data)
    }

    /**
     * Builds the tap-to-open intent. When the FCM payload carries a
     * `route` key (e.g. `"content_screen/{id}"`) plus matching extras
     * we stamp them onto the intent as string extras with a stable
     * prefix that MainActivity reads on cold start.
     *
     * Recognised data keys:
     *   - `route`     — the Compose route string to navigate to
     *   - `contentId` / `batchId` / `testId` / `attemptId` / `sessionId` —
     *     IDs the destination screen needs (passed in path)
     *
     * Anything else is ignored. We deliberately don't blanket-copy
     * every data key onto the intent so the deep-link surface stays
     * a closed set.
     */
    private fun sendNotification(
        title: String,
        messageBody: String,
        data: Map<String, String>
    ) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            data["route"]?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_DEEPLINK_ROUTE, it) }
            data["contentId"]?.let { putExtra(EXTRA_DEEPLINK_CONTENT_ID, it) }
            data["batchId"]?.let { putExtra(EXTRA_DEEPLINK_BATCH_ID, it) }
            data["testId"]?.let { putExtra(EXTRA_DEEPLINK_TEST_ID, it) }
            data["attemptId"]?.let { putExtra(EXTRA_DEEPLINK_ATTEMPT_ID, it) }
            data["sessionId"]?.let { putExtra(EXTRA_DEEPLINK_SESSION_ID, it) }
        }
        // Use a unique requestCode per notification so successive
        // PendingIntents don't get coalesced (Android caches by
        // requestCode + intent identity). Without this, the user
        // tapping notification #2 could open the route from #1.
        val requestCode = (System.currentTimeMillis() and 0x7fffffff).toInt()
        val pendingIntent = PendingIntent.getActivity(
            this, requestCode, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val channelId = "quizx_default_channel"
        val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val notificationBuilder = NotificationCompat.Builder(this, channelId)
            // White-on-transparent vector for status-bar; Android tints it.
            .setSmallIcon(com.studypur.quizx.R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(messageBody)
            .setAutoCancel(true)
            .setSound(defaultSoundUri)
            .setContentIntent(pendingIntent)

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Quiz-X Notifications",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            notificationManager.createNotificationChannel(channel)
        }

        notificationManager.notify(System.currentTimeMillis().toInt(), notificationBuilder.build())
    }

    companion object {
        /**
         * Intent-extra keys used by the deep-link path.
         *
         * MainActivity reads these on first composition, computes a
         * route, then navigates after the auth gate decides where to
         * land. Keys are namespaced so they can't collide with any
         * standard FCM extras Android may add to the intent.
         */
        const val EXTRA_DEEPLINK_ROUTE = "quizx.deeplink.route"
        const val EXTRA_DEEPLINK_CONTENT_ID = "quizx.deeplink.contentId"
        const val EXTRA_DEEPLINK_BATCH_ID = "quizx.deeplink.batchId"
        const val EXTRA_DEEPLINK_TEST_ID = "quizx.deeplink.testId"
        const val EXTRA_DEEPLINK_ATTEMPT_ID = "quizx.deeplink.attemptId"
        const val EXTRA_DEEPLINK_SESSION_ID = "quizx.deeplink.sessionId"
    }
}
