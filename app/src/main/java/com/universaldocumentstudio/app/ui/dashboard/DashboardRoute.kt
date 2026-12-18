package com.universaldocumentstudio.app.ui.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Stateful entry point for the Home destination.
 *
 * Project management moved to the Projects destination (UI.2); Home keeps only the local-first
 * overview and the import shortcut.
 */
@Composable
fun DashboardRoute(
    onImportDocument: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DashboardScreen(
        onImportDocument = onImportDocument,
        modifier = modifier,
    )
}
