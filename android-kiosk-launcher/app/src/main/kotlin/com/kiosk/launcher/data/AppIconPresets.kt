package com.kiosk.launcher.data

import org.json.JSONObject

/**
 * 50 built-in minimalist vector icon presets assignable per package, completely separate from
 * the automatic minimalist icon adjuster toggle.
 */
object AppIconPresets {

    enum class PresetCategory(val id: String) {
        COMMUNICATION("communication"),
        PRODUCTIVITY("productivity"),
        MEDIA("media"),
        WEB_TRAVEL("web_travel"),
        SECURITY_SYSTEM("security_system"),
        FOCUS_LIFESTYLE("focus_lifestyle"),
        SYMBOLS_WORK("symbols_work");

        companion object {
            fun fromId(id: String?): PresetCategory =
                entries.firstOrNull { it.id == id } ?: COMMUNICATION
        }
    }

    enum class IconStyleMode(val id: String) {
        THEME_AUTO("theme_auto"),
        MONOCHROME("monochrome"),
        ACCENT_SOLID("accent_solid"),
        INVERTED("inverted");

        companion object {
            fun fromId(id: String?): IconStyleMode =
                entries.firstOrNull { it.id == id } ?: THEME_AUTO
        }
    }

    enum class IconShape(val id: String) {
        SQUIRCLE("squircle"),
        ROUNDED("rounded"),
        CIRCLE("circle");

        companion object {
            fun fromId(id: String?): IconShape =
                entries.firstOrNull { it.id == id } ?: SQUIRCLE
        }
    }

    data class AppIconPreset(
        val id: Int,
        val key: String,
        val category: PresetCategory,
        val title: String
    )

    data class AppIconOverride(
        val presetId: Int,
        val styleMode: IconStyleMode = IconStyleMode.THEME_AUTO,
        val shape: IconShape = IconShape.SQUIRCLE,
        val customAccentId: String? = null
    ) {
        fun normalized(): AppIconOverride = copy(
            presetId = presetId.coerceIn(1, PRESETS.size),
            customAccentId = customAccentId
                ?.takeIf { it.isNotBlank() }
                ?.let { LockScreenConfig.LockAccent.fromId(it).id }
        )
    }

