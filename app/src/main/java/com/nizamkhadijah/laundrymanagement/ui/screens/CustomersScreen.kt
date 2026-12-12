package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.customer.FinishingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.FragrancePreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.WashHandlingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.model.Customer
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUp
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNote
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreference
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatusFilter
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.ErrorStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.LoadingStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CreditLimitMode
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerCrmTab
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerManagementUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FollowUpDuePreset

@Composable
fun CustomersScreen(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    activeUser: User? = null,
    uiState: CustomerManagementUiState = CustomerManagementUiState(),
    onEnsureLoaded: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onStatusFilterSelect: (CustomerStatusFilter) -> Unit = {},
    onLoadMore: () -> Unit = {},
    onSelectCustomer: (String) -> Unit = {},
    onCloseDetail: () -> Unit = {},
    onRetryDetail: () -> Unit = {},
    onOpenCreateCustomer: () -> Unit = {},
    onOpenEditCustomer: (Customer) -> Unit = {},
    onCustomerFormNameChange: (String) -> Unit = {},
    onCustomerFormPhoneChange: (String) -> Unit = {},
    onCustomerFormAddressChange: (String) -> Unit = {},
    onCustomerFormNotesChange: (String) -> Unit = {},
    onCustomerFormCreditModeChange: (CreditLimitMode) -> Unit = {},
    onCustomerFormCreditAmountChange: (String) -> Unit = {},
    onCustomerFormCreditReasonChange: (String) -> Unit = {},
    onOpenDuplicateCandidate: (String) -> Unit = {},
    onSubmitCustomerForm: () -> Unit = {},
    onDismissCustomerForm: () -> Unit = {},
    onRequestArchiveOrReactivate: (Customer) -> Unit = {},
    onConfirmStatusChange: () -> Unit = {},
    onDismissStatusConfirm: () -> Unit = {},
    onOpenCreditLimitDialog: (Customer) -> Unit = {},
    onCreditLimitModeChange: (CreditLimitMode) -> Unit = {},
    onCreditLimitAmountChange: (String) -> Unit = {},
    onCreditLimitReasonChange: (String) -> Unit = {},
    onSubmitCreditLimit: () -> Unit = {},
    onDismissCreditLimit: () -> Unit = {},
    onSelectCrmTab: (CustomerCrmTab) -> Unit = {},
    onOpenAddNote: (String) -> Unit = {},
    onOpenEditNote: (CustomerNote) -> Unit = {},
    onNoteTypeChange: (CustomerNoteType) -> Unit = {},
    onNoteContentChange: (String) -> Unit = {},
    onSubmitNote: () -> Unit = {},
    onDismissNote: () -> Unit = {},
    onArchiveNote: (CustomerNote) -> Unit = {},
    onDeleteNote: (CustomerNote) -> Unit = {},
    onConfirmDeleteNote: () -> Unit = {},
    onDismissDeleteNote: () -> Unit = {},
    onOpenOperationalPreferences: (String) -> Unit = {},
    onSelectAromaPreference: (FragrancePreferenceOption) -> Unit = {},
    onToggleWashHandlingPreference: (WashHandlingPreferenceOption) -> Unit = {},
    onSelectFinishingPreference: (FinishingPreferenceOption) -> Unit = {},
    onSpecialNotesPreferenceChange: (String) -> Unit = {},
    onSubmitPreference: () -> Unit = {},
    onDismissPreference: () -> Unit = {},
    onDeletePreference: (CustomerPreference) -> Unit = {},
    onOpenAddFollowUp: (String) -> Unit = {},
    onFollowUpTypeChange: (CustomerFollowUpType) -> Unit = {},
    onFollowUpDescriptionChange: (String) -> Unit = {},
    onFollowUpDuePresetChange: (FollowUpDuePreset) -> Unit = {},
    onFollowUpAssigneeChange: (String?) -> Unit = {},
    onSubmitFollowUp: () -> Unit = {},
    onDismissFollowUp: () -> Unit = {},
    onCompleteFollowUp: (CustomerFollowUp) -> Unit = {},
    onCancelFollowUp: (CustomerFollowUp) -> Unit = {},
    onDismissFeedback: () -> Unit = {}
) {
    LaunchedEffect(activeUser?.id) {
        onEnsureLoaded()
    }

    CustomerFormDialog(
        state = uiState.customerForm,
        onNameChange = onCustomerFormNameChange,
        onPhoneChange = onCustomerFormPhoneChange,
        onAddressChange = onCustomerFormAddressChange,
        onNotesChange = onCustomerFormNotesChange,
        onCreditModeChange = onCustomerFormCreditModeChange,
        onCreditAmountChange = onCustomerFormCreditAmountChange,
        onCreditReasonChange = onCustomerFormCreditReasonChange,
        onOpenDuplicate = onOpenDuplicateCandidate,
        onSubmit = onSubmitCustomerForm,
        onDismiss = onDismissCustomerForm
    )

    CreditLimitEditDialog(
        state = uiState.creditLimitDialog,
        onModeChange = onCreditLimitModeChange,
        onAmountChange = onCreditLimitAmountChange,
        onReasonChange = onCreditLimitReasonChange,
        onSubmit = onSubmitCreditLimit,
        onDismiss = onDismissCreditLimit
    )

    CustomerStatusConfirmDialog(
        state = uiState.statusConfirmDialog,
        onConfirm = onConfirmStatusChange,
        onDismiss = onDismissStatusConfirm
    )

    CustomerNoteFormDialog(
        state = uiState.noteForm,
        onTypeChange = onNoteTypeChange,
        onContentChange = onNoteContentChange,
        onSubmit = onSubmitNote,
        onDismiss = onDismissNote
    )

    CustomerNoteDeleteConfirmDialog(
        state = uiState.noteDeleteDialog,
        onConfirm = onConfirmDeleteNote,
        onDismiss = onDismissDeleteNote
    )

    CustomerPreferenceFormDialog(
        state = uiState.preferenceForm,
        onSelectAroma = onSelectAromaPreference,
        onToggleWashHandling = onToggleWashHandlingPreference,
        onSelectFinishing = onSelectFinishingPreference,
        onSpecialNotesChange = onSpecialNotesPreferenceChange,
        onSubmit = onSubmitPreference,
        onDismiss = onDismissPreference
    )

    CustomerFollowUpFormDialog(
        state = uiState.followUpForm,
        assignableStaff = uiState.selectedDetail?.assignableStaff.orEmpty(),
        onTypeChange = onFollowUpTypeChange,
        onDescriptionChange = onFollowUpDescriptionChange,
        onDuePresetChange = onFollowUpDuePresetChange,
        onAssigneeChange = onFollowUpAssigneeChange,
        onSubmit = onSubmitFollowUp,
        onDismiss = onDismissFollowUp
    )

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val isWideTablet = maxWidth >= 840.dp

        if (isWideTablet && !uiState.isPermissionDenied) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1240.dp)
            ) {
                CustomerListPane(
                    searchQuery = searchQuery,
                    onSearchQueryChange = onSearchQueryChange,
                    uiState = uiState,
                    isWideTablet = true,
                    onRefresh = onRefresh,
                    onStatusFilterSelect = onStatusFilterSelect,
                    onLoadMore = onLoadMore,
                    onSelectCustomer = onSelectCustomer,
                    onOpenCreateCustomer = onOpenCreateCustomer,
                    onDismissFeedback = onDismissFeedback,
                    modifier = Modifier
                        .weight(0.46f)
                        .fillMaxHeight()
                )
                VerticalDivider(color = LaundryTheme.colors.border)
                Box(
                    modifier = Modifier
                        .weight(0.54f)
                        .fillMaxHeight()
                ) {
                    if (uiState.selectedCustomerId != null) {
                        CustomerDetailPane(
                            uiState = uiState,
                            showBackButton = false,
                            onBack = onCloseDetail,
                            onRetry = onRetryDetail,
                            onEditProfile = onOpenEditCustomer,
                            onToggleArchive = onRequestArchiveOrReactivate,
                            onEditCreditLimit = onOpenCreditLimitDialog,
                            onSelectCrmTab = onSelectCrmTab,
                            onAddNote = onOpenAddNote,
                            onEditNote = onOpenEditNote,
                            onArchiveNote = onArchiveNote,
                            onOpenOperationalPreferences = onOpenOperationalPreferences,
                            onDeletePreference = onDeletePreference,
                            onAddFollowUp = onOpenAddFollowUp,
                            onCompleteFollowUp = onCompleteFollowUp,
                            onCancelFollowUp = onCancelFollowUp,
                             onDeleteNote = onDeleteNote
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            EmptyStateCard(
                                title = stringResource(R.string.customer_detail_title),
                                description = stringResource(R.string.customers_m2_subtitle),
                                icon = Icons.Outlined.People
                            )
                        }
                    }
                }
            }
        } else {
            if (uiState.selectedCustomerId != null && !uiState.isPermissionDenied) {
                CustomerDetailPane(
                    uiState = uiState,
                    showBackButton = true,
                    onBack = onCloseDetail,
                    onRetry = onRetryDetail,
                    onEditProfile = onOpenEditCustomer,
                    onToggleArchive = onRequestArchiveOrReactivate,
                    onEditCreditLimit = onOpenCreditLimitDialog,
                    onSelectCrmTab = onSelectCrmTab,
                    onAddNote = onOpenAddNote,
                    onEditNote = onOpenEditNote,
                    onArchiveNote = onArchiveNote,
                    onOpenOperationalPreferences = onOpenOperationalPreferences,
                    onDeletePreference = onDeletePreference,
                    onAddFollowUp = onOpenAddFollowUp,
                    onCompleteFollowUp = onCompleteFollowUp,
                    onCancelFollowUp = onCancelFollowUp,
                             onDeleteNote = onDeleteNote
                )
            } else {
                CustomerListPane(
                    searchQuery = searchQuery,
                    onSearchQueryChange = onSearchQueryChange,
                    uiState = uiState,
                    isWideTablet = isWideTablet,
                    onRefresh = onRefresh,
                    onStatusFilterSelect = onStatusFilterSelect,
                    onLoadMore = onLoadMore,
                    onSelectCustomer = onSelectCustomer,
                    onOpenCreateCustomer = onOpenCreateCustomer,
                    onDismissFeedback = onDismissFeedback,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 1040.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomerListPane(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    uiState: CustomerManagementUiState,
    isWideTablet: Boolean,
    onRefresh: () -> Unit,
    onStatusFilterSelect: (CustomerStatusFilter) -> Unit,
    onLoadMore: () -> Unit,
    onSelectCustomer: (String) -> Unit,
    onOpenCreateCustomer: () -> Unit,
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(
            horizontal = if (isWideTablet) 20.dp else 16.dp,
            vertical = 18.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "customers_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.customers_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.customers_m2_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!uiState.isPermissionDenied) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onOpenCreateCustomer,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("customers_add_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PersonAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.customers_add_button))
                    }
                }
            }
        }

        if (!uiState.feedbackMessage.isNullOrBlank()) {
            item(key = "customers_feedback") {
                val semantic = LaundryTheme.colors
                Surface(
                    color = if (uiState.isFeedbackError) semantic.errorContainer else semantic.successContainer,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customers_feedback_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = uiState.feedbackMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (uiState.isFeedbackError) semantic.onErrorContainer else semantic.onSuccessContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onDismissFeedback,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(stringResource(R.string.dialog_close))
                        }
                    }
                }
            }
        }

        if (uiState.postCreateDuplicateWarnings.isNotEmpty()) {
            item(key = "customers_post_create_duplicates") {
                AdvisoryDuplicateWarningBox(
                    candidates = uiState.postCreateDuplicateWarnings,
                    onOpenDuplicate = onSelectCustomer
                )
            }
        }

        item(key = "customers_search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("customers_search_input"),
                singleLine = true,
                placeholder = {
                    Text(
                        text = stringResource(R.string.customers_m2_search_placeholder),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = stringResource(R.string.customers_m2_search_placeholder),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.testTag("customers_search_clear")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Clear,
                                contentDescription = stringResource(R.string.cd_clear_search)
                            )
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = MaterialTheme.colorScheme.secondary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                shape = MaterialTheme.shapes.medium
            )
        }

        if (!uiState.isPermissionDenied) {
            item(key = "customers_filters") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        FilterChip(
                            selected = uiState.statusFilter == CustomerStatusFilter.ACTIVE,
                            onClick = { onStatusFilterSelect(CustomerStatusFilter.ACTIVE) },
                            label = { Text(stringResource(R.string.customers_filter_active)) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("customers_filter_active")
                        )
                        FilterChip(
                            selected = uiState.statusFilter == CustomerStatusFilter.ARCHIVED,
                            onClick = { onStatusFilterSelect(CustomerStatusFilter.ARCHIVED) },
                            label = { Text(stringResource(R.string.customers_filter_archived)) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("customers_filter_archived")
                        )
                        FilterChip(
                            selected = uiState.statusFilter == CustomerStatusFilter.ALL,
                            onClick = { onStatusFilterSelect(CustomerStatusFilter.ALL) },
                            label = { Text(stringResource(R.string.customers_filter_all)) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("customers_filter_all")
                        )
                    }
                    StatusIndicator(
                        label = stringResource(R.string.customers_count_badge, uiState.customers.size),
                        tone = StatusTone.NEUTRAL
                    )
                }
            }
        }

        when {
            uiState.isLoading && uiState.customers.isEmpty() -> {
                item(key = "customers_loading") {
                    LoadingStateCard(message = stringResource(R.string.customers_loading_title))
                }
            }

            uiState.isPermissionDenied -> {
                item(key = "customers_permission_denied") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customers_permission_denied_card"),
                        shape = LaundryTheme.shapes.card,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, LaundryTheme.colors.border)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = stringResource(R.string.cd_state_icon),
                                tint = LaundryTheme.colors.warning
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(R.string.customers_permission_denied_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = stringResource(R.string.customers_permission_denied_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            !uiState.errorMessage.isNullOrBlank() && uiState.customers.isEmpty() -> {
                item(key = "customers_error") {
                    ErrorStateCard(
                        title = stringResource(R.string.state_error_title),
                        description = uiState.errorMessage,
                        retryLabel = stringResource(R.string.state_error_retry),
                        onRetry = onRefresh
                    )
                }
            }

            uiState.customers.isEmpty() -> {
                item(key = "customers_empty") {
                    val emptyDescription = if (searchQuery.isNotBlank() ||
                        uiState.statusFilter != CustomerStatusFilter.ACTIVE
                    ) {
                        stringResource(R.string.customers_m2_search_empty_desc)
                    } else {
                        stringResource(R.string.customers_m2_empty_desc)
                    }
                    EmptyStateCard(
                        title = stringResource(R.string.customers_m2_empty_title),
                        description = emptyDescription,
                        icon = Icons.Outlined.People
                    )
                }
            }

            else -> {
                items(items = uiState.customers, key = { it.id }) { customer ->
                    CustomerRowCard(
                        customer = customer,
                        isSelected = uiState.selectedCustomerId == customer.id,
                        onClick = { onSelectCustomer(customer.id) }
                    )
                }

                if (uiState.hasMore) {
                    item(key = "customers_load_more") {
                        OutlinedButton(
                            onClick = onLoadMore,
                            enabled = !uiState.isLoadingMore,
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("customers_load_more_button")
                        ) {
                            if (uiState.isLoadingMore) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(stringResource(R.string.customers_load_more))
                        }
                    }
                }
            }
        }

        item(key = "customers_spacer") {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun CustomerRowCard(
    customer: Customer,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val isActive = customer.status == CustomerStatus.ACTIVE
    val creditLabel = when (val limit = customer.creditLimitAmount) {
        null -> stringResource(R.string.customers_credit_unlimited)
        0L -> stringResource(R.string.customers_credit_none)
        else -> stringResource(R.string.customers_credit_limit_value, M2Formatting.formatRupiah(limit))
    }

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_card_${customer.id}"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else LaundryTheme.colors.border
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusIndicator(label = customer.customerNumber, tone = StatusTone.INFO)
                StatusIndicator(
                    label = stringResource(
                        if (isActive) R.string.customers_status_active else R.string.customers_status_archived
                    ),
                    tone = if (isActive) StatusTone.SUCCESS else StatusTone.NEUTRAL
                )
            }

            Text(
                text = customer.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Phone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = customer.phone ?: stringResource(R.string.customers_phone_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = creditLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
