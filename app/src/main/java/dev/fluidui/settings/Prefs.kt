package dev.fluidui.settings

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import dev.fluidui.engine.LiquidSettings

class Prefs(private val context: Context) {
    private val store = context.getSharedPreferences("fluid", Context.MODE_PRIVATE)

    var liquid: LiquidSettings
        get() {
            val d = LiquidSettings()
            return LiquidSettings(
                droplets = store.getInt("droplets", d.droplets),
                gravity = store.getFloat("gravity", d.gravity),
                fallSpeed = store.getFloat("fallSpeed", d.fallSpeed),
                movement = store.getFloat("movement", d.movement),
                settling = store.getFloat("settling", d.settling),
                widthFraction = store.getFloat("width", d.widthFraction),
                heightDp = store.getFloat("height", d.heightDp),
                offsetXDp = store.getFloat("offsetX", d.offsetXDp),
                topDp = store.getFloat("top", d.topDp),
                cornerDp = store.getFloat("corner", d.cornerDp),
                opacity = store.getFloat("opacity", d.opacity),
            ).sanitized()
        }
        set(s) {
            store.edit()
                .putInt("droplets", s.droplets)
                .putFloat("gravity", s.gravity)
                .putFloat("fallSpeed", s.fallSpeed)
                .putFloat("movement", s.movement)
                .putFloat("settling", s.settling)
                .putFloat("width", s.widthFraction)
                .putFloat("height", s.heightDp)
                .putFloat("offsetX", s.offsetXDp)
                .putFloat("top", s.topDp)
                .putFloat("corner", s.cornerDp)
                .putFloat("opacity", s.opacity)
                .apply()
        }

    /** Master switch for the custom System UI Now Bar overlay. Disabled by default. */
    var nowBarEnabled: Boolean
        get() = store.getBoolean("nowBarEnabled", false)
        set(value) = store.edit().putBoolean("nowBarEnabled", value).apply()

    /** Master switch for real System UI notification styling. Disabled by default. */
    var systemUiEnabled: Boolean
        get() = store.getBoolean("systemUiEnabled", false)
        set(value) {
            store.edit()
                .putBoolean("systemUiEnabled", value)
                .putBoolean("restartGuardDisabled", false)
                .putInt("restartGuardStarts", 0)
                .putLong("restartGuardLastStart", 0L)
                .apply()
        }

    val systemUiGuardDisabled: Boolean
        get() = store.getBoolean("restartGuardDisabled", false)

    var matchWallpaper: Boolean
        get() = store.getBoolean("matchWallpaper", true)
        set(value) = store.edit().putBoolean("matchWallpaper", value).apply()

    var hue: Float
        get() = store.getFloat("hue", 215f)
        set(value) = store.edit().putFloat("hue", value).apply()

    var intensity: Float
        get() = store.getFloat("intensity", 0.5f)
        set(value) = store.edit().putFloat("intensity", value).apply()

    /** The accent colour used for the liquid tint, from the chosen colour mode. */
    fun tint(): Int {
        if (matchWallpaper) {
            val colors = WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            colors?.let {
                // Dark wallpapers give dark colours; keep the hue but make it usable as a glass tint.
                val hsv = FloatArray(3)
                Color.colorToHSV(it.primaryColor.toArgb(), hsv)
                hsv[2] = hsv[2].coerceAtLeast(0.85f)
                return Color.HSVToColor(hsv)
            }
        }
        return Color.HSVToColor(floatArrayOf(hue, intensity, 1f))
    }
}
