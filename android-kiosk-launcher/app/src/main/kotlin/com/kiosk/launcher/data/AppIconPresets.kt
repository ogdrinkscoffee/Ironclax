package com.kiosk.launcher.data

import org.json.JSONObject

/**
 * 100 built-in minimalist vector icon presets assignable per app or folder, completely separate
 * from the automatic minimalist icon adjuster toggle.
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
        val customAccentId: String? = null,
        val autoMinimal: Boolean = false
    ) {
        fun normalized(): AppIconOverride = copy(
            presetId = presetId.coerceIn(1, PRESETS.size),
            customAccentId = customAccentId
                ?.takeIf { it.isNotBlank() }
                ?.let { LockScreenConfig.LockAccent.fromId(it).id }
        )
    }

    val PRESETS: List<AppIconPreset> = listOf(
        // Communication (1..7, 51..58)
        AppIconPreset(1, "phone", PresetCategory.COMMUNICATION, "Phone"),
        AppIconPreset(2, "message", PresetCategory.COMMUNICATION, "Messages"),
        AppIconPreset(3, "mail", PresetCategory.COMMUNICATION, "Mail"),
        AppIconPreset(4, "chat", PresetCategory.COMMUNICATION, "Chat"),
        AppIconPreset(5, "contacts", PresetCategory.COMMUNICATION, "Contacts"),
        AppIconPreset(6, "video", PresetCategory.COMMUNICATION, "Video Call"),
        AppIconPreset(7, "mic", PresetCategory.COMMUNICATION, "Voice"),

        // Productivity (8..15, 59..66)
        AppIconPreset(8, "notes", PresetCategory.PRODUCTIVITY, "Notes"),
        AppIconPreset(9, "calendar", PresetCategory.PRODUCTIVITY, "Calendar"),
        AppIconPreset(10, "tasks", PresetCategory.PRODUCTIVITY, "Tasks"),
        AppIconPreset(11, "clock", PresetCategory.PRODUCTIVITY, "Clock"),
        AppIconPreset(12, "alarm", PresetCategory.PRODUCTIVITY, "Alarm"),
        AppIconPreset(13, "calculator", PresetCategory.PRODUCTIVITY, "Calculator"),
        AppIconPreset(14, "document", PresetCategory.PRODUCTIVITY, "Docs"),
        AppIconPreset(15, "folder", PresetCategory.PRODUCTIVITY, "Files"),

        // Media & Reading (16..22, 67..73)
        AppIconPreset(16, "camera", PresetCategory.MEDIA, "Camera"),
        AppIconPreset(17, "gallery", PresetCategory.MEDIA, "Photos"),
        AppIconPreset(18, "music", PresetCategory.MEDIA, "Music"),
        AppIconPreset(19, "play", PresetCategory.MEDIA, "Media"),
        AppIconPreset(20, "headphones", PresetCategory.MEDIA, "Audio"),
        AppIconPreset(21, "book", PresetCategory.MEDIA, "Books"),
        AppIconPreset(22, "newspaper", PresetCategory.MEDIA, "News"),

        // Web, Cloud & Travel (23..29, 74..80)
        AppIconPreset(23, "globe", PresetCategory.WEB_TRAVEL, "Browser"),
        AppIconPreset(24, "search", PresetCategory.WEB_TRAVEL, "Search"),
        AppIconPreset(25, "map", PresetCategory.WEB_TRAVEL, "Maps"),
        AppIconPreset(26, "compass", PresetCategory.WEB_TRAVEL, "Navigate"),
        AppIconPreset(27, "weather", PresetCategory.WEB_TRAVEL, "Weather"),
        AppIconPreset(28, "cloud", PresetCategory.WEB_TRAVEL, "Cloud"),
        AppIconPreset(29, "download", PresetCategory.WEB_TRAVEL, "Downloads"),

        // Security & System (30..36, 81..87)
        AppIconPreset(30, "shield", PresetCategory.SECURITY_SYSTEM, "Shield"),
        AppIconPreset(31, "lock", PresetCategory.SECURITY_SYSTEM, "Vault"),
        AppIconPreset(32, "key", PresetCategory.SECURITY_SYSTEM, "Keys"),
        AppIconPreset(33, "settings", PresetCategory.SECURITY_SYSTEM, "Settings"),
        AppIconPreset(34, "terminal", PresetCategory.SECURITY_SYSTEM, "Terminal"),
        AppIconPreset(35, "wifi", PresetCategory.SECURITY_SYSTEM, "Network"),
        AppIconPreset(36, "battery", PresetCategory.SECURITY_SYSTEM, "Power"),

        // Focus, Health & Lifestyle (37..43, 88..94)
        AppIconPreset(37, "timer", PresetCategory.FOCUS_LIFESTYLE, "Focus Timer"),
        AppIconPreset(38, "flame", PresetCategory.FOCUS_LIFESTYLE, "Streak"),
        AppIconPreset(39, "heart", PresetCategory.FOCUS_LIFESTYLE, "Health"),
        AppIconPreset(40, "leaf", PresetCategory.FOCUS_LIFESTYLE, "Mindful"),
        AppIconPreset(41, "moon", PresetCategory.FOCUS_LIFESTYLE, "Night"),
        AppIconPreset(42, "sun", PresetCategory.FOCUS_LIFESTYLE, "Daylight"),
        AppIconPreset(43, "trophy", PresetCategory.FOCUS_LIFESTYLE, "Goals"),

        // Work, Commerce & Symbols (44..50, 95..100)
        AppIconPreset(44, "briefcase", PresetCategory.SYMBOLS_WORK, "Work"),
        AppIconPreset(45, "graduation", PresetCategory.SYMBOLS_WORK, "Study"),
        AppIconPreset(46, "cart", PresetCategory.SYMBOLS_WORK, "Shop"),
        AppIconPreset(47, "wallet", PresetCategory.SYMBOLS_WORK, "Wallet"),
        AppIconPreset(48, "star", PresetCategory.SYMBOLS_WORK, "Featured"),
        AppIconPreset(49, "diamond", PresetCategory.SYMBOLS_WORK, "Gem"),
        AppIconPreset(50, "bolt", PresetCategory.SYMBOLS_WORK, "Quick"),

        // Added Communication (51..58)
        AppIconPreset(51, "group", PresetCategory.COMMUNICATION, "Group"),
        AppIconPreset(52, "broadcast", PresetCategory.COMMUNICATION, "Broadcast"),
        AppIconPreset(53, "megaphone", PresetCategory.COMMUNICATION, "Megaphone"),
        AppIconPreset(54, "voicemail", PresetCategory.COMMUNICATION, "Voicemail"),
        AppIconPreset(55, "inbox", PresetCategory.COMMUNICATION, "Inbox"),
        AppIconPreset(56, "send", PresetCategory.COMMUNICATION, "Send"),
        AppIconPreset(57, "rss", PresetCategory.COMMUNICATION, "Signal"),
        AppIconPreset(58, "headset", PresetCategory.COMMUNICATION, "Headset"),

        // Added Productivity (59..66)
        AppIconPreset(59, "clipboard", PresetCategory.PRODUCTIVITY, "Clipboard"),
        AppIconPreset(60, "pin", PresetCategory.PRODUCTIVITY, "Pin"),
        AppIconPreset(61, "bookmark", PresetCategory.PRODUCTIVITY, "Bookmark"),
        AppIconPreset(62, "edit", PresetCategory.PRODUCTIVITY, "Edit"),
        AppIconPreset(63, "scissors", PresetCategory.PRODUCTIVITY, "Scissors"),
        AppIconPreset(64, "archive", PresetCategory.PRODUCTIVITY, "Archive"),
        AppIconPreset(65, "printer", PresetCategory.PRODUCTIVITY, "Printer"),
        AppIconPreset(66, "qr", PresetCategory.PRODUCTIVITY, "QR Scan"),

        // Added Media & Reading (67..73)
        AppIconPreset(67, "film", PresetCategory.MEDIA, "Film"),
        AppIconPreset(68, "podcast", PresetCategory.MEDIA, "Podcast"),
        AppIconPreset(69, "radio", PresetCategory.MEDIA, "Radio"),
        AppIconPreset(70, "palette", PresetCategory.MEDIA, "Palette"),
        AppIconPreset(71, "image_stack", PresetCategory.MEDIA, "Albums"),
        AppIconPreset(72, "mic_off", PresetCategory.MEDIA, "Mute Mic"),
        AppIconPreset(73, "library", PresetCategory.MEDIA, "Library"),

        // Added Web, Cloud & Travel (74..80)
        AppIconPreset(74, "link", PresetCategory.WEB_TRAVEL, "Link"),
        AppIconPreset(75, "wifi_off", PresetCategory.WEB_TRAVEL, "Offline"),
        AppIconPreset(76, "satellite", PresetCategory.WEB_TRAVEL, "Satellite"),
        AppIconPreset(77, "car", PresetCategory.WEB_TRAVEL, "Car"),
        AppIconPreset(78, "bus", PresetCategory.WEB_TRAVEL, "Transit"),
        AppIconPreset(79, "flight", PresetCategory.WEB_TRAVEL, "Flight"),
        AppIconPreset(80, "location_pin", PresetCategory.WEB_TRAVEL, "Place"),

        // Added Security & System (81..87)
        AppIconPreset(81, "fingerprint", PresetCategory.SECURITY_SYSTEM, "Biometrics"),
        AppIconPreset(82, "eye", PresetCategory.SECURITY_SYSTEM, "Privacy"),
        AppIconPreset(83, "firewall", PresetCategory.SECURITY_SYSTEM, "Firewall"),
        AppIconPreset(84, "bug", PresetCategory.SECURITY_SYSTEM, "Diagnostics"),
        AppIconPreset(85, "chip", PresetCategory.SECURITY_SYSTEM, "Processor"),
        AppIconPreset(86, "storage", PresetCategory.SECURITY_SYSTEM, "Storage"),
        AppIconPreset(87, "sliders", PresetCategory.SECURITY_SYSTEM, "Controls"),

        // Added Focus, Health & Lifestyle (88..94)
        AppIconPreset(88, "dumbbell", PresetCategory.FOCUS_LIFESTYLE, "Fitness"),
        AppIconPreset(89, "water", PresetCategory.FOCUS_LIFESTYLE, "Hydrate"),
        AppIconPreset(90, "bed", PresetCategory.FOCUS_LIFESTYLE, "Sleep"),
        AppIconPreset(91, "meditation", PresetCategory.FOCUS_LIFESTYLE, "Calm"),
        AppIconPreset(92, "pulse", PresetCategory.FOCUS_LIFESTYLE, "Activity"),
        AppIconPreset(93, "nutrition", PresetCategory.FOCUS_LIFESTYLE, "Nutrition"),
        AppIconPreset(94, "hourglass", PresetCategory.FOCUS_LIFESTYLE, "Hourglass"),

        // Added Work, Commerce & Symbols (95..100)
        AppIconPreset(95, "bank", PresetCategory.SYMBOLS_WORK, "Bank"),
        AppIconPreset(96, "receipt", PresetCategory.SYMBOLS_WORK, "Receipt"),
        AppIconPreset(97, "card", PresetCategory.SYMBOLS_WORK, "Card"),
        AppIconPreset(98, "package_box", PresetCategory.SYMBOLS_WORK, "Delivery"),
        AppIconPreset(99, "tag", PresetCategory.SYMBOLS_WORK, "Tag"),
        AppIconPreset(100, "flag", PresetCategory.SYMBOLS_WORK, "Flag")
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
            if (clean.autoMinimal) {
                obj.put("autoMinimal", true)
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
                val autoMinimal = obj.optBoolean("autoMinimal", false)
                val rawPresetId = obj.optInt("presetId", if (autoMinimal) 1 else 0)
                if (!autoMinimal && rawPresetId !in 1..PRESETS.size) continue
                val presetId = rawPresetId.coerceIn(1, PRESETS.size)
                val styleMode = IconStyleMode.fromId(obj.optString("styleMode"))
                val shape = IconShape.fromId(obj.optString("shape"))
                val accentRaw = obj.optString("customAccentId").takeIf { it.isNotBlank() }
                result[pkg] = AppIconOverride(
                    presetId = presetId,
                    styleMode = styleMode,
                    shape = shape,
                    customAccentId = accentRaw,
                    autoMinimal = autoMinimal
                ).normalized()
            }
            result.toMap()
        }.getOrDefault(emptyMap())
    }
}
