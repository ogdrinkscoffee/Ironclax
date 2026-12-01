package com.kiosk.launcher.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.InAppBrowserPolicy
import com.kiosk.launcher.data.KioskPreferences

/**
 * Optional window guard. When enabled it returns to the kiosk launcher as soon as
 * an app outside the allowlist comes to the foreground (or during an active Panic Lock).
 * It never reads screen content: only the package name and window class of focus changes.
 */
class KioskGuardAccessibilityService : AccessibilityService() {

    private var prefs: KioskPreferences? = null
    private var policy: DevicePolicyHelper? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = KioskPreferences(this)
        policy = DevicePolicyHelper(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val store = prefs ?: return
        if (!store.guardEnabled && !store.blockAllInAppBrowsers && !store.isPanicLocked()) return
        // The system installer has to stay reachable while an in-app update runs.
        if (!store.isPanicLocked() && store.isInstallingUpdate()) return
        // The guard belongs to the kiosk. While another launcher owns Home the kiosk is
        // not in charge, so it must not keep bouncing the user's own launcher, Settings
        // and the Google apps they opened back to a grid they were not using.
        val helper = policy ?: DevicePolicyHelper(this).also { policy = it }
        // Out of the scheduled hours the device is a normal phone, so the guard stands down too.
        if (!store.isKioskActiveNow() || !helper.isDefaultLauncher) return

        val packageName = event.packageName?.toString() ?: return
        if (packageName == this.packageName) return
        if (packageName.startsWith("com.android.systemui")) return

        // Never kill text-selection toolbars, ActionMode popups, clipboard helpers, or the active IME.
        if (isTextSelectionOrImeWindow(event, packageName)) return

        // Never block phone calls, in-call UI, or emergency dialer UI, even during Panic Lock.
        if (packageName in helper.callingPackages()) return

        if (store.isAdminTemporarilyUnlocked()) return

        val windowClassName = event.className?.toString().orEmpty()
        if (InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = store.blockAllInAppBrowsers,
                packageName = packageName,
                className = windowClassName,
                ownPackage = this.packageName
            )
        ) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }

        if (store.isPanicLocked()) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }

        if (!store.guardEnabled) return

        if (store.blockUnsupportedBrowsers && packageName in DevicePolicyHelper.UNSUPPORTED_BROWSERS) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }

        if (packageName in helper.essentialSystemPackages()) return

        // On Android 7-9 (API < 29), runtime permission dialogs live inside packageinstaller.
        val allowInstaller = !store.disallowAppsControl || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
        if (allowInstaller && packageName in helper.installerPackages()) return
        if (!store.disallowAppsControl && packageName == DevicePolicyHelper.PLAY_STORE_PACKAGE) return

        if (store.isAllowed(packageName)) return

        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun isTextSelectionOrImeWindow(event: AccessibilityEvent, packageName: String): Boolean {
        if (packageName in TEXT_SELECTION_HELPER_PACKAGES) return true
        if (packageName in enabledImePackages()) return true
        if (packageName == ANDROID_FRAMEWORK_PACKAGE && !event.isFullScreen) return true

        val className = event.className?.toString().orEmpty()
        if (!event.isFullScreen && TRANSIENT_UI_CLASS_HINTS.any { className.contains(it, ignoreCase = true) }) {
            return true
        }
        return false
    }

    private fun enabledImePackages(): Set<String> {
        val out = LinkedHashSet<String>()
        runCatching {
            val defaultIme = Settings.Secure.getString(
                contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            )
            ComponentName.unflattenFromString(defaultIme.orEmpty())?.packageName
                ?.takeIf { it.isNotBlank() }
                ?.let { out.add(it) }
        }
        runCatching {
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.enabledInputMethodList?.forEach { info ->
                info.packageName?.takeIf { it.isNotBlank() }?.let { out.add(it) }
            }
        }
        return out
    }

    override fun onInterrupt() = Unit

    private companion object {
        const val ANDROID_FRAMEWORK_PACKAGE = "android"

        val TEXT_SELECTION_HELPER_PACKAGES = setOf(
            "com.google.android.as",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard",
            "com.samsung.android.app.clipboardedge",
            "com.touchtype.swiftkey"
        )

        val TRANSIENT_UI_CLASS_HINTS = listOf(
            "PopupWindow",
            "FloatingToolbar",
            "ActionBarContextView",
            "TextAction",
            "Clipboard",
            "InputMethod",
            "SoftInputWindow",
            "CandidateView"
        )
    }
}
