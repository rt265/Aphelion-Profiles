package com.rt265.aphelionprofiles

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList

internal enum class AppLanguage {
    SYSTEM,
    SIMPLIFIED_CHINESE,
    ENGLISH,
    ;

    fun apply(context: Context) {
        val manager = context.getSystemService(LocaleManager::class.java) ?: return
        manager.applicationLocales = when (this) {
            SYSTEM -> LocaleList.getEmptyLocaleList()
            SIMPLIFIED_CHINESE -> LocaleList.forLanguageTags("zh-CN")
            ENGLISH -> LocaleList.forLanguageTags("en")
        }
    }

    companion object {
        fun current(context: Context): AppLanguage {
            val manager = context.getSystemService(LocaleManager::class.java) ?: return SYSTEM
            val locales = manager.applicationLocales
            if (locales.isEmpty) return SYSTEM
            return when (locales[0].language) {
                "zh" -> SIMPLIFIED_CHINESE
                else -> ENGLISH
            }
        }
    }
}
