package com.myop.app

import android.app.Activity
import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

object Language {
    val choices = listOf("fr" to "Français", "en" to "English")

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun chosen(context: Context): String? = prefs(context).getString("language", null)

    fun current(context: Context): String {
        val tag = if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java).applicationLocales.get(0)?.language
        } else {
            chosen(context)
        }
        return tag ?: context.resources.configuration.locales.get(0).language
    }

    fun set(activity: Activity, tag: String) {
        prefs(activity).edit().putString("language", tag).commit()
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        } else {
            val app = activity.application
            @Suppress("DEPRECATION")
            app.resources.updateConfiguration(configured(app, tag), app.resources.displayMetrics)
            activity.recreate()
        }
    }

    private fun configured(context: Context, tag: String): Configuration {
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        return Configuration(context.resources.configuration).apply { setLocale(locale) }
    }

    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val tag = chosen(base) ?: return base
        return base.createConfigurationContext(configured(base, tag))
    }
}

class MyopApplication : Application() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Language.wrap(base))
}
