package com.samadhaansetu.ui.lang

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import java.util.Locale

/** Per-app locale without the appcompat artifact (API 24+). */
object LocaleHelper {
    fun wrap(base: Context, lang: String): Context {
        val locale = Locale(lang)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    fun currentLang(context: Context): String =
        context.resources.configuration.locales.get(0).language
            .takeIf { it in setOf("en", "hi", "bn") } ?: "en"
}

/** Find the Activity behind a (possibly wrapped) Context. */
fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
