package com.studypur.quizx.creator.content

/**
 * Allowed content kinds. The Firestore field stays as the string `name()` so we
 * can validate at the boundary; readers should call [ContentType.parse] which
 * tolerates legacy lowercase variants and falls back to [UNKNOWN] safely.
 */
enum class ContentType {
    PDF, VIDEO, TEXT, LIVE, UNKNOWN;

    companion object {
        fun parse(raw: String?): ContentType {
            val cleaned = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.name == cleaned } ?: UNKNOWN
        }
    }
}

data class Content(
    val contentId: String = "",
    val chapterId: String = "",
    val type: String = "",
    val title: String = "",
    val description: String = "",
    val fileUrl: String = "",
    val videoUrl: String = "",
    val drmLicenseUrl: String = "",
    val textData: String = "",
    val isFreePreview: Boolean = false,
    val createdBy: String = "",
    @com.google.firebase.firestore.ServerTimestamp val createdAt: java.util.Date? = null,
    val thumbnailUrl: String = ""
) {
    val contentType: ContentType
        get() = ContentType.parse(type)
}
