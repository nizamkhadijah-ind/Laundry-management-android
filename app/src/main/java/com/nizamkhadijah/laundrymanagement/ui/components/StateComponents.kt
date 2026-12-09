package com.nizamkhadijah.laundrymanagement.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.ui.state.UiState
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme

@Composable
fun <T> UiStateHost(
    state: UiState<T>,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    onEmptyAction: (() -> Unit)? = null,
    successContent: @Composable (T) -> Unit
) {
    AnimatedContent(
        targetState = state,
        transitionSpec = {
            fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(160))
        },
        label = "ui_state_host",
        modifier = modifier
    ) { currentState ->
        when (currentState) {
            is UiState.Loading -> LoadingStateCard(
                message = currentState.message ?: stringResource(R.string.state_loading_title)
            )
            is UiState.Empty -> EmptyStateCard(
                title = currentState.title,
                description = currentState.description,
                actionLabel = currentState.actionLabel,
                onAction = onEmptyAction
            )
            is UiState.Error -> ErrorStateCard(
                title = currentState.title,
                description = currentState.description,
                retryLabel = currentState.retryLabel ?: stringResource(R.string.state_error_retry),
                onRetry = onRetry
            )
            is UiState.Offline -> OfflineStateCard(
                title = currentState.title,
                description = currentState.description
            )
            is UiState.Success -> Column(verticalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.sm)) {
                currentState.bannerMessage?.let { message ->
                    SuccessBanner(
                        title = stringResource(R.string.state_success_title),
                        description = message
                    )
                }
                successContent(currentState.data)
            }
        }
    }
}

@Composable
fun LoadingStateCard(
    message: String,
    modifier: Modifier = Modifier,
    description: String = stringResource(R.string.state_loading_desc)
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("state_loading_card"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
        border = BorderStroke(1.dp, LaundryTheme.colors.divider)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LaundryTheme.spacing.xl, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.sm)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(34.dp),
                strokeWidth = 3.dp,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = message,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.Inbox,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("state_empty_card"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
        border = BorderStroke(1.dp, LaundryTheme.colors.divider)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LaundryTheme.spacing.xl, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = stringResource(R.string.cd_state_icon),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(LaundryTheme.spacing.md))
                Button(
                    onClick = onAction,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier.testTag("empty_state_action_button")
                ) {
                    Text(text = actionLabel)
                }
            }
        }
    }
}

@Composable
fun ErrorStateCard(
    title: String,
    description: String,
    retryLabel: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("state_error_card"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(
            containerColor = LaundryTheme.colors.errorContainer.copy(alpha = 0.65f)
        ),
        border = BorderStroke(1.dp, LaundryTheme.colors.error.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LaundryTheme.spacing.xl, vertical = LaundryTheme.spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = LaundryTheme.colors.errorContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = stringResource(R.string.cd_state_icon),
                        tint = LaundryTheme.colors.onErrorContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(LaundryTheme.spacing.sm))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (onRetry != null) {
                Spacer(modifier = Modifier.height(LaundryTheme.spacing.md))
                Button(
                    onClick = onRetry,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier.testTag("error_state_retry_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(LaundryTheme.spacing.xs))
                    Text(text = retryLabel)
                }
            }
        }
    }
}

@Composable
fun OfflineStateCard(
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    val semantic = LaundryTheme.colors
    StatusBannerCard(
        icon = Icons.Outlined.CloudOff,
        title = title,
        description = description,
        containerColor = semantic.infoContainer,
        contentColor = semantic.onInfoContainer,
        borderColor = semantic.info.copy(alpha = 0.30f),
        modifier = modifier.testTag("state_offline_card")
    )
}

@Composable
fun SuccessBanner(
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    val semantic = LaundryTheme.colors
    StatusBannerCard(
        icon = Icons.Outlined.CheckCircle,
        title = title,
        description = description,
        containerColor = semantic.successContainer,
        contentColor = semantic.onSuccessContainer,
        borderColor = semantic.success.copy(alpha = 0.28f),
        modifier = modifier.testTag("state_success_card")
    )
}

@Composable
private fun StatusBannerCard(
    icon: ImageVector,
    title: String,
    description: String,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LaundryTheme.spacing.md),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.sm)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = stringResource(R.string.cd_state_icon),
                tint = contentColor,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = contentColor
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.92f)
                )
            }
        }
    }
}
