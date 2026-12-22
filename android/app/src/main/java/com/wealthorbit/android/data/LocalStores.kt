package com.wealthorbit.android.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class WatchItem(
    val kind: String,
    val id: String,
    val label: String,
)

class WatchlistStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("wealth_orbit_watchlist", Context.MODE_PRIVATE)

    fun load(): List<WatchItem> {
        val raw = prefs.getString(KEY, null) ?: return defaultItems()
        return decode(raw).ifEmpty { defaultItems() }
    }

    fun save(items: List<WatchItem>) {
        prefs.edit().putString(KEY, encode(items)).apply()
    }

    fun toggle(item: WatchItem): List<WatchItem> {
        val current = load().toMutableList()
        val index = current.indexOfFirst { it.kind == item.kind && it.id.equals(item.id, ignoreCase = true) }
        if (index >= 0) current.removeAt(index) else current.add(item)
        save(current)
        return current
    }

    fun contains(kind: String, id: String): Boolean =
        load().any { it.kind == kind && it.id.equals(id, ignoreCase = true) }

    companion object {
        private const val KEY = "items"
        private val json = Json { ignoreUnknownKeys = true }

        fun defaultItems(): List<WatchItem> = listOf(
            WatchItem("STOCK", "RELIANCE", "RELIANCE"),
            WatchItem("STOCK", "TCS", "TCS"),
            WatchItem("STOCK", "INFY", "INFY"),
            WatchItem("STOCK", "HDFCBANK", "HDFCBANK"),
            WatchItem("STOCK", "ITC", "ITC"),
        )

        fun encode(items: List<WatchItem>): String = json.encodeToString(items)

        fun decode(raw: String): List<WatchItem> =
            runCatching { json.decodeFromString<List<WatchItem>>(raw) }.getOrDefault(emptyList())
    }
}

class ScreenCache(context: Context) {
    private val dir = File(context.applicationContext.filesDir, "screen-cache").apply { mkdirs() }

    fun write(key: String, json: String) {
        File(dir, "$key.json").writeText(json)
        File(dir, "updated.txt").writeText(System.currentTimeMillis().toString())
    }

    fun read(key: String): String? {
        val file = File(dir, "$key.json")
        return if (file.isFile) file.readText() else null
    }

    fun updatedLabel(): String? {
        val file = File(dir, "updated.txt")
        if (!file.isFile) return null
        val millis = file.readText().toLongOrNull() ?: return null
        val fmt = java.text.SimpleDateFormat("dd MMM, h:mm a", java.util.Locale.US)
        return fmt.format(java.util.Date(millis))
    }

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    fun sizeLabel(): String {
        val bytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return if (bytes < 1024) "$bytes B"
        else if (bytes < 1024 * 1024) "${bytes / 1024} KB"
        else String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    }
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

class ThemeStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("wealth_orbit_theme", Context.MODE_PRIVATE)

    fun load(): ThemeMode = runCatching {
        ThemeMode.valueOf(prefs.getString(KEY, ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
    }.getOrDefault(ThemeMode.SYSTEM)

    fun save(mode: ThemeMode) {
        prefs.edit().putString(KEY, mode.name).apply()
    }

    companion object {
        private const val KEY = "mode"
    }
}
