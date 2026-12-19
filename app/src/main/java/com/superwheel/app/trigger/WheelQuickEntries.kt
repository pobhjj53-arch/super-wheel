package com.superwheel.app.trigger

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import com.superwheel.app.R
import com.superwheel.app.wheel.TransparentWheelActivity

private fun wheelPendingIntent(context: Context) = PendingIntent.getActivity(
    context, 42, TransparentWheelActivity.intent(context),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
)

class WheelAppWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_wheel).apply {
            setOnClickPendingIntent(R.id.wheel_widget_target, wheelPendingIntent(context))
        }
        manager.updateAppWidget(appWidgetIds, views)
    }
}

class WheelTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { openWheel() } else openWheel()
    }

    private fun openWheel() {
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(wheelPendingIntent(this))
        } else {
            // The PendingIntent overload is unavailable before API 34.
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(TransparentWheelActivity.intent(this))
        }
    }
}
