package io.github.sg303.lifehub.web

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

/**
 * Opens a life-hub path (e.g. `/chat?thread=5`) in [MainActivity]. The path travels in
 * the intent data, which also keeps the widget's PendingIntents distinct.
 */
object DeepLink {
    private const val PREFIX = "lifehub://open"

    /** life-hub's sign-in page. */
    const val SIGN_IN = "/anmelden"

    fun intent(context: Context, pathAndQuery: String): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData((PREFIX + pathAndQuery).toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** The path of a deep-link intent; validated later against the server origin. */
    fun path(intent: Intent?): String? =
        intent?.dataString?.takeIf { it.startsWith("$PREFIX/") }?.removePrefix(PREFIX)
}
