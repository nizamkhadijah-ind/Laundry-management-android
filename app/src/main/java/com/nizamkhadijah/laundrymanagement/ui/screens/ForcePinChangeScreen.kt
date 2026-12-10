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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ForcePinChangeErrorType
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ForcePinChangeFormState

@Composable
fun ForcePinChangeScreen(
    business: Business,
    user: User,
    formState: ForcePinChangeFormState,
    onNewPinChange: (String) -> Unit,
    onConfirmPinChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onLogout: () -> Unit,
    onBackBlocked: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Hardware/system Back press must NEVER bypass forced first-login PIN change into App Shell.
    BackHandler(enabled = true) {
        onBackBlocked()
    }

    var showNewPin by rememberSaveable { mutableStateOf(false) }
    var showConfirmPin by rememberSaveable { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current
    val errorMessage = resolveForcePinErrorMessage(formState)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("force_pin_change_screen")
    ) {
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
            ForcePinHeroHeader(
                businessName = business.businessName,
                userName = user.displayName,
                isTabletWidth = isTabletWidth
            )

            Spacer(modifier = Modifier.height(18.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .padding(horizontal = horizontalPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp)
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
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.LockReset,
                                        contentDescription = stringResource(R.string.force_pin_card_title),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.force_pin_card_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.force_pin_card_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        HorizontalDivider(color = LaundryTheme.colors.divider)

                        val fieldColors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = LaundryTheme.colors.border,
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface
                        )

                        OutlinedTextField(
                            value = formState.newPin,
                            onValueChange = onNewPinChange,
                            enabled = !formState.isSubmitting,
                            singleLine = true,
                            label = { Text(stringResource(R.string.force_pin_new_label)) },
                            placeholder = { Text(stringResource(R.string.force_pin_new_placeholder)) },
                            visualTransformation = if (showNewPin) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { showNewPin = !showNewPin },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("force_pin_new_visibility_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (showNewPin) {
                                            Icons.Outlined.VisibilityOff
                                        } else {
                                            Icons.Outlined.Visibility
                                        },
                                        contentDescription = stringResource(R.string.cd_toggle_pin_visibility)
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.NumberPassword,
                                imeAction = ImeAction.Next
                            ),
                            colors = fieldColors,
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("force_pin_new_input")
                        )

                        OutlinedTextField(
                            value = formState.confirmPin,
                            onValueChange = onConfirmPinChange,
                            enabled = !formState.isSubmitting,
                            singleLine = true,
                            label = { Text(stringResource(R.string.force_pin_confirm_label)) },
                            placeholder = { Text(stringResource(R.string.force_pin_confirm_placeholder)) },
                            visualTransformation = if (showConfirmPin) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { showConfirmPin = !showConfirmPin },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("force_pin_confirm_visibility_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (showConfirmPin) {
                                            Icons.Outlined.VisibilityOff
                                        } else {
                                            Icons.Outlined.Visibility
                                        },
                                        contentDescription = stringResource(R.string.cd_toggle_pin_visibility)
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.NumberPassword,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    focusManager.clearFocus()
                                    onSubmit()
                                }
                            ),
                            colors = fieldColors,
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("force_pin_confirm_input")
                        )

                        if (!errorMessage.isNullOrBlank()) {
                            Surface(
                                shape = LaundryTheme.shapes.button,
                                color = LaundryTheme.colors.errorContainer,
                                border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("force_pin_error_banner")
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
                                        modifier = Modifier.testTag("force_pin_error_text")
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                onSubmit()
                            },
                            enabled = !formState.isSubmitting,
                            shape = LaundryTheme.shapes.button,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("force_pin_submit_button")
                        ) {
                            if (formState.isSubmitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .testTag("force_pin_progress"),
                                    strokeWidth = 2.5.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.force_pin_submitting_button),
                                    style = MaterialTheme.typography.titleSmall
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.force_pin_submit_button),
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onLogout,
                    enabled = !formState.isSubmitting,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("force_pin_logout_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Logout,
                        contentDescription = stringResource(R.string.force_pin_logout_button),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.force_pin_logout_button))
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ForcePinHeroHeader(
    businessName: String,
    userName: String,
    isTabletWidth: Boolean
) {
    val headerShape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(headerShape)
            .background(LaundryTheme.gradients.primary)
            .testTag("force_pin_hero_header"),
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
                .widthIn(max = 560.dp)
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
                    label = stringResource(R.string.force_pin_badge),
                    tone = StatusTone.WARNING,
                    icon = Icons.Outlined.LockReset
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.force_pin_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Text(
                    text = stringResource(R.string.force_pin_subtitle, userName, businessName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.92f)
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.26f)),
                    modifier = Modifier.testTag("force_pin_user_chip")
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
                            text = userName,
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

@Composable
private fun resolveForcePinErrorMessage(formState: ForcePinChangeFormState): String? {
    if (!formState.errorMessageOverride.isNullOrBlank()) {
        return formState.errorMessageOverride
    }
    return when (formState.errorType) {
        ForcePinChangeErrorType.INVALID_PIN_FORMAT -> stringResource(R.string.force_pin_error_invalid_format)
        ForcePinChangeErrorType.CONFIRM_PIN_MISMATCH -> stringResource(R.string.force_pin_error_mismatch)
        ForcePinChangeErrorType.SAME_AS_TEMPORARY_PIN -> stringResource(R.string.force_pin_error_same_as_temp)
        ForcePinChangeErrorType.UNAUTHENTICATED_OR_INVALID_SESSION -> stringResource(R.string.force_pin_error_session)
        ForcePinChangeErrorType.USER_INACTIVE -> stringResource(R.string.force_pin_error_inactive)
        ForcePinChangeErrorType.DATABASE_ERROR -> stringResource(R.string.force_pin_error_database)
        null -> null
    }
}
