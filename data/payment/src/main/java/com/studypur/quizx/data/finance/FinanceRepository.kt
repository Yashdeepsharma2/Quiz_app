package com.studypur.quizx.data.finance

import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.config.FirebaseConfig
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

data class FinanceStats(
    val transactionCount: Int = 0,
    val successfulCount: Int = 0,
    val pendingCount: Int = 0,
    val failedCount: Int = 0,
    val refundedCount: Int = 0,
    val grossRevenue: Double = 0.0,
    val refundAmount: Double = 0.0,
    val netRevenue: Double = 0.0
)

data class FinanceTransaction(
    val documentId: String = "",
    val paymentId: String = "",
    val userId: String = "",
    val itemId: String = "",
    val amount: Double = 0.0,
    val basePrice: Double = 0.0,
    val couponId: String = "",
    val couponCode: String = "",
    val couponDiscount: Double = 0.0,
    val coinsUsed: Double = 0.0,
    val coinDiscount: Double = 0.0,
    val status: String = "UNKNOWN",
    val razorpayOrderId: String = "",
    val razorpayPaymentId: String = "",
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

data class FinanceDashboard(
    val allTime: FinanceStats = FinanceStats(),
    val last30Days: FinanceStats = FinanceStats(),
    val creatorEarnings: Double = 0.0,
    val availableCreatorEarnings: Double = 0.0,
    val settledCreatorEarnings: Double = 0.0,
    val platformShare: Double = 0.0,
    val gatewayFees: Double = 0.0,
    val recentTransactions: List<FinanceTransaction> = emptyList()
)

data class FinanceTransactionPage(
    val rows: List<FinanceTransaction> = emptyList(),
    val hasMore: Boolean = false,
    val nextCursor: String? = null
)

data class CreatorEarningsSummary(
    val creatorId: String = "",
    val creatorName: String = "Creator",
    val entryCount: Int = 0,
    val refundedCount: Int = 0,
    val totalSales: Double = 0.0,
    val gatewayFees: Double = 0.0,
    val netAfterFees: Double = 0.0,
    val creatorEarnings: Double = 0.0,
    val availableEarnings: Double = 0.0,
    val settledEarnings: Double = 0.0,
    val refundedCreatorShare: Double = 0.0,
    val platformShare: Double = 0.0
)

data class CreatorEarningsResult(
    val creators: List<CreatorEarningsSummary> = emptyList(),
    val totals: CreatorEarningsSummary = CreatorEarningsSummary(creatorName = "All creators")
)

data class EarningsLedgerRow(
    val entryId: String = "",
    val paymentId: String = "",
    val creatorId: String = "",
    val itemId: String = "",
    val totalAmount: Double = 0.0,
    val razorpayFee: Double = 0.0,
    val gstOnFee: Double = 0.0,
    val netAmount: Double = 0.0,
    val creatorShare: Double = 0.0,
    val ownerShare: Double = 0.0,
    val status: String = "EARNED",
    val createdAtMillis: Long = 0L
)

data class CreatorEarningsSheet(
    val summary: CreatorEarningsSummary = CreatorEarningsSummary(),
    val rows: List<EarningsLedgerRow> = emptyList(),
    val hasMore: Boolean = false,
    val nextCursor: String? = null
)

data class RevenueDay(
    val date: String = "",
    val grossRevenue: Double = 0.0,
    val refundAmount: Double = 0.0,
    val netRevenue: Double = 0.0,
    val successfulPayments: Int = 0,
    val refundedPayments: Int = 0,
    val creatorEarnings: Double = 0.0,
    val platformShare: Double = 0.0,
    val gatewayFees: Double = 0.0
)

data class RevenueReport(
    val fromMillis: Long = 0L,
    val toMillis: Long = 0L,
    val grossRevenue: Double = 0.0,
    val refundAmount: Double = 0.0,
    val netRevenue: Double = 0.0,
    val successfulPayments: Int = 0,
    val refundedPayments: Int = 0,
    val creatorEarnings: Double = 0.0,
    val platformShare: Double = 0.0,
    val gatewayFees: Double = 0.0,
    val daily: List<RevenueDay> = emptyList()
)

interface FinanceRepository {
    suspend fun getDashboard(): FinanceDashboard
    suspend fun getTransactions(status: String, pageSize: Int = 50, cursorId: String? = null): FinanceTransactionPage
    suspend fun getCreatorEarnings(): CreatorEarningsResult
    suspend fun getCreatorEarningsSheet(creatorId: String, pageSize: Int = 50, cursorId: String? = null): CreatorEarningsSheet
    suspend fun getRevenueReport(fromMillis: Long, toMillis: Long): RevenueReport
    suspend fun getRawTransactionPage(fromMillis: Long, toMillis: Long, pageSize: Int = 500, cursorId: String? = null): FinanceTransactionPage
}

@Singleton
class FinanceRepositoryImpl @Inject constructor(
    private val functions: FirebaseFunctions
) : FinanceRepository {

    override suspend fun getDashboard(): FinanceDashboard =
        functions.getHttpsCallable(FirebaseConfig.Function.GET_FINANCE_DASHBOARD)
            .call()
            .await()
            .data.asDataMap().toFinanceDashboard()

    override suspend fun getTransactions(status: String, pageSize: Int, cursorId: String?): FinanceTransactionPage =
        callPage(
            FirebaseConfig.Function.GET_FINANCE_TRANSACTIONS,
            mapOf("status" to status, "pageSize" to pageSize, "cursorId" to cursorId)
        )

    override suspend fun getCreatorEarnings(): CreatorEarningsResult {
        val data = functions.getHttpsCallable(FirebaseConfig.Function.GET_CREATOR_EARNINGS)
            .call()
            .await()
            .data.asDataMap()
        return CreatorEarningsResult(
            creators = data.listOfMaps("creators").map { it.toCreatorSummary() },
            totals = data.map("totals").toCreatorSummary()
        )
    }

    override suspend fun getCreatorEarningsSheet(
        creatorId: String,
        pageSize: Int,
        cursorId: String?
    ): CreatorEarningsSheet {
        val data = functions.getHttpsCallable(FirebaseConfig.Function.GET_CREATOR_EARNINGS_SHEET)
            .call(mapOf("creatorId" to creatorId, "pageSize" to pageSize, "cursorId" to cursorId))
            .await()
            .data.asDataMap()
        return CreatorEarningsSheet(
            summary = data.map("summary").toCreatorSummary(),
            rows = data.listOfMaps("rows").map { it.toLedgerRow() },
            hasMore = data.bool("hasMore"),
            nextCursor = data.string("nextCursor").ifBlank { null }
        )
    }

    override suspend fun getRevenueReport(fromMillis: Long, toMillis: Long): RevenueReport {
        val data = functions.getHttpsCallable(FirebaseConfig.Function.GET_REVENUE_REPORT)
            .call(mapOf("fromMillis" to fromMillis, "toMillis" to toMillis))
            .await()
            .data.asDataMap()
        return data.toRevenueReport()
    }

    override suspend fun getRawTransactionPage(
        fromMillis: Long,
        toMillis: Long,
        pageSize: Int,
        cursorId: String?
    ): FinanceTransactionPage = callPage(
        FirebaseConfig.Function.EXPORT_FINANCE_TRANSACTIONS,
        mapOf(
            "fromMillis" to fromMillis,
            "toMillis" to toMillis,
            "pageSize" to pageSize,
            "cursorId" to cursorId,
            "status" to "ALL"
        )
    )

    private suspend fun callPage(functionName: String, payload: Map<String, Any?>): FinanceTransactionPage {
        val data = functions.getHttpsCallable(functionName)
            .call(payload.filterValues { it != null })
            .await()
            .data.asDataMap()
        return FinanceTransactionPage(
            rows = data.listOfMaps("rows").map { it.toFinanceTransaction() },
            hasMore = data.bool("hasMore"),
            nextCursor = data.string("nextCursor").ifBlank { null }
        )
    }
}

private fun Any?.asDataMap(): Map<*, *> = this as? Map<*, *> ?: emptyMap<Any, Any>()
private fun Map<*, *>.map(key: String): Map<*, *> = this[key] as? Map<*, *> ?: emptyMap<Any, Any>()
private fun Map<*, *>.listOfMaps(key: String): List<Map<*, *>> =
    (this[key] as? List<*>)?.mapNotNull { it as? Map<*, *> }.orEmpty()
private fun Map<*, *>.string(key: String): String = this[key] as? String ?: ""
private fun Map<*, *>.bool(key: String): Boolean = this[key] as? Boolean ?: false
private fun Map<*, *>.int(key: String): Int = (this[key] as? Number)?.toInt() ?: 0
private fun Map<*, *>.long(key: String): Long = (this[key] as? Number)?.toLong() ?: 0L
private fun Map<*, *>.double(key: String): Double = (this[key] as? Number)?.toDouble() ?: 0.0

private fun Map<*, *>.toFinanceStats() = FinanceStats(
    transactionCount = int("transactionCount"),
    successfulCount = int("successfulCount"),
    pendingCount = int("pendingCount"),
    failedCount = int("failedCount"),
    refundedCount = int("refundedCount"),
    grossRevenue = double("grossRevenue"),
    refundAmount = double("refundAmount"),
    netRevenue = double("netRevenue")
)

private fun Map<*, *>.toFinanceTransaction() = FinanceTransaction(
    documentId = string("documentId"),
    paymentId = string("paymentId"),
    userId = string("userId"),
    itemId = string("itemId"),
    amount = double("amount"),
    basePrice = double("basePrice"),
    couponId = string("couponId"),
    couponCode = string("couponCode"),
    couponDiscount = double("couponDiscount"),
    coinsUsed = double("coinsUsed"),
    coinDiscount = double("coinDiscount"),
    status = string("status"),
    razorpayOrderId = string("razorpayOrderId"),
    razorpayPaymentId = string("razorpayPaymentId"),
    createdAtMillis = long("createdAtMillis"),
    updatedAtMillis = long("updatedAtMillis")
)

private fun Map<*, *>.toFinanceDashboard(): FinanceDashboard = FinanceDashboard(
    allTime = map("allTime").toFinanceStats(),
    last30Days = map("last30Days").toFinanceStats(),
    creatorEarnings = map("ledger").double("creatorEarnings"),
    availableCreatorEarnings = map("ledger").double("availableEarnings"),
    settledCreatorEarnings = map("ledger").double("settledEarnings"),
    platformShare = map("ledger").double("platformShare"),
    gatewayFees = map("ledger").double("gatewayFees"),
    recentTransactions = listOfMaps("recentTransactions").map { it.toFinanceTransaction() }
)

private fun Map<*, *>.toCreatorSummary() = CreatorEarningsSummary(
    creatorId = string("creatorId"),
    creatorName = string("creatorName").ifBlank { "Creator" },
    entryCount = int("entryCount"),
    refundedCount = int("refundedCount"),
    totalSales = double("totalSales"),
    gatewayFees = double("gatewayFees"),
    netAfterFees = double("netAfterFees"),
    creatorEarnings = double("creatorEarnings"),
    availableEarnings = double("availableEarnings"),
    settledEarnings = double("settledEarnings"),
    refundedCreatorShare = double("refundedCreatorShare"),
    platformShare = double("platformShare")
)

private fun Map<*, *>.toLedgerRow() = EarningsLedgerRow(
    entryId = string("entryId"),
    paymentId = string("paymentId"),
    creatorId = string("creatorId"),
    itemId = string("itemId"),
    totalAmount = double("totalAmount"),
    razorpayFee = double("razorpayFee"),
    gstOnFee = double("gstOnFee"),
    netAmount = double("netAmount"),
    creatorShare = double("creatorShare"),
    ownerShare = double("ownerShare"),
    status = string("status"),
    createdAtMillis = long("createdAtMillis")
)

private fun Map<*, *>.toRevenueReport() = RevenueReport(
    fromMillis = long("fromMillis"),
    toMillis = long("toMillis"),
    grossRevenue = double("grossRevenue"),
    refundAmount = double("refundAmount"),
    netRevenue = double("netRevenue"),
    successfulPayments = int("successfulPayments"),
    refundedPayments = int("refundedPayments"),
    creatorEarnings = double("creatorEarnings"),
    platformShare = double("platformShare"),
    gatewayFees = double("gatewayFees"),
    daily = listOfMaps("daily").map { day ->
        RevenueDay(
            date = day.string("date"),
            grossRevenue = day.double("grossRevenue"),
            refundAmount = day.double("refundAmount"),
            netRevenue = day.double("netRevenue"),
            successfulPayments = day.int("successfulPayments"),
            refundedPayments = day.int("refundedPayments"),
            creatorEarnings = day.double("creatorEarnings"),
            platformShare = day.double("platformShare"),
            gatewayFees = day.double("gatewayFees")
        )
    }
)
