package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.customer.LegacyPreferenceItem
import com.nizamkhadijah.laundrymanagement.domain.customer.OperationalCustomerPreferences
import com.nizamkhadijah.laundrymanagement.domain.customer.ParsedOperationalPreferences
import com.nizamkhadijah.laundrymanagement.domain.model.Customer
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDetail
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUp
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNote
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreference
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.ErrorStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.LoadingStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerCrmTab
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerManagementUiState

@Composable
internal fun CustomerDetailPane(
    uiState: CustomerManagementUiState,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onEditProfile: (Customer) -> Unit,
    onToggleArchive: (Customer) -> Unit,
    onEditCreditLimit: (Customer) -> Unit,
    onSelectCrmTab: (CustomerCrmTab) -> Unit,
    onAddNote: (String) -> Unit,
    onEditNote: (CustomerNote) -> Unit,
    onArchiveNote: (CustomerNote) -> Unit,
    onOpenOperationalPreferences: (String) -> Unit,
    onDeletePreference: (CustomerPreference) -> Unit,
    onAddFollowUp: (String) -> Unit,
    onCompleteFollowUp: (CustomerFollowUp) -> Unit,
    onCancelFollowUp: (CustomerFollowUp) -> Unit,
    onDeleteNote: (CustomerNote) -> Unit,
    modifier: Modifier = Modifier
) {
    if (showBackButton) {
        BackHandler(enabled = true) {
            onBack()
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 920.dp)
            .testTag("customer_detail_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (showBackButton) {
            item(key = "detail_topbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("customer_detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.customer_detail_back_cd)
                        )
                    }
                    Text(
                        text = stringResource(R.string.customer_detail_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }

        if (uiState.isDetailLoading && uiState.selectedDetail == null) {
            item(key = "detail_loading") {
                LoadingStateCard(message = stringResource(R.string.customers_loading_title))
            }
            return@LazyColumn
        }

        if (!uiState.detailErrorMessage.isNullOrBlank() && uiState.selectedDetail == null) {
            item(key = "detail_error") {
                ErrorStateCard(
                    title = stringResource(R.string.state_error_title),
                    description = uiState.detailErrorMessage,
                    retryLabel = stringResource(R.string.state_error_retry),
                    onRetry = onRetry
                )
            }
            return@LazyColumn
        }

        val detail = uiState.selectedDetail ?: return@LazyColumn
        val customer = detail.customer

        item(key = "detail_profile_card") {
            CustomerProfileHeaderCard(
                customer = customer,
                onEditProfile = { onEditProfile(customer) },
                onToggleArchive = { onToggleArchive(customer) }
            )
        }

        item(key = "detail_credit_card") {
            CustomerCreditLimitCard(
                detail = detail,
                onEditCreditLimit = { onEditCreditLimit(customer) }
            )
        }

        item(key = "detail_m3_notice") {
            M3OrderBoundaryCard(orderCount = detail.orderCount)
        }

        item(key = "detail_crm_tabs") {
            CustomerCrmTabSelector(
                activeTab = uiState.activeCrmTab,
                notesCount = detail.notes.size,
                preferencesCount = detail.preferences.size,
                followUpsCount = detail.followUps.size,
                onSelectTab = onSelectCrmTab
            )
        }

        when (uiState.activeCrmTab) {
            CustomerCrmTab.NOTES -> {
                item(key = "notes_add_action") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = { onAddNote(customer.id) },
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("customer_add_note_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NoteAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.customer_notes_add))
                        }
                    }
                }
                if (detail.notes.isEmpty()) {
                    item(key = "notes_empty") {
                        EmptyStateCard(
                            title = stringResource(R.string.customer_notes_empty_title),
                            description = stringResource(R.string.customer_notes_empty_desc)
                        )
                    }
                } else {
                    items(items = detail.notes, key = { "note_${it.id}" }) { note ->
                        CustomerNoteCard(
                            note = note,
                            isMutating = uiState.mutatingNoteId == note.id,
                            onEdit = { onEditNote(note) },
                            onArchive = { onArchiveNote(note) },
                            onDelete = { onDeleteNote(note) }
                        )
                    }
                }
            }

            CustomerCrmTab.PREFERENCES -> {
                val parsedPrefs = OperationalCustomerPreferences.parse(detail.preferences)
                item(key = "pref_advisory_banner") {
                    PreferenceAdvisoryBanner()
                }
                item(key = "pref_add_action") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = { onOpenOperationalPreferences(customer.id) },
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("customer_add_pref_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                stringResource(
                                    if (parsedPrefs.hasAnyOperationalPreference) {
                                        R.string.customer_pref_edit
                                    } else {
                                        R.string.customer_pref_add
                                    }
                                )
                            )
                        }
                    }
                }
                if (!parsedPrefs.hasAnyOperationalPreference && parsedPrefs.legacyOtherPreferences.isEmpty()) {
                    item(key = "prefs_empty") {
                        EmptyStateCard(
                            title = stringResource(R.string.customer_pref_empty_title),
                            description = stringResource(R.string.customer_pref_empty_desc)
                        )
                    }
                } else {
                    if (parsedPrefs.hasAnyOperationalPreference) {
                        item(key = "prefs_operational_summary") {
                            OperationalPreferencesSummaryCard(
                                parsed = parsedPrefs,
                                onEdit = { onOpenOperationalPreferences(customer.id) }
                            )
                        }
                    }
                    if (parsedPrefs.legacyOtherPreferences.isNotEmpty()) {
                        item(key = "prefs_legacy_header") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                                    .testTag("customer_legacy_preferences_section"),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.customer_pref_legacy_section_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.customer_pref_legacy_section_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        items(
                            items = parsedPrefs.legacyOtherPreferences,
                            key = { "pref_${it.preference.id}" }
                        ) { legacyItem ->
                            LegacyPreferenceCard(
                                item = legacyItem,
                                isMutating = uiState.mutatingPreferenceId == legacyItem.preference.id,
                                onDelete = { onDeletePreference(legacyItem.preference) }
                            )
                        }
                    }
                }
            }

            CustomerCrmTab.FOLLOW_UPS -> {
                item(key = "followup_add_action") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = { onAddFollowUp(customer.id) },
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("customer_add_followup_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.customer_followup_add))
                        }
                    }
                }
                if (detail.followUps.isEmpty()) {
                    item(key = "followups_empty") {
                        EmptyStateCard(
                            title = stringResource(R.string.customer_followup_empty_title),
                            description = stringResource(R.string.customer_followup_empty_desc)
                        )
                    }
                } else {
                    val staffById = detail.assignableStaff.associateBy { it.userId }
                    items(items = detail.followUps, key = { "fu_${it.id}" }) { followUp ->
                        CustomerFollowUpCard(
                            followUp = followUp,
                            assigneeName = followUp.assignedUserId?.let { staffById[it]?.displayName },
                            isMutating = uiState.mutatingFollowUpId == followUp.id,
                            onComplete = { onCompleteFollowUp(followUp) },
                            onCancel = { onCancelFollowUp(followUp) }
                        )
                    }
                }
            }
        }

        item(key = "detail_bottom_spacer") {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomerProfileHeaderCard(
    customer: Customer,
    onEditProfile: () -> Unit,
    onToggleArchive: () -> Unit
) {
    val isActive = customer.status == CustomerStatus.ACTIVE
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_detail_profile_card"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LaundryTheme.colors.border)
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
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusIndicator(
                        label = customer.customerNumber,
                        tone = StatusTone.INFO
                    )
                    Text(
                        text = customer.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                StatusIndicator(
                    label = stringResource(
                        if (isActive) R.string.customers_status_active else R.string.customers_status_archived
                    ),
                    tone = if (isActive) StatusTone.SUCCESS else StatusTone.NEUTRAL
                )
            }

            Text(
                text = customer.phone ?: stringResource(R.string.customers_phone_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!customer.address.isNullOrBlank()) {
                Text(
                    text = "Alamat: ${customer.address}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!customer.notes.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = customer.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            HorizontalDivider(color = LaundryTheme.colors.divider)

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onEditProfile,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("customer_detail_edit_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.customer_detail_edit))
                }

                OutlinedButton(
                    onClick = onToggleArchive,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("customer_detail_archive_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isActive) Icons.Outlined.Archive else Icons.Outlined.Unarchive,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        stringResource(
                            if (isActive) R.string.customer_detail_archive else R.string.customer_detail_reactivate
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomerCreditLimitCard(
    detail: CustomerDetail,
    onEditCreditLimit: () -> Unit
) {
    val limitText = when (val limit = detail.customer.creditLimitAmount) {
        null -> stringResource(R.string.customers_credit_unlimited)
        0L -> stringResource(R.string.customers_credit_none)
        else -> stringResource(R.string.customers_credit_limit_value, M2Formatting.formatRupiah(limit))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_detail_credit_limit_card"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LaundryTheme.colors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.customer_detail_credit_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = limitText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (detail.canEditCreditLimit) {
                    OutlinedButton(
                        onClick = onEditCreditLimit,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("customer_detail_edit_credit_limit_button")
                    ) {
                        Text(stringResource(R.string.customer_detail_credit_edit))
                    }
                }
            }

            if (!detail.canEditCreditLimit) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.customer_detail_credit_owner_only),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun M3OrderBoundaryCard(orderCount: Int) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_detail_m3_notice"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = LaundryTheme.colors.infoContainer.copy(alpha = 0.65f)),
        border = BorderStroke(1.dp, LaundryTheme.colors.info.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Outlined.ReceiptLong,
                contentDescription = stringResource(R.string.cd_state_icon),
                tint = LaundryTheme.colors.onInfoContainer,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "${stringResource(R.string.customer_detail_order_count_label)}: " +
                        stringResource(R.string.customer_detail_order_count_value, orderCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = LaundryTheme.colors.onInfoContainer
                )
                Text(
                    text = stringResource(R.string.customer_detail_m3_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = LaundryTheme.colors.onInfoContainer
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomerCrmTabSelector(
    activeTab: CustomerCrmTab,
    notesCount: Int,
    preferencesCount: Int,
    followUpsCount: Int,
    onSelectTab: (CustomerCrmTab) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilterChip(
            selected = activeTab == CustomerCrmTab.NOTES,
            onClick = { onSelectTab(CustomerCrmTab.NOTES) },
            label = { Text("${stringResource(R.string.customer_crm_tab_notes)} ($notesCount)") },
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("customer_crm_tab_notes")
        )
        FilterChip(
            selected = activeTab == CustomerCrmTab.PREFERENCES,
            onClick = { onSelectTab(CustomerCrmTab.PREFERENCES) },
            label = { Text("${stringResource(R.string.customer_crm_tab_preferences)} ($preferencesCount)") },
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("customer_crm_tab_preferences")
        )
        FilterChip(
            selected = activeTab == CustomerCrmTab.FOLLOW_UPS,
            onClick = { onSelectTab(CustomerCrmTab.FOLLOW_UPS) },
            label = { Text("${stringResource(R.string.customer_crm_tab_followups)} ($followUpsCount)") },
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("customer_crm_tab_followups")
        )
    }
}

@Composable
private fun CustomerNoteCard(
    note: CustomerNote,
    isMutating: Boolean,
    onEdit: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit
) {
    val isArchived = note.status == CustomerNoteStatus.ARCHIVED
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_note_card_${note.id}"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LaundryTheme.colors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusIndicator(label = noteTypeLabel(note.noteType), tone = StatusTone.INFO)
                    if (isArchived) {
                        StatusIndicator(
                            label = stringResource(R.string.customer_note_archived_badge),
                            tone = StatusTone.NEUTRAL
                        )
                    }
                }
                Text(
                    text = M2Formatting.formatTimestamp(note.updatedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = note.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isArchived) {
                    TextButton(
                        onClick = onEdit,
                        enabled = !isMutating,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("customer_note_edit_${note.id}")
                    ) {
                        Text(stringResource(R.string.customer_note_edit))
                    }
                    TextButton(
                        onClick = onArchive,
                        enabled = !isMutating,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("customer_note_archive_${note.id}")
                    ) {
                        Text(stringResource(R.string.customer_note_archive))
                    }
                }
                TextButton(
                    onClick = onDelete,
                    enabled = !isMutating,
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("customer_note_delete_${note.id}")
                ) {
                    Text(stringResource(R.string.customer_note_delete))
                }
            }
        }
    }
}

@Composable
private fun PreferenceAdvisoryBanner() {
    Surface(
        color = LaundryTheme.colors.infoContainer,
        shape = LaundryTheme.shapes.button,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_pref_advisory_banner")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = stringResource(R.string.cd_state_icon),
                tint = LaundryTheme.colors.onInfoContainer,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.customer_pref_advisory_notice),
                style = MaterialTheme.typography.bodySmall,
                color = LaundryTheme.colors.onInfoContainer
            )
        }
    }
}

@Composable
private fun OperationalPreferencesSummaryCard(
    parsed: ParsedOperationalPreferences,
    onEdit: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_operational_preferences_card"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LaundryTheme.colors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.customer_pref_operational_summary_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("customer_pref_edit_operational")
                ) {
                    Text(stringResource(R.string.customer_note_edit))
                }
            }

            OperationalPreferenceRow(
                label = stringResource(R.string.customer_pref_group_aroma),
                value = parsed.aroma?.labelId ?: stringResource(R.string.customer_pref_not_set)
            )
            OperationalPreferenceRow(
                label = stringResource(R.string.customer_pref_group_wash),
                value = if (parsed.washHandlings.isEmpty()) {
                    stringResource(R.string.customer_pref_not_set)
                } else {
                    parsed.washHandlings.joinToString(", ") { it.labelId }
                }
            )
            OperationalPreferenceRow(
                label = stringResource(R.string.customer_pref_group_finishing),
                value = parsed.finishing?.labelId ?: stringResource(R.string.customer_pref_not_set)
            )
            OperationalPreferenceRow(
                label = stringResource(R.string.customer_pref_group_notes),
                value = parsed.specialNotes.ifBlank { stringResource(R.string.customer_pref_not_set) }
            )
        }
    }
}

