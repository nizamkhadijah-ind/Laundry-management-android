package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.ui.components.ErrorStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.LoadingStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.SetupFormState

@Composable
fun StartupLoadingScreen(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp)
            .testTag("startup_loading_screen"),
        contentAlignment = Alignment.Center
    ) {
        LoadingStateCard(
            message = stringResource(R.string.startup_loading_title),
            description = stringResource(R.string.startup_loading_desc),
            modifier = Modifier.widthIn(max = 460.dp)
        )
    }
}

@Composable
fun StartupErrorScreen(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp)
            .testTag("startup_error_screen"),
        contentAlignment = Alignment.Center
    ) {
        ErrorStateCard(
            title = stringResource(R.string.startup_error_title),
            description = message.ifBlank { stringResource(R.string.startup_error_desc) },
            retryLabel = stringResource(R.string.state_error_retry),
            onRetry = onRetry,
            modifier = Modifier.widthIn(max = 480.dp)
        )
    }
}

@Composable
fun SetupScreen(
    formState: SetupFormState,
    existingBusiness: Business?,
    onBusinessNameChange: (String) -> Unit,
    onBusinessAddressChange: (String) -> Unit,
    onBusinessTimezoneChange: (String) -> Unit,
    onOwnerNameChange: (String) -> Unit,
    onOwnerPhoneChange: (String) -> Unit,
    onPinChange: (String) -> Unit,
    onConfirmPinChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isOwnerOnlyMode = existingBusiness != null
    val scrollState = rememberScrollState()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("setup_screen")
    ) {
        val isWideTablet = maxWidth >= 840.dp
        val isTabletWidth = maxWidth >= 600.dp
        val horizontalPadding = if (isTabletWidth) 24.dp else 16.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .imePadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SetupHeroHeader(
                title = stringResource(
                    if (isOwnerOnlyMode) R.string.setup_owner_only_title else R.string.setup_full_title
                ),
                subtitle = stringResource(
                    if (isOwnerOnlyMode) R.string.setup_owner_only_subtitle else R.string.setup_full_subtitle
                ),
                isTabletWidth = isTabletWidth
            )

            Spacer(modifier = Modifier.height(18.dp))

            if (isWideTablet) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 1040.dp)
                        .padding(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(0.42f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (existingBusiness != null) {
                            ExistingBusinessSummaryCard(business = existingBusiness)
                        } else {
                            BusinessIdentitySectionCard(
                                formState = formState,
                                onBusinessNameChange = onBusinessNameChange,
                                onBusinessAddressChange = onBusinessAddressChange,
                                onBusinessTimezoneChange = onBusinessTimezoneChange
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(0.58f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (!isOwnerOnlyMode) {
                            OwnerProfileSectionCard(
                                formState = formState,
                                onOwnerNameChange = onOwnerNameChange,
                                onOwnerPhoneChange = onOwnerPhoneChange
                            )
                        }
                        OwnerSecuritySectionCard(
                            formState = formState,
                            onPinChange = onPinChange,
                            onConfirmPinChange = onConfirmPinChange,
                            onSubmit = onSubmit
                        )
                        SubmitErrorBannerIfAny(formState.submitErrorMessage)
                        SetupSubmitButton(
                            isOwnerOnlyMode = isOwnerOnlyMode,
                            isSubmitting = formState.isSubmitting,
                            onSubmit = onSubmit
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .padding(horizontal = horizontalPadding),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (existingBusiness != null) {
                        ExistingBusinessSummaryCard(business = existingBusiness)
                    } else {
                        BusinessIdentitySectionCard(
                            formState = formState,
                            onBusinessNameChange = onBusinessNameChange,
                            onBusinessAddressChange = onBusinessAddressChange,
                            onBusinessTimezoneChange = onBusinessTimezoneChange
                        )
                        OwnerProfileSectionCard(
                            formState = formState,
                            onOwnerNameChange = onOwnerNameChange,
                            onOwnerPhoneChange = onOwnerPhoneChange
                        )
                    }

                    OwnerSecuritySectionCard(
                        formState = formState,
                        onPinChange = onPinChange,
                        onConfirmPinChange = onConfirmPinChange,
                        onSubmit = onSubmit
                    )

                    SubmitErrorBannerIfAny(formState.submitErrorMessage)

                    SetupSubmitButton(
                        isOwnerOnlyMode = isOwnerOnlyMode,
                        isSubmitting = formState.isSubmitting,
                        onSubmit = onSubmit
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SetupHeroHeader(
    title: String,
    subtitle: String,
    isTabletWidth: Boolean
) {
    val headerShape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(headerShape)
            .background(LaundryTheme.gradients.primary)
            .testTag("setup_hero_header"),
        contentAlignment = Alignment.TopCenter
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawCircle(
                color = Color.White.copy(alpha = 0.08f),
                radius = size.maxDimension * 0.28f,
                center = Offset(x = size.width * 0.90f, y = size.height * 0.16f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.05f),
                radius = size.maxDimension * 0.20f,
                center = Offset(x = size.width * 0.10f, y = size.height * 0.95f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 1040.dp)
                .statusBarsPadding()
                .padding(
                    horizontal = if (isTabletWidth) 24.dp else 20.dp,
                    vertical = 18.dp
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.White.copy(alpha = 0.20f),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.LocalLaundryService,
                                contentDescription = stringResource(R.string.cd_app_logo),
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                StatusIndicator(
                    label = stringResource(R.string.setup_header_badge),
                    tone = StatusTone.INFO
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.90f)
                )
            }
        }
    }
}
