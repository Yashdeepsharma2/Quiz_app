package com.studypur.quizx.content.utils

object MediaUtils {

    val ALLOWED_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "gif", "webp", // Images
        "pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx", "txt", // Documents
        "mp3", "m4a", "wav", "aac", "ogg", // Audio/Voice
        "mp4", "mkv", "webm", "avi" // Video
    )

    fun isExtensionAllowed(extension: String): Boolean {
        return ALLOWED_EXTENSIONS.contains(extension.lowercase())
    }

    fun formatDuration(durationMillis: Long): String {
        if (durationMillis < 0) return "0:00"
        val seconds = (durationMillis / 1000) % 60
        val minutes = (durationMillis / (1000 * 60)) % 60
        val hours = (durationMillis / (1000 * 60 * 60))
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%d:%02d", minutes, seconds)
        }
    }

    fun getVoiceBrowserFallbackUrl(url: String, mimeType: String): String {
        return if (mimeType.contains("audio/ogg") || mimeType.contains("audio/mp4") || mimeType.contains("audio/m4a") || mimeType.contains("audio/mpeg")) {
            url
        } else {
            "https://viewer.studypur.com/audio?url=$url&type=$mimeType"
        }
    }
}
