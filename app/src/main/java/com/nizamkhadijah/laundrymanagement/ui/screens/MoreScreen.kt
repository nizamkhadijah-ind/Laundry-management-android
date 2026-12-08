package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.ThemeMode
import com.nizamkhadijah.laundrymanagement.ui.components.UiStateHost
import com.nizamkhadijah.laundrymanagement.ui.state.PreviewStateType
import com.nizamkhadijah.laundrymanagement.ui.state.UiState

@Composable
fun MoreScreen(
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    previewStateType: PreviewStateType,
    onSelectPreviewState: (PreviewStateType) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 960.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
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

            item(key = "theme_settings") {
                ThemeSelectorCard(
                    themeMode = themeMode,
                    onSelectThemeMode = onSelectThemeMode
                )
            }

            item(key = "ui_state_preview") {
                UiStatePreviewCard(
                    previewStateType = previewStateType,
                    onSelectPreviewState = onSelectPreviewState
                )
            }

            item(key = "app_info") {
                AppInfoCard()
            }

            item(key = "more_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun ThemeSelectorCard(
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit
) {
    val options = listOf(
        ThemeMode.LIGHT to stringResource(R.string.theme_light),
        ThemeMode.DARK to stringResource(R.string.theme_dark),
        ThemeMode.SYSTEM to stringResource(R.string.theme_system)
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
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
                text = stringResource(R.string.settings_theme_section),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.settings_theme_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth()
            ) {
                options.forEachIndexed { index, (mode, label) ->
                    val icon = when (mode) {
                        ThemeMode.LIGHT -> Icons.Outlined.LightMode
                        ThemeMode.DARK -> Icons.Outlined.DarkMode
                        ThemeMode.SYSTEM -> Icons.Outlined.SettingsBrightness
                    }
                    SegmentedButton(
                        selected = mode == themeMode,
                        onClick = { onSelectThemeMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = options.size
                        ),
                        icon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = stringResource(R.string.cd_theme_option)
                            )
                        },
                        modifier = Modifier.testTag("theme_option_${mode.storageValue}")
                    ) {
                        Text(text = label, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun UiStatePreviewCard(
    previewStateType: PreviewStateType,
    onSelectPreviewState: (PreviewStateType) -> Unit
) {
    val previewUiState: UiState<String> = when (previewStateType) {
        PreviewStateType.LOADING -> UiState.Loading(
            message = stringResource(R.string.state_loading_title)
        )
        PreviewStateType.EMPTY -> UiState.Empty(
            title = stringResource(R.string.state_empty_title),
            description = stringResource(R.string.state_empty_desc)
        )
        PreviewStateType.ERROR -> UiState.Error(
            title = stringResource(R.string.state_error_title),
            description = stringResource(R.string.state_error_desc),
            retryLabel = stringResource(R.string.state_error_retry)
        )
        PreviewStateType.OFFLINE -> UiState.Offline(
            title = stringResource(R.string.state_offline_title),
            description = stringResource(R.string.state_offline_desc)
        )
        PreviewStateType.SUCCESS -> UiState.Success(
            data = stringResource(R.string.state_success_desc),
            bannerMessage = stringResource(R.string.state_success_desc)
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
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
                text = stringResource(R.string.ui_states_section),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.ui_states_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(PreviewStateType.entries, key = { it.name }) { type ->
                    FilterChip(
                        selected = type == previewStateType,
                        onClick = { onSelectPreviewState(type) },
                        label = { Text(text = previewStateLabel(type)) },
                        modifier = Modifier.testTag("preview_state_${type.name.lowercase()}")
                    )
                }
            }

            UiStateHost(
                state = previewUiState,
                onRetry = { onSelectPreviewState(PreviewStateType.EMPTY) }
            ) { _ ->
                // Success state banner is already displayed clearly by UiStateHost
            }
        }
    }
}

@Composable
private fun AppInfoCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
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
            modifier = Modifier.weight(0.45f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.55f)
        )
    }
}

@Composable
private fun previewStateLabel(type: PreviewStateType): String {
    return when (type) {
        PreviewStateType.LOADING -> stringResource(R.string.state_label_loading)
        PreviewStateType.EMPTY -> stringResource(R.string.state_label_empty)
        PreviewStateType.ERROR -> stringResource(R.string.state_label_error)
        PreviewStateType.OFFLINE -> stringResource(R.string.state_label_offline)
        PreviewStateType.SUCCESS -> stringResource(R.string.state_label_success)
    }
}
