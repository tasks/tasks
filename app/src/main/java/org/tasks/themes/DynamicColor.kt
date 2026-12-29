package org.tasks.themes

import android.content.Context
import android.util.TypedValue
import com.google.android.material.color.DynamicColors

fun Context.dynamicPrimaryColor(): Int {
    val typedValue = TypedValue()
    DynamicColors.wrapContextIfAvailable(this)
        .theme
        .resolveAttribute(androidx.appcompat.R.attr.colorPrimary, typedValue, true)
    return typedValue.data
}
