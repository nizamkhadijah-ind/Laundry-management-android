package com.nizamkhadijah.laundrymanagement.debuglicense

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nizamkhadijah.laundrymanagement.BuildConfig
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.license.AppPinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseVerificationService
import com.nizamkhadijah.laundrymanagement.domain.license.H2LocalLicenseStatusCategory
import com.nizamkhadijah.laundrymanagement.domain.license.H2PinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.ui.components.SectionHeader
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

internal object DebugH2LicenseFeature {
    const val isAvailable: Boolean = true

    fun createVerifierRegistry(
        productionRegistry: AppPinnedPublicKeyRegistry
    ): H2PinnedPublicKeyRegistry = DebugCompositePinnedPublicKeyRegistry(
        productionRegistry = productionRegistry,
        debugKeyRegistry = DebugTestLicenseKeyManager.shared
    )

    @Composable
    fun MoreEntryCard(
        onClick: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionHeader(
                title = stringResource(R.string.debug_dev_tools_section),
                trailingLabel = stringResource(R.string.debug_sqlite_entry_badge)
            )
            Card(
                onClick = onClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("more_developer_tools_button"),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Build,
                                contentDescription = stringResource(R.string.debug_dev_tools_title),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.debug_dev_tools_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.debug_dev_tools_entry_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    StatusIndicator(
                        label = stringResource(R.string.debug_sqlite_entry_badge),
                        tone = StatusTone.INFO
                    )

                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.debug_dev_tools_title),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }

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
        var isTestLicenseOpen by rememberSaveable { mutableStateOf(false) }

        val verifierRegistry = remember {
            createVerifierRegistry(
                AppPinnedPublicKeyRegistry.fromConfiguration(BuildConfig.H2_PINNED_PUBLIC_KEYS)
            )
        }

        val issuerProvider = remember(
            databaseProvider,
            h2LicenseVerificationServiceProvider,
            h2JcsCanonicalizerProvider,
            databaseOperationCoordinatorProvider,
            verifierRegistry,
            ioDispatcher
        ) {
            {
                val db = databaseProvider()
                val verification = h2LicenseVerificationServiceProvider()
                val jcs = h2JcsCanonicalizerProvider()
                if (db != null && verification != null && jcs != null) {
                    DebugTestLicenseIssuer(
                        database = db,
                        h2LicenseVerificationService = verification,
                        jcsCanonicalizer = jcs,
                        keyManager = DebugTestLicenseKeyManager.shared,
                        verifierRegistry = verifierRegistry,
                        ioDispatcher = ioDispatcher,
                        databaseOperationCoordinator = databaseOperationCoordinatorProvider()
                    )
                } else {
                    null
                }
            }
        }

        val testLicenseViewModel: DebugTestLicenseViewModel = viewModel(
            factory = DebugTestLicenseViewModel.Factory(
                issuerProvider = issuerProvider,
                onLicenseStateChanged = onLicenseStateChanged
            )
        )
        val uiState by testLicenseViewModel.uiState.collectAsStateWithLifecycle()

        LaunchedEffect(activeBusinessId, isTestLicenseOpen) {
            testLicenseViewModel.refresh(activeBusinessId)
        }

        if (isTestLicenseOpen) {
            DebugTestLicenseScreenContent(
                uiState = uiState,
                onIssueAndVerify = {
                    onUserInteraction()
                    testLicenseViewModel.issueAndVerifyTestLicense(activeBusinessId)
                },
                onClose = {
                    onUserInteraction()
                    isTestLicenseOpen = false
                },
                modifier = modifier
            )
        } else {
            DeveloperToolsScreenContent(
                uiState = uiState,
                onOpenTestLicense = {
                    onUserInteraction()
                    isTestLicenseOpen = true
                },
                onClose = {
                    onUserInteraction()
                    onClose()
                },
                modifier = modifier
            )
        }
    }
}