    val PRESETS: List<AppIconPreset> = listOf(
        // Communication (1..7)
        AppIconPreset(1, "phone", PresetCategory.COMMUNICATION, "Phone"),
        AppIconPreset(2, "message", PresetCategory.COMMUNICATION, "Messages"),
        AppIconPreset(3, "mail", PresetCategory.COMMUNICATION, "Mail"),
        AppIconPreset(4, "chat", PresetCategory.COMMUNICATION, "Chat"),
        AppIconPreset(5, "contacts", PresetCategory.COMMUNICATION, "Contacts"),
        AppIconPreset(6, "video", PresetCategory.COMMUNICATION, "Video Call"),
        AppIconPreset(7, "mic", PresetCategory.COMMUNICATION, "Voice"),

        // Productivity (8..15)
        AppIconPreset(8, "notes", PresetCategory.PRODUCTIVITY, "Notes"),
        AppIconPreset(9, "calendar", PresetCategory.PRODUCTIVITY, "Calendar"),
        AppIconPreset(10, "tasks", PresetCategory.PRODUCTIVITY, "Tasks"),
        AppIconPreset(11, "clock", PresetCategory.PRODUCTIVITY, "Clock"),
        AppIconPreset(12, "alarm", PresetCategory.PRODUCTIVITY, "Alarm"),
        AppIconPreset(13, "calculator", PresetCategory.PRODUCTIVITY, "Calculator"),
        AppIconPreset(14, "document", PresetCategory.PRODUCTIVITY, "Docs"),
        AppIconPreset(15, "folder", PresetCategory.PRODUCTIVITY, "Files"),

        // Media & Reading (16..22)
        AppIconPreset(16, "camera", PresetCategory.MEDIA, "Camera"),
        AppIconPreset(17, "gallery", PresetCategory.MEDIA, "Photos"),
        AppIconPreset(18, "music", PresetCategory.MEDIA, "Music"),
        AppIconPreset(19, "play", PresetCategory.MEDIA, "Media"),
        AppIconPreset(20, "headphones", PresetCategory.MEDIA, "Audio"),
        AppIconPreset(21, "book", PresetCategory.MEDIA, "Books"),
        AppIconPreset(22, "newspaper", PresetCategory.MEDIA, "News"),

        // Web, Cloud & Travel (23..29)
        AppIconPreset(23, "globe", PresetCategory.WEB_TRAVEL, "Browser"),
        AppIconPreset(24, "search", PresetCategory.WEB_TRAVEL, "Search"),
        AppIconPreset(25, "map", PresetCategory.WEB_TRAVEL, "Maps"),
        AppIconPreset(26, "compass", PresetCategory.WEB_TRAVEL, "Navigate"),
        AppIconPreset(27, "weather", PresetCategory.WEB_TRAVEL, "Weather"),
        AppIconPreset(28, "cloud", PresetCategory.WEB_TRAVEL, "Cloud"),
        AppIconPreset(29, "download", PresetCategory.WEB_TRAVEL, "Downloads"),

        // Security & System (30..36)
        AppIconPreset(30, "shield", PresetCategory.SECURITY_SYSTEM, "Shield"),
        AppIconPreset(31, "lock", PresetCategory.SECURITY_SYSTEM, "Vault"),
        AppIconPreset(32, "key", PresetCategory.SECURITY_SYSTEM, "Keys"),
        AppIconPreset(33, "settings", PresetCategory.SECURITY_SYSTEM, "Settings"),
        AppIconPreset(34, "terminal", PresetCategory.SECURITY_SYSTEM, "Terminal"),
        AppIconPreset(35, "wifi", PresetCategory.SECURITY_SYSTEM, "Network"),
        AppIconPreset(36, "battery", PresetCategory.SECURITY_SYSTEM, "Power"),

        // Focus, Health & Lifestyle (37..43)
        AppIconPreset(37, "timer", PresetCategory.FOCUS_LIFESTYLE, "Focus Timer"),
        AppIconPreset(38, "flame", PresetCategory.FOCUS_LIFESTYLE, "Streak"),
        AppIconPreset(39, "heart", PresetCategory.FOCUS_LIFESTYLE, "Health"),
        AppIconPreset(40, "leaf", PresetCategory.FOCUS_LIFESTYLE, "Mindful"),
        AppIconPreset(41, "moon", PresetCategory.FOCUS_LIFESTYLE, "Night"),
        AppIconPreset(42, "sun", PresetCategory.FOCUS_LIFESTYLE, "Daylight"),
        AppIconPreset(43, "trophy", PresetCategory.FOCUS_LIFESTYLE, "Goals"),

        // Work, Commerce & Symbols (44..50)
        AppIconPreset(44, "briefcase", PresetCategory.SYMBOLS_WORK, "Work"),
        AppIconPreset(45, "graduation", PresetCategory.SYMBOLS_WORK, "Study"),
        AppIconPreset(46, "cart", PresetCategory.SYMBOLS_WORK, "Shop"),
        AppIconPreset(47, "wallet", PresetCategory.SYMBOLS_WORK, "Wallet"),
        AppIconPreset(48, "star", PresetCategory.SYMBOLS_WORK, "Featured"),
        AppIconPreset(49, "diamond", PresetCategory.SYMBOLS_WORK, "Gem"),
        AppIconPreset(50, "bolt", PresetCategory.SYMBOLS_WORK, "Quick")
    )

    fun byId(id: Int): AppIconPreset =
        PRESETS.firstOrNull { it.id == id } ?: PRESETS.first()

    fun encodeOverrides(map: Map<String, AppIconOverride>): String {
        val root = JSONObject()
        for ((pkg, rawOverride) in map) {
            if (pkg.isBlank()) continue
            val clean = rawOverride.normalized()
            val obj = JSONObject()
                .put("presetId", clean.presetId)
                .put("styleMode", clean.styleMode.id)
                .put("shape", clean.shape.id)
            if (!clean.customAccentId.isNullOrBlank()) {
                obj.put("customAccentId", clean.customAccentId)
            }
            root.put(pkg, obj)
        }
        return root.toString()
    }

    fun decodeOverrides(raw: String?): Map<String, AppIconOverride> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val result = linkedMapOf<String, AppIconOverride>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val pkg = keys.next()
                if (pkg.isBlank()) continue
                val obj = root.optJSONObject(pkg) ?: continue
                val presetId = obj.optInt("presetId", 0)
                if (presetId !in 1..PRESETS.size) continue
                val styleMode = IconStyleMode.fromId(obj.optString("styleMode"))
                val shape = IconShape.fromId(obj.optString("shape"))
                val accentRaw = obj.optString("customAccentId").takeIf { it.isNotBlank() }
                result[pkg] = AppIconOverride(
                    presetId = presetId,
                    styleMode = styleMode,
                    shape = shape,
                    customAccentId = accentRaw
                ).normalized()
            }
            result.toMap()
        }.getOrDefault(emptyMap())
    }
}
