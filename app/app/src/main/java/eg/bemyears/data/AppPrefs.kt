package eg.bemyears.data

import android.content.Context

data class AppSettings(
    val fontSizeSp: Float = 26f,
    val themeMode: String = THEME_SYSTEM,
    val contextHint: String = "",
    val overlayOpacity: Float = 0.90f,
    val overlayFontSizeSp: Float = 19f,
    val overlayHeightDp: Int = 116,
    val diarizationEnabled: Boolean = true,
    val onboardingDone: Boolean = false
) {
    companion object {
        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"
    }
}

object AppPrefs {
    private const val PREFS_NAME = "settings"
    private const val KEY_FONT_SIZE = "font_size_sp"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_CONTEXT_HINT = "context_hint"
    private const val KEY_OVERLAY_OPACITY = "overlay_opacity"
    private const val KEY_OVERLAY_FONT_SIZE = "overlay_font_size_sp"
    private const val KEY_OVERLAY_HEIGHT = "overlay_height_dp"
    private const val KEY_DIARIZATION = "diarization_enabled"
    private const val KEY_ONBOARDING_DONE = "onboarding_done"

    fun load(ctx: Context): AppSettings {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return AppSettings(
            fontSizeSp = prefs.getFloat(KEY_FONT_SIZE, 26f).coerceIn(18f, 36f),
            themeMode = prefs.getString(KEY_THEME_MODE, AppSettings.THEME_SYSTEM)
                ?: AppSettings.THEME_SYSTEM,
            contextHint = prefs.getString(KEY_CONTEXT_HINT, "") ?: "",
            overlayOpacity = prefs.getFloat(KEY_OVERLAY_OPACITY, 0.90f).coerceIn(0.60f, 1.0f),
            overlayFontSizeSp = prefs.getFloat(KEY_OVERLAY_FONT_SIZE, 19f).coerceIn(14f, 28f),
            overlayHeightDp = prefs.getInt(KEY_OVERLAY_HEIGHT, 116).coerceIn(80, 200),
            diarizationEnabled = prefs.getBoolean(KEY_DIARIZATION, true),
            onboardingDone = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        )
    }

    fun saveFontSize(ctx: Context, sp: Float) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_FONT_SIZE, sp.coerceIn(18f, 36f))
            .apply()
    }

    fun saveThemeMode(ctx: Context, mode: String) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_MODE, mode)
            .apply()
    }

    fun saveContextHint(ctx: Context, hint: String) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONTEXT_HINT, hint)
            .apply()
    }

    fun saveOverlayOpacity(ctx: Context, opacity: Float) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_OVERLAY_OPACITY, opacity.coerceIn(0.60f, 1.0f))
            .apply()
    }

    fun saveOverlayFontSize(ctx: Context, sp: Float) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_OVERLAY_FONT_SIZE, sp.coerceIn(14f, 28f))
            .apply()
    }

    fun saveOverlayHeight(ctx: Context, dp: Int) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_OVERLAY_HEIGHT, dp.coerceIn(80, 200))
            .apply()
    }

    fun saveDiarizationEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DIARIZATION, enabled)
            .apply()
    }

    fun saveOnboardingDone(ctx: Context, done: Boolean) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ONBOARDING_DONE, done)
            .apply()
    }
}
