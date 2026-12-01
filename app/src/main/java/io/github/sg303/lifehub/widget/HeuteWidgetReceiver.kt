package io.github.sg303.lifehub.widget

import android.content.BroadcastReceiver
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import io.github.sg303.lifehub.core.Settings
import io.github.sg303.lifehub.sync.Sync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class HeuteWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HeuteWidget()

    /** First widget placed: start the periodic refresh. */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        goAsync { Sync.schedulePeriodic(context, Settings(context).refreshMinutes()) }
    }

    /** Last widget removed: no background work without a widget. */
    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        Sync.cancelPeriodic(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        goAsync { Settings(context).removeWidgetConfigs(appWidgetIds) }
    }

    private fun BroadcastReceiver.goAsync(block: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                block()
            } finally {
                pending.finish()
            }
        }
    }
}
