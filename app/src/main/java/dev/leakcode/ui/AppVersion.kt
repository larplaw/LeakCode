package dev.leakcode.ui

import android.content.Context

/** Reads the version name from the installed package (no BuildConfig needed). */
@Suppress("DEPRECATION")
fun appVersionName(context: Context): String = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
} catch (_: Exception) {
    ""
}
