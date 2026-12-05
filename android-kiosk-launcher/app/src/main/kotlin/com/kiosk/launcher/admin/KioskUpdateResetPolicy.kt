package com.kiosk.launcher.admin

/**
 * Pure decision rule for whether an app startup represents a fresh install, an upgrade from
 * an older version (including legacy builds before [lastAppliedVersionCode] was tracked), or
 * a normal launch on the already-applied build. Updates preserve all user settings and only
 * clean up stale downloaded APK installer artifacts.
 */
object KioskUpdateResetPolicy {

    enum class Action {
        /** Installed version already matches [lastAppliedVersionCode], or version lookup failed. */
        NONE,
        /** Brand-new install with no prior persisted kiosk preferences; record version only. */
        RECORD_FRESH_INSTALL,
        /** Existing install whose binary version changed; delete stale APK installers and record version without resetting state. */
        CLEAN_UPDATE_ARTIFACTS_ONLY
    }

    fun decide(
        installedVersionCode: Int,
        lastAppliedVersionCode: Int,
        hasExistingPrefs: Boolean
    ): Action = when {
        installedVersionCode <= 0 -> Action.NONE
        lastAppliedVersionCode == installedVersionCode -> Action.NONE
        lastAppliedVersionCode <= 0 && !hasExistingPrefs -> Action.RECORD_FRESH_INSTALL
        else -> Action.CLEAN_UPDATE_ARTIFACTS_ONLY
    }

    fun isStaleUpdateArtifact(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.endsWith(".apk") || lower.endsWith(".apk.tmp")
    }
}
