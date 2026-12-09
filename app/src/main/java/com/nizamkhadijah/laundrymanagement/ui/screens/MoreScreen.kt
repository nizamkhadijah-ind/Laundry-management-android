package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.ui.components.SectionHeader
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone

@Composable
fun MoreScreen(
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val isWideTablet = maxWidth >= 840.dp

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp),
            contentPadding = PaddingValues(
                horizontal = if (isWideTablet) 24.dp else 16.dp,
                vertical = 18.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "more_header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.more_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.more_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isWideTablet) {
                item(key = "more_tablet_columns") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            OperationsModuleGroup()
                            AppInfoCard()
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            TeamPartnerModuleGroup()
                            BusinessSettingsGroup()
                        }
                    }
                }
            } else {
                item(key = "operations_group") {
                    OperationsModuleGroup()
                }

                item(key = "team_partner_group") {
                    TeamPartnerModuleGroup()
                }

                item(key = "business_settings_group") {
                    BusinessSettingsGroup()
                }

                item(key = "app_info") {
                    AppInfoCard()
                }
            }

            item(key = "more_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun OperationsModuleGroup() {
    ModuleGroupCard(
        groupTitle = stringResource(R.string.more_group_operations),
        items = listOf(
            ModuleRowSpec(
                icon = Icons.Outlined.LocalOffer,
                title = stringResource(R.string.more_item_services),
                description = stringResource(R.string.more_item_services_desc)
            ),
            ModuleRowSpec(
                icon = Icons.Outlined.Inventory2,
                title = stringResource(R.string.more_item_inventory),
                description = stringResource(R.string.more_item_inventory_desc)
            )
        )
    )
}

@Composable
private fun TeamPartnerModuleGroup() {
    ModuleGroupCard(
        groupTitle = stringResource(R.string.more_group_team),
        items = listOf(
            ModuleRowSpec(
                icon = Icons.Outlined.Badge,
                title = stringResource(R.string.more_item_staff),
                description = stringResource(R.string.more_item_staff_desc)
            ),
            ModuleRowSpec(
                icon = Icons.Outlined.VerifiedUser,
                title = stringResource(R.string.more_item_partner),
                description = stringResource(R.string.more_item_partner_desc)
            )
        )
    )
}

@Composable
private fun BusinessSettingsGroup() {
    ModuleGroupCard(
        groupTitle = stringResource(R.string.more_group_settings),
        items = listOf(
            ModuleRowSpec(
                icon = Icons.Outlined.Storefront,
                title = stringResource(R.string.more_item_business_profile),
                description = stringResource(R.string.more_item_business_profile_desc)
            ),
            ModuleRowSpec(
                icon = Icons.Outlined.Backup,
                title = stringResource(R.string.more_item_device_backup),
                description = stringResource(R.string.more_item_device_backup_desc)
            )
        )
    )
}

private data class ModuleRowSpec(
    val icon: ImageVector,
    val title: String,
    val description: String
)

@Composable
private fun ModuleGroupCard(
    groupTitle: String,
    items: List<ModuleRowSpec>
) {
    val upcomingLabel = stringResource(R.string.more_status_upcoming)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = groupTitle,
            trailingLabel = upcomingLabel
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                items.forEachIndexed { index, spec ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = spec.icon,
                                    contentDescription = spec.title,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = spec.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = spec.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        StatusIndicator(
                            label = upcomingLabel,
                            tone = StatusTone.NEUTRAL
                        )
                    }

                    if (index < items.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppInfoCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.app_info_section),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            InfoRow(
                label = stringResource(R.string.app_info_name_label),
                value = stringResource(R.string.app_name)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoRow(
                label = stringResource(R.string.app_info_id_label),
                value = stringResource(R.string.app_info_id_value)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoRow(
                label = stringResource(R.string.app_info_stage_label),
                value = stringResource(R.string.app_info_stage_value)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoRow(
                label = stringResource(R.string.app_info_locale_label),
                value = stringResource(R.string.app_info_locale_value)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoRow(
                label = stringResource(R.string.app_info_memory_label),
                value = stringResource(R.string.app_info_memory_value)
            )
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String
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
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f)
        )
    }
}
