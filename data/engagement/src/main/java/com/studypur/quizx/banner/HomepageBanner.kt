package com.studypur.quizx.banner

/**
 * A single promotional banner that the OWNER curates for the top of the
 * student home page (and the public landing homepage).
 *
 * ## What a banner is
 * Unlike an [com.studypur.quizx.notification.Announcement] (a transient,
 * push-broadcast message), a banner is a persistent **marketing slot**:
 * a wide image with an optional title/subtitle and an optional tap
 * destination. The owner uploads the image and sets an order, an active
 * flag and (optionally) a scheduling window.
 *
 * ## How a banner becomes "visible"
 * [HomepageBannerRepository.getAllActive] returns every row with
 * `isActive == true`, ordered by [sortOrder]. The consumer (the student
 * dashboard or the public homepage) is responsible for additionally
 * excluding rows whose [startsAt] / [endsAt] window does not cover "now".
 * We keep window filtering client-side (same trade-off as coupons) so we
 * don't maintain composite indexes for every possible "is it live" query.
 *
 * ## Timestamps
 * [createdAt] / [updatedAt] are wall-clock epoch-millis set by the OWNER
 * client. This is acceptable because only the OWNER can write this
 * collection (enforced by `firestore.rules` + storage rules); a malicious
 * student cannot backdate a banner into visibility — that path requires an
 * OWNER role anyway.
 */
data class HomepageBanner(
    val bannerId: String = "",
    /** Short label shown above or beside the image (e.g. "New Launch"). */
    val title: String = "",
    /** Longer supporting text (max 1–2 lines on a card). */
    val subtitle: String = "",
    /** Storage download URL of the uploaded promo image. */
    val imageUrl: String = "",
    /** Where tapping the banner goes: NONE / BATCH / TEST / URL. */
    val linkType: String = LINK_NONE,
    /** batchId / testId / web URL depending on [linkType]. */
    val linkValue: String = "",
    /** When false the banner is hidden everywhere. */
    val isActive: Boolean = true,
    /** Lower number = shown first. */
    val sortOrder: Int = 0,
    /** Optional window. 0 means "no lower bound". */
    val startsAt: Long = 0L,
    /** Optional window. 0 means "no upper bound". */
    val endsAt: Long = 0L,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    /**
     * Whether the banner's scheduling window covers [nowEpochMs]. If both
     * bounds are 0 the banner is always on (subject to [isActive]).
     */
    fun isLiveNow(nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        (startsAt == 0L || nowEpochMs >= startsAt) &&
            (endsAt == 0L || nowEpochMs <= endsAt)

    companion object {
        const val LINK_NONE = "NONE"
        const val LINK_BATCH = "BATCH"
        const val LINK_TEST = "TEST"
        const val LINK_URL = "URL"
    }
}
