package ke.dash.core.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { System, Light, Dark }

/** Settings › Appearance. Kept in plain SharedPreferences so the first frame already has the right theme. */
object AppTheme {
    private const val PREFS = "dash_settings"
    private const val KEY = "theme_mode"
    @Volatile private var flow: MutableStateFlow<ThemeMode>? = null

    fun mode(context: Context): StateFlow<ThemeMode> = state(context).asStateFlow()

    fun set(context: Context, mode: ThemeMode) {
        prefs(context).edit().putString(KEY, mode.name).apply()
        state(context).value = mode
    }

    private fun state(context: Context): MutableStateFlow<ThemeMode> = flow ?: synchronized(this) {
        flow ?: MutableStateFlow(read(context)).also { flow = it }
    }

    private fun read(context: Context): ThemeMode =
        prefs(context).getString(KEY, null)?.let { saved -> ThemeMode.entries.firstOrNull { it.name == saved } } ?: ThemeMode.System

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
