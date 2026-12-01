package com.example.data

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

enum class LanguageRegion {
    DEFAULT,
    EUROPE,
    ASIA,
    MIDDLE_EAST,
}

data class AppLanguageOption(
    val tag: String, // "" for System Default (Auto), otherwise BCP-47 tag
    val badgeCode: String,
    val nativeName: String,
    val englishName: String,
    val region: LanguageRegion,
)

object AppLanguageManager {

    private const val PREFS_NAME = "qin_power_locale_prefs"
    private const val KEY_LANGUAGE_TAG = "selected_language_tag"
    const val TAG_SYSTEM_DEFAULT = ""

    val supportedLanguages: List<AppLanguageOption> = listOf(
        AppLanguageOption(
            tag = TAG_SYSTEM_DEFAULT,
            badgeCode = "Auto",
            nativeName = "System Default",
            englishName = "Follow device language",
            region = LanguageRegion.DEFAULT,
        ),
        AppLanguageOption(
            tag = "en",
            badgeCode = "en",
            nativeName = "English",
            englishName = "English",
            region = LanguageRegion.EUROPE,
        ),
        AppLanguageOption(
            tag = "it",
            badgeCode = "it",
            nativeName = "Italiano",
            englishName = "Italian",
            region = LanguageRegion.EUROPE,
        ),
        AppLanguageOption(
            tag = "es",
            badgeCode = "es",
            nativeName = "Español",
            englishName = "Spanish",
            region = LanguageRegion.EUROPE,
        ),
        AppLanguageOption(
            tag = "fr",
            badgeCode = "fr",
            nativeName = "Français",
            englishName = "French",
            region = LanguageRegion.EUROPE,
        ),
        AppLanguageOption(
            tag = "de",
            badgeCode = "de",
            nativeName = "Deutsch",
            englishName = "German",
            region = LanguageRegion.EUROPE,
        ),
        AppLanguageOption(
            tag = "pt",
            badgeCode = "pt",
            nativeName = "Português",
            englishName = "Portuguese",
            region = LanguageRegion.EUROPE,
        ),
        AppLanguageOption(
            tag = "zh-CN",
            badgeCode = "zh-CN",
            nativeName = "简体中文",
            englishName = "Chinese (Simplified)",
            region = LanguageRegion.ASIA,
        ),
        AppLanguageOption(
            tag = "ja",
            badgeCode = "ja",
            nativeName = "日本語",
            englishName = "Japanese",
            region = LanguageRegion.ASIA,
        ),
        AppLanguageOption(
            tag = "ko",
            badgeCode = "ko",
            nativeName = "한국어",
            englishName = "Korean",
            region = LanguageRegion.ASIA,
        ),
        AppLanguageOption(
            tag = "ar",
            badgeCode = "ar",
            nativeName = "العربية",
            englishName = "Arabic",
            region = LanguageRegion.MIDDLE_EAST,
        ),
    )

    fun getSelectedLanguageTag(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = context.getSystemService(LocaleManager::class.java)
            val appLocales = localeManager?.applicationLocales
            if (appLocales != null) {
                if (appLocales.isEmpty) {
                    return TAG_SYSTEM_DEFAULT
                }
                val firstTag = normalizeTag(appLocales[0]?.toLanguageTag().orEmpty())
                if (firstTag.isNotEmpty()) {
                    return firstTag
                }
            }
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return normalizeTag(prefs.getString(KEY_LANGUAGE_TAG, TAG_SYSTEM_DEFAULT).orEmpty())
    }

    fun setSelectedLanguageTag(activity: Activity, tag: String) {
        val normalized = normalizeTag(tag)
        activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE_TAG, normalized)
            .apply()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = activity.getSystemService(LocaleManager::class.java)
            if (localeManager != null) {
                localeManager.applicationLocales = if (normalized.isEmpty()) {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList.forLanguageTags(normalized)
                }
                return
            }
        }

        activity.recreate()
    }

    fun wrapContext(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+ LocaleManager handles Activity/Service configuration natively.
            return base
        }
        val tag = getSelectedLanguageTag(base)
        if (tag.isEmpty()) {
            return base
        }
        return createLocalizedContext(base, tag)
    }

    fun localizedContext(context: Context): Context {
        val tag = getSelectedLanguageTag(context)
        if (tag.isEmpty()) {
            return context
        }
        return createLocalizedContext(context, tag)
    }

    private fun createLocalizedContext(base: Context, tag: String): Context {
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale))
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    private fun normalizeTag(raw: String): String {
        if (raw.isBlank()) return TAG_SYSTEM_DEFAULT
        val lower = raw.replace('_', '-').lowercase(Locale.ROOT)
        return when {
            lower == "zh-cn" || lower == "zh-hans" || lower.startsWith("zh-hans-") || lower == "zh" -> "zh-CN"
            lower.startsWith("it") -> "it"
            lower.startsWith("es") -> "es"
            lower.startsWith("fr") -> "fr"
            lower.startsWith("de") -> "de"
            lower.startsWith("pt") -> "pt"
            lower.startsWith("ja") -> "ja"
            lower.startsWith("ko") -> "ko"
            lower.startsWith("ar") -> "ar"
            lower.startsWith("en") -> "en"
            else -> TAG_SYSTEM_DEFAULT
        }
    }
}
