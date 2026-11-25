package com.example.util

import android.content.Context
import android.content.res.Configuration
import com.example.model.AppLanguage
import java.util.Locale

object LocaleHelper {
    private const val PREFS_NAME = "super_browser_prefs"
    private const val KEY_LANGUAGE = "app_language"

    fun getSavedLanguage(context: Context): AppLanguage {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_LANGUAGE, null)
        if (saved != null) {
            return AppLanguage.fromCode(saved)
        }
        val sysLang = Locale.getDefault().language
        return if (sysLang.startsWith("ar", ignoreCase = true)) {
            AppLanguage.ARABIC
        } else {
            AppLanguage.ENGLISH
        }
    }

    fun saveLanguage(context: Context, language: AppLanguage) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, language.code)
            .apply()
    }

    fun wrapContext(base: Context): Context {
        val language = getSavedLanguage(base)
        return applyLocale(base, language)
    }

    fun applyLocale(context: Context, language: AppLanguage): Context {
        val locale = Locale(language.code)
        Locale.setDefault(locale)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return context.createConfigurationContext(config)
    }
}
