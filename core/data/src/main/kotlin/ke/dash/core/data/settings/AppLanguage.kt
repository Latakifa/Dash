package ke.dash.core.data.settings

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * The app's own language, separate from the phone's.
 *
 * Android 13+ keeps the choice itself (it also shows in Settings › Apps › Dash › Language).
 * On older phones we keep it and apply it in MainActivity.attachBaseContext through [wrap].
 * Plain SharedPreferences, because attachBaseContext runs before anything else is ready.
 */
object AppLanguage {
    /** Language tags we have strings for, English first. */
    val SUPPORTED = listOf("en", "sw")

    private const val PREFS = "dash_settings"
    private const val KEY = "app_language"

    /** The chosen tag ("en", "sw"), or null to follow the phone. */
    fun current(context: Context): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            if (locales == null || locales.isEmpty) null else locales[0].language
        } else {
            prefs(context).getString(KEY, null)
        }

    /** Switches the app's language; null follows the phone. The screen redraws in the new language. */
    fun set(activity: Activity, tag: String?) {
        val clean = tag?.takeIf { it in SUPPORTED }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.getSystemService(LocaleManager::class.java)?.applicationLocales =
                if (clean == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(clean)
        } else {
            prefs(activity).edit().apply { if (clean == null) remove(KEY) else putString(KEY, clean) }.apply()
            activity.recreate()
        }
    }

    /** For attachBaseContext on Android 12 and older: a context in the chosen language. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = prefs(base).getString(KEY, null)?.takeIf { it in SUPPORTED } ?: return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
