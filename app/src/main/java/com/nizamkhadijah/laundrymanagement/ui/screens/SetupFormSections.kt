package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.SetupFieldError
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.SetupFormState

@Composable
internal fun ExistingBusinessSummaryCard(
    business: Business
) {
    SetupSectionCard(
        icon = Icons.Outlined.Storefront,
        title = stringResource(R.string.setup_existing_business_title),
        description = stringResource(R.string.setup_existing_business_note),
        modifier = Modifier.testTag("setup_existing_business_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = business.businessName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.setup_existing_owner_label, business.ownerName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!business.ownerPhone.isNullOrBlank()) {
                Text(
                    text = business.ownerPhone,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!business.businessAddress.isNullOrBlank()) {
                Text(
                    text = business.businessAddress,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = stringResource(R.string.setup_existing_timezone_label, business.businessTimezone),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BusinessIdentitySectionCard(
    formState: SetupFormState,
    onBusinessNameChange: (String) -> Unit,
    onBusinessAddressChange: (String) -> Unit,
    onBusinessTimezoneChange: (String) -> Unit
) {
    SetupSectionCard(
        icon = Icons.Outlined.Storefront,
        title = stringResource(R.string.setup_section_business_title),
        description = stringResource(R.string.setup_section_business_desc)
    ) {
        val fieldColors = setupTextFieldColors()

        OutlinedTextField(
            value = formState.businessName,
            onValueChange = onBusinessNameChange,
            enabled = !formState.isSubmitting,
            singleLine = true,
            label = { Text(stringResource(R.string.setup_business_name_label)) },
            placeholder = { Text(stringResource(R.string.setup_business_name_placeholder)) },
            isError = formState.businessNameError != null,
            supportingText = formState.businessNameError?.let { error ->
                { Text(fieldErrorMessage(error), modifier = Modifier.testTag("setup_business_name_error")) }
            },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Next
            ),
            colors = fieldColors,
            shape = LaundryTheme.shapes.button,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("setup_business_name_input")
        )

        OutlinedTextField(
            value = formState.businessAddress,
            onValueChange = onBusinessAddressChange,
            enabled = !formState.isSubmitting,
            minLines = 2,
            maxLines = 3,
            label = { Text(stringResource(R.string.setup_business_address_label)) },
            placeholder = { Text(stringResource(R.string.setup_business_address_placeholder)) },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next
            ),
            colors = fieldColors,
            shape = LaundryTheme.shapes.button,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("setup_business_address_input")
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = formState.businessTimezone,
                onValueChange = onBusinessTimezoneChange,
                enabled = !formState.isSubmitting,
                singleLine = true,
                label = { Text(stringResource(R.string.setup_business_timezone_label)) },
                isError = formState.businessTimezoneError != null,
                supportingText = {
                    val error = formState.businessTimezoneError
                    if (error != null) {
                        Text(
                            fieldErrorMessage(error),
                            modifier = Modifier.testTag("setup_business_timezone_error")
                        )
                    } else {
                        Text(stringResource(R.string.setup_business_timezone_hint))
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                colors = fieldColors,
                shape = LaundryTheme.shapes.button,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("setup_business_timezone_input")
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TimezoneQuickChip(
                    label = stringResource(R.string.setup_timezone_wib),
                    zoneId = "Asia/Jakarta",
                    currentTimezone = formState.businessTimezone,
                    enabled = !formState.isSubmitting,
                    onSelect = onBusinessTimezoneChange
                )
                TimezoneQuickChip(
                    label = stringResource(R.string.setup_timezone_wita),
                    zoneId = "Asia/Makassar",
                    currentTimezone = formState.businessTimezone,
                    enabled = !formState.isSubmitting,
                    onSelect = onBusinessTimezoneChange
                )
                TimezoneQuickChip(
                    label = stringResource(R.string.setup_timezone_wit),
                    zoneId = "Asia/Jayapura",
                    currentTimezone = formState.businessTimezone,
                    enabled = !formState.isSubmitting,
                    onSelect = onBusinessTimezoneChange
                )
            }
        }
    }
}

@Composable
private fun TimezoneQuickChip(
    label: String,
    zoneId: String,
    currentTimezone: String,
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    FilterChip(
        selected = currentTimezone.trim() == zoneId,
        onClick = { onSelect(zoneId) },
        enabled = enabled,
        label = { Text("$label · $zoneId") },
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("setup_timezone_chip_${zoneId.lowercase().replace('/', '_')}")
    )
}

@Composable
internal fun OwnerProfileSectionCard(
    formState: SetupFormState,
    onOwnerNameChange: (String) -> Unit,
    onOwnerPhoneChange: (String) -> Unit
) {
    SetupSectionCard(
        icon = Icons.Outlined.Person,
        title = stringResource(R.string.setup_section_owner_title),
        description = stringResource(R.string.setup_section_owner_desc)
    ) {
        val fieldColors = setupTextFieldColors()

        OutlinedTextField(
            value = formState.ownerName,
            onValueChange = onOwnerNameChange,
            enabled = !formState.isSubmitting,
            singleLine = true,
            label = { Text(stringResource(R.string.setup_owner_name_label)) },
            placeholder = { Text(stringResource(R.string.setup_owner_name_placeholder)) },
            isError = formState.ownerNameError != null,
            supportingText = formState.ownerNameError?.let { error ->
                { Text(fieldErrorMessage(error), modifier = Modifier.testTag("setup_owner_name_error")) }
            },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Next
            ),
            colors = fieldColors,
            shape = LaundryTheme.shapes.button,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("setup_owner_name_input")
        )

        OutlinedTextField(
            value = formState.ownerPhone,
            onValueChange = onOwnerPhoneChange,
            enabled = !formState.isSubmitting,
            singleLine = true,
            label = { Text(stringResource(R.string.setup_owner_phone_label)) },
            placeholder = { Text(stringResource(R.string.setup_owner_phone_placeholder)) },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Next
            ),
            colors = fieldColors,
            shape = LaundryTheme.shapes.button,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("setup_owner_phone_input")
        )
    }
}

@Composable
internal fun OwnerSecuritySectionCard(
    formState: SetupFormState,
    onPinChange: (String) -> Unit,
    onConfirmPinChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    var showPin by rememberSaveable { mutableStateOf(false) }
    var showConfirmPin by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val fieldColors = setupTextFieldColors()

    SetupSectionCard(
        icon = Icons.Outlined.Lock,
        title = stringResource(R.string.setup_section_security_title),
        description = stringResource(R.string.setup_section_security_desc)
    ) {
        OutlinedTextField(
            value = formState.pin,
            onValueChange = onPinChange,
            enabled = !formState.isSubmitting,
            singleLine = true,
            label = { Text(stringResource(R.string.setup_pin_label)) },
            placeholder = { Text(stringResource(R.string.setup_pin_placeholder)) },
            visualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(
                    onClick = { showPin = !showPin },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("setup_pin_visibility_toggle")
                ) {
                    Icon(
                        imageVector = if (showPin) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = stringResource(R.string.cd_toggle_pin_visibility)
                    )
                }
            },
            isError = formState.pinError != null,
            supportingText = formState.pinError?.let { error ->
                { Text(fieldErrorMessage(error), modifier = Modifier.testTag("setup_pin_error")) }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword,
                imeAction = ImeAction.Next
            ),
            colors = fieldColors,
            shape = LaundryTheme.shapes.button,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("setup_pin_input")
        )

        OutlinedTextField(
            value = formState.confirmPin,
            onValueChange = onConfirmPinChange,
            enabled = !formState.isSubmitting,
            singleLine = true,
            label = { Text(stringResource(R.string.setup_confirm_pin_label)) },
            placeholder = { Text(stringResource(R.string.setup_confirm_pin_placeholder)) },
            visualTransformation = if (showConfirmPin) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(
                    onClick = { showConfirmPin = !showConfirmPin },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("setup_confirm_pin_visibility_toggle")
                ) {
                    Icon(
                        imageVector = if (showConfirmPin) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = stringResource(R.string.cd_toggle_pin_visibility)
                    )
                }
            },
            isError = formState.confirmPinError != null,
            supportingText = formState.confirmPinError?.let { error ->
                { Text(fieldErrorMessage(error), modifier = Modifier.testTag("setup_confirm_pin_error")) }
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
                .testTag("setup_confirm_pin_input")
        )
    }
}

@Composable
private fun SetupSectionCard(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
        border = BorderStroke(1.dp, LaundryTheme.colors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = title,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = LaundryTheme.colors.divider)

            content()
        }
    }
}

