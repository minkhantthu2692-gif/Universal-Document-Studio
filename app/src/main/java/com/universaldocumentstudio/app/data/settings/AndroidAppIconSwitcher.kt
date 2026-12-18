package com.universaldocumentstudio.app.data.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.universaldocumentstudio.app.domain.settings.AppIconSwitchFailureReason
import com.universaldocumentstudio.app.domain.settings.AppIconSwitchResult
import com.universaldocumentstudio.app.domain.settings.AppIconSwitcher
import com.universaldocumentstudio.app.domain.settings.AppIconVariant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Switches the launcher entry between the app's declared adaptive-icon activity aliases.
 *
 * The selected alias is enabled before the others are disabled so the app keeps a launcher entry
 * throughout the update. The previous component states are restored on failure. Launchers may
 * still cache the old icon or delay refreshing it, which is reported to the user by the caller.
 */
class AndroidAppIconSwitcher(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AppIconSwitcher {
    private val appContext = context.applicationContext

    override suspend fun apply(variant: AppIconVariant): AppIconSwitchResult =
        withContext(ioDispatcher) {
            val packageManager = appContext.packageManager
            val aliases = AppIconVariant.entries.associateWith(::componentFor)
            val previouslyEnabled = AppIconVariant.entries.filter { candidate ->
                isEffectivelyEnabled(
                    packageManager = packageManager,
                    component = aliases.getValue(candidate),
                    defaultEnabled = candidate == AppIconVariant.STUDIO,
                )
            }.toSet()

            try {
                packageManager.setComponentEnabledSetting(
                    aliases.getValue(variant),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
                AppIconVariant.entries
                    .filter { it != variant }
                    .forEach { other ->
                        packageManager.setComponentEnabledSetting(
                            aliases.getValue(other),
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP,
                        )
                    }
                AppIconSwitchResult.Success
            } catch (error: SecurityException) {
                rollback(packageManager, aliases, previouslyEnabled, AppIconSwitchFailureReason.DENIED)
            } catch (error: RuntimeException) {
                rollback(packageManager, aliases, previouslyEnabled, AppIconSwitchFailureReason.FAILED)
            }
        }

    private fun rollback(
        packageManager: PackageManager,
        aliases: Map<AppIconVariant, ComponentName>,
        previouslyEnabled: Set<AppIconVariant>,
        failureReason: AppIconSwitchFailureReason,
    ): AppIconSwitchResult.Failure {
        val restored = runCatching {
            AppIconVariant.entries.forEach { candidate ->
                packageManager.setComponentEnabledSetting(
                    aliases.getValue(candidate),
                    if (candidate in previouslyEnabled) {
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    } else {
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    },
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
        return AppIconSwitchResult.Failure(
            if (restored.isSuccess) failureReason else AppIconSwitchFailureReason.ROLLBACK_FAILED,
        )
    }

    private fun componentFor(variant: AppIconVariant): ComponentName =
        ComponentName(
            appContext.packageName,
            when (variant) {
                AppIconVariant.STUDIO -> "${appContext.packageName}.LauncherStudio"
                AppIconVariant.MIDNIGHT -> "${appContext.packageName}.LauncherMidnight"
                AppIconVariant.PAPER -> "${appContext.packageName}.LauncherPaper"
            },
        )

    private fun isEffectivelyEnabled(
        packageManager: PackageManager,
        component: ComponentName,
        defaultEnabled: Boolean,
    ): Boolean = when (packageManager.getComponentEnabledSetting(component)) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED,
        -> false

        else -> defaultEnabled
    }

}
