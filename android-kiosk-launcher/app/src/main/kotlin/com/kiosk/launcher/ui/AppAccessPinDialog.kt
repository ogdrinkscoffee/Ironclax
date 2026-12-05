package com.kiosk.launcher.ui

import android.app.Activity

/**
 * Delegates protected-app passcode prompts to [PinGate.promptAppPassword] so app-access
 * verification shares one hardened implementation (clipboard guard, lockout isolation, and
 * 50-character support).
 */
object AppAccessPinGate {

    fun prompt(activity: Activity, appLabel: String, onSuccess: () -> Unit) {
        PinGate.promptAppPassword(activity, appLabel, onSuccess)
    }
}
