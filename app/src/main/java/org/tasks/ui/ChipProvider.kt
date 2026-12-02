package org.tasks.ui

import android.app.Activity
import org.tasks.R
import org.tasks.billing.Inventory
import org.tasks.compose.chips.ChipDataProvider
import org.tasks.themes.ColorProvider
import org.tasks.themes.chipColors
import javax.inject.Inject

@Deprecated("remove me")
@Suppress("DEPRECATION")
class ChipProvider
    @Inject
    constructor(
        private val activity: Activity,
        private val inventory: Inventory,
        val lists: ChipDataProvider,
        private val colorProvider: ColorProvider,
    ) {
        private val isDark = activity.resources.getBoolean(R.bool.is_dark)

        fun getColor(theme: Int): Int {
            if (theme != 0) {
                val color = colorProvider.getChipColor(theme)
                if (color.isFree || inventory.purchasedThemes()) {
                    return color.primaryColor
                }
            }
            return chipColors(activity.getColor(org.tasks.kmp.R.color.grey_300), isDark).backgroundColor
        }
    }
