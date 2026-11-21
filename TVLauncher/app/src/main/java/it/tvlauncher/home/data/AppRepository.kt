package it.tvlauncher.home.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppEntry(
    val key: String,
    val component: ComponentName,
    val label: String,
    val icon: ImageBitmap?,
    /** True when the app declares a TV launcher entry; false for phone-style apps. */
    val leanback: Boolean,
)

class AppRepository(private val context: Context) {
    private val pm: PackageManager get() = context.packageManager

    /** Every launchable app except this launcher. Hidden-app filtering happens later, in the UI state. */
    suspend fun load(): List<AppEntry> = withContext(Dispatchers.IO) {
        val tv = query(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val phone = query(Intent.CATEGORY_LAUNCHER)
        val tvKeys = tv.map { it.key() }.toSet()

        (tv.map { it to true } + phone.filter { it.key() !in tvKeys }.map { it to false })
            .filter { (ri, _) -> ri.activityInfo.packageName != context.packageName }
            .map { (ri, leanback) ->
                AppEntry(
                    key = ri.key(),
                    component = ComponentName(ri.activityInfo.packageName, ri.activityInfo.name),
                    label = ri.loadLabel(pm).toString(),
                    icon = runCatching { ri.loadIcon(pm).toBitmap(ICON_PX, ICON_PX).asImageBitmap() }.getOrNull(),
                    leanback = leanback,
                )
            }
    }

    private fun query(category: String): List<ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
        return if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
    }

    private fun ResolveInfo.key() = ComponentName(activityInfo.packageName, activityInfo.name).flattenToShortString()

    private companion object {
        const val ICON_PX = 192
    }
}
