package com.studypur.quizx.auth.session

import com.studypur.quizx.common.admin.AdminPermission
import org.junit.Test

class RoleAccessTest {
    @Test fun unknownCannotOpenPrivilegedScreens() {
        check(RoleAccess.entries.none { it.allows(null) })
    }

    @Test fun verifiedRoleControlsDestinations() {
        check(UserRole.entries.filter(RoleAccess.STUDENT::allows) == listOf(UserRole.STUDENT))
        check(UserRole.entries.filter(RoleAccess.ADMIN::allows) == listOf(UserRole.OWNER))
        check(UserRole.entries.filter(RoleAccess.PUBLISHER::allows) == listOf(UserRole.CREATOR, UserRole.OWNER))
    }

    @Test fun reservedPermissionsStayOutOfMatrix() {
        check(AdminPermission.entries.filter { it.delegable }.map { it.name }.toSet() == setOf(
            "MODERATE_QUIZZES", "MODERATE_BATCHES", "VIEW_TRANSACTIONS", "VIEW_CREATOR_EARNINGS",
            "MANAGE_SETTLEMENTS", "MANAGE_PAYOUTS", "EXPORT_FINANCIAL_REPORTS", "BROADCAST_NOTIFICATIONS"
        ))
    }
}
