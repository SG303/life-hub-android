package io.github.sg303.lifehub

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.sg303.lifehub.widget.HeuteWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The language of the phone, or of this app in Android's settings, changed: redo every text
 * Android keeps, which are channel names, launcher shortcuts and the widgets.
 */
class LocaleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_LOCALE_CHANGED && intent.action != Intent.ACTION_APPLICATION_LOCALE_CHANGED) return
        val app = context.applicationContext as LifeHubApplication
        app.applyLanguage()
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                HeuteWidget.redraw(app)
            } finally {
                pending.finish()
            }
        }
    }
}
