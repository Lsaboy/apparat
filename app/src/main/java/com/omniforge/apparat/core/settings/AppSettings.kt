package com.omniforge.apparat.core.settings

import com.omniforge.apparat.R
import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.core.util.OutputSaver

enum class ThemeStyle(@StringRes val displayName: Int) {
    SYSTEM(R.string.theme_system),
    LIGHT(R.string.theme_light),
    DARK(R.string.theme_dark);

    companion object {
        fun fromStoredName(name: String?): ThemeStyle {
            return when (name?.uppercase()) {
                "LIGHT", "CLASSIC_IVORY" -> LIGHT
                "DARK", "ATELIER_CHARCOAL", "AMOLED" -> DARK
                "SYSTEM", "MATERIAL_YOU", null, "" -> SYSTEM
                else -> runCatching { valueOf(name) }.getOrDefault(SYSTEM)
            }
        }
    }
}

enum class SaveMode(@StringRes val label: Int, @StringRes val description: Int) {
    NEW_COPY(R.string.save_new_copy, R.string.save_new_copy_desc),
    OVERWRITE_ORIGINAL(R.string.save_overwrite, R.string.save_overwrite_desc)
}

data class AccentSwatch(@StringRes val name: Int, val color: Color)

val AppAccentSwatches = listOf(
    AccentSwatch(R.string.accent_orange, BraunOrange),
    AccentSwatch(R.string.accent_slate, Color(0xFF5E6572)),
    AccentSwatch(R.string.accent_blue, TechnicalIndicatorBlue),
    AccentSwatch(R.string.accent_green, TechnicalIndicatorGreen),
    AccentSwatch(R.string.accent_amber, TechnicalIndicatorYellow),
    AccentSwatch(R.string.accent_red, TechnicalIndicatorRed)
)

class AppSettings(context: Context) {
    companion object {
        /** What a new phone shows first: the paperwork jobs people install this for. */
        val DEFAULT_SHORTCUTS = setOf("pdf_shrink", "image_shrink", "portal_photo", "document_scan")
    }

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("apparat_settings", Context.MODE_PRIVATE)

    var themeStyle: ThemeStyle
        get() {
            val name = prefs.getString("theme_style", null)
            return ThemeStyle.fromStoredName(name)
        }
        set(value) = prefs.edit().putString("theme_style", value.name).apply()

    var hasSeenAppearancePrompt: Boolean
        get() = prefs.getBoolean("has_seen_appearance_prompt", false)
        set(value) = prefs.edit().putBoolean("has_seen_appearance_prompt", value).apply()

    /** Subfolder of Downloads that outputs are saved to (see OutputSaver). */
    var saveFolderName: String
        get() = OutputSaver.sanitizeFolderName(prefs.getString("save_folder_name", OutputSaver.DEFAULT_FOLDER) ?: OutputSaver.DEFAULT_FOLDER)
        set(value) = prefs.edit().putString("save_folder_name", OutputSaver.sanitizeFolderName(value)).apply()

    /** A folder picked with the system folder picker (persisted tree URI), used instead of Downloads. */
    var saveTreeUri: String?
        get() = prefs.getString("save_tree_uri", null)
        set(value) = prefs.edit().apply { if (value == null) remove("save_tree_uri") else putString("save_tree_uri", value) }.apply()

    var accentIndex: Int
        get() = prefs.getInt("accent_index", 0).coerceIn(0, AppAccentSwatches.size - 1)
        set(value) = prefs.edit().putInt("accent_index", value).apply()

    var defaultSaveMode: SaveMode
        get() {
            val name = prefs.getString("default_save_mode", SaveMode.NEW_COPY.name) ?: SaveMode.NEW_COPY.name
            return runCatching { SaveMode.valueOf(name) }.getOrDefault(SaveMode.NEW_COPY)
        }
        set(value) = prefs.edit().putString("default_save_mode", value.name).apply()

    var enabledShortcuts: Set<String>
        get() = prefs.getStringSet("enabled_shortcuts", DEFAULT_SHORTCUTS) ?: emptySet()
        set(value) = prefs.edit().putStringSet("enabled_shortcuts", value).apply()

    var isGridView: Boolean
        get() = prefs.getBoolean("is_grid_view", true)
        set(value) = prefs.edit().putBoolean("is_grid_view", value).apply()

    var hasAskedNotificationPermission: Boolean
        get() = prefs.getBoolean("asked_notification_permission", false)
        set(value) = prefs.edit().putBoolean("asked_notification_permission", value).apply()

    val currentAccentColor: Color
        get() = AppAccentSwatches[accentIndex].color

    enum class AppIconVariant(@StringRes val displayName: Int, val aliasName: String) {
        IVORY(R.string.theme_light, "LauncherIvory"),
        CHARCOAL(R.string.theme_dark, "LauncherCharcoal")
    }

    var appIconVariant: AppIconVariant
        get() {
            val name = prefs.getString("app_icon_variant", AppIconVariant.IVORY.name) ?: AppIconVariant.IVORY.name
            return runCatching { AppIconVariant.valueOf(name) }.getOrDefault(AppIconVariant.IVORY)
        }
        set(value) = prefs.edit().putString("app_icon_variant", value.name).apply()

    fun applyIconVariant(context: Context, variant: AppIconVariant) {
        appIconVariant = variant
        runCatching {
            val pm = context.packageManager
            val ivoryComponent = android.content.ComponentName(context, "${context.packageName}.LauncherIvory")
            val charcoalComponent = android.content.ComponentName(context, "${context.packageName}.LauncherCharcoal")

            val enableIvory = (variant == AppIconVariant.IVORY)
            pm.setComponentEnabledSetting(
                ivoryComponent,
                if (enableIvory) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                android.content.pm.PackageManager.DONT_KILL_APP
            )
            pm.setComponentEnabledSetting(
                charcoalComponent,
                if (!enableIvory) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                android.content.pm.PackageManager.DONT_KILL_APP
            )
        }
    }

    fun updateLauncherShortcuts(context: Context) {
        runCatching {
            val targetIds = enabledShortcuts
            val selectedTools = com.omniforge.apparat.core.model.ALL_TOOLS.filter { it.id in targetIds }.take(4)
            val effectiveTools = if (selectedTools.isNotEmpty()) {
                selectedTools
            } else {
                com.omniforge.apparat.core.model.ALL_TOOLS.filter { it.id in DEFAULT_SHORTCUTS }.take(4)
            }

            val iconRes = if (appIconVariant == AppIconVariant.CHARCOAL) com.omniforge.apparat.R.mipmap.ic_launcher_charcoal else com.omniforge.apparat.R.mipmap.ic_launcher
            val shortcuts = effectiveTools.map { tool ->
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("apparat://${tool.id}")).apply {
                    setClass(context, com.omniforge.apparat.MainActivity::class.java)
                    flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                androidx.core.content.pm.ShortcutInfoCompat.Builder(context, "shortcut_${tool.id}")
                    .setShortLabel(context.getString(tool.shortTitle))
                    .setLongLabel(context.getString(tool.title))
                    .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(context, iconRes))
                    .setIntent(intent)
                    .build()
            }
            androidx.core.content.pm.ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
        }
    }
}
