package com.couchframe.tv

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebSettings
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import org.json.JSONObject
import org.json.JSONArray
import android.widget.Toast
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.util.Locale

private const val HOME = "https://framextv.pro/"
private const val BG = 0xFF09090B.toInt()

/** The site and its own mirrors; main-frame navigation anywhere else (ad redirects) is blocked. */
private val OWN_HOSTS = listOf("framextv.pro")

/** Common pop-under / ad networks that embed players load. Matched as host suffixes. */
private val AD_HOSTS = listOf(
    "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
    "popads.net", "popcash.net", "propellerads.com", "propellerclick.com", "adsterra.com",
    "exoclick.com", "exdynsrv.com", "juicyads.com", "trafficjunky.net", "onclickads.net",
    "onclkds.com", "adcash.com", "hilltopads.net", "a-ads.com", "mgid.com", "revcontent.com",
    "taboola.com", "outbrain.com", "clickadu.com", "highperformanceformat.com",
    "profitablegatecpm.com", "effectivegatecpm.com", "realsrv.com", "tsyndicate.com",
    "adnxs.com", "pubmatic.com", "rubiconproject.com", "zeydoo.com", "galaksion.com",
)

private val TRACKER_HOSTS = listOf(
    "googletagmanager.com", "google-analytics.com", "cloudflareinsights.com",
)

class MainActivity : Activity() {

