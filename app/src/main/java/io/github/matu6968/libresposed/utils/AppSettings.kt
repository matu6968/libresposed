package io.github.matu6968.libresposed.utils

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import io.github.matu6968.libresposed.R
import org.xmlpull.v1.XmlPullParser
import java.util.Locale
import io.github.matu6968.libresposed.InstructionsActivity

object AppSettings {
    private const val PREFS = "libresposed_ui"
    private const val DARK = "dark_mode"
    private const val LANGUAGE = "language"

    const val SYSTEM = "system"
    const val DARK_ON = "on"
    const val DARK_OFF = "off"

    /**
     * Language tags bundled with the app, read from res/xml/locales_config.xml (the same file
     * Android 13+ uses for its per-app language settings).
     */
    fun bundledLanguages(context: Context): List<String> {
        val tags = mutableListOf<String>()
        context.resources.getXml(R.xml.locales_config).use { parser ->
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name == "locale") {
                    parser.getAttributeValue(ANDROID_NS, "name")?.let(tags::add)
                }
            }
        }
        return tags
    }

    /** A language's name in that language, e.g. "हिन्दी" for "hi", as upstream lists them. */
    fun displayName(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        return locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
    }

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    fun darkMode(context: Context): String {
        return prefs(context).getString(DARK, SYSTEM) ?: SYSTEM
    }

    fun language(context: Context): String {
        return prefs(context).getString(LANGUAGE, SYSTEM) ?: SYSTEM
    }

    fun setDarkMode(context: Context, value: String) {
        prefs(context).edit().putString(DARK, value).apply()
        applyDark(value)
    }

    fun setLanguage(context: Context, value: String) {
        prefs(context).edit().putString(LANGUAGE, value).apply()
        applyLanguage(value)
    }

    fun apply(context: Context) {
        applyDark(darkMode(context))
        applyLanguage(language(context))
        ensureLauncherVisible(context)
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun applyDark(value: String) {
        val mode = when (value) {
            DARK_ON -> AppCompatDelegate.MODE_NIGHT_YES
            DARK_OFF -> AppCompatDelegate.MODE_NIGHT_NO
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    private fun applyLanguage(value: String) {
        val locales = if (value == SYSTEM || value.isBlank()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(value)
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    private fun ensureLauncherVisible(context: Context) {
        val component = ComponentName(context, InstructionsActivity::class.java)
        val state = context.packageManager.getComponentEnabledSetting(component)
        if (state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
            state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
        ) {
            context.packageManager.setComponentEnabledSetting(
                component,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        }
    }
}
