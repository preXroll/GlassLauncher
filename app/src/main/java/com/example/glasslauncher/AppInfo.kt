package com.example.glasslauncher

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap

data class AppInfo(
    val label: String,
    val component: ComponentName,
    val category: Category,
    /** Önceden "squircle" olarak çizilmiş ikon. */
    val icon: Bitmap
) {
    val packageName: String get() = component.packageName
    val key: String get() = component.flattenToShortString()

    fun launchIntent(): Intent = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(component)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
}