@Composable
internal fun DeveloperToolsScreenContent(
    uiState: DebugTestLicenseUiState,
    onOpenTestLicense: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = true) {
        onClose()
    }

    val (badgeLabel, badgeTone) = statusBadgeForSnapshot(uiState)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("developer_tools_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("developer_tools_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.debug_dev_tools_back_cd),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.debug_dev_tools_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.testTag("developer_tools_title")
                    )
                    Text(
                        text = stringResource(R.string.debug_dev_tools_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusIndicator(
                    label = stringResource(R.string.debug_sqlite_entry_badge),
                    tone = StatusTone.INFO
                )
            }

            Surface(
                color = LaundryTheme.colors.infoContainer,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Science,
                        contentDescription = stringResource(R.string.debug_dev_tools_notice_title),
                        tint = LaundryTheme.colors.onInfoContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.debug_dev_tools_notice_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = LaundryTheme.colors.onInfoContainer
                        )
                        Text(
                            text = stringResource(R.string.debug_dev_tools_notice_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = LaundryTheme.colors.onInfoContainer
                        )
                    }
                }
            }

            Card(
                onClick = onOpenTestLicense,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("dev_tools_test_license_button"),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Key,
                                contentDescription = stringResource(R.string.debug_test_license_title),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.debug_test_license_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.debug_test_license_entry_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    StatusIndicator(
                        label = badgeLabel,
                        tone = badgeTone
                    )

                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.debug_test_license_title),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun DebugTestLicenseScreenContent(
    uiState: DebugTestLicenseUiState,
    onIssueAndVerify: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = true) {
        onClose()
    }

    val snapshot = uiState.snapshot
    val business = snapshot.business
    val (statusLabel, statusTone) = statusBadgeForSnapshot(uiState)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("debug_test_license_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("debug_test_license_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.debug_test_license_back_cd),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.debug_test_license_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.testTag("debug_test_license_title")
                    )
                    Text(
                        text = stringResource(R.string.debug_test_license_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusIndicator(
                    label = stringResource(R.string.debug_sqlite_entry_badge),
                    tone = StatusTone.INFO
                )
            }

            // 1. Informasi bahwa fitur hanya untuk pengujian Debug
            Surface(
                color = LaundryTheme.colors.warningContainer,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, LaundryTheme.colors.warning.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("debug_test_license_warning_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Science,
                        contentDescription = stringResource(R.string.debug_test_license_warning_title),
                        tint = LaundryTheme.colors.onWarningContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.debug_test_license_warning_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = LaundryTheme.colors.onWarningContainer
                        )
                        Text(
                            text = stringResource(R.string.debug_test_license_warning_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = LaundryTheme.colors.onWarningContainer
                        )
                    }
                }
            }

            // 2. Identitas usaha lokal dari database (tanpa input bebas)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("debug_test_license_business_card"),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.debug_test_license_business_section),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (business == null) {
                        Text(
                            text = stringResource(R.string.debug_test_license_business_missing),
                            style = MaterialTheme.typography.bodySmall,
                            color = LaundryTheme.colors.error
                        )
                    } else {
                        DetailRow(
                            label = stringResource(R.string.debug_test_license_business_name_label),
                            value = business.businessName
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DetailRow(
                            label = stringResource(R.string.debug_test_license_business_id_label),
                            value = business.id,
                            monospace = true
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DetailRow(
                            label = stringResource(R.string.debug_test_license_business_status_label),
                            value = business.businessStatus
                        )
                    }
                }
            }

            // 3 & 4. Status lisensi uji saat ini dan masa berlakunya
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("debug_test_license_status_card"),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VerifiedUser,
                                contentDescription = stringResource(R.string.debug_test_license_status_section),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.debug_test_license_status_section),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        StatusIndicator(
                            label = statusLabel,
                            tone = statusTone,
                            modifier = Modifier.testTag("debug_test_license_status_badge")
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DetailRow(
                        label = stringResource(R.string.debug_test_license_current_status_label),
                        value = statusLabel
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DetailRow(
                        label = stringResource(R.string.debug_test_license_valid_until_label),
                        value = snapshot.cachedValidUntilMillis?.let {
                            M2Formatting.formatTimestamp(it)
                        } ?: stringResource(R.string.placeholder_value_dash)
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DetailRow(
                        label = stringResource(R.string.debug_test_license_offline_until_label),
                        value = snapshot.verifiedEntitlement?.effectiveOfflineExpiresAt?.let {
                            M2Formatting.formatTimestamp(it)
                        } ?: stringResource(R.string.placeholder_value_dash)
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DetailRow(
                        label = stringResource(R.string.debug_test_license_version_label),
                        value = snapshot.verifiedEntitlement?.let {
                            "v${it.licenseVersion} (${it.orderCreateMode.name})"
                        } ?: snapshot.cachedLicenseVersion?.let { "v$it" }
                            ?: stringResource(R.string.placeholder_value_dash)
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DetailRow(
                        label = stringResource(R.string.debug_test_license_key_id_label),
                        value = snapshot.cachedSigningKeyId
                            ?: snapshot.activeDebugKeyId.ifBlank { stringResource(R.string.placeholder_value_dash) },
                        monospace = true
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DetailRow(
                        label = stringResource(R.string.debug_test_license_keystore_label),
                        value = if (snapshot.keystoreError == null) {
                            stringResource(R.string.debug_test_license_backend_keystore)
                        } else {
                            stringResource(
                                R.string.debug_test_license_backend_keystore_failed,
                                snapshot.keystoreError
                            )
                        }
                    )
                }
            }

            // 5. Tombol Buat & Pasang Lisensi Uji
            Button(
                onClick = onIssueAndVerify,
                enabled = uiState.canIssue,
                shape = LaundryTheme.shapes.button,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("debug_issue_test_license_button")
            ) {
                if (uiState.isIssuing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.debug_test_license_issuing_button))
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = stringResource(R.string.debug_test_license_issue_button),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.debug_test_license_issue_button))
                }
            }

            // 6. Hasil proses provisioning dan verifikasi
            when (val feedback = uiState.feedback) {
                is DebugProvisioningFeedback.Success -> {
                    Surface(
                        color = LaundryTheme.colors.successContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, LaundryTheme.colors.success.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("debug_test_license_result_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircleOutline,
                                contentDescription = stringResource(R.string.debug_test_license_result_success_title),
                                tint = LaundryTheme.colors.onSuccessContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.debug_test_license_result_success_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = LaundryTheme.colors.onSuccessContainer
                                )
                                Text(
                                    text = stringResource(
                                        R.string.debug_test_license_result_success_body,
                                        feedback.businessName,
                                        feedback.businessId,
                                        feedback.modeName,
                                        feedback.licenseVersion
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LaundryTheme.colors.onSuccessContainer
                                )
                            }
                        }
                    }
                }
                is DebugProvisioningFeedback.Failure -> {
                    Surface(
                        color = LaundryTheme.colors.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("debug_test_license_result_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = stringResource(R.string.debug_test_license_result_error_title),
                                tint = LaundryTheme.colors.onErrorContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.debug_test_license_result_error_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = LaundryTheme.colors.onErrorContainer
                                )
                                Text(
                                    text = feedback.reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LaundryTheme.colors.onErrorContainer
                                )
                            }
                        }
                    }
                }
                null -> Unit
            }
        }
    }
}

@Composable
private fun statusBadgeForSnapshot(uiState: DebugTestLicenseUiState): Pair<String, StatusTone> {
    if (uiState.isLoading) {
        return stringResource(R.string.debug_test_license_status_loading) to StatusTone.NEUTRAL
    }
    return when (uiState.snapshot.statusCategory) {
        H2LocalLicenseStatusCategory.NOT_AVAILABLE ->
            stringResource(R.string.debug_test_license_status_not_available) to StatusTone.WARNING
        H2LocalLicenseStatusCategory.VALID ->
            stringResource(R.string.debug_test_license_status_valid) to StatusTone.SUCCESS
        H2LocalLicenseStatusCategory.EXPIRED ->
            stringResource(R.string.debug_test_license_status_expired) to StatusTone.ERROR
        H2LocalLicenseStatusCategory.REVOKED_OR_SUSPENDED ->
            stringResource(R.string.debug_test_license_status_revoked) to StatusTone.ERROR
        H2LocalLicenseStatusCategory.INVALID ->
            stringResource(R.string.debug_test_license_status_invalid) to StatusTone.ERROR
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    monospace: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = if (monospace) {
                MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f)
        )
    }
}
