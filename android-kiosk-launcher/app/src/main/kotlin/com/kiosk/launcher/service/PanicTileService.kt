package com.kiosk.launcher.service

import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.sync.CloudSyncManager
import com.kiosk.launcher.ui.KioskLauncherActivity

/**
 * Quick Settings tile allowing instant 1-tap Panic Lockdown + clipboard scrub from system shade.
 */
@RequiresApi(Build.VERSION_CODES.N)
class PanicTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        val prefs = KioskPreferences(this)
        prefs.triggerPanicLockdown()
        prefs.appendAuditEvent("panic_tile", "Triggered 15m Panic Lockdown from Quick Settings tile")

        runCatching {
            val clipboard = getSystemService(ClipboardManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                clipboard?.clearPrimaryClip()
            } else {
                clipboard?.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        }

        DevicePolicyHelper(this).applyPolicy()
        CloudSyncManager.scheduleSyncIfSignedIn(this)
        syncTileState()

        val homeIntent = Intent(this, KioskLauncherActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    402,
                    homeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(homeIntent)
            }
        }
    }

    private fun syncTileState() {
        val tile = qsTile ?: return
        val prefs = KioskPreferences(this)
        val active = prefs.isPanicLocked()
        tile.label = getString(R.string.panic_tile_label)
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) {
                getString(R.string.panic_tile_active)
            } else {
                getString(R.string.panic_tile_ready)
            }
        }
        tile.updateTile()
    }
}
