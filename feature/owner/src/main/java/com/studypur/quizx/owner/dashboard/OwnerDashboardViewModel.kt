package com.studypur.quizx.owner.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.admin.AdminPermission
import com.studypur.quizx.data.admin.AdminRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OwnerDashboardUiState(
    val permissions: List<String> = emptyList(),
    val isOwner: Boolean = false,
    val selectedScope: AdminScope = AdminScope.PLATFORM_OVERVIEW
)

@HiltViewModel
class OwnerDashboardViewModel @Inject constructor(
    private val adminRepo: AdminRepository
) : ViewModel() {

    private val _state = MutableStateFlow(OwnerDashboardUiState())
    val state: StateFlow<OwnerDashboardUiState> = _state.asStateFlow()

    fun loadPermissions(userId: String, isOwner: Boolean) {
        _state.update { it.copy(isOwner = isOwner) }
        if (!isOwner) {
            viewModelScope.launch {
                try {
                    val myProfile = adminRepo.getMyStaffPermissions()
                    _state.update { it.copy(permissions = myProfile.permissions) }
                } catch (e: Exception) {
                    // Handled gracefully via empty list
                }
            }
        }
    }

    fun selectScope(scope: AdminScope) {
        _state.update { it.copy(selectedScope = scope) }
    }

    fun hasPermission(permission: AdminPermission): Boolean {
        if (_state.value.isOwner) return true
        return _state.value.permissions.contains(permission.name)
    }

    fun getAvailableScopes(): List<AdminScope> {
        if (_state.value.isOwner) return AdminScope.values().toList()
        val scopes = mutableListOf<AdminScope>()
        scopes.add(AdminScope.PLATFORM_OVERVIEW) // always visible base
        if (hasPermission(AdminPermission.VIEW_USERS)) scopes.add(AdminScope.USER_MANAGEMENT)
        if (hasPermission(AdminPermission.VIEW_ALL_CONTENT)) scopes.add(AdminScope.CONTENT_MODERATION)
        if (hasPermission(AdminPermission.VIEW_TRANSACTIONS) ||
            hasPermission(AdminPermission.VIEW_CREATOR_EARNINGS) ||
            hasPermission(AdminPermission.MANAGE_SETTLEMENTS) ||
            hasPermission(AdminPermission.MANAGE_PAYOUTS) ||
            hasPermission(AdminPermission.EXPORT_FINANCIAL_REPORTS)) scopes.add(AdminScope.FINANCE_PAYOUT)
        if (hasPermission(AdminPermission.VIEW_REPORTS)) scopes.add(AdminScope.REPORTS)
        if (hasPermission(AdminPermission.VIEW_SYSTEM_LOGS) || hasPermission(AdminPermission.MANAGE_STAFF_PERMISSIONS)) scopes.add(AdminScope.SYSTEM_INFRASTRUCTURE)
        if (hasPermission(AdminPermission.BROADCAST_NOTIFICATIONS) || hasPermission(AdminPermission.MANAGE_LIVE_QUIZZES)) scopes.add(AdminScope.LIVE_COMMUNITY)
        return scopes
    }
}
