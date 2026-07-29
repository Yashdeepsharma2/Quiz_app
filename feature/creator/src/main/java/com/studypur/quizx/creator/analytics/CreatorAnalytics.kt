package com.studypur.quizx.creator.analytics

/**
 * Aggregated stats for a creator. Computed server-side by `getCreatorAnalytics`
 * because pulling all payments / tests client-side would either fail rules
 * (revenue from other users' payments) or be too slow at scale.
 *
 * `revenueByDay` keys are ISO-8601 dates (YYYY-MM-DD) covering the last 14
 * days; gaps mean zero revenue that day.
 */
data class CreatorAnalytics(
    val totalBatches: Int = 0,
    val totalTests: Int = 0,
    val totalAttempts: Int = 0,
    val totalRevenue: Double = 0.0,
    val last30dRevenue: Double = 0.0,
    val totalFollowers: Int = 0,
    val topTests: List<TopTest> = emptyList(),
    val revenueByDay: Map<String, Double> = emptyMap()
)

data class TopTest(
    val testId: String = "",
    val title: String = "",
    val attemptCount: Int = 0,
    val isPaid: Boolean = false,
    val price: Double = 0.0
)
