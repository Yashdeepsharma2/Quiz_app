package com.studypur.quizx.owner.finance

internal data class FinanceDatePeriod(val label: String, val days: Int)

internal val FINANCE_DATE_PERIODS = listOf(
    FinanceDatePeriod("30 days", 30),
    FinanceDatePeriod("90 days", 90),
    FinanceDatePeriod("1 year", 365),
    FinanceDatePeriod("All time", 5 * 366)
)

internal fun financeDateRange(days: Int, nowMillis: Long = System.currentTimeMillis()): Pair<Long, Long> {
    val dayMillis = 24L * 60L * 60L * 1000L
    return (nowMillis - days * dayMillis) to nowMillis
}
