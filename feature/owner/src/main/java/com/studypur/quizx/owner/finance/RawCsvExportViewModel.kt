package com.studypur.quizx.owner.finance

import androidx.lifecycle.ViewModel
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.finance.FinanceRepository
import com.studypur.quizx.data.finance.FinanceTransaction
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class RawCsvExportUiState(
    val isExporting: Boolean = false,
    val rowsExported: Int = 0,
    val error: Throwable? = null
)

@HiltViewModel
class RawCsvExportViewModel @Inject constructor(
    private val finance: FinanceRepository
) : ViewModel() {
    private val _state = MutableStateFlow(RawCsvExportUiState())
    val state: StateFlow<RawCsvExportUiState> = _state.asStateFlow()

    suspend fun buildCsv(fromMillis: Long, toMillis: Long): String {
        _state.update { it.copy(isExporting = true, rowsExported = 0, error = null) }
        try {
            val rows = mutableListOf<FinanceTransaction>()
            var cursor: String? = null
            var hasMore: Boolean
            do {
                val page = finance.getRawTransactionPage(
                    fromMillis = fromMillis,
                    toMillis = toMillis,
                    pageSize = PAGE_SIZE,
                    cursorId = cursor
                )
                rows += page.rows
                cursor = page.nextCursor
                hasMore = page.hasMore
                _state.update { it.copy(rowsExported = rows.size) }
            } while (hasMore && cursor != null && rows.size < MAX_EXPORT_ROWS)

            val truncated = hasMore && rows.size >= MAX_EXPORT_ROWS
            val csv = rawTransactionsCsv(rows, truncated)
            _state.update { it.copy(isExporting = false, rowsExported = rows.size) }
            return csv
        } catch (error: Exception) {
            Logger.e("RawCsvExportVM", "export failed", error)
            _state.update { it.copy(isExporting = false, error = error) }
            throw error
        }
    }

    private fun rawTransactionsCsv(rows: List<FinanceTransaction>, truncated: Boolean): String = buildString {
        appendLine(listOf(
            "document_id", "payment_id", "created_at_epoch_ms", "updated_at_epoch_ms", "status", "user_id", "item_id",
            "amount_inr", "base_price_inr", "coupon_id", "coupon_code", "coupon_discount_inr", "coins_used",
            "coin_discount_inr", "razorpay_order_id", "razorpay_payment_id"
        ).joinToString(",") { csvCell(it) })
        rows.forEach { payment ->
            appendLine(listOf(
                payment.documentId, payment.paymentId, payment.createdAtMillis, payment.updatedAtMillis,
                payment.status, payment.userId, payment.itemId, payment.amount, payment.basePrice,
                payment.couponId, payment.couponCode, payment.couponDiscount, payment.coinsUsed,
                payment.coinDiscount, payment.razorpayOrderId, payment.razorpayPaymentId
            ).joinToString(",") { csvCell(it) })
        }
        if (truncated) appendLine(csvCell("TRUNCATED_AT_${MAX_EXPORT_ROWS}_ROWS") + "," + csvCell("Narrow the date range to export more data."))
    }

    private companion object {
        const val PAGE_SIZE = 500
        const val MAX_EXPORT_ROWS = 20_000
    }
}
