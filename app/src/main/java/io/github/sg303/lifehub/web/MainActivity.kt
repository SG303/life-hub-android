package io.github.sg303.lifehub.web

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import io.github.sg303.lifehub.R
import io.github.sg303.lifehub.auth.DeviceAccess
import io.github.sg303.lifehub.auth.WebSession
import io.github.sg303.lifehub.core.ServerOrigin
import io.github.sg303.lifehub.core.Settings
import io.github.sg303.lifehub.settings.SettingsActivity
import io.github.sg303.lifehub.sync.Sync
import io.github.sg303.lifehub.ui.LifeHubTheme
import kotlinx.coroutines.launch

private enum class LoadError { UNREACHABLE, CERTIFICATE }

/** The app shell: life-hub in a hardened WebView, limited to the configured origin. */
class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private lateinit var settings: Settings
    private var origin: ServerOrigin? = null
    private var pausedAt = 0L
    private var knownSession: WebSession? = null
    private var loadError by mutableStateOf<LoadError?>(null)
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = webView.goBack()
    }

    private val openDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        deliverFiles(uri?.let { arrayOf(it) })
    }
    private val openDocuments = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        deliverFiles(uris.takeIf { it.isNotEmpty() }?.toTypedArray())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        webView = createWebView()
        onBackPressedDispatcher.addCallback(this, backCallback)

        setContent {
            LifeHubTheme {
                val background = MaterialTheme.colorScheme.background
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(background),
                ) {
                    // life-hub's dock and composer end at the bottom edge; continue their color behind the navigation bar.
                    if (loadError == null) {
                        Spacer(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .windowInsetsBottomHeight(WindowInsets.navigationBars)
                                .background(MaterialTheme.colorScheme.surface),
                        )
                    }
                    AndroidView(
                        factory = { webView.apply { setBackgroundColor(background.toArgb()) } },
                        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                    )
                    loadError?.let { error ->
                        ErrorScreen(
                            error = error,
                            host = origin?.value?.removePrefix("https://").orEmpty(),
                            onRetry = ::retry,
                            onSettings = { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) },
                        )
                    }
                }
            }
        }

        lifecycleScope.launch {
            val stored = settings.origin()
            if (stored == null) {
                startActivity(SettingsActivity.firstRunIntent(this@MainActivity))
                finish()
                return@launch
            }
            origin = stored
            if (savedInstanceState == null || webView.restoreState(savedInstanceState) == null) {
                load(DeepLink.path(intent) ?: "/")
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        DeepLink.path(intent)?.let { path ->
            load(path)
            // The link loads fresh data; a reload in onResume would replace it with the previous page.
            pausedAt = 0
        }
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
        val since = pausedAt
        lifecycleScope.launch {
            val loaded = origin ?: return@launch // still starting up
            val current = settings.origin() ?: return@launch
            when {
                current != loaded -> {
                    origin = current
                    load("/")
                }
                // The widget changed data on the server while the app was in the background.
                since > 0 && settings.lastMutationAt() > since -> webView.reload()
            }
        }
    }

    override fun onPause() {
        webView.onPause()
        pausedAt = System.currentTimeMillis()
        DeviceAccess.saveSession()
        Sync.refreshSoon(this)
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        fileCallback?.onReceiveValue(null)
        fileCallback = null
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }

    /** life-hub leaves its sign-in page as soon as the session exists; the refresh then gets the key. */
    private fun fetchKeyAfterSignIn() {
        val previous = knownSession
        val session = DeviceAccess.webSession(origin ?: return)
        knownSession = session
        if (previous == null || session !is WebSession.Present) return
        if ((previous as? WebSession.Present)?.token == session.token) return
        DeviceAccess.saveSession()
        Sync.refreshSoon(this)
    }

    private fun load(path: String) {
        val target = origin?.let { it.resolve(path) ?: it.resolve("/") } ?: return
        loadError = null
        webView.loadUrl(target)
    }

    private fun retry() {
        val current = webView.url
        if (current != null && origin?.owns(current) == true) {
            loadError = null
            webView.loadUrl(current)
        } else {
            load("/")
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView = WebView(this).apply {
        // AndroidView adds its view with WRAP_CONTENT, which makes the WebView lay pages out with
        // a height of 0: every vh/dvh unit becomes 0 and life-hub's bottom sheets collapse.
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false) // target="_blank" goes through shouldOverrideUrlLoading
            javaScriptCanOpenWindowsAutomatically = false
        }
        // life-hub has its own dark theme; never let the WebView darken it on top.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false)
        }
        webViewClient = ShellClient()
        webChromeClient = ShellChromeClient()
        setDownloadListener { url, _, _, _, _ -> if (LinkPolicy.isWebUrl(url)) openExternal(url) }
    }

    private inner class ShellClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val current = origin ?: return true
            if (!request.isForMainFrame) return false
            return when (val target = LinkPolicy.decide(request.url.toString(), current)) {
                LinkTarget.InApp -> false
                is LinkTarget.External -> openExternal(target.url).let { true }
                is LinkTarget.AppLink -> openAppLink(target).let { true }
                LinkTarget.Blocked -> true
            }
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            backCallback.isEnabled = view.canGoBack()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            backCallback.isEnabled = view.canGoBack()
            fetchKeyAfterSignIn()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) loadError = LoadError.UNREACHABLE
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            // A reverse proxy answers 502–504 while life-hub itself is down.
            if (request.isForMainFrame && response.statusCode in 502..504) loadError = LoadError.UNREACHABLE
        }

        @SuppressLint("WebViewClientOnReceivedSslError")
        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            if (origin?.owns(error.url) == true) loadError = LoadError.CERTIFICATE
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // The renderer crashed or was killed: start over with a fresh WebView.
            (view.parent as? ViewGroup)?.removeView(view)
            recreate()
            return true
        }
    }

    private inner class ShellChromeClient : WebChromeClient() {
        override fun onShowFileChooser(
            view: WebView,
            callback: ValueCallback<Array<Uri>>,
            params: FileChooserParams,
        ): Boolean {
            fileCallback?.onReceiveValue(null)
            fileCallback = callback
            try {
                if (params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                    openDocuments.launch(arrayOf("*/*"))
                } else {
                    openDocument.launch(arrayOf("*/*"))
                }
            } catch (_: ActivityNotFoundException) {
                deliverFiles(null)
            }
            return true
        }
    }

    /** Always answers the WebView, with `null` on cancel, so the next file input still works. */
    private fun deliverFiles(uris: Array<Uri>?) {
        fileCallback?.onReceiveValue(uris)
        fileCallback = null
    }

    private fun openExternal(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAppLink(link: LinkTarget.AppLink) {
        val intent = Intent(Intent.ACTION_VIEW, link.url.toUri())
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(link.packageName)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            openExternal(link.fallbackUrl ?: link.url)
        }
    }
}

@Composable
private fun ErrorScreen(error: LoadError, host: String, onRetry: () -> Unit, onSettings: () -> Unit) {
    val (title, body) = when (error) {
        LoadError.UNREACHABLE -> stringResource(R.string.unreachable_title) to stringResource(R.string.unreachable_body, host)
        LoadError.CERTIFICATE -> stringResource(R.string.certificate_title) to stringResource(R.string.certificate_body, host)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 48.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(12.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(28.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            OutlinedButton(onClick = onSettings) { Text(stringResource(R.string.settings)) }
        }
    }
}
