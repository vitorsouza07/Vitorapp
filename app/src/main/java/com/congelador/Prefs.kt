package com.congelador

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("congelador", Context.MODE_PRIVATE)
    fun blocked(c: Context): Set<String> = sp(c).getStringSet("blocked", emptySet())!!.toSet()
    fun setBlocked(c: Context, s: Set<String>) = sp(c).edit().putStringSet("blocked", s).apply()
    fun enabled(c: Context) = sp(c).getBoolean("enabled", false)
    fun setEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("enabled", v).apply()
}
