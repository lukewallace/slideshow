package com.usbscreensaver

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

internal object AppLanguage {
    // Keep this order in sync with R.array.language_names.
    val tags = listOf("en", "es", "pt", "fr", "it", "ar", "de", "pl")
    const val KEY = "app_language"

    fun selected(context: Context): Int {
        val prefs = context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
        return tags.indexOf(prefs.getString(KEY, "en")).coerceAtLeast(0)
    }

    fun wrap(context: Context): Context {
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale.forLanguageTag(tags[selected(context)]))
        return context.createConfigurationContext(config)
    }
}
