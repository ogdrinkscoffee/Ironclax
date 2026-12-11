package com.kiosk.launcher.admin

/**
 * Pure categorized section registry and compatibility ordering helpers for Admin Settings.
 */
object AdminSectionPolicy {

    enum class AdminCategory(val id: String) {
        LOCKDOWN_SECURITY("lockdown_security"),
        APPS_KIOSK("apps_kiosk"),
        LOCK_DISPLAY("lock_display"),
        NETWORK_SYSTEM("network_system"),
        OWNER_MAINTENANCE("owner_maintenance")
    }

    const val SECTION_OWNER = "owner"
    const val SECTION_CLOUD_SYNC = "cloud_sync"
    const val SECTION_BACKUP_RESTORE = "backup_restore"
    const val SECTION_RESET_DATA = "reset_data"
    const val SECTION_DIGITAL_DETOX = "digital_detox"
    const val SECTION_SECURITY = "security"
    const val SECTION_ADMIN_WINDOW = "admin_window"
    const val SECTION_GUARD_PERMISSIONS = "guard_permissions"
    const val SECTION_HOME_LAYOUT = "home_layout"
    const val SECTION_UPDATE = "update"
    const val SECTION_MODE = "mode"
    const val SECTION_BROWSER = "browser"
    const val SECTION_CUSTOM_LOCK = "custom_lock"
    const val SECTION_DISPLAY = "display"
    const val SECTION_NETWORK_SYSTEM = "network_system"
    const val SECTION_ALLOWLIST = "allowlist"
    const val SECTION_SCHEDULE = "schedule"
    const val SECTION_STRONG_RESTRICTIONS = "strong_restrictions"
    const val SECTION_LOCKS = "locks"

    val CATEGORY_SECTIONS: Map<AdminCategory, List<String>> = linkedMapOf(
        AdminCategory.LOCKDOWN_SECURITY to listOf(
            SECTION_SECURITY,
            SECTION_STRONG_RESTRICTIONS,
            SECTION_LOCKS,
            SECTION_DIGITAL_DETOX
        ),
        AdminCategory.APPS_KIOSK to listOf(
            SECTION_MODE,
            SECTION_ALLOWLIST,
            SECTION_SCHEDULE,
            SECTION_HOME_LAYOUT
        ),
        AdminCategory.LOCK_DISPLAY to listOf(
            SECTION_CUSTOM_LOCK,
            SECTION_DISPLAY
        ),
        AdminCategory.NETWORK_SYSTEM to listOf(
            SECTION_NETWORK_SYSTEM,
            SECTION_BROWSER
        ),
        AdminCategory.OWNER_MAINTENANCE to listOf(
            SECTION_OWNER,
            SECTION_CLOUD_SYNC,
            SECTION_BACKUP_RESTORE,
            SECTION_RESET_DATA,
            SECTION_GUARD_PERMISSIONS,
            SECTION_ADMIN_WINDOW,
            SECTION_UPDATE
        )
    )

    val DEFAULT_ORDER: List<String> = CATEGORY_SECTIONS.values.flatten()

    fun categoryForSection(sectionId: String): AdminCategory? =
        CATEGORY_SECTIONS.entries.firstOrNull { (_, sections) -> sectionId in sections }?.key

    fun normalizeOrder(
        savedOrder: List<String>,
        defaults: List<String> = DEFAULT_ORDER
    ): List<String> {
        val valid = defaults.toSet()
        val result = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        savedOrder.forEach { id ->
            if (id in valid && seen.add(id)) {
                result += id
            }
        }
        defaults.forEach { id ->
            if (seen.add(id)) {
                result += id
            }
        }
        return result
    }

    fun normalizeHidden(
        hiddenIds: Set<String>,
        defaults: List<String> = DEFAULT_ORDER
    ): Set<String> {
        val valid = defaults.toSet()
        return hiddenIds.filterTo(linkedSetOf()) { it in valid }
    }

    fun moveSection(order: List<String>, id: String, delta: Int): List<String> {
        val normalized = normalizeOrder(order)
        val index = normalized.indexOf(id)
        if (index < 0) return normalized
        val target = (index + delta).coerceIn(0, normalized.lastIndex)
        if (target == index) return normalized
        val mutable = normalized.toMutableList()
        val moved = mutable.removeAt(index)
        mutable.add(target, moved)
        return mutable
    }
}
