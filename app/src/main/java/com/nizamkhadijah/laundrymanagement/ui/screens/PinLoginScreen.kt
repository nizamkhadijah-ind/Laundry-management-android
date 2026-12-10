package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.PinLoginErrorType
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.PinLoginFormState

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.PinLockMode

@Composable
fun PinLoginScreen(
    business: Business,
    owner: User,
    loginState: PinLoginFormState,
    onDigitPress: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onConfirm: () -> Unit,
    onBackBlocked: () -> Unit = {},
    availableUsers: List<User> = listOf(owner),
    lockMode: PinLockMode = PinLockMode.COLD_START,
    onSelectUser: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Prevent hardware/system Back press from ever bypassing PIN authentication.
    BackHandler(enabled = true) {
        onBackBlocked()
    }

    val scrollState = rememberScrollState()
    val selectableUsers = availableUsers.ifEmpty { listOf(owner) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("pin_login_screen")
    ) {
        val isWideLayout = maxWidth >= 600.dp
        val isTabletWidth = maxWidth >= 600.dp
        val horizontalPadding = if (isTabletWidth) 24.dp else 16.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PinLoginHeroHeader(
                businessName = business.businessName,
                selectedUser = owner,
                lockMode = lockMode,
                isTabletWidth = isTabletWidth
            )

            Spacer(modifier = Modifier.height(18.dp))

            if (isWideLayout) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 920.dp)
                        .padding(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(0.46f),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        PinStatusCard(
                            selectedUser = owner,
                            availableUsers = selectableUsers,
                            lockMode = lockMode,
                            isVerifying = loginState.isVerifying,
                            onSelectUser = onSelectUser,
                            enteredCount = loginState.pin.length,
                            errorMessage = resolveLoginErrorMessage(loginState)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(0.54f),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        PinNumericKeypadCard(
                            isVerifying = loginState.isVerifying,
                            isConfirmEnabled = loginState.isConfirmEnabled,
                            hasDigits = loginState.pin.isNotEmpty(),
                            onDigitPress = onDigitPress,
                            onBackspace = onBackspace,
                            onClear = onClear,
                            onConfirm = onConfirm
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 480.dp)
                        .padding(horizontal = horizontalPadding),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    PinStatusCard(
                        selectedUser = owner,
                        availableUsers = selectableUsers,
                        lockMode = lockMode,
                        isVerifying = loginState.isVerifying,
                        onSelectUser = onSelectUser,
                        enteredCount = loginState.pin.length,
                        errorMessage = resolveLoginErrorMessage(loginState)
                    )

                    PinNumericKeypadCard(
                        isVerifying = loginState.isVerifying,
                        isConfirmEnabled = loginState.isConfirmEnabled,
                        hasDigits = loginState.pin.isNotEmpty(),
                        onDigitPress = onDigitPress,
                        onBackspace = onBackspace,
                        onClear = onClear,
                        onConfirm = onConfirm
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PinLoginHeroHeader(
    businessName: String,
    selectedUser: User,
    lockMode: PinLockMode,
    isTabletWidth: Boolean
) {
    val headerShape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
    val badgeLabel = when (lockMode) {
        PinLockMode.COLD_START -> stringResource(R.string.pin_login_badge)
        PinLockMode.MANUAL_LOCK,
        PinLockMode.IDLE_TIMEOUT,
        PinLockMode.BACKGROUND_TIMEOUT,
        PinLockMode.LOGGED_OUT -> stringResource(R.string.pin_lock_badge_locked)
        PinLockMode.SWITCH_USER -> stringResource(R.string.pin_lock_badge_switch)
        PinLockMode.SESSION_ERROR -> stringResource(R.string.pin_lock_badge_error)
    }
    val headerTitle = when (lockMode) {
        PinLockMode.COLD_START,
        PinLockMode.LOGGED_OUT -> stringResource(R.string.pin_login_title)
        PinLockMode.MANUAL_LOCK,
        PinLockMode.IDLE_TIMEOUT,
        PinLockMode.BACKGROUND_TIMEOUT -> stringResource(R.string.pin_lock_title_locked)
        PinLockMode.SWITCH_USER -> stringResource(R.string.pin_lock_title_switch)
        PinLockMode.SESSION_ERROR -> stringResource(R.string.pin_lock_title_error)
    }
    val headerSubtitle = when (lockMode) {
        PinLockMode.COLD_START -> stringResource(R.string.pin_login_subtitle, businessName)
        PinLockMode.MANUAL_LOCK -> stringResource(R.string.pin_lock_subtitle_manual, selectedUser.displayName)
        PinLockMode.IDLE_TIMEOUT -> stringResource(R.string.pin_lock_subtitle_idle)
        PinLockMode.BACKGROUND_TIMEOUT -> stringResource(R.string.pin_lock_subtitle_background)
        PinLockMode.SWITCH_USER -> stringResource(R.string.pin_lock_subtitle_switch)
        PinLockMode.LOGGED_OUT -> stringResource(R.string.pin_lock_subtitle_logout)
        PinLockMode.SESSION_ERROR -> stringResource(R.string.pin_lock_subtitle_error)
    }
    val roleLabel = when (selectedUser.role) {
        UserRole.OWNER -> stringResource(R.string.role_owner_label)
        UserRole.EMPLOYEE -> stringResource(R.string.role_employee_label)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(headerShape)
            .background(LaundryTheme.gradients.primary)
            .testTag("pin_login_hero_header"),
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
                .widthIn(max = 920.dp)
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
                    label = badgeLabel,
                    tone = if (lockMode == PinLockMode.SESSION_ERROR) {
                        StatusTone.ERROR
                    } else {
                        StatusTone.INFO
                    },
                    icon = when (lockMode) {
                        PinLockMode.SWITCH_USER -> Icons.Outlined.SwapHoriz
                        PinLockMode.SESSION_ERROR -> Icons.Outlined.ErrorOutline
                        else -> Icons.Outlined.Lock
                    }
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = headerTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Text(
                    text = headerSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.92f)
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.26f)),
                    modifier = Modifier.testTag("pin_login_active_user_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(
                                R.string.pin_login_user_chip,
                                selectedUser.displayName,
                                roleLabel
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PinStatusCard(
    selectedUser: User,
    availableUsers: List<User>,
    lockMode: PinLockMode,
    isVerifying: Boolean,
    onSelectUser: (String) -> Unit,
    enteredCount: Int,
    errorMessage: String?
) {
    val dotsDescription = stringResource(R.string.pin_login_dots_cd, enteredCount)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
        border = BorderStroke(1.dp, LaundryTheme.colors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (availableUsers.size > 1 || lockMode == PinLockMode.SWITCH_USER) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pin_login_user_selector"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.pin_login_select_user_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        availableUsers.forEach { user ->
                            val isSelected = user.id == selectedUser.id
                            val roleLabel = when (user.role) {
                                UserRole.OWNER -> stringResource(R.string.role_owner_label)
                                UserRole.EMPLOYEE -> stringResource(R.string.role_employee_label)
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectUser(user.id) },
                                enabled = !isVerifying,
                                label = {
                                    Text(
                                        text = "${user.displayName} ($roleLabel)",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("pin_user_option_${user.id}")
                            )
                        }
                    }
                    if (availableUsers.size <= 1 && lockMode == PinLockMode.SWITCH_USER) {
                        Text(
                            text = stringResource(R.string.pin_login_single_user_switch_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("pin_login_single_user_hint")
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.pin_login_prompt),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .semantics(mergeDescendants = true) {
                        contentDescription = dotsDescription
                    }
                    .testTag("pin_login_dots_display")
            ) {
                repeat(PinHasher.PIN_LENGTH) { index ->
                    val isFilled = index < enteredCount
                    Surface(
                        shape = CircleShape,
                        color = if (isFilled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = BorderStroke(
                            width = 1.5.dp,
                            color = if (isFilled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                LaundryTheme.colors.border
                            }
                        ),
                        modifier = Modifier
                            .size(18.dp)
                            .testTag("pin_dot_$index")
                    ) {}
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = LaundryTheme.shapes.button,
                    color = LaundryTheme.colors.errorContainer,
                    border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pin_login_error_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = stringResource(R.string.cd_state_icon),
                            tint = LaundryTheme.colors.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = LaundryTheme.colors.onErrorContainer,
                            modifier = Modifier.testTag("pin_login_error_text")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PinNumericKeypadCard(
    isVerifying: Boolean,
    isConfirmEnabled: Boolean,
    hasDigits: Boolean,
    onDigitPress: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onConfirm: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
        border = BorderStroke(1.dp, LaundryTheme.colors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val digitRows = listOf(
                listOf('1', '2', '3'),
                listOf('4', '5', '6'),
                listOf('7', '8', '9')
            )

            digitRows.forEach { rowDigits ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowDigits.forEach { digit ->
                        PinDigitButton(
                            digit = digit,
                            enabled = !isVerifying,
                            onClick = { onDigitPress(digit) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val clearDescription = stringResource(R.string.pin_login_cd_clear)
                OutlinedButton(
                    onClick = onClear,
                    enabled = !isVerifying && hasDigits,
                    shape = LaundryTheme.shapes.button,
                    border = BorderStroke(1.dp, LaundryTheme.colors.border),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 54.dp)
                        .minimumInteractiveComponentSize()
                        .semantics {
                            contentDescription = clearDescription
                        }
                        .testTag("pin_keypad_clear")
                ) {
                    Text(
                        text = stringResource(R.string.pin_login_clear),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }

                PinDigitButton(
                    digit = '0',
                    enabled = !isVerifying,
                    onClick = { onDigitPress('0') },
                    modifier = Modifier.weight(1f)
                )

                FilledTonalButton(
                    onClick = onBackspace,
                    enabled = !isVerifying && hasDigits,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 54.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("pin_keypad_backspace")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Backspace,
                        contentDescription = stringResource(R.string.pin_login_cd_backspace),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = onConfirm,
                enabled = isConfirmEnabled,
                shape = LaundryTheme.shapes.button,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("pin_login_confirm_button")
            ) {
                if (isVerifying) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(18.dp)
                            .testTag("pin_login_progress"),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.pin_login_verifying),
                        style = MaterialTheme.typography.titleSmall
                    )
                } else {
                    Text(
                        text = stringResource(R.string.pin_login_confirm),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun PinDigitButton(
    digit: Char,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = LaundryTheme.shapes.button,
        modifier = modifier
            .heightIn(min = 54.dp)
            .minimumInteractiveComponentSize()
            .testTag("pin_keypad_$digit")
    ) {
        Text(
            text = digit.toString(),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
        )
    }
}

@Composable
private fun resolveLoginErrorMessage(loginState: PinLoginFormState): String? {
    if (!loginState.errorMessageOverride.isNullOrBlank()) {
        return loginState.errorMessageOverride
    }
    return when (loginState.errorType) {
        PinLoginErrorType.INVALID_PIN_FORMAT -> stringResource(R.string.pin_login_error_invalid_format)
        PinLoginErrorType.INVALID_CREDENTIALS -> stringResource(R.string.pin_login_error_invalid_credentials)
        PinLoginErrorType.USER_INACTIVE -> stringResource(R.string.pin_login_error_user_inactive)
        PinLoginErrorType.REAUTHENTICATION_UPGRADE_REQUIRED -> stringResource(R.string.pin_login_error_upgrade_required)
        PinLoginErrorType.UNRECOGNIZED_HASH_FORMAT -> stringResource(R.string.pin_login_error_unrecognized_hash)
        PinLoginErrorType.DEVICE_REVOKED -> stringResource(R.string.pin_login_error_device_revoked)
        PinLoginErrorType.DEVICE_REPLACED -> stringResource(R.string.pin_login_error_device_replaced)
        PinLoginErrorType.SESSION_ENDED -> stringResource(R.string.pin_login_error_session_ended)
        PinLoginErrorType.DATABASE_ERROR -> stringResource(R.string.pin_login_error_database)
        null -> null
    }
}
