package com.nizamkhadijah.laundrymanagement.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalLaundryService
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSession
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus

enum class MainDestination(
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    BERANDA(
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_beranda"
    ),
    PESANAN(
        labelRes = R.string.nav_orders,
        selectedIcon = Icons.Filled.LocalLaundryService,
        unselectedIcon = Icons.Outlined.LocalLaundryService,
        testTag = "nav_pesanan"
    ),
    PELANGGAN(
        labelRes = R.string.nav_customers,
        selectedIcon = Icons.Filled.People,
        unselectedIcon = Icons.Outlined.People,
        testTag = "nav_pelanggan"
    ),
    KEUANGAN(
        labelRes = R.string.nav_finance,
        selectedIcon = Icons.Filled.AccountBalanceWallet,
        unselectedIcon = Icons.Outlined.AccountBalanceWallet,
        testTag = "nav_keuangan"
    ),
    LAINNYA(
        labelRes = R.string.nav_more,
        selectedIcon = Icons.Filled.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_lainnya"
    )
}

fun canAccessFinance(
    activeUser: User?,
    activeSession: UserSession?
): Boolean {
    if (activeUser == null || activeSession == null) return false
    if (activeUser.id.isBlank() || activeUser.businessId.isBlank()) return false
    if (activeSession.id.isBlank() || activeSession.userId.isBlank() || activeSession.businessId.isBlank()) return false
    if (activeUser.role != UserRole.OWNER || activeUser.status != UserStatus.ACTIVE) return false
    if (activeSession.status != UserSessionStatus.ACTIVE) return false
    if (activeSession.userId != activeUser.id) return false
    if (activeSession.businessId != activeUser.businessId) return false
    return true
}

fun visibleDestinationsFor(
    activeUser: User?,
    activeSession: UserSession?
): List<MainDestination> {
    val financeAllowed = canAccessFinance(activeUser, activeSession)
    return MainDestination.entries.filter { destination ->
        destination != MainDestination.KEUANGAN || financeAllowed
    }
}

fun resolveGuardedDestination(
    requestedDestination: MainDestination,
    isFinanceAllowed: Boolean
): MainDestination {
    return if (requestedDestination == MainDestination.KEUANGAN && !isFinanceAllowed) {
        MainDestination.BERANDA
    } else {
        requestedDestination
    }
}
