package com.kiosk.launcher.admin

/**
 * Pure decision rule for whether an app startup represents a fresh install, an upgrade from
 * an older version (including legacy builds before [lastAppliedVersionCode] was tracked), or
 * a normal launch on the already-applied build.
 */
object KioskUpdateResetPolicy {

    enum class Action {
        /** Installed version already matches [lastAppliedVersionCode], or version lookup failed. */
        NONE,
        /** Brand-new install with no prior persisted kiosk preferences; record version only. */
        RECORD_FRESH_INSTALL,
        /** Existing install whose binary version changed; wipe stale kiosk state and re-apply. */
        RESET_AND_REAPPLY
    }

    fun decide(
        installedVersionCode: Int,
        lastAppliedVersionCode: Int,
        hasExistingPrefs: Boolean
    ): Action = when {
        installedVersionCode <= 0 -> Action.NONE
        lastAppliedVersionCode == installedVersionCode -> Action.NONE
        lastAppliedVersionCode <= 0 && !hasExistingPrefs -> Action.RECORD_FRESH_INSTALL
        else -> Action.RESET_AND_REAPPLY
    }

    fun isStaleUpdateArtifact(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.endsWith(".apk") || lower.endsWith(".apk.tmp")
    }
}
