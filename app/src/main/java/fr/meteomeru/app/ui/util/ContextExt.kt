package fr.meteomeru.app.ui.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/**
 * Unwraps any [ContextWrapper] chain (e.g. `ContextThemeWrapper`) to locate the host [Activity].
 */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext?.findActivity()
    else -> null
}
