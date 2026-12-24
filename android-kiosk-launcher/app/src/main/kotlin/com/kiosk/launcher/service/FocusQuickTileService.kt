package com.kiosk.launcher.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.kiosk.launcher.R
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.ActiveFocusSession
import com.kiosk.launcher.selfimprovement.FocusModes
import com.kiosk.launcher.ui.FocusSessionActivity

/**
 * Quick Settings tile to start a 25-minute Focus session or pause/resume
 * the currently active session directly from the notification shade.
 */
@RequiresApi(Build.VERSION_CODES.N)
class FocusQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        val prefs = KioskPreferences(this)
        val existing = ActiveFocusSession.load(prefs)
        if (existing == null) {
            val fresh = ActiveFocusSession.create(
                mode = FocusModes.PRESET,
                focusMinutes = 25,
                breakMinutes = 5,
                intention = getString(R.string.focus_tile_default_intention),
                nowElapsedMs = SystemClock.elapsedRealtime(),
                nowWallMs = System.currentTimeMillis()
            )
            FocusTimerService.startSession(this, fresh)
        } else {
            FocusTimerService.togglePause(this)
        }
        syncTileState()

        val openIntent = Intent(this, FocusSessionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    405,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(openIntent)
            }
        }
    }

    private fun syncTileState() {
        val tile = qsTile ?: return
        val session = ActiveFocusSession.load(KioskPreferences(this))
        tile.label = getString(R.string.focus_tile_label)
        tile.state = when {
            session != null && session.running -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                session == null -> getString(R.string.focus_tile_ready)
                !session.running -> getString(R.string.focus_notif_paused)
                session.isFlowtime -> ActiveFocusSession.formatClock(
                    session.elapsedMs(SystemClock.elapsedRealtime(), System.currentTimeMillis())
                )
                else -> ActiveFocusSession.formatClock(
                    session.remainingMs(SystemClock.elapsedRealtime(), System.currentTimeMillis())
                )
            }
        }
        tile.updateTile()
    }
}
