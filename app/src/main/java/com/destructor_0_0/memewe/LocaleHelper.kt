package com.destructor_0_0.memewe

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

object LocaleHelper {

    fun applyLocale(context: Context, langCode: String): Context {
        val locale = Locale(langCode)
        Locale.setDefault(locale)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        return context.createConfigurationContext(config)
    }

    fun getSavedLanguage(context: Context): String {
        return context.getSharedPreferences("MEMEWE_Prefs", Context.MODE_PRIVATE)
            .getString("language", "es") ?: "es"
    }
}