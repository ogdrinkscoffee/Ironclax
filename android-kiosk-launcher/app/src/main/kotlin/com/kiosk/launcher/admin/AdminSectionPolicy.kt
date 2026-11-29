package com.kiosk.launcher.admin

/**
 * Pure ordering and visibility helpers for Admin Settings section cards.
 */
object AdminSectionPolicy {

    const val SECTION_OWNER = "owner"
    const val SECTION_DIGITAL_DETOX = "digital_detox"
    const val SECTION_SECURITY = "security"
    const val SECTION_ADMIN_WINDOW = "admin_window"
    const val SECTION_GUARD_PERMISSIONS = "guard_permissions"
    const val SECTION_HOME_LAYOUT = "home_layout"
    const val SECTION_UPDATE = "update"
    const val SECTION_MODE = "mode"
    const val SECTION_BROWSER = "browser"
    const val SECTION_CUSTOM_LOCK = "custom_lock"
    const val SECTION_ALLOWLIST = "allowlist"
    const val SECTION_SCHEDULE = "schedule"
    const val SECTION_STRONG_RESTRICTIONS = "strong_restrictions"
    const val SECTION_LOCKS = "locks"

    val DEFAULT_ORDER: List<String> = listOf(
        SECTION_OWNER,
        SECTION_DIGITAL_DETOX,
        SECTION_SECURITY,
        SECTION_ADMIN_WINDOW,
        SECTION_GUARD_PERMISSIONS,
        SECTION_HOME_LAYOUT,
        SECTION_UPDATE,
        SECTION_MODE,
        SECTION_BROWSER,
        SECTION_CUSTOM_LOCK,
        SECTION_ALLOWLIST,
        SECTION_SCHEDULE,
        SECTION_STRONG_RESTRICTIONS,
        SECTION_LOCKS
    )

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
