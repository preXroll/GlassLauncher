package com.example.glasslauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import java.text.Collator

class AppRepository(private val context: Context) {

    /** Arka plan iş parçacığında çağırın: ikonları çizer. */
    fun load(): List<AppInfo> {
        val pm = context.packageManager
        val sizePx = (64 * context.resources.displayMetrics.density).toInt()
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val collator = Collator.getInstance()

        return pm.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map { ri ->
                val ai = ri.activityInfo
                AppInfo(
                    label = ri.loadLabel(pm).toString(),
                    component = ComponentName(ai.packageName, ai.name),
                    category = Category.from(ai.applicationInfo.category),
                    icon = IconRenderer.render(ri.loadIcon(pm), sizePx)
                )
            }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
    }
}
