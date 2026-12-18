package com.universaldocumentstudio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

@Composable
fun StudioListCard(
    title: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    onClick: (() -> Unit)? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val cardModifier = modifier.fillMaxWidth()
    val colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = cardModifier,
            colors = colors,
        ) {
            StudioListCardContent(
                title = title,
                supportingText = supportingText,
                content = content,
            )
        }
    } else {
        Card(
            modifier = cardModifier,
            colors = colors,
        ) {
            StudioListCardContent(
                title = title,
                supportingText = supportingText,
                content = content,
            )
        }
    }
}

@Composable
private fun StudioListCardContent(
    title: String,
    supportingText: String?,
    content: (@Composable ColumnScope.() -> Unit)?,
) {
    Column(
        modifier = Modifier.padding(StudioSpacing.large),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (supportingText != null) {
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        content?.invoke(this)
    }
}
