package io.github.sg303.lifehub

import android.app.Application
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.sg303.lifehub.notify.Notifier
import io.github.sg303.lifehub.settings.SettingsActivity
import io.github.sg303.lifehub.web.DeepLink

internal data class LauncherShortcut(
    val id: String,
    val labelRes: Int,
    val iconRes: Int,
    /** life-hub path opened via [DeepLink], or `null` for native [SettingsActivity]. */
    val deepLinkPath: String?,
)

class LifeHubApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        applyLanguage()
    }

    /** Publishes every text Android keeps for the app: channel names and launcher shortcuts. */
    fun applyLanguage() {
        Notifier.createChannels(this)
        // Dynamic launcher shortcuts, because static shortcuts would need the application ID,
        // which differs between debug and release builds.
        val shortcuts = SHORTCUTS.mapIndexed { rank, item ->
            val intent = if (item.deepLinkPath != null) {
                DeepLink.intent(this, item.deepLinkPath)
            } else {
                Intent(this, SettingsActivity::class.java).setAction(Intent.ACTION_VIEW)
            }
            ShortcutInfoCompat.Builder(this, item.id)
                .setShortLabel(getString(item.labelRes))
                .setIcon(IconCompat.createWithResource(this, item.iconRes))
                .setIntent(intent)
                .setRank(rank)
                .build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(this, shortcuts)
    }

    internal companion object {
        // Matches life-hub's PWA shortcuts plus the native settings entry (4 total, Android's launcher limit).
        val SHORTCUTS = listOf(
            LauncherShortcut("new_chat", R.string.shortcut_new_chat, R.drawable.ic_shortcut_chat, "/chat?neu"),
            LauncherShortcut("new_task", R.string.shortcut_new_task, R.drawable.ic_shortcut_task, "/aufgaben?neu"),
            LauncherShortcut("feeds", R.string.shortcut_feeds, R.drawable.ic_shortcut_feeds, "/feeds"),
            LauncherShortcut("settings", R.string.settings, R.drawable.ic_shortcut_settings, null),
        )
    }
}
