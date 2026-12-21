package com.universaldocumentstudio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

@Composable
fun StudioLoadingState(
    label: String,
    modifier: Modifier = Modifier,
    indicatorModifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        CircularProgressIndicator(
            modifier = indicatorModifier
                .size(StudioSpacing.extraLarge)
                .semantics { contentDescription = label },
            strokeWidth = 2.dp,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
fun StudioEmptyState(
    message: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    messageStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    messageColor: Color = Color.Unspecified,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
    ) {
        Text(
            text = message,
            style = messageStyle,
            color = messageColor,
        )
        if (supportingText != null) {
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun StudioErrorState(
    message: String,
    modifier: Modifier = Modifier,
    messageModifier: Modifier = Modifier,
    retryLabel: String? = null,
    onRetry: (() -> Unit)? = null,
    retryModifier: Modifier = Modifier,
    retryEnabled: Boolean = true,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            modifier = messageModifier,
        )
        if (retryLabel != null && onRetry != null) {
            Button(
                onClick = onRetry,
                enabled = retryEnabled,
                modifier = retryModifier,
            ) {
                Text(retryLabel)
            }
        }
    }
}
