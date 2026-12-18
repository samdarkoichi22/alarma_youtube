package com.ytmalarm.app.ui.ytm

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ytmalarm.app.R
import com.ytmalarm.app.data.ytm.YtmCookies
import com.ytmalarm.app.ui.theme.YtmAlarmColors

/**
 * Pantalla de login: carga `https://music.youtube.com` en un `WebView`, espera a que existan las
 * cookies de sesión (`SAPISID` / `__Secure-3PAPISID`), las entrega UNA sola vez a
 * [onCookiesCaptured] (quien las persiste cifradas), borra la sesión del WebView y cierra el flujo
 * con [onNavigateBack].
 *
 * El header `Cookie` nunca se registra ni se guarda en estado observable: solo viaja por el callback.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YtmLoginWebViewScreen(
    onCookiesCaptured: (cookieHeader: String) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnCookiesCaptured by rememberUpdatedState(onCookiesCaptured)
    val latestOnNavigateBack by rememberUpdatedState(onNavigateBack)
    var progress by remember { mutableFloatStateOf(0f) }
    var isCaptured by rememberSaveable { mutableStateOf(false) }
    val webViewHolder = remember { WebViewHolder() }

    // Una vez capturada la sesión, el cierre se hace desde composición (nunca dentro del callback del WebView).
    LaunchedEffect(isCaptured) {
        if (isCaptured) latestOnNavigateBack()
    }

    BackHandler(enabled = !isCaptured) {
        val webView = webViewHolder.view
        if (webView != null && webView.canGoBack()) webView.goBack() else onNavigateBack()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = YtmAlarmColors.Background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.ytm_login_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = YtmAlarmColors.TextPrimary,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                            tint = YtmAlarmColors.TextPrimary,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = YtmAlarmColors.Background),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(YtmAlarmColors.Background),
        ) {
            if (!isCaptured) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).also { webView ->
                            webViewHolder.view = webView
                            clearWebSession(webView)
                            configureWebView(webView)
                            webView.webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress.coerceIn(0, 100) / 100f
                                }
                            }
                            webView.webViewClient = LoginWebViewClient(
                                onProgress = { progress = it },
                                onCookieCandidate = { cookieHeader ->
                                    if (!webViewHolder.captured) {
                                        webViewHolder.captured = true
                                        latestOnCookiesCaptured(cookieHeader)
                                        clearWebSession(webView)
                                        isCaptured = true
                                    }
                                },
                            )
                            webView.loadUrl(YtmCookies.MUSIC_URL)
                        }
                    },
                    onRelease = { webView ->
                        webViewHolder.view = null
                        webView.stopLoading()
                        clearWebSession(webView)
                        webView.destroy()
                    },
                )
                if (progress in 0.01f..0.99f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = YtmAlarmColors.PrimaryAccent,
                        trackColor = YtmAlarmColors.Outline,
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(color = YtmAlarmColors.SecondaryAccent)
                    Text(
                        text = stringResource(R.string.ytm_login_saving),
                        style = MaterialTheme.typography.bodyMedium,
                        color = YtmAlarmColors.TextSecondary,
                    )
                }
            }
        }
    }
}

/** Referencia mutable al WebView creado por `AndroidView`; no es estado de UI observable. */
private class WebViewHolder {
    var view: WebView? = null
    var captured: Boolean = false
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureWebView(webView: WebView) {
    webView.settings.apply {
        javaScriptEnabled = true // Necesario para el login de Google y para music.youtube.com.
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        saveFormData = false
    }
    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(webView, true)
    }
}

/** Borra cookies, almacenamiento y caché del WebView: la sesión vive solo cifrada en [com.ytmalarm.app.core.security.SessionStore]. */
private fun clearWebSession(webView: WebView) {
    CookieManager.getInstance().apply {
        removeAllCookies(null)
        flush()
    }
    WebStorage.getInstance().deleteAllData()
    webView.clearCache(true)
    webView.clearHistory()
    webView.clearFormData()
}

private class LoginWebViewClient(
    private val onProgress: (Float) -> Unit,
    private val onCookieCandidate: (String) -> Unit,
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (!request.isForMainFrame) return false
        // Bloquea esquemas no HTTPS (p. ej. intent:// hacia la app externa de YouTube Music, file://, javascript:).
        return !isAllowedLoginUrl(request.url)
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        onProgress(0.05f)
    }

    override fun onPageFinished(view: WebView, url: String?) {
        onProgress(1f)
        inspectCookies(url)
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
        inspectCookies(url)
    }

    private fun inspectCookies(url: String?) {
        val host = url?.let { Uri.parse(it).host } ?: return
        if (host != MUSIC_HOST) return
        val cookieHeader = CookieManager.getInstance().getCookie(YtmCookies.MUSIC_URL)
        if (YtmCookies.hasAuthCookie(cookieHeader)) {
            onCookieCandidate(requireNotNull(cookieHeader))
        }
    }

    private companion object {
        const val MUSIC_HOST = "music.youtube.com"
    }
}

/** Permite navegación HTTPS (incluyendo dominios regionales/SSO de Google) y bloquea intent://, http://, file://. */
private fun isAllowedLoginUrl(uri: Uri): Boolean =
    uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
