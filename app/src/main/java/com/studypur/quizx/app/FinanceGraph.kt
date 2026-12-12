package com.studypur.quizx.app

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.studypur.quizx.auth.session.RoleAccess
import com.studypur.quizx.auth.session.UserRole
import com.studypur.quizx.creator.earnings.AddPayoutDetails
import com.studypur.quizx.creator.earnings.MyEarnings
import com.studypur.quizx.creator.earnings.RequestPayout
import com.studypur.quizx.owner.payments.Payouts

internal fun NavGraphBuilder.financeGraph(navController: NavHostController, verifiedRole: UserRole) {
    restricted("my_earnings", verifiedRole, RoleAccess.PUBLISHER, navController) {
        MyEarnings(
            onRequestPayoutClick = { navController.navigate("request_payout") },
            onUpdateDetailsClick = { navController.navigate("add_payout_details") }
        )
    }
    restricted("request_payout", verifiedRole, RoleAccess.PUBLISHER, navController) {
        RequestPayout(onRequestSubmitted = { navController.popBackStack() })
    }
    restricted("add_payout_details", verifiedRole, RoleAccess.PUBLISHER, navController) {
        AddPayoutDetails(onSaved = { navController.popBackStack() })
    }
    restricted("owner_payouts", verifiedRole, RoleAccess.ADMIN, navController) {
        Payouts()
    }
    restricted("owner_refunds", verifiedRole, RoleAccess.ADMIN, navController) {
        com.studypur.quizx.owner.payments.RefundRequests()
    }
    restricted("finance_management", verifiedRole, RoleAccess.ADMIN, navController) {
        com.studypur.quizx.owner.finance.FinanceDashboardScreen(
            onBack = { navController.popBackStack() },
            onTransactions = { navController.navigate("finance_transactions") },
            onCreatorEarnings = { navController.navigate("creator_earnings_sheet") },
            onRevenueReports = { navController.navigate("revenue_reports") },
            onRawCsv = { navController.navigate("raw_csv_export") }
        )
    }
    restricted("finance_transactions", verifiedRole, RoleAccess.ADMIN, navController) {
        com.studypur.quizx.owner.finance.FinanceTransactionsScreen(onBack = { navController.popBackStack() })
    }
    restricted("creator_earnings_sheet", verifiedRole, RoleAccess.ADMIN, navController) {
        com.studypur.quizx.owner.finance.CreatorEarningsScreen(
            onBack = { navController.popBackStack() },
            onCreatorClick = { creatorId -> navController.navigate("creator_earnings_sheet/$creatorId") }
        )
    }
    restricted("creator_earnings_sheet/{creatorId}", verifiedRole, RoleAccess.ADMIN, navController) { backStackEntry ->
        val creatorId = backStackEntry.arguments?.getString("creatorId")
            ?.takeIf { Regex("[A-Za-z0-9_-]{1,128}").matches(it) }
            ?: return@restricted
        com.studypur.quizx.owner.finance.CreatorEarningsSheetScreen(
            creatorId = creatorId,
            onBack = { navController.popBackStack() }
        )
    }
    restricted("revenue_reports", verifiedRole, RoleAccess.ADMIN, navController) {
        com.studypur.quizx.owner.finance.RevenueReportsScreen(onBack = { navController.popBackStack() })
    }
    restricted("raw_csv_export", verifiedRole, RoleAccess.ADMIN, navController) {
        com.studypur.quizx.owner.finance.RawCsvExportScreen(onBack = { navController.popBackStack() })
    }
}
