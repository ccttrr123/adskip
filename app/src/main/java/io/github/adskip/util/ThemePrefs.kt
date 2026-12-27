package io.github.adskip.util

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import io.github.adskip.R

enum class Palette(val title: String, val style: Int, val start: Int, val end: Int) {
    GLACIER("冰川", R.style.Glacier, 0xFF83DDFF.toInt(), 0xFFA59BFF.toInt()),
    MINT("青柠", R.style.Mint, 0xFF9FEECE.toInt(), 0xFF41BBBF.toInt()),
    SUNSET("晚霞", R.style.Sunset, 0xFFFFC68D.toInt(), 0xFFEF85A8.toInt()),
    IRIS("鸢尾", R.style.Iris, 0xFFE8B0F7.toInt(), 0xFF997AF6.toInt())
}

/**
 * 独立保存配色、夜间模式和液态玻璃偏好。
 *
 * 三种标准选项：跟随系统 / 浅色 / 深色。
 * 应用方式用 AppCompatDelegate.setDefaultNightMode —— 它会自己重建界面，
 * 所以改完不需要手动重启应用。
 */
object ThemePrefs {

    private const val PREF = "adskip_theme"
    private const val KEY = "mode"
    private const val PALETTE = "palette"
    private const val LIQUID_GLASS = "liquid_glass"

    fun liquidGlass(context: Context): Boolean =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(LIQUID_GLASS, true)

    fun setLiquidGlass(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putBoolean(LIQUID_GLASS, enabled).apply()
    }

    fun palette(context: Context): Palette {
        val name = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(PALETTE, null)
        return Palette.entries.find { it.name == name } ?: Palette.GLACIER
    }

    fun setPalette(context: Context, palette: Palette) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(PALETTE, palette.name).apply()
    }

    const val FOLLOW_SYSTEM = 0
    const val LIGHT = 1
    const val DARK = 2

    fun mode(context: Context): Int =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY, FOLLOW_SYSTEM)

    fun setMode(context: Context, mode: Int) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(KEY, mode).apply()
        apply(mode)
    }

    fun apply(mode: Int) {
        AppCompatDelegate.setDefaultNightMode(
            when (mode) {
                LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                DARK -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )
    }
}
