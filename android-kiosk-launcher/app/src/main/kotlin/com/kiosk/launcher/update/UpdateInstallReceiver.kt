package com.kiosk.launcher.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import com.kiosk.launcher.data.KioskPreferences
import java.io.File

/**
 * Manifest-registered, non-exported receiver for [PackageInstaller] session commits.
 * Handles install status even if the launcher Activity was recreated while the system
 * confirmation prompt was on screen.
 */
class UpdateInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        val appCtx = context?.applicationContext ?: return
        if (intent?.action != ACTION_INSTALL_STATUS) return

        val prefs = KioskPreferences(appCtx)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val apkPath = intent.getStringExtra(EXTRA_APK_PATH)

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_INTENT)
            }
            val handledByUi = UpdateInstaller.dispatchCallback(
                UpdateInstaller.Event.NeedsUserAction(confirmIntent)
            )
            if (!handledByUi && confirmIntent != null) {
                runCatching {
                    appCtx.startActivity(confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure {
                    Log.w(TAG, "Unable to launch package installer confirmation: ${it.message}")
                    prefs.finishUpdateInstall()
                    UpdateInstaller.dispatchCallback(
                        UpdateInstaller.Event.Failed(message ?: "confirmation_launch_failed")
                    )
                }
            }
            return
        }

        prefs.finishUpdateInstall()
        runCatching { com.kiosk.launcher.admin.DevicePolicyHelper(appCtx).applyPolicy() }
            .onFailure { Log.w(TAG, "Failed to re-apply policy after update: ${it.message}") }
        if (!apkPath.isNullOrBlank()) {
            runCatching { File(apkPath).delete() }
                .onFailure { Log.w(TAG, "Failed to delete staged APK: ${it.message}") }
        }

        when (status) {
            PackageInstaller.STATUS_SUCCESS -> {
                UpdateInstaller.dispatchCallback(UpdateInstaller.Event.Installed)
            }
            else -> {
                Log.w(TAG, "PackageInstaller failed status=$status message=$message")
                UpdateInstaller.dispatchCallback(
                    UpdateInstaller.Event.Failed(message ?: "install_failed_$status")
                )
            }
        }
    }

    companion object {
        private const val TAG = "UpdateInstallReceiver"
        const val ACTION_INSTALL_STATUS = "com.kiosk.launcher.INSTALL_STATUS"
        const val EXTRA_APK_PATH = "apk_path"
    }
}
