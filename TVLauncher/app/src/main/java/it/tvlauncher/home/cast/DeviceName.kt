package it.tvlauncher.home.cast

import android.content.Context
import android.os.Build
import android.provider.Settings

/** The name other TVs see in their list. The user can change it; this is only the starting value. */
object DeviceName {
    const val MAX_CHARS = 40
    private const val FALLBACK = "TV"

    /** First non-blank candidate, trimmed and cut to [MAX_CHARS]; "TV" when there is none. */
    fun pick(candidates: List<String?>): String =
        candidates.firstNotNullOfOrNull { it?.trim()?.takeIf(String::isNotEmpty) }?.take(MAX_CHARS) ?: FALLBACK

    /** The name the user gave this device in Android (Settings > About), else the model. */
    fun default(context: Context): String {
        val cr = context.contentResolver
        return pick(
            listOf(
                runCatching { Settings.Global.getString(cr, Settings.Global.DEVICE_NAME) }.getOrNull(),
                runCatching { Settings.Secure.getString(cr, "bluetooth_name") }.getOrNull(),
                Build.MODEL,
            ),
        )
    }
}