@Composable
private fun OperationalPreferenceRow(
    label: String,
    value: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun LegacyPreferenceCard(
    item: LegacyPreferenceItem,
    isMutating: Boolean,
    onDelete: () -> Unit
) {
    val preference = item.preference
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_pref_card_${preference.id}"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LaundryTheme.colors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = preference.preferenceKey,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                StatusIndicator(
                    label = stringResource(
                        if (item.isInvalidLegacy) {
                            R.string.customer_pref_legacy_invalid_badge
                        } else {
                            R.string.customer_pref_legacy_badge
                        }
                    ),
                    tone = if (item.isInvalidLegacy) StatusTone.WARNING else StatusTone.NEUTRAL
                )
            }

            Text(
                text = item.displayValue,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onDelete,
                    enabled = !isMutating,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("customer_pref_delete_${preference.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.customer_pref_delete))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomerFollowUpCard(
    followUp: CustomerFollowUp,
    assigneeName: String?,
    isMutating: Boolean,
    onComplete: () -> Unit,
    onCancel: () -> Unit
) {
    val (statusLabel, statusTone) = when (followUp.status) {
        CustomerFollowUpStatus.PENDING ->
            stringResource(R.string.customer_followup_status_pending) to StatusTone.WARNING
        CustomerFollowUpStatus.COMPLETED ->
            stringResource(R.string.customer_followup_status_completed) to StatusTone.SUCCESS
        CustomerFollowUpStatus.CANCELLED ->
            stringResource(R.string.customer_followup_status_cancelled) to StatusTone.NEUTRAL
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_followup_card_${followUp.id}"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LaundryTheme.colors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusIndicator(label = followUpTypeLabel(followUp.followUpType), tone = StatusTone.INFO)
                StatusIndicator(label = statusLabel, tone = statusTone)
            }

            Text(
                text = followUp.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (followUp.dueAt != null) {
                Text(
                    text = "Target: ${M2Formatting.formatTimestamp(followUp.dueAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!assigneeName.isNullOrBlank()) {
                Text(
                    text = "Penanggung jawab: $assigneeName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (followUp.completedAt != null) {
                Text(
                    text = "Diselesaikan: ${M2Formatting.formatTimestamp(followUp.completedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (followUp.cancelledAt != null) {
                Text(
                    text = "Dibatalkan: ${M2Formatting.formatTimestamp(followUp.cancelledAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (followUp.status == CustomerFollowUpStatus.PENDING) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalButton(
                        onClick = onComplete,
                        enabled = !isMutating,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("customer_followup_complete_${followUp.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.customer_followup_complete))
                    }
                    OutlinedButton(
                        onClick = onCancel,
                        enabled = !isMutating,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("customer_followup_cancel_${followUp.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.customer_followup_cancel))
                    }
                }
            }
        }
    }
}