@Composable
internal fun SubmitErrorBannerIfAny(submitErrorMessage: String?) {
    if (submitErrorMessage.isNullOrBlank()) return
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("setup_submit_error_banner"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = LaundryTheme.colors.errorContainer),
        border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = stringResource(R.string.cd_state_icon),
                tint = LaundryTheme.colors.onErrorContainer,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.setup_submit_error_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = LaundryTheme.colors.onErrorContainer
                )
                Text(
                    text = submitErrorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = LaundryTheme.colors.onErrorContainer
                )
            }
        }
    }
}

@Composable
internal fun SetupSubmitButton(
    isOwnerOnlyMode: Boolean,
    isSubmitting: Boolean,
    onSubmit: () -> Unit
) {
    Button(
        onClick = onSubmit,
        enabled = !isSubmitting,
        shape = LaundryTheme.shapes.button,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .minimumInteractiveComponentSize()
            .testTag("setup_submit_button")
    ) {
        if (isSubmitting) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(18.dp)
                    .testTag("setup_submit_progress"),
                strokeWidth = 2.5.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.setup_submitting_button),
                style = MaterialTheme.typography.titleSmall
            )
        } else {
            Text(
                text = stringResource(
                    if (isOwnerOnlyMode) R.string.setup_owner_submit_button else R.string.setup_submit_button
                ),
                style = MaterialTheme.typography.titleSmall
            )
        }
    }
}

@Composable
private fun setupTextFieldColors(): TextFieldColors {
    val surface = MaterialTheme.colorScheme.surface
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = LaundryTheme.colors.border,
        focusedContainerColor = surface,
        unfocusedContainerColor = surface
    )
}

@Composable
private fun fieldErrorMessage(error: SetupFieldError): String {
    return when (error) {
        SetupFieldError.BUSINESS_NAME_REQUIRED -> stringResource(R.string.setup_error_business_name_required)
        SetupFieldError.BUSINESS_TIMEZONE_INVALID -> stringResource(R.string.setup_error_business_timezone_invalid)
        SetupFieldError.OWNER_NAME_REQUIRED -> stringResource(R.string.setup_error_owner_name_required)
        SetupFieldError.PIN_INVALID_FORMAT -> stringResource(R.string.setup_error_pin_invalid)
        SetupFieldError.CONFIRM_PIN_MISMATCH -> stringResource(R.string.setup_error_confirm_pin_mismatch)
    }
}
