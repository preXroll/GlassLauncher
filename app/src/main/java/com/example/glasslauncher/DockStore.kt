package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore

/** Dock'taki uygulamaları SharedPreferences'ta saklar. İlk açılışta telefon/mesaj/tarayıcı/kamera seçilir. */
class DockStore(private val context: Context) {

    companion object {
        const val MAX = 4
        private const val KEY = "dock"
        private const val SEPARATOR = "|"
    }

    private val prefs = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    fun load(apps: List<AppInfo>): List<String> {
        if (apps.isEmpty()) return emptyList()
        val saved = prefs.getString(KEY, null)
        val keys = when {
            saved == null -> defaults(apps).also { save(it) }
            saved.isEmpty() -> emptyList()
            else -> saved.split(SEPARATOR)
        }
        return keys.filter { k -> apps.any { it.key == k } }.take(MAX)
    }

    fun save(keys: List<String>) {
        prefs.edit().putString(KEY, keys.joinToString(SEPARATOR)).apply()
    }

    private fun defaults(apps: List<AppInfo>): List<String> {
        val pm = context.packageManager
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        )
        val result = mutableListOf<String>()
        for (intent in intents) {
            val pkg = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName ?: continue
            val app = apps.firstOrNull { it.packageName == pkg } ?: continue
            if (app.key !in result) result += app.key
        }
        return result
    }
}
