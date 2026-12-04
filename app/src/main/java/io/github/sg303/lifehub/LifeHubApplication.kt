package io.github.sg303.lifehub

import android.app.Application
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.sg303.lifehub.notify.Notifier
import io.github.sg303.lifehub.settings.SettingsActivity

class LifeHubApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        // Launcher shortcut "Einstellungen". Dynamic, because a static shortcut would need
        // the application ID, which differs between debug and release builds.
        val settings = ShortcutInfoCompat.Builder(this, "settings")
            .setShortLabel("Einstellungen")
            .setIcon(IconCompat.createWithResource(this, R.drawable.ic_shortcut_settings))
            .setIntent(Intent(this, SettingsActivity::class.java).setAction(Intent.ACTION_VIEW))
            .build()
        ShortcutManagerCompat.setDynamicShortcuts(this, listOf(settings))
    }
}
