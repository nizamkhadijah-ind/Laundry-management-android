package com.nizamkhadijah.laundrymanagement.debuglicense

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.license.AppPinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseVerificationService
import com.nizamkhadijah.laundrymanagement.domain.license.H2PinnedPublicKeyRegistry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Release stub for Developer Tools / H2 Debug Test License provisioning.
 *
 * Security invariants:
 * - No Debug test license issuer, key generator, claims signer, or test public key exists in Release.
 * - [createVerifierRegistry] returns the production pinned-key registry unmodified so Release
 *   strictly rejects any license signed by a Debug test key.
 */
internal object DebugH2LicenseFeature {
    const val isAvailable: Boolean = false

    fun createVerifierRegistry(
        productionRegistry: AppPinnedPublicKeyRegistry
    ): H2PinnedPublicKeyRegistry = productionRegistry

    @Suppress("UNUSED_PARAMETER")
    @Composable
    fun MoreEntryCard(
        onClick: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        // Excluded in Release builds.
    }

    @Suppress("UNUSED_PARAMETER")
    @Composable
    fun Host(
        activeBusinessId: String?,
        databaseProvider: () -> AppDatabase?,
        h2LicenseVerificationServiceProvider: () -> H2LicenseVerificationService?,
        h2JcsCanonicalizerProvider: () -> H2JcsCanonicalizer?,
        onLicenseStateChanged: () -> Unit,
        onClose: () -> Unit,
        onUserInteraction: () -> Unit = {},
        databaseOperationCoordinatorProvider: () -> DatabaseOperationCoordinator? = { null },
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        modifier: Modifier = Modifier
    ) {
        // Excluded in Release builds.
    }
}
