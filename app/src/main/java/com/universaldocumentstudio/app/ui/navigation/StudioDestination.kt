package com.universaldocumentstudio.app.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.universaldocumentstudio.app.R

/**
 * Top-level destinations of the production navigation shell.
 *
 * Only destinations that exist today are listed. Do not add screens for later
 * roadmap phases until the matching task implements them.
 */
enum class StudioDestination(
    @get:StringRes val labelRes: Int,
    @get:StringRes val titleRes: Int,
    @get:DrawableRes val iconRes: Int,
) {
    HOME(
        labelRes = R.string.nav_home,
        titleRes = R.string.app_name,
        iconRes = R.drawable.ic_nav_home,
    ),
    DOCUMENTS(
        labelRes = R.string.nav_documents,
        titleRes = R.string.intake_title,
        iconRes = R.drawable.ic_nav_documents,
    ),
    EDITOR(
        labelRes = R.string.nav_editor,
        titleRes = R.string.editor_title,
        iconRes = R.drawable.ic_nav_editor,
    ),
    TABLE(
        labelRes = R.string.nav_table,
        titleRes = R.string.table_editor_title,
        iconRes = R.drawable.ic_nav_table,
    ),
    IMAGE(
        labelRes = R.string.nav_image,
        titleRes = R.string.image_editor_title,
        iconRes = R.drawable.ic_nav_image,
    ),
}