    private lateinit var root: FrameLayout
    private lateinit var web: WebView
    private lateinit var playbackInfo: TextView
    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideInfo = Runnable { playbackInfo.visibility = View.GONE }
    private var activePlaybackId: String? = null
    private var playbackInfoStarted = 0L
    private lateinit var tvScript: String
    private var injectAtStart = false

    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null
    private var lastBackAt = 0L
    private var backLong = false
    private var lastRendererCrash = -60000L
    private var lastSafePage = HOME
    private val prefs by lazy { getSharedPreferences("tv_settings", MODE_PRIVATE) }
    private val settingRows = listOf(
        Triple("quality", "Qualidade", listOf("auto" to "Automática", "max" to "Máxima", "1080" to "Até 1080p")),
        Triple("audio", "Áudio", listOf("pt" to "Português (Brasil)", "original" to "Padrão do player")),
        Triple("subtitles", "Legendas", listOf("auto" to "Português quando necessário", "off" to "Padrão do player")),
        Triple("subtitleSize", "Tamanho da legenda", listOf("normal" to "Normal", "large" to "Grande", "small" to "Pequena")),
        Triple("subtitleColor", "Cor da legenda", listOf("default" to "Padrão", "yellow" to "Amarela")),
        Triple("subtitleBackground", "Fundo da legenda", listOf("default" to "Padrão", "solid" to "Preto")),
        Triple("subtitlePosition", "Posição da legenda", listOf("default" to "Padrão", "lower" to "Inferior", "upper" to "Superior"))
    )
    private val toggleRows = listOf(
        "resume" to "Retomar reprodução", "recover" to "Recuperar conexão",
        "next" to "Próximo episódio", "performance" to "Modo desempenho", "ads" to "Ocultar anúncios"
    )
    private fun defaultToggle(key: String) = key != "next"
    private fun config(): JSONObject = JSONObject().apply {
        settingRows.forEach { (key, _, choices) -> put(key, prefs.getString(key, choices.first().first)) }
        toggleRows.forEach { (key, _) -> put(key, prefs.getBoolean(key, defaultToggle(key))) }
    }
    private fun safeCatalogUrl(value: String?): String? {
        val uri = value?.let { Uri.parse(it) } ?: return null
        if (uri.scheme != "https" || !isOwnHost(uri.host) || uri.userInfo != null ||
            (uri.port != -1 && uri.port != 443)) return null
        if (uri.path.orEmpty().length > 500) return null
        val builder = uri.buildUpon().fragment(null).clearQuery()
        // Keep only ordinary episode identifiers; never persist tokens or arbitrary query values.
        listOf("id", "season", "episode", "s", "e", "tmdb", "imdb").forEach { key ->
            uri.getQueryParameter(key)?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,50}")) }?.let {
                builder.appendQueryParameter(key, it)
            }
        }
        return builder.build().toString()
    }
    private fun entries(key: String): List<String> {
        return try {
            val arr = JSONArray(prefs.getString(key, "[]"))
            (0 until arr.length()).mapNotNull { safeCatalogUrl(arr.optString(it)) }.distinct()
        } catch (_: Exception) { emptyList() }
    }
    private fun storeEntries(key: String, urls: List<String>) {
        prefs.edit().putString(key, JSONArray(urls.take(50)).toString()).apply()
    }
    private fun rememberPage(url: String?) {
        val safe = safeCatalogUrl(url) ?: return
        lastSafePage = safe
        if (Uri.parse(safe).path.orEmpty().startsWith("/watch/")) {
            storeEntries("history", listOf(safe) + entries("history").filter { it != safe })
        }
    }
    private fun showEntries(key: String, title: String) {
        val urls = entries(key)
        if (urls.isEmpty()) { Toast.makeText(this, "Nenhum item salvo.", Toast.LENGTH_SHORT).show(); return }
        val labels = urls.map { Uri.decode(Uri.parse(it).lastPathSegment ?: it).take(100) }.toTypedArray()
        AlertDialog.Builder(this).setTitle(title).setItems(labels) { _, index -> web.loadUrl(urls[index]) }
            .setNeutralButton("Limpar lista") { _, _ -> storeEntries(key, emptyList()) }
            .setNegativeButton("Voltar") { _, _ -> showSettings() }.show()
    }
    private fun reloadSettings() {
        // Recreate the WebView so the document-start configuration applies to every player frame.
        val current = web.url
        val safe = if (safeCatalogUrl(current) != null) current ?: HOME else HOME
        if (customView != null) hideCustomView()
        root.removeView(web)
        web.destroy()
        web = WebView(this)
        root.addView(web, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setupWebView()
        web.loadUrl(safe, mapOf("Accept-Language" to "pt-BR,pt;q=0.9"))
        web.requestFocus()
    }
    private fun showSettings() {
        if (isFinishing) return
        val labels = settingRows.map { (key, title, choices) ->
            title + ": " + (choices.find { it.first == prefs.getString(key, choices.first().first) } ?: choices.first()).second
        } + toggleRows.map { (key, title) ->
            title + ": " + if (prefs.getBoolean(key, defaultToggle(key))) "Ativado" else "Desativado"
        } + listOf("Histórico", "Favoritos", "Adicionar/remover página dos favoritos", "Informações do dispositivo")
        AlertDialog.Builder(this).setTitle("FrameXTV 1.3 • Configurações")
            .setItems(labels.toTypedArray()) { _, index ->
                when {
                    index < settingRows.size -> {
                        val (key, title, choices) = settingRows[index]
                        val selected = choices.indexOfFirst { it.first == prefs.getString(key, choices.first().first) }
                        AlertDialog.Builder(this).setTitle(title)
                            .setSingleChoiceItems(choices.map { it.second }.toTypedArray(), selected) { dialog, choice ->
                                prefs.edit().putString(key, choices[choice].first).apply()
                                dialog.dismiss(); reloadSettings()
                            }.setNegativeButton("Voltar") { _, _ -> showSettings() }.show()
                    }
                    index < settingRows.size + toggleRows.size -> {
                        val key = toggleRows[index - settingRows.size].first
                        prefs.edit().putBoolean(key, !prefs.getBoolean(key, defaultToggle(key))).apply()
                        reloadSettings()
                    }
                    else -> when (index - settingRows.size - toggleRows.size) {
                        0 -> showEntries("history", "Histórico")
                        1 -> showEntries("favorites", "Favoritos")
                        2 -> {
                            val safe = safeCatalogUrl(web.url)
                            if (safe != null && safe != HOME) {
                                val old = entries("favorites")
                                val exists = safe in old
                                storeEntries("favorites", if (exists) old.filter { it != safe } else listOf(safe) + old)
                                Toast.makeText(this, if (exists) "Removido dos favoritos" else "Adicionado aos favoritos", Toast.LENGTH_SHORT).show()
                            }
                        }
                        3 -> {
                            @Suppress("DEPRECATION")
                            val hdr = if (Build.VERSION.SDK_INT >= 24) windowManager.defaultDisplay.hdrCapabilities.supportedHdrTypes.isNotEmpty() else false
                            AlertDialog.Builder(this).setTitle("Dispositivo")
                                .setMessage("HDR anunciado pela tela: " + (if (hdr) "Sim" else "Não detectado") +
                                    "\n4K, HDR e áudio 5.1 dependem do vídeo, WebView e dispositivo. Não são garantidos pelo APK.")
                                .setPositiveButton("OK", null).show()
                        }
                        else -> Unit
                    }
                }
            }.setNegativeButton("Fechar", null).show()
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Define o idioma preferencial para solicitações da WebView neste processo.
        Locale.setDefault(Locale.forLanguageTag("pt-BR"))
        root = FrameLayout(this).apply { setBackgroundColor(BG) }
        web = WebView(this)
        root.addView(web, MATCH_PARENT, MATCH_PARENT)
        playbackInfo = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(20), dp(14), dp(20), dp(14))
            background = GradientDrawable().apply {
                setColor(0xE0151820.toInt())
                cornerRadius = dp(14).toFloat()
            }
            visibility = View.GONE
            isFocusable = false
            isClickable = false
        }
        root.addView(playbackInfo, FrameLayout.LayoutParams(
            MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP
        ).apply { setMargins(dp(40), dp(24), dp(40), 0) })
        setContentView(root)
        hideSystemBars()
        setupWebView()
        web.loadUrl(startUrl(intent) ?: HOME, mapOf("Accept-Language" to "pt-BR,pt;q=0.9"))
        web.requestFocus()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        startUrl(intent)?.let { web.loadUrl(it, mapOf("Accept-Language" to "pt-BR,pt;q=0.9")) }
    }

    /** A framextv link passed in the launch intent (e.g. `adb shell am start -d <url>`). */
    private fun startUrl(intent: Intent?): String? {
        val uri = intent?.data ?: return null
        return if (uri.scheme == "https" && isOwnHost(uri.host)) uri.toString() else null
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun showPlaybackInfo(json: String) {
        try {
            val info = JSONObject(json)
            val id = info.optString("id").take(70)
            if (id.isBlank()) return
            val now = SystemClock.uptimeMillis()
            if (activePlaybackId != id) {
                activePlaybackId = id
                playbackInfoStarted = now
            }
            val remain = 10000L - (now - playbackInfoStarted)
            if (remain <= 0L) return
            fun safe(field: String): String = info.optString(field, "Não informado")
                .take(80)
                .replace("\n", " ")
                .replace("\r", " ")
            playbackInfo.text = "RESOLUÇÃO: ${safe("resolution")}\n" +
                "ÁUDIO ATUAL: ${safe("audio")}\n" +
                "IDIOMA ORIGINAL: ${safe("original")}\n" +
                "LEGENDAS: ${safe("subtitles")}"
            playbackInfo.visibility = View.VISIBLE
            root.bringChildToFront(playbackInfo)
            uiHandler.removeCallbacks(hideInfo)
            uiHandler.postDelayed(hideInfo, remain)
        } catch (_: Exception) {
            // Dados de metadados não confiáveis de players incorporados são ignorados.
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        // Nunca permita inspeção remota das páginas ou dos players.
        with(web.settings) {
            javaScriptEnabled = true // Required by the web interface.
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) safeBrowsingEnabled = true
            mediaPlaybackRequiresUserGesture = false
            // window.open() goes to onCreateWindow, which refuses it: popups are blocked instead of replacing the page.
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = false
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            // Look like regular Chrome; some embed players refuse Android WebView.
            userAgentString = userAgentString.replace("; wv", "").replace(Regex("Version/\\d+\\.\\d+ "), "")
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, false)
        }
        web.setBackgroundColor(BG)
        web.isFocusable = true
        web.isFocusableInTouchMode = true
        // The legacy JavaScript bridge was visible to untrusted third-party video frames.
        // Only the trusted main frame at the exact HTTPS origin can call these methods.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(
                web, "TVNative", setOf("https://framextv.pro"),
                WebViewCompat.WebMessageListener { _, message, origin, isMainFrame, _ ->
                    if (!isMainFrame || origin.scheme != "https" || origin.host != "framextv.pro") {
                        return@WebMessageListener
                    }
                    val payload = message.data
                    if (payload != null && payload.startsWith("playback:") && payload.length <= 800) {
                        runOnUiThread { showPlaybackInfo(payload.removePrefix("playback:")) }
                    }
                    if (payload != null && payload.startsWith("page:") && payload.length <= 1000) {
                        runOnUiThread { rememberPage(payload.removePrefix("page:")) }
                    }
                    when (payload) {
                        "settings" -> runOnUiThread { showSettings() }
                        "keyboard" -> runOnUiThread {
                            web.requestFocus()
                            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(web, 0)
                        }
                        "playing:1" -> runOnUiThread {
                            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        }
                        "playing:0" -> runOnUiThread {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        }
                    }
                }
            )
        }

        tvScript = "window.__tvConfig=" + config().toString() + ";\n" + assets.open("tv.js").bufferedReader().use { it.readText() }
        // Injecting into every frame lets the remote also control the video inside the embed iframes.
        injectAtStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        if (injectAtStart) WebViewCompat.addDocumentStartJavaScript(web, tvScript, setOf("*"))

        web.webViewClient = Client()
        web.webChromeClient = Chrome()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val down = event.action == KeyEvent.ACTION_DOWN
        // Signal the last actual remote OK to the trusted top document only.
        if (down && isRemoteOk(event)) js("window.__lastNativeOk=Date.now()")

        if (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_SETTINGS) {
            if (down && event.repeatCount == 0) showSettings()
            return true
        }
        if (code == KeyEvent.KEYCODE_BACK) {
            if (down && event.repeatCount == 0) backLong = false
            else if (down && event.repeatCount > 0 && !backLong && event.eventTime - event.downTime >= 600L) {
                backLong = true
                showSettings()
            } else if (event.action == KeyEvent.ACTION_UP && !backLong && !event.isCanceled) handleBack()
            return true
        }
        val media = when (code) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> "playpause"
            KeyEvent.KEYCODE_MEDIA_PLAY -> "play"
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> "pause"
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD, KeyEvent.KEYCODE_MEDIA_STEP_FORWARD -> "ff"
            KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD, KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD -> "rew"
            else -> null
        }
        if (media != null) {
            if (down) js("window.__tv&&__tv.media('$media')")
            return true
        }
        // Arrows and OK go to the page, where tv.js does the Netflix-style focus movement.
        return super.dispatchKeyEvent(event)
    }

    private fun isRemoteOk(e: KeyEvent): Boolean = when (e.keyCode) {
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_A -> true
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
            e.flags and KeyEvent.FLAG_SOFT_KEYBOARD == 0 && e.deviceId != KeyCharacterMap.VIRTUAL_KEYBOARD
        else -> false
    }

    /** Back: leave fullscreen video → close the open dialog → previous page → (twice) exit. */
    private fun handleBack() {
        if (customView != null) {
            hideCustomView()
            return
        }
        web.evaluateJavascript("(function(){try{return !!(window.__tv&&__tv.back())}catch(e){return false}})()") { handled ->
            if (handled == "true") return@evaluateJavascript
            if (web.canGoBack()) {
                web.goBack()
            } else {
                val now = SystemClock.uptimeMillis()
                if (now - lastBackAt < 2000) finish()
                else {
                    lastBackAt = now
                    Toast.makeText(this, getString(R.string.exit_hint), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun js(code: String) = web.evaluateJavascript(code, null)

    private fun hideCustomView() {
        val view = customView ?: return
        customView = null
        root.removeView(view)
        customCallback?.onCustomViewHidden()
        customCallback = null
        web.visibility = View.VISIBLE
        web.requestFocus()
        hideSystemBars()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
        hideSystemBars()
    }

    override fun onPause() {
        js("window.__tv&&__tv.media('pause')")
        web.onPause()
        CookieManager.getInstance().flush()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onPause()
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(hideInfo)
        root.removeView(web)
        web.destroy()
        super.onDestroy()
    }

    private fun isOwnHost(host: String?) = host != null && OWN_HOSTS.any { it == host }

    private fun isAdHost(host: String?) =
        host != null && AD_HOSTS.any { host == it || host.endsWith(".$it") }

    /** Analytics and the Chromecast *sender* library: pure CPU cost on a TV that is itself the screen. */
    private fun isUselessOnTv(url: Uri): Boolean {
        val host = url.host ?: return false
        if (TRACKER_HOSTS.any { host == it || host.endsWith(".$it") }) return true
        return host == "www.gstatic.com" && url.path.orEmpty().startsWith("/cv/js/sender")
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            val url = request.url
            return !(url.scheme == "https" && isOwnHost(url.host))
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            // Reject insecure cleartext resources from third-party players too.
            if (request.url.scheme == "http") {
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }
            if (!isAdHost(request.url.host) && !isUselessOnTv(request.url)) return null
            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
        }

        override fun onPageFinished(view: WebView, url: String) {
            // Older WebView without document-start scripts: inject into the top page only.
            if (!injectAtStart) view.evaluateJavascript(tvScript, null)
            rememberPage(url)
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (view !== web) return true
            val now = SystemClock.uptimeMillis()
            val destination = if (now - lastRendererCrash < 30000L) HOME else lastSafePage
            lastRendererCrash = now
            if (customView != null) hideCustomView()
            playbackInfo.visibility = View.GONE
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            root.removeView(view)
            view.destroy()
            web = WebView(this@MainActivity)
            root.addView(web, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            setupWebView()
            web.loadUrl(destination)
            web.requestFocus()
            Toast.makeText(this@MainActivity, "Reprodução recuperada. Se necessário, selecione o vídeo novamente.", Toast.LENGTH_LONG).show()
            return true
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) showError(view, request.url, "Confira sua conexão com a internet e tente novamente.")
        }
    }

    private fun showError(view: WebView, url: Uri, reason: String) {
        val safeReason = android.text.TextUtils.htmlEncode(reason)
        val html = """
            <html lang="pt-BR"><body style="background:#09090b;color:#fff;font-family:sans-serif;display:flex;
            flex-direction:column;align-items:center;justify-content:center;height:100vh;margin:0">
            <h2>Não foi possível acessar o FrameXTV</h2><p style="color:#a1a1aa">$safeReason</p>
            <button id="r" autofocus style="font-size:20px;padding:12px 32px;border-radius:8px;border:0;
            background:#e50914;color:#fff" onclick="location.href='$HOME'">Tentar novamente</button>
            <script>document.getElementById('r').focus()</script></body></html>
        """.trimIndent()
        view.loadDataWithBaseURL(HOME, html, "text/html", "utf-8", url.toString())
    }

    private inner class Chrome : WebChromeClient() {
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message) = false

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (customView != null) {
                callback.onCustomViewHidden()
                return
            }
            customView = view
            customCallback = callback
            root.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            root.bringChildToFront(playbackInfo)
            view.isFocusable = true
            view.requestFocus()
            hideSystemBars()
        }

        override fun onHideCustomView() = hideCustomView()

        // Without this, paused videos show WebView's grey "play" placeholder.
        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

        override fun onPermissionRequest(request: PermissionRequest) = request.deny()
    }

}
