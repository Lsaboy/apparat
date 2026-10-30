package com.omniforge.apparat.core.settings

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * The app's own language, separate from the phone's. On Android 13+ the system stores it (and shows
 * it in the phone's per-app language settings); before that it's kept in our prefs and applied by
 * wrapping each context in [wrap].
 */
object AppLanguage {
    /** Language tags offered in Settings; "" follows the phone. */
    const val SYSTEM = ""
    val NATIVE_NAMES = linkedMapOf(
        "en" to "English",
        "hi" to "हिन्दी",
        "bn" to "বাংলা",
        "ta" to "தமிழ்",
        "te" to "తెలుగు",
        "mr" to "मराठी",
        "gu" to "ગુજરાતી",
        "kn" to "ಕನ್ನಡ",
        "ml" to "മലയാളം",
        "pa" to "ਪੰਜਾਬੀ",
    )
    val TAGS = listOf(SYSTEM) + NATIVE_NAMES.keys

    private const val PREFS = "apparat_settings"
    private const val KEY = "app_language"

    /** The chosen tag, or [SYSTEM]. */
    fun current(context: Context): String {
        val tag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags()
        } else {
            prefs(context).getString(KEY, SYSTEM).orEmpty()
        }
        return offeredTag(tag)
    }

    /** The offered language a stored tag list ("hi-IN", "hi-IN,en") means, or [SYSTEM]. */
    internal fun offeredTag(tags: String): String {
        val language = tags.substringBefore(',').substringBefore('-').lowercase(Locale.ROOT)
        return if (language in TAGS) language else SYSTEM
    }

    /**
     * Switches to [tag]. On Android 13+ the system recreates the activity itself; before that the
     * caller has to recreate it so [wrap] picks the new language up.
     */
    fun set(context: Context, tag: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales =
                if (tag == SYSTEM) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        } else {
            prefs(context).edit().putString(KEY, tag).apply()
        }
    }

    /** Before Android 13: [base] with the chosen language applied; unchanged otherwise. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = prefs(base).getString(KEY, SYSTEM).orEmpty()
        if (tag == SYSTEM) {
            // Back to the phone's language: dates and numbers mustn't stay in the one chosen before.
            Locale.setDefault(Resources.getSystem().configuration.locales[0])
            return base
        }
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
