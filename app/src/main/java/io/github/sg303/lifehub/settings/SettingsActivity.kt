package io.github.sg303.lifehub.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import io.github.sg303.lifehub.BuildConfig
import io.github.sg303.lifehub.R
import io.github.sg303.lifehub.api.HttpStatusException
import io.github.sg303.lifehub.api.LifeHubApi
import io.github.sg303.lifehub.api.UnexpectedResponseException
import io.github.sg303.lifehub.auth.DeviceAccess
import io.github.sg303.lifehub.core.ServerOrigin
import io.github.sg303.lifehub.core.Settings
import io.github.sg303.lifehub.core.WidgetCache
import io.github.sg303.lifehub.notify.Notifier
import io.github.sg303.lifehub.sync.Sync
import io.github.sg303.lifehub.ui.LifeHubTheme
import io.github.sg303.lifehub.web.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** Server address, refresh interval and notifications. Opens on first launch, from the offline screen and the launcher shortcut. */
class SettingsActivity : ComponentActivity() {
    private var notificationsOn by mutableStateOf(false)

    private val requestPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsChanged()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val settings = Settings(this)
        val firstRun = intent.getBooleanExtra(EXTRA_FIRST_RUN, false)
        lifecycleScope.launch {
            val stored = settings.origin()
            setContent {
                LifeHubTheme {
                    val minutes by settings.refreshMinutes.collectAsState(Settings.DEFAULT_REFRESH_MINUTES)
                    SettingsScreen(
                        initialAddress = stored?.value.orEmpty(),
                        firstRun = firstRun || stored == null,
                        refreshMinutes = minutes,
                        onRefreshMinutes = { value -> lifecycleScope.launch { changeInterval(settings, value) } },
                        notificationsOn = notificationsOn,
                        onNotifications = { lifecycleScope.launch { openNotifications(settings) } },
                        onSave = { origin -> lifecycleScope.launch { save(settings, origin, firstRun || stored == null) } },
                    )
                }
            }
        }
    }

    // Also when coming back from Android's notification settings.
    override fun onResume() {
        super.onResume()
        notificationsChanged()
    }

    private fun notificationsChanged() {
        notificationsOn = Notifier.anyEnabled(this)
        lifecycleScope.launch { Sync.reschedule(this@SettingsActivity) }
    }

    private suspend fun changeInterval(settings: Settings, minutes: Int) {
        settings.setRefreshMinutes(minutes)
        Sync.reschedule(this)
    }

    /** The first tap shows Android's permission dialog; later taps open Android's notification settings. */
    private suspend fun openNotifications(settings: Settings) {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted && !settings.notificationPermissionAsked()) {
            settings.markNotificationPermissionAsked()
            requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        val intent = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            startActivity(
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()),
            )
        }
    }

    private suspend fun save(settings: Settings, origin: ServerOrigin, openApp: Boolean) {
        if (settings.origin() != origin) {
            settings.setOrigin(origin)
            DeviceAccess.get(this).forget()
            WidgetCache(this).clear()
            Notifier.cancelSignIn(this)
        }
        Sync.refreshSoon(this)
        if (openApp) startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    companion object {
        private const val EXTRA_FIRST_RUN = "firstRun"

        fun firstRunIntent(context: Context) =
            Intent(context, SettingsActivity::class.java).putExtra(EXTRA_FIRST_RUN, true)
    }
}

private sealed interface Check {
    data object Idle : Check
    data object Running : Check
    /** [status] fills the placeholder of [message], if it has one. */
    data class Failed(@StringRes val message: Int, val status: Int? = null) : Check
}

@Composable
private fun SettingsScreen(
    initialAddress: String,
    firstRun: Boolean,
    refreshMinutes: Int,
    onRefreshMinutes: (Int) -> Unit,
    notificationsOn: Boolean,
    onNotifications: () -> Unit,
    onSave: (ServerOrigin) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var address by rememberSaveable { mutableStateOf(initialAddress) }
    var check by remember { mutableStateOf<Check>(Check.Idle) }
    var showInputError by rememberSaveable { mutableStateOf(false) }
    val parsed = ServerOrigin.parse(address)
    val origin = (parsed as? ServerOrigin.ParseResult.Valid)?.origin
    val inputError = (parsed as? ServerOrigin.ParseResult.Invalid)?.reason?.let { stringResource(reasonText(it)) }

    fun connect() {
        showInputError = true
        val target = origin ?: return
        check = Check.Running
        scope.launch {
            check = try {
                LifeHubApi(target).health()
                onSave(target)
                Check.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Check.Failed(errorText(e), (e as? HttpStatusException)?.status)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
    ) {
        Text(
            stringResource(if (firstRun) R.string.connect_title else R.string.settings),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.address_intro),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = address,
            onValueChange = {
                address = it
                check = Check.Idle
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.address_label)) },
            placeholder = { Text("https://hub.example.com") },
            singleLine = true,
            isError = showInputError && inputError != null,
            supportingText = { if (showInputError && inputError != null) Text(inputError) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onGo = { connect() }),
        )
        Spacer(Modifier.height(8.dp))
        when (val state = check) {
            Check.Running -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.padding(start = 10.dp))
                Text(stringResource(R.string.checking_connection), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            is Check.Failed -> Column {
                val message = state.status?.let { stringResource(state.message, it) } ?: stringResource(state.message)
                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { origin?.let(onSave) }) { Text(stringResource(R.string.save_anyway)) }
            }
            Check.Idle -> Unit
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = ::connect, enabled = check != Check.Running, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.connect))
        }

        Spacer(Modifier.height(40.dp))
        Text(stringResource(R.string.background_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.background_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Settings.REFRESH_CHOICES.forEachIndexed { index, minutes ->
                SegmentedButton(
                    selected = minutes == refreshMinutes,
                    onClick = { onRefreshMinutes(minutes) },
                    shape = SegmentedButtonDefaults.itemShape(index, Settings.REFRESH_CHOICES.size),
                ) { Text(pluralStringResource(R.plurals.minutes, minutes, minutes)) }
            }
        }

        Spacer(Modifier.height(28.dp))
        val notificationsAction = stringResource(R.string.notifications_action)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = notificationsAction, onClick = onNotifications)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.notifications), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(if (notificationsOn) R.string.notifications_on else R.string.notifications_off),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Icon(
                painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(40.dp))
        Text(
            stringResource(R.string.app_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@StringRes
private fun reasonText(reason: ServerOrigin.Reason): Int = when (reason) {
    ServerOrigin.Reason.EMPTY -> R.string.address_empty
    ServerOrigin.Reason.NOT_HTTPS -> R.string.address_not_https
    ServerOrigin.Reason.HAS_PATH -> R.string.address_has_path
    ServerOrigin.Reason.INVALID -> R.string.address_invalid
}

@StringRes
private fun errorText(e: Exception): Int = when (e) {
    is UnknownHostException -> R.string.error_unknown_host
    is SSLException -> R.string.error_certificate
    is SocketTimeoutException -> R.string.error_timeout
    is HttpStatusException -> R.string.error_status
    is UnexpectedResponseException -> R.string.error_not_life_hub
    else -> R.string.error_unreachable
}
