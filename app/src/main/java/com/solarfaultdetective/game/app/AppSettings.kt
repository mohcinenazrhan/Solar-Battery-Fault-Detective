package com.solarfaultdetective.game.app

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.solarfaultdetective.game.designsystem.Contrast

/**
 * Player preferences in app-private SharedPreferences (never leaves the device, excluded from backup).
 *
 * - [soundEnabled], [soundCaptions] and [haptics] are independent opt-ins, all off by default. Captions show with sound off.
 * - [reduceMotion] is the in-app switch; [effectiveReduceMotion] also honours the system "remove animations" setting.
 * - [highContrast] drives [Contrast], which the design-system palette reads.
 * - [guideSeen] is set only by a deliberate Start/Skip on the first-run guide, never by leaving it with Back.
 *
 * Every setter writes through to disk and updates Compose state, so the UI reacts immediately.
 */
@Stable
class AppSettings(context: Context) {
    private val app = context.applicationContext
    private val prefs: SharedPreferences = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var soundEnabled by mutableStateOf(prefs.getBoolean(KEY_SOUND, false))
        private set
    var soundCaptions by mutableStateOf(prefs.getBoolean(KEY_SOUND_CAPTIONS, false))
        private set
    var haptics by mutableStateOf(prefs.getBoolean(KEY_HAPTICS, false))
        private set
    var reduceMotion by mutableStateOf(prefs.getBoolean(KEY_REDUCE_MOTION, false))
        private set
    var highContrast by mutableStateOf(prefs.getBoolean(KEY_HIGH_CONTRAST, false))
        private set
    var guideSeen by mutableStateOf(prefs.getBoolean(KEY_GUIDE_SEEN, false))
        private set

    init { Contrast.enabled = highContrast }

    fun updateSound(on: Boolean) { soundEnabled = on; prefs.edit().putBoolean(KEY_SOUND, on).apply() }
    fun updateCaptions(on: Boolean) { soundCaptions = on; prefs.edit().putBoolean(KEY_SOUND_CAPTIONS, on).apply() }
    fun updateHaptics(on: Boolean) { haptics = on; prefs.edit().putBoolean(KEY_HAPTICS, on).apply() }
    fun updateReduceMotion(on: Boolean) { reduceMotion = on; prefs.edit().putBoolean(KEY_REDUCE_MOTION, on).apply() }
    fun updateHighContrast(on: Boolean) {
        highContrast = on
        Contrast.enabled = on
        prefs.edit().putBoolean(KEY_HIGH_CONTRAST, on).apply()
    }
    fun markGuideSeen() { guideSeen = true; prefs.edit().putBoolean(KEY_GUIDE_SEEN, true).apply() }

    /** In-app switch OR system animation scale of 0 ("remove animations"). Reads the system value each call. */
    fun effectiveReduceMotion(): Boolean = reduceMotion || systemAnimationsOff(app)

    /** True when the device's own touch-feedback setting is off; the app then stays still too. */
    fun systemHapticsOff(): Boolean = systemHapticsOff(app)

    companion object {
        const val PREFS_NAME = "solar_settings"
        private const val KEY_SOUND = "sound_enabled"
        private const val KEY_SOUND_CAPTIONS = "sound_captions"
        private const val KEY_HAPTICS = "haptics_enabled"
        private const val KEY_REDUCE_MOTION = "reduce_motion"
        private const val KEY_HIGH_CONTRAST = "high_contrast"
        private const val KEY_GUIDE_SEEN = "guide_seen"

        fun systemAnimationsOff(context: Context): Boolean = try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (_: Exception) {
            false
        }

        fun systemHapticsOff(context: Context): Boolean = try {
            @Suppress("DEPRECATION")
            Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0
        } catch (_: Exception) {
            false
        }
    }
}
