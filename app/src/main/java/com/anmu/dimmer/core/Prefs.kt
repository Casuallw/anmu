package com.anmu.dimmer.core

import android.content.Context

object Prefs {
    private const val FILE_NAME = "anmu_prefs"
    private const val KEY_LEVEL = "level_tenths"
    private const val KEY_ENABLED = "enabled"

    private fun preferences(context: Context) =
        (context.applicationContext ?: context).getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun getLevel(context: Context): Int =
        DimMath.clamp(preferences(context).getInt(KEY_LEVEL, DimMath.DEFAULT_LEVEL_TENTHS))

    fun setLevel(context: Context, tenths: Int) {
        preferences(context).edit().putInt(KEY_LEVEL, DimMath.clamp(tenths)).apply()
    }

    fun isEnabled(context: Context): Boolean =
        preferences(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }
}
