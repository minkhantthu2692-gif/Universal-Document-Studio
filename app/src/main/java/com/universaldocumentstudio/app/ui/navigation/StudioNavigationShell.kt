package com.universaldocumentstudio.app.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.annotation.StringRes

object StudioNavigationTestTags {
    const val BOTTOM_BAR = "nav-bottom-bar"
    const val RAIL = "nav-rail"

    fun item(destination: StudioDestination): String =
        "nav-item-${destination.name.lowercase()}"
}

internal val NavigationRailBreakpoint = 600.dp

/**
 * Production navigation shell for the app's current top-level destinations.
 *
 * Compact widths use a Material 3 [NavigationBar]; medium and expanded widths use
 * a [NavigationRail]. The shell owns the top app bar and the scaffold so screens
 * stay content-only and do not nest scaffolds or double-apply window insets.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StudioNavigationShell(
    state: StudioNavigationState,
    onSelectDestination: (StudioDestination) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (StudioNavigationState) -> Unit,
) {
    val motionScheme = MaterialTheme.motionScheme
    val stateHolder = rememberSaveableStateHolder()
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useRail = maxWidth >= NavigationRailBreakpoint
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = { StudioTopBar(state.titleRes()) },
            bottomBar = {
                if (!useRail) {
                    StudioBottomBar(
                        current = state.current,
                        onSelectDestination = onSelectDestination,
                    )
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    StudioNavigationRail(
                        current = state.current,
                        onSelectDestination = onSelectDestination,
                    )
                }
                AnimatedContent(
                    targetState = state,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    transitionSpec = {
                        if (initialState.current == targetState.current) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            val enter = fadeIn(animationSpec = motionScheme.defaultEffectsSpec()) +
                                scaleIn(
                                    initialScale = 0.96f,
                                    animationSpec = motionScheme.defaultSpatialSpec(),
                                )
                            val exit = fadeOut(animationSpec = motionScheme.fastEffectsSpec()) +
                                scaleOut(
                                    targetScale = 0.96f,
                                    animationSpec = motionScheme.fastSpatialSpec(),
                                )
                            enter togetherWith exit
                        }
                    },
                    label = "studio-destination",
                ) { destinationState ->
                    stateHolder.SaveableStateProvider(destinationState.contentKey()) {
                        content(destinationState)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StudioTopBar(@StringRes titleRes: Int) {
    TopAppBar(title = { Text(stringResource(titleRes)) })
}

@Composable
private fun StudioBottomBar(
    current: StudioDestination,
    onSelectDestination: (StudioDestination) -> Unit,
) {
    NavigationBar(modifier = Modifier.testTag(StudioNavigationTestTags.BOTTOM_BAR)) {
        StudioDestination.entries.forEach { destination ->
            NavigationBarItem(
                selected = destination == current,
                onClick = { onSelectDestination(destination) },
                icon = { DestinationIcon(destination) },
                label = { Text(stringResource(destination.labelRes)) },
                modifier = Modifier.testTag(StudioNavigationTestTags.item(destination)),
            )
        }
    }
}

@Composable
private fun StudioNavigationRail(
    current: StudioDestination,
    onSelectDestination: (StudioDestination) -> Unit,
) {
    NavigationRail(
        modifier = Modifier
            .fillMaxHeight()
            .testTag(StudioNavigationTestTags.RAIL),
    ) {
        StudioDestination.entries.forEach { destination ->
            NavigationRailItem(
                selected = destination == current,
                onClick = { onSelectDestination(destination) },
                icon = { DestinationIcon(destination) },
                label = { Text(stringResource(destination.labelRes)) },
                modifier = Modifier.testTag(StudioNavigationTestTags.item(destination)),
            )
        }
    }
}

@Composable
private fun DestinationIcon(destination: StudioDestination) {
    Icon(
        painter = painterResource(destination.iconRes),
        contentDescription = null,
    )
}
