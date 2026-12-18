package fr.meteomeru.app.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

enum class AppLanguage {
    SYSTEM,
    FRENCH,
    ENGLISH;

    fun resolveIsEnglish(): Boolean = when (this) {
        ENGLISH -> true
        FRENCH -> false
        SYSTEM -> Locale.getDefault().language.equals("en", ignoreCase = true)
    }

    fun displayLabel(): String = when (this) {
        SYSTEM -> if (AppStrings.isEn) "Auto (System)" else "Auto (Système)"
        FRENCH -> "Français"
        ENGLISH -> "English"
    }

    companion object {
        fun fromKey(key: String?): AppLanguage =
            entries.firstOrNull { it.name == key } ?: SYSTEM
    }
}

object AppStrings {
    // Starts as FRENCH so pure-JVM unit tests on en_US CI runners remain deterministic
    // until WeatherPreferencesManager.init(context) loads SYSTEM / persisted user choice.
    @Volatile
    var currentLanguage: AppLanguage = AppLanguage.FRENCH

    val isEn: Boolean
        get() = currentLanguage.resolveIsEnglish()

    val locale: Locale
        get() = if (isEn) Locale.US else Locale.FRANCE

    val appName: String
        get() = if (isEn) "Meteo Meru" else "Météo Méru"

    inline fun tr(fr: String, en: String): String = if (isEn) en else fr
}

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.FRENCH }

@Composable
fun isEnglish(): Boolean = LocalAppLanguage.current.resolveIsEnglish()

@Composable
fun tr(fr: String, en: String): String =
    if (LocalAppLanguage.current.resolveIsEnglish()) en else fr
