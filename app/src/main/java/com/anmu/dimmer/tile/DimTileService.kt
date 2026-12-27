package com.anmu.dimmer.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import com.anmu.dimmer.R
import com.anmu.dimmer.core.DimMath
import com.anmu.dimmer.service.DimService
import com.anmu.dimmer.ui.MainActivity

class DimTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val snapshot = DimService.tileSnapshot(this)

        tile.state = if (snapshot.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val percent = DimMath.formatPercent(snapshot.levelTenths)
            tile.subtitle = when {
                snapshot.active -> percent
                snapshot.canStart -> getString(R.string.tile_subtitle_start)
                else -> getString(R.string.tile_subtitle_grant)
            }
            tile.contentDescription = when {
                snapshot.active -> getString(R.string.tile_desc_active, percent)
                snapshot.canStart -> getString(R.string.tile_desc_inactive_start)
                else -> getString(R.string.tile_desc_inactive_grant)
            }
        }
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        val snapshot = DimService.tileSnapshot(this)
        val shouldToggle = snapshot.active || snapshot.canStart
        if (!shouldToggle) {
            openMainActivity()
            return
        }
        val started = DimService.requestToggle(this)
        if (!started) {
            openMainActivity()
        }
    }

    private fun openMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    REQUEST_OPEN,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pendingIntent)
            } else {
                startMainActivityLegacy(intent)
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to open MainActivity from tile", e)
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun startMainActivityLegacy(intent: Intent) {
        // Only reached on API 26-33 (runtime guard above). The deprecated overload works on
        // those releases; API 34+ always takes the PendingIntent branch.
        startActivityAndCollapse(intent)
    }

    private companion object {
        const val TAG = "AnmuCore"
        const val REQUEST_OPEN = 20
    }
}
