package com.studypur.quizx.payment

/**
 * Typed identifier for purchasable items. The wire format is `batch_<id>` or
 * `test_<id>` because the existing payment Cloud Functions parse those exact
 * prefixes — see `parseItemId` in `functions/index.js`. Build via [Batch] /
 * [Test] (preferred) or [parseOrNull] at API boundaries.
 */
sealed class ItemId(val raw: String) {
    class Batch(val batchId: String) : ItemId(PREFIX_BATCH + batchId)
    class Test(val testId: String) : ItemId(PREFIX_TEST + testId)

    val unprefixedId: String
        get() = when (this) {
            is Batch -> batchId
            is Test -> testId
        }

    override fun toString(): String = raw

    companion object {
        const val PREFIX_BATCH = "batch_"
        const val PREFIX_TEST = "test_"

        fun parseOrNull(raw: String?): ItemId? {
            if (raw.isNullOrBlank()) return null
            return when {
                raw.startsWith(PREFIX_BATCH) -> Batch(raw.removePrefix(PREFIX_BATCH))
                raw.startsWith(PREFIX_TEST) -> Test(raw.removePrefix(PREFIX_TEST))
                else -> null
            }
        }
    }
}
