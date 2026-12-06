package com.example.browser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Environment
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.HttpAuthHandler
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.ScriptHandler
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.coroutines.resume

data class WebViewCallbacks(
    val onPageStarted: (tabId: String, url: String) -> Unit,
    val onPageFinished: (tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    val onUrlChanged: (tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    val onTitleChanged: (tabId: String, title: String) -> Unit,
    val onProgress: (tabId: String, progress: Int) -> Unit,
    val onOpenInNewTab: (browserId: String, url: String) -> Unit,
    val onFileChooser: (callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams) -> Boolean,
    val onProxyHttpAuth: (handler: HttpAuthHandler) -> Boolean,
    val onProxyOrNetworkError: (description: String) -> Unit,
    val onInfoMessage: (message: String) -> Unit,
    val onMultiProfileStatus: (supported: Boolean) -> Unit,
    val onVerifyLocalCaCert: (error: SslError?) -> Boolean = { false },
    val onRequestOtpFromTelegram: () -> Unit = {},
    val onHumanOrErrorDetected: (reason: String) -> Unit = {},
    val onSignupCompletedCandidate: (browserId: String) -> Unit = {},
    val onMetaRestartRequested: (browserId: String, tabId: String) -> Unit = { _, _ -> },
    val onMetaManagePassRequested: (browserId: String, tabId: String) -> Unit = { _, _ -> }
)

data class BrowserIdentitySnapshot(
    val customUserAgent: String,
    val identitySeed: Long,
    val profileLabel: String = "",
    val phoneProfileId: String = "",
    val desktopModeEnabled: Boolean = false
)

class WebViewHolder(
    val browserId: String,
    val tabId: String,
    val webView: WebView
) {
    var lastLoadedRequestId: Long = -1L
    var lastLoadedUrl: String = ""
    var lastUserAgent: String = ""
    var lastIdentitySeed: Long = -1L
    var lastShieldEnabled: Boolean? = null
    var lastDesktopModeEnabled: Boolean? = null
    var lastTimezone: String = ""
    var lastProfileLabel: String = ""
    var lastPhoneProfileId: String = ""
    var lastGeoKey: String = ""
    var autoSignupEnabled: Boolean = false
    var hasAutoBridgeAttached: Boolean = false
    var metaAutoEnabled: Boolean = false
    var managePassActive: Boolean = false
    var hasMetaBridgeAttached: Boolean = false
    var isPaused: Boolean = false
    var fingerprintScriptHandler: ScriptHandler? = null
    var desktopViewportScriptHandler: ScriptHandler? = null
    var latestCallbacks: WebViewCallbacks? = null
    var clientsAttached: Boolean = false
    var lastZoomedDesktopUrl: String = ""
    @Volatile var isPageLoading: Boolean = false
}

class WebViewStore(private val appContext: Context) {

    private val holders = LinkedHashMap<String, WebViewHolder>()
    private var activeFocusedKey: String = ""
    private val hostWebViewVersion: String? by lazy {
        runCatching {
            WebViewCompat.getCurrentWebViewPackage(appContext)?.versionName
        }.getOrNull()
    }

    private val ipTimezoneByBrowser = ConcurrentHashMap<String, String>()
    private val ipGeoByBrowser = ConcurrentHashMap<String, PrivacyFingerprintShield.IpGeoOverride>()
    private val localMitmAllowedByBrowser = ConcurrentHashMap<String, Boolean>()
    private val metaExecutor: ExecutorService = Executors.newCachedThreadPool()

    private fun key(browserId: String, tabId: String) = "$browserId:$tabId"

    fun isMultiProfileSupported(): Boolean =
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    fun setLocalMitmAllowedForBrowser(browserId: String, allowed: Boolean) {
        if (browserId.isNotBlank()) {
            localMitmAllowedByBrowser[browserId] = allowed
        }
    }

    fun setNetworkGeoMetadata(
        browserId: String,
        timezoneId: String,
        ipGeo: PrivacyFingerprintShield.IpGeoOverride?
    ) {
        if (browserId.isBlank()) return
        val cleanTz = timezoneId.trim()
        if (cleanTz.isBlank()) {
            ipTimezoneByBrowser.remove(browserId)
        } else {
            ipTimezoneByBrowser[browserId] = cleanTz
        }
        if (ipGeo == null) {
            ipGeoByBrowser.remove(browserId)
        } else {
            ipGeoByBrowser[browserId] = ipGeo
        }
    }

    fun getTimezoneForBrowser(browserId: String): String =
        ipTimezoneByBrowser[browserId].orEmpty()

    fun getIpGeoForBrowser(browserId: String): PrivacyFingerprintShield.IpGeoOverride? =
        ipGeoByBrowser[browserId]

    private fun getOrCreateProfile(browserId: String): Profile? {
        if (!isMultiProfileSupported()) return null
        return runCatching {
            ProfileStore.getInstance().getOrCreateProfile("profile_$browserId")
        }.getOrNull()
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(
        context: Context,
        browserId: String,
        tabId: String,
        customUserAgent: String,
        identitySeed: Long,
        profileLabel: String = "",
        phoneProfileId: String = "",
        privacyShieldEnabled: Boolean,
        autoSignupEnabled: Boolean = false,
        metaAutoEnabled: Boolean = false,
        managePassActive: Boolean = false,
        desktopModeEnabled: Boolean = false,
        callbacks: WebViewCallbacks
    ): WebViewHolder {
        val k = key(browserId, tabId)
        val existing = holders[k]
        if (existing != null) {
            val autoChanged = existing.autoSignupEnabled != autoSignupEnabled
            val metaChanged = existing.metaAutoEnabled != metaAutoEnabled
            val manageChanged = existing.managePassActive != managePassActive
            val desktopChanged = existing.lastDesktopModeEnabled != desktopModeEnabled
            existing.autoSignupEnabled = autoSignupEnabled
            existing.metaAutoEnabled = metaAutoEnabled
            existing.managePassActive = managePassActive
            existing.latestCallbacks = callbacks
            syncAutoBridgeAttachment(existing, autoSignupEnabled)
            syncMetaBridgeAttachment(existing, metaAutoEnabled || managePassActive)
            applyIdentityAndShield(existing, customUserAgent, identitySeed, privacyShieldEnabled, profileLabel, phoneProfileId, desktopModeEnabled)
            if (!existing.clientsAttached) {
                attachClients(existing.webView, browserId, tabId, privacyShieldEnabled, callbacks)
                existing.clientsAttached = true
            }
            if ((autoChanged || (desktopChanged && autoSignupEnabled)) && !managePassActive && InstagramAutoSignupHelper.isInstagramUrl(existing.webView.url)) {
                val script = if (autoSignupEnabled) {
                    InstagramAutoSignupHelper.buildInstallScript(true, desktopModeEnabled)
                } else {
                    InstagramAutoSignupHelper.buildToggleFlagScript(false, desktopModeEnabled)
                }
                existing.webView.evaluateJavascript(script, null)
            }
            if (metaChanged && MetaAuthAutoHelper.isMetaUrl(existing.webView.url)) {
                val metaScript = if (metaAutoEnabled) {
                    MetaAuthAutoHelper.buildInstallScript(true)
                } else {
                    MetaAuthAutoHelper.buildToggleFlagScript(false)
                }
                existing.webView.evaluateJavascript(metaScript, null)
            }
            if (manageChanged && MetaManagePassHelper.isInstagramManageUrl(existing.webView.url)) {
                val manageScript = if (managePassActive) {
                    MetaManagePassHelper.buildInstallScript(true)
                } else {
                    MetaManagePassHelper.buildToggleFlagScript(false)
                }
                existing.webView.evaluateJavascript(manageScript, null)
            }
            focusWebView(k)
            return existing
        }

        val webView = WebView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                cacheMode = WebSettings.LOAD_DEFAULT
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                setGeolocationEnabled(false)
                @Suppress("DEPRECATION")
                saveFormData = false
            }
        }

        val multiProfileSupported = isMultiProfileSupported()
        callbacks.onMultiProfileStatus(multiProfileSupported)
        if (multiProfileSupported) {
            runCatching {
                WebViewCompat.setProfile(webView, "profile_$browserId")
            }
        }

        val cookieManager = getCookieManagerForBrowser(browserId)
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        val holder = WebViewHolder(browserId, tabId, webView).apply {
            this.autoSignupEnabled = autoSignupEnabled
            this.metaAutoEnabled = metaAutoEnabled
            this.managePassActive = managePassActive
            this.latestCallbacks = callbacks
        }
        syncAutoBridgeAttachment(holder, autoSignupEnabled)
        syncMetaBridgeAttachment(holder, metaAutoEnabled || managePassActive)
        applyIdentityAndShield(holder, customUserAgent, identitySeed, privacyShieldEnabled, profileLabel, phoneProfileId, desktopModeEnabled)
        attachClients(webView, browserId, tabId, privacyShieldEnabled, callbacks)
        holder.clientsAttached = true
        holders[k] = holder
        focusWebView(k)
        return holder
    }

    private fun focusWebView(activeKey: String) {
        val activeHolder = holders[activeKey]
        if (activeFocusedKey == activeKey && activeHolder != null && !activeHolder.isPaused) {
            return
        }
        activeFocusedKey = activeKey
        holders.forEach { (k, holder) ->
            if (k == activeKey) {
                if (holder.isPaused) {
                    runCatching { holder.webView.onResume() }
                    holder.isPaused = false
                }
            } else if (!holder.isPaused) {
                runCatching { holder.webView.onPause() }
                holder.isPaused = true
            }
        }
    }

    fun pauseInactiveBrowsers(activeBrowserId: String) {
        if (activeFocusedKey.isNotBlank() && !activeFocusedKey.startsWith("$activeBrowserId:")) {
            activeFocusedKey = ""
        }
        holders.values.forEach { holder ->
            if (holder.browserId != activeBrowserId && !holder.isPaused) {
                runCatching { holder.webView.onPause() }
                holder.isPaused = true
            }
        }
    }

    private fun syncAutoBridgeAttachment(holder: WebViewHolder, enabled: Boolean) {
        if (enabled && !holder.hasAutoBridgeAttached) {
            holder.webView.addJavascriptInterface(BlastAutoJsBridge(appContext, holder), "BlastAutoBridge")
            holder.hasAutoBridgeAttached = true
        } else if (!enabled && holder.hasAutoBridgeAttached) {
            runCatching { holder.webView.removeJavascriptInterface("BlastAutoBridge") }
            holder.hasAutoBridgeAttached = false
        }
    }

    private fun syncMetaBridgeAttachment(holder: WebViewHolder, enabled: Boolean) {
        if (enabled && !holder.hasMetaBridgeAttached) {
            holder.webView.addJavascriptInterface(
                BlastMetaJsBridge(appContext, holder, metaExecutor) { bId -> getCookieManagerForBrowser(bId) },
                "BlastMetaBridge"
            )
            holder.hasMetaBridgeAttached = true
        } else if (!enabled && holder.hasMetaBridgeAttached) {
            runCatching { holder.webView.removeJavascriptInterface("BlastMetaBridge") }
            holder.hasMetaBridgeAttached = false
        }
    }

    private class BlastMetaJsBridge(
        private val appContext: Context,
        private val holder: WebViewHolder,
        private val executor: ExecutorService,
        private val cookieManagerProvider: (String) -> CookieManager
    ) {
        @JavascriptInterface
        fun getStateJson(): String {
            return MetaAuthStateManager.getState(appContext, holder.browserId).toJsonString()
        }

        @JavascriptInterface
        fun savePatchJson(jsonPatch: String) {
            MetaAuthStateManager.savePatch(appContext, holder.browserId, jsonPatch)
        }

        @JavascriptInterface
        fun isPageLoading(): Boolean {
            return holder.isPageLoading
        }

        @JavascriptInterface
        fun copyText(label: String, text: String): Boolean {
            return runCatching {
                val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(label.ifBlank { "Meta" }, text))
                true
            }.getOrDefault(false)
        }

        @JavascriptInterface
        fun requestFullRestart() {
            holder.webView.post {
                holder.latestCallbacks?.onMetaRestartRequested?.invoke(holder.browserId, holder.tabId)
            }
        }

        @JavascriptInterface
        fun requestManagePass() {
            holder.webView.post {
                holder.latestCallbacks?.onMetaManagePassRequested?.invoke(holder.browserId, holder.tabId)
            }
        }

        @JavascriptInterface
        fun captureInstagramCookies(): String {
            return runCatching {
                val cm = cookieManagerProvider(holder.browserId)
                cm.flush()
                val merged = LinkedHashMap<String, String>()
                listOf(
                    "https://www.instagram.com/",
                    "https://accountscenter.instagram.com/",
                    "https://instagram.com/"
                ).forEach { targetUrl ->
                    val raw = cm.getCookie(targetUrl).orEmpty()
                    raw.split(";").forEach { part ->
                        val trimmed = part.trim()
                        if (trimmed.contains("=")) {
                            val idx = trimmed.indexOf('=')
                            val name = trimmed.substring(0, idx).trim()
                            val value = trimmed.substring(idx + 1).trim()
                            if (name.isNotEmpty() && !merged.containsKey(name)) {
                                merged[name] = value
                            }
                        }
                    }
                }
                if (merged.isEmpty()) "" else merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
            }.getOrDefault("")
        }

        @JavascriptInterface
        fun copyInstagramCookies(): Boolean {
            val captured = captureInstagramCookies().ifBlank {
                MetaAuthStateManager.getState(appContext, holder.browserId).manageIgCookies
            }
            if (captured.isBlank()) return false
            return copyText("Instagram Cookies", captured)
        }

        @JavascriptInterface
        fun createMailboxAsync(reqId: Int) {
            executor.execute {
                val result = MetaAuthStateManager.createTempTfMailbox(appContext, holder.browserId)
                val payload = JSONObject().apply {
                    if (result.isSuccess) {
                        put("ok", true)
                        put("email", result.getOrNull().orEmpty())
                    } else {
                        put("ok", false)
                        put("error", result.exceptionOrNull()?.message ?: "Mailbox failed")
                    }
                }
                dispatchResolve(reqId, payload)
            }
        }

        @JavascriptInterface
        fun checkInboxAsync(reqId: Int, targetEmail: String) {
            executor.execute {
                val result = MetaAuthStateManager.checkTempTfInbox(targetEmail)
                val payload = JSONObject().apply {
                    if (result.isSuccess) {
                        put("ok", true)
                        put("data", result.getOrNull() ?: JSONObject())
                    } else {
                        put("ok", false)
                        put("error", result.exceptionOrNull()?.message ?: "Inbox failed")
                    }
                }
                dispatchResolve(reqId, payload)
            }
        }

        @JavascriptInterface
        fun fetchImageBase64Async(reqId: Int, urlsJson: String) {
            executor.execute {
                val urls = runCatching {
                    val arr = JSONArray(urlsJson)
                    (0 until arr.length()).mapNotNull { idx ->
                        arr.optString(idx).takeIf { it.isNotBlank() }
                    }
                }.getOrElse {
                    listOf(urlsJson).filter { it.isNotBlank() }
                }
                val result = MetaAuthStateManager.fetchImageAsBase64(urls)
                val payload = JSONObject().apply {
                    if (result.isSuccess) {
                        put("ok", true)
                        put("base64", result.getOrNull().orEmpty())
                    } else {
                        put("ok", false)
                        put("error", result.exceptionOrNull()?.message ?: "Image download failed")
                    }
                }
                dispatchResolve(reqId, payload)
            }
        }

        private fun dispatchResolve(reqId: Int, payload: JSONObject) {
            val quoted = JSONObject.quote(payload.toString())
            holder.webView.post {
                holder.webView.evaluateJavascript(
                    "if (typeof window.__blastMetaBridgeResolve === 'function') { window.__blastMetaBridgeResolve($reqId, $quoted); }",
                    null
                )
            }
        }
    }

    private class BlastAutoJsBridge(
        private val appContext: Context,
        private val holder: WebViewHolder
    ) {
        @JavascriptInterface
        fun getStateJson(): String {
            if (!holder.autoSignupEnabled) {
                return "{\"autoEnabled\":false,\"phase\":\"IDLE\",\"igEmail\":\"\",\"igUser\":\"\",\"igOtp\":\"\",\"igLastFilledOtp\":\"\"}"
            }
            return TelegramAutomationBus.snapshot().toJsonString()
        }

        @JavascriptInterface
        fun requestOtp(): Boolean {
            if (!holder.autoSignupEnabled) return false
            val started = TelegramAutomationBus.requestOtp(appContext)
            if (started) {
                holder.webView.post {
                    holder.latestCallbacks?.onRequestOtpFromTelegram?.invoke()
                }
            }
            return started
        }

        @JavascriptInterface
        fun markOtpFilled(otp: String) {
            if (!holder.autoSignupEnabled) return
            TelegramAutomationBus.markOtpFilled(appContext, otp)
        }

        @JavascriptInterface
        fun onHumanVerificationOrError(reason: String) {
            if (!holder.autoSignupEnabled) return
            holder.webView.post {
                holder.latestCallbacks?.onHumanOrErrorDetected?.invoke(reason)
            }
        }

        @JavascriptInterface
        fun onSignupCompletedCandidate() {
            if (!holder.autoSignupEnabled) return
            holder.webView.post {
                holder.latestCallbacks?.onSignupCompletedCandidate?.invoke(holder.browserId)
            }
        }
    }

    private fun toDesktopUserAgent(ua: String): String {
        val safeUa = ua.ifBlank { PrivacyFingerprintShield.MASKED_DEFAULT_UA }
        val lower = safeUa.lowercase()
        val isAlreadyDesktop = (lower.contains("windows nt") ||
            (lower.contains("macintosh") && !lower.contains("iphone") && !lower.contains("ipad")) ||
            (lower.contains("x11;") && lower.contains("linux") && !lower.contains("android"))) &&
            !lower.contains("mobile")
        if (isAlreadyDesktop) return safeUa

        val isGeckoFirefox = (lower.contains("firefox/") || lower.contains("fxios/")) &&
            lower.contains("gecko/") && !lower.contains("like gecko")
        if (isGeckoFirefox) {
            val fxVer = Regex("(?:Firefox|FxiOS)/([0-9.]+)").find(safeUa)?.groupValues?.getOrNull(1) ?: "136.0"
            return "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:$fxVer) Gecko/20100101 Firefox/$fxVer"
        }

        if (lower.contains("iphone") || lower.contains("ipad") || lower.contains("cpu os")) {
            val crios = Regex("CriOS/([0-9.]+)").find(safeUa)?.groupValues?.getOrNull(1)
            if (!crios.isNullOrBlank()) {
                return "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$crios Safari/537.36"
            }
            val ver = Regex("Version/([0-9.]+)").find(safeUa)?.groupValues?.getOrNull(1) ?: "18.3"
            return "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/$ver Safari/605.1.15"
        }

        val fallbackChrome = hostWebViewVersion?.takeIf { it.isNotBlank() } ?: "134.0.6998.135"
        val chromeVer = Regex("Chrome/([0-9.]+)").find(safeUa)?.groupValues?.getOrNull(1) ?: fallbackChrome
        val edgeVer = Regex("(?:EdgA|Edg)/([0-9.]+)").find(safeUa)?.groupValues?.getOrNull(1)
        val oprVer = Regex("OPR/([0-9.]+)").find(safeUa)?.groupValues?.getOrNull(1)
        val vivVer = Regex("Vivaldi/([0-9.]+)").find(safeUa)?.groupValues?.getOrNull(1)
        val extraToken = when {
            !edgeVer.isNullOrBlank() -> " Edg/$edgeVer"
            !oprVer.isNullOrBlank() -> " OPR/$oprVer"
            !vivVer.isNullOrBlank() -> " Vivaldi/$vivVer"
            else -> ""
        }
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVer Safari/537.36$extraToken"
    }

    private fun buildDesktopViewportScript(): String = """
        (function() {
          if (window.__blastDesktopViewportInstalled) return;
          window.__blastDesktopViewportInstalled = true;
          var TARGET_CONTENT = 'width=980, user-scalable=yes';
          var observedMeta = null;
          var metaAttrObs = null;
          var headObs = null;
          function enforceMeta(meta) {
            if (!meta || meta.tagName !== 'META') return;
            var name = (meta.getAttribute('name') || '').toLowerCase().trim();
            if (name !== 'viewport') return;
            if (meta.getAttribute('content') !== TARGET_CONTENT) {
              meta.setAttribute('content', TARGET_CONTENT);
            }
            if (observedMeta !== meta && typeof MutationObserver === 'function') {
              observedMeta = meta;
              try {
                if (metaAttrObs) metaAttrObs.disconnect();
                metaAttrObs = new MutationObserver(function() {
                  if (meta.getAttribute('content') !== TARGET_CONTENT) {
                    meta.setAttribute('content', TARGET_CONTENT);
                  }
                });
                metaAttrObs.observe(meta, { attributes: true, attributeFilter: ['content'] });
              } catch (e) {}
            }
          }
          function ensureViewport() {
            try {
              var head = document.head || document.getElementsByTagName('head')[0] || document.documentElement;
              if (!head) return;
              var metas = document.querySelectorAll('meta[name="viewport"], meta[name="Viewport"], meta[name="VIEWPORT"]');
              if (!metas || metas.length === 0) {
                var m = document.createElement('meta');
                m.setAttribute('name', 'viewport');
                m.setAttribute('content', TARGET_CONTENT);
                head.appendChild(m);
                enforceMeta(m);
              } else {
                for (var i = 0; i < metas.length; i++) {
                  enforceMeta(metas[i]);
                }
              }
              if (!headObs && typeof MutationObserver === 'function' && document.head) {
                headObs = new MutationObserver(function(mutations) {
                  for (var i = 0; i < mutations.length; i++) {
                    var added = mutations[i].addedNodes;
                    if (!added) continue;
                    for (var j = 0; j < added.length; j++) {
                      var n = added[j];
                      if (n && n.tagName === 'META') enforceMeta(n);
                    }
                  }
                });
                headObs.observe(document.head, { childList: true, subtree: false });
              }
            } catch (e) {}
          }
          ensureViewport();
          if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', ensureViewport, { once: true });
          }
        })();
    """.trimIndent()

    fun effectiveUserAgentForBrowser(
        customUserAgent: String,
        privacyShieldEnabled: Boolean,
        desktopModeEnabled: Boolean = false
    ): String {
        val baseUa = if (customUserAgent.isNotBlank()) {
            customUserAgent
        } else if (privacyShieldEnabled) {
            BrowserCatalog.syncModernChromiumVersion(PrivacyFingerprintShield.MASKED_DEFAULT_UA, hostWebViewVersion)
        } else {
            PrivacyFingerprintShield.MASKED_DEFAULT_UA
        }
        return if (desktopModeEnabled) toDesktopUserAgent(baseUa) else baseUa
    }

    fun applyIdentityAndShield(
        holder: WebViewHolder,
        customUserAgent: String,
        identitySeed: Long,
        privacyShieldEnabled: Boolean,
        profileLabel: String = "",
        phoneProfileId: String = "",
        desktopModeEnabled: Boolean = false
    ) {
        val targetUa = effectiveUserAgentForBrowser(customUserAgent, privacyShieldEnabled, desktopModeEnabled)

        val settings = holder.webView.settings
        val targetTimezone = ipTimezoneByBrowser[holder.browserId].orEmpty()
        val targetGeo = ipGeoByBrowser[holder.browserId]
        val targetGeoKey = if (targetGeo != null && targetGeo.isForeign) {
            "${targetGeo.countryCode.uppercase()}:${targetGeo.latitude ?: ""}:${targetGeo.longitude ?: ""}"
        } else {
            "BD"
        }
        val uaChanged = holder.lastUserAgent != targetUa
        val seedChanged = holder.lastIdentitySeed != identitySeed
        val shieldChanged = holder.lastShieldEnabled != privacyShieldEnabled
        val desktopChanged = holder.lastDesktopModeEnabled != desktopModeEnabled
        val tzChanged = holder.lastTimezone != targetTimezone
        val geoChanged = holder.lastGeoKey != targetGeoKey
        val profileLabelChanged = holder.lastProfileLabel != profileLabel
        val phoneProfileIdChanged = holder.lastPhoneProfileId != phoneProfileId

        if (uaChanged || seedChanged || shieldChanged || desktopChanged || tzChanged || geoChanged || profileLabelChanged || phoneProfileIdChanged) {
            settings.userAgentString = targetUa
            holder.lastUserAgent = targetUa
            holder.lastIdentitySeed = identitySeed
            holder.lastShieldEnabled = privacyShieldEnabled
            holder.lastDesktopModeEnabled = desktopModeEnabled
            holder.lastTimezone = targetTimezone
            holder.lastGeoKey = targetGeoKey
            holder.lastProfileLabel = profileLabel
            holder.lastPhoneProfileId = phoneProfileId

            settings.textZoom = 100
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.layoutAlgorithm = if (desktopModeEnabled) {
                WebSettings.LayoutAlgorithm.NORMAL
            } else {
                WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
            }
            if (desktopChanged) {
                holder.webView.setInitialScale(0)
            }
            settings.setGeolocationEnabled(false)
            settings.allowFileAccess = false
            settings.allowContentAccess = false

            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                runCatching {
                    WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
                }
            }

            if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
                runCatching {
                    WebSettingsCompat.setSafeBrowsingEnabled(settings, !privacyShieldEnabled)
                }
            }

            if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
                val spec = PrivacyFingerprintShield.parseUaProfile(targetUa, identitySeed, profileLabel, phoneProfileId)
                val isAppleSafari = spec.platform == "iOS" ||
                    (spec.platform == "macOS" && spec.jsVendor.contains("Apple"))
                val chromeMajorInt = spec.chromeMajorVersion.toIntOrNull() ?: 134
                val suppressClientHints = !privacyShieldEnabled ||
                    spec.isFirefox ||
                    isAppleSafari ||
                    chromeMajorInt < 90
                runCatching {
                    if (suppressClientHints) {
                        WebSettingsCompat.setUserAgentMetadata(settings, UserAgentMetadata.Builder().build())
                    } else {
                        WebSettingsCompat.setUserAgentMetadata(
                            settings,
                            PrivacyFingerprintShield.buildUserAgentMetadata(targetUa, identitySeed, profileLabel, phoneProfileId)
                        )
                    }
                }
            }

            // Re-register document-start JS anti-fingerprinting & fake hardware hook
            runCatching { holder.fingerprintScriptHandler?.remove() }
            holder.fingerprintScriptHandler = null
            if (privacyShieldEnabled && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                runCatching {
                    holder.fingerprintScriptHandler = WebViewCompat.addDocumentStartJavaScript(
                        holder.webView,
                        PrivacyFingerprintShield.buildDocumentStartScript(
                            userAgentString = targetUa,
                            identitySeed = identitySeed,
                            timezoneId = targetTimezone,
                            profileLabel = profileLabel,
                            phoneProfileId = phoneProfileId,
                            ipGeo = targetGeo
                        ),
                        setOf("*")
                    )
                }
            }

            runCatching { holder.desktopViewportScriptHandler?.remove() }
            holder.desktopViewportScriptHandler = null
            if (desktopModeEnabled && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                runCatching {
                    holder.desktopViewportScriptHandler = WebViewCompat.addDocumentStartJavaScript(
                        holder.webView,
                        buildDesktopViewportScript(),
                        setOf("*")
                    )
                }
            }
        }
    }

    fun acceptLanguageHeaderForBrowser(browserId: String): String =
        AdvancedAntiDetectShield.buildAcceptLanguageHeader(ipGeoByBrowser[browserId])

    fun loadUrlWithIdentity(holder: WebViewHolder, url: String) {
        if (url.isBlank()) return
        val scheme = Uri.parse(url).scheme?.lowercase().orEmpty()
        if (holder.lastShieldEnabled == true && (scheme == "http" || scheme == "https")) {
            holder.webView.loadUrl(url, mapOf("Accept-Language" to acceptLanguageHeaderForBrowser(holder.browserId)))
        } else {
            holder.webView.loadUrl(url)
        }
    }

    fun updateUserAgentForBrowser(
        browserId: String,
        customUserAgent: String,
        identitySeed: Long,
        privacyShieldEnabled: Boolean,
        profileLabel: String = "",
        phoneProfileId: String = "",
        desktopModeEnabled: Boolean = false
    ) {
        holders.values
            .filter { it.browserId == browserId }
            .forEach {
                applyIdentityAndShield(
                    it,
                    customUserAgent,
                    identitySeed,
                    privacyShieldEnabled,
                    profileLabel,
                    phoneProfileId,
                    desktopModeEnabled
                )
            }
    }

    fun updatePrivacyShieldForBrowser(
        browserId: String,
        privacyShieldEnabled: Boolean,
        identity: BrowserIdentitySnapshot
    ) {
        holders.values
            .filter { it.browserId == browserId }
            .forEach { holder ->
                applyIdentityAndShield(
                    holder,
                    identity.customUserAgent,
                    identity.identitySeed,
                    privacyShieldEnabled,
                    identity.profileLabel,
                    identity.phoneProfileId,
                    identity.desktopModeEnabled
                )
            }
    }

    fun updateDesktopModeForBrowser(
        browserId: String,
        desktopModeEnabled: Boolean,
        privacyShieldEnabled: Boolean,
        identity: BrowserIdentitySnapshot
    ) {
        holders.values
            .filter { it.browserId == browserId }
            .forEach { holder ->
                applyIdentityAndShield(
                    holder,
                    identity.customUserAgent,
                    identity.identitySeed,
                    privacyShieldEnabled,
                    identity.profileLabel,
                    identity.phoneProfileId,
                    desktopModeEnabled
                )
                if (holder.autoSignupEnabled && InstagramAutoSignupHelper.isInstagramUrl(holder.webView.url)) {
                    holder.webView.evaluateJavascript(
                        InstagramAutoSignupHelper.buildToggleFlagScript(true, desktopModeEnabled),
                        null
                    )
                }
            }
    }

    fun updateNetworkGeoForBrowser(
        browserId: String,
        timezoneId: String,
        ipGeo: PrivacyFingerprintShield.IpGeoOverride?,
        privacyShieldEnabled: Boolean,
        identity: BrowserIdentitySnapshot
    ) {
        setNetworkGeoMetadata(browserId, timezoneId, ipGeo)
        holders.values
            .filter { it.browserId == browserId }
            .forEach { holder ->
                applyIdentityAndShield(
                    holder,
                    identity.customUserAgent,
                    identity.identitySeed,
                    privacyShieldEnabled,
                    identity.profileLabel,
                    identity.phoneProfileId,
                    identity.desktopModeEnabled
                )
            }
    }

    fun updateAutoSignupForBrowser(browserId: String, enabled: Boolean) {
        holders.values
            .filter { it.browserId == browserId }
            .forEach { holder ->
                holder.autoSignupEnabled = enabled
                syncAutoBridgeAttachment(holder, enabled)
                val currentUrl = holder.webView.url
                if (InstagramAutoSignupHelper.isInstagramUrl(currentUrl)) {
                    val isDesktop = holder.lastDesktopModeEnabled == true
                    val script = if (enabled) {
                        InstagramAutoSignupHelper.buildInstallScript(true, isDesktop)
                    } else {
                        InstagramAutoSignupHelper.buildToggleFlagScript(false, isDesktop)
                    }
                    holder.webView.evaluateJavascript(script, null)
                }
            }
    }

    fun updateMetaAutoForBrowser(browserId: String, enabled: Boolean) {
        holders.values
            .filter { it.browserId == browserId }
            .forEach { holder ->
                holder.metaAutoEnabled = enabled
                syncMetaBridgeAttachment(holder, enabled || holder.managePassActive)
                val currentUrl = holder.webView.url
                if (MetaAuthAutoHelper.isMetaUrl(currentUrl)) {
                    val script = if (enabled) {
                        MetaAuthAutoHelper.buildInstallScript(true)
                    } else {
                        MetaAuthAutoHelper.buildToggleFlagScript(false)
                    }
                    holder.webView.evaluateJavascript(script, null)
                }
            }
    }

    fun updateMetaManagePassForBrowser(browserId: String, enabled: Boolean) {
        holders.values
            .filter { it.browserId == browserId }
            .forEach { holder ->
                holder.managePassActive = enabled
                syncMetaBridgeAttachment(holder, holder.metaAutoEnabled || enabled)
                val currentUrl = holder.webView.url
                if (MetaManagePassHelper.isInstagramManageUrl(currentUrl)) {
                    val script = if (enabled) {
                        MetaManagePassHelper.buildInstallScript(true)
                    } else {
                        MetaManagePassHelper.buildToggleFlagScript(false)
                    }
                    holder.webView.evaluateJavascript(script, null)
                }
            }
    }

    fun triggerAutoStep(browserId: String, tabId: String) {
        val holder = holders[key(browserId, tabId)] ?: return
        if (!holder.autoSignupEnabled) return
        holder.webView.post {
            holder.webView.evaluateJavascript(
                "if (typeof window.__blastRunAutoStep === 'function') { window.__blastRunAutoStep(); }",
                null
            )
        }
    }

    private fun attachClients(
        webView: WebView,
        browserId: String,
        tabId: String,
        privacyShieldEnabled: Boolean,
        callbacks: WebViewCallbacks
    ) {
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString().orEmpty()
                val holder = holders[key(browserId, tabId)]
                if ((holder?.metaAutoEnabled == true || holder?.managePassActive == true) &&
                    url.startsWith("intent://", ignoreCase = true)
                ) {
                    val fallback = runCatching {
                        Intent.parseUri(url, Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url")
                    }.getOrNull()
                    if (!fallback.isNullOrBlank()) {
                        loadUrlWithIdentity(holder, fallback)
                    }
                    return true
                }
                return when (val result = UrlUtils.handleNavigationUrl(webView.context, url)) {
                    is UrlUtils.UrlInterceptResult.AllowWebView -> false
                    is UrlUtils.UrlInterceptResult.LoadFallbackUrl -> {
                        if (holder != null) {
                            loadUrlWithIdentity(holder, result.url)
                        } else {
                            view?.loadUrl(result.url)
                        }
                        true
                    }
                    is UrlUtils.UrlInterceptResult.HandledExternally -> true
                    is UrlUtils.UrlInterceptResult.Blocked -> {
                        callbacks.onInfoMessage(result.reason)
                        true
                    }
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                val safeUrl = url.orEmpty()
                val holder = holders[key(browserId, tabId)]
                holder?.isPageLoading = true
                if (view != null && holder?.metaAutoEnabled == true && MetaAuthAutoHelper.isMetaUrl(safeUrl)) {
                    view.evaluateJavascript(MetaAuthAutoHelper.buildInstallScript(true), null)
                }
                if (view != null && holder?.managePassActive == true && MetaManagePassHelper.isInstagramManageUrl(safeUrl)) {
                    view.evaluateJavascript(MetaManagePassHelper.buildInstallScript(true), null)
                }
                callbacks.onPageStarted(tabId, safeUrl)
                callbacks.onUrlChanged(
                    tabId,
                    safeUrl,
                    view?.canGoBack() ?: false,
                    view?.canGoForward() ?: false
                )
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                val safeUrl = url.orEmpty()
                val holder = holders[key(browserId, tabId)]
                holder?.isPageLoading = false
                if (holder?.autoSignupEnabled == true || holder?.metaAutoEnabled == true || holder?.managePassActive == true) {
                    getCookieManagerForBrowser(browserId).flush()
                }
                if (view != null && holder?.lastDesktopModeEnabled == true) {
                    view.evaluateJavascript(buildDesktopViewportScript(), null)
                    if (holder.lastZoomedDesktopUrl != safeUrl) {
                        holder.lastZoomedDesktopUrl = safeUrl
                        view.postDelayed({
                            if (holder.lastDesktopModeEnabled == true) {
                                var steps = 0
                                while (steps < 6 && view.zoomOut()) {
                                    steps++
                                }
                            }
                        }, 120L)
                    }
                }
                if (view != null && holder?.autoSignupEnabled == true && holder.managePassActive != true && InstagramAutoSignupHelper.isInstagramUrl(safeUrl)) {
                    view.evaluateJavascript(
                        InstagramAutoSignupHelper.buildInstallScript(true, holder.lastDesktopModeEnabled == true),
                        null
                    )
                }
                if (view != null && holder?.metaAutoEnabled == true && MetaAuthAutoHelper.isMetaUrl(safeUrl)) {
                    view.evaluateJavascript(MetaAuthAutoHelper.buildInstallScript(true), null)
                }
                if (view != null && holder?.managePassActive == true && MetaManagePassHelper.isInstagramManageUrl(safeUrl)) {
                    view.evaluateJavascript(MetaManagePassHelper.buildInstallScript(true), null)
                }
                callbacks.onPageFinished(
                    tabId,
                    safeUrl,
                    view?.canGoBack() ?: false,
                    view?.canGoForward() ?: false
                )
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                val safeUrl = url.orEmpty()
                val holder = holders[key(browserId, tabId)]
                if (view != null && holder?.lastDesktopModeEnabled == true) {
                    view.evaluateJavascript(
                        "if (!window.__blastDesktopViewportInstalled) { ${buildDesktopViewportScript()} }",
                        null
                    )
                }
                if (view != null && holder?.autoSignupEnabled == true && holder.managePassActive != true && InstagramAutoSignupHelper.isInstagramUrl(safeUrl)) {
                    view.evaluateJavascript(
                        InstagramAutoSignupHelper.buildInstallScript(true, holder.lastDesktopModeEnabled == true),
                        null
                    )
                }
                if (view != null && holder?.metaAutoEnabled == true && MetaAuthAutoHelper.isMetaUrl(safeUrl)) {
                    view.evaluateJavascript(MetaAuthAutoHelper.buildInstallScript(true), null)
                }
                if (view != null && holder?.managePassActive == true && MetaManagePassHelper.isInstagramManageUrl(safeUrl)) {
                    view.evaluateJavascript(MetaManagePassHelper.buildInstallScript(true), null)
                }
                callbacks.onUrlChanged(
                    tabId,
                    safeUrl,
                    view?.canGoBack() ?: false,
                    view?.canGoForward() ?: false
                )
            }

            override fun onReceivedHttpAuthRequest(
                view: WebView?,
                handler: HttpAuthHandler?,
                host: String?,
                realm: String?
            ) {
                if (handler != null && callbacks.onProxyHttpAuth(handler)) {
                    return
                }
                super.onReceivedHttpAuthRequest(view, handler, host, realm)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    holders[key(browserId, tabId)]?.isPageLoading = false
                    val desc = error?.description?.toString().orEmpty()
                    if (desc.contains("PROXY", ignoreCase = true) ||
                        desc.contains("TUNNEL", ignoreCase = true) ||
                        desc.contains("ERR_CONNECTION", ignoreCase = true) ||
                        desc.contains("ERR_EMPTY_RESPONSE", ignoreCase = true) ||
                        desc.contains("CHUNKED", ignoreCase = true) ||
                        desc.contains("ERR_HTTP2", ignoreCase = true) ||
                        desc.contains("ERR_SSL", ignoreCase = true) ||
                        desc.contains("ERR_TIMED_OUT", ignoreCase = true)
                    ) {
                        callbacks.onProxyOrNetworkError("Connection or uTLS failure ($desc)")
                    }
                }
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?
            ) {
                val mitmExpected = localMitmAllowedByBrowser[browserId] == true
                if (mitmExpected &&
                    error != null &&
                    error.primaryError == SslError.SSL_UNTRUSTED &&
                    callbacks.onVerifyLocalCaCert(error)
                ) {
                    handler?.proceed()
                    return
                }
                handler?.cancel()
                val primary = error?.primaryError ?: -1
                callbacks.onProxyOrNetworkError("TLS certificate error ($primary)")
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                callbacks.onProgress(tabId, newProgress)
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    callbacks.onTitleChanged(tabId, title)
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                callback?.invoke(origin, false, false)
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                val shieldOn = holders[key(browserId, tabId)]?.lastShieldEnabled ?: privacyShieldEnabled
                if (shieldOn) {
                    request?.deny()
                } else {
                    super.onPermissionRequest(request)
                }
            }

            override fun onJsBeforeUnload(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                val holder = holders[key(browserId, tabId)]
                if (holder?.metaAutoEnabled == true || holder?.managePassActive == true) {
                    result?.confirm()
                    return true
                }
                return super.onJsBeforeUnload(view, url, message, result)
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (filePathCallback == null || fileChooserParams == null) return false
                return callbacks.onFileChooser(filePathCallback, fileChooserParams)
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val holder = holders[key(browserId, tabId)]
                val probe = WebView(appContext).apply {
                    if (isMultiProfileSupported()) {
                        runCatching { WebViewCompat.setProfile(this, "profile_$browserId") }
                    }
                    settings.apply {
                        val targetUa = holder?.lastUserAgent ?: PrivacyFingerprintShield.MASKED_DEFAULT_UA
                        userAgentString = targetUa
                        textZoom = 100
                        setGeolocationEnabled(false)
                        allowFileAccess = false
                        allowContentAccess = false
                        @Suppress("DEPRECATION")
                        allowFileAccessFromFileURLs = false
                        @Suppress("DEPRECATION")
                        allowUniversalAccessFromFileURLs = false
                        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                            runCatching {
                                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(this, emptySet())
                            }
                        }
                        val shieldOn = holder?.lastShieldEnabled ?: privacyShieldEnabled
                        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
                            runCatching {
                                WebSettingsCompat.setSafeBrowsingEnabled(this, !shieldOn)
                            }
                        }
                        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA) && holder != null) {
                            val spec = PrivacyFingerprintShield.parseUaProfile(
                                targetUa,
                                holder.lastIdentitySeed,
                                holder.lastProfileLabel,
                                holder.lastPhoneProfileId
                            )
                            val isAppleSafari = spec.platform == "iOS" ||
                                (spec.platform == "macOS" && spec.jsVendor.contains("Apple"))
                            val chromeMajorInt = spec.chromeMajorVersion.toIntOrNull() ?: 134
                            val suppressClientHints = !shieldOn ||
                                spec.isFirefox ||
                                isAppleSafari ||
                                chromeMajorInt < 90
                            runCatching {
                                if (suppressClientHints) {
                                    WebSettingsCompat.setUserAgentMetadata(this, UserAgentMetadata.Builder().build())
                                } else {
                                    WebSettingsCompat.setUserAgentMetadata(
                                        this,
                                        PrivacyFingerprintShield.buildUserAgentMetadata(
                                            targetUa,
                                            holder.lastIdentitySeed,
                                            holder.lastProfileLabel,
                                            holder.lastPhoneProfileId
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                probe.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                        val targetUrl = req?.url?.toString().orEmpty()
                        if (targetUrl.isNotBlank()) {
                            callbacks.onOpenInNewTab(browserId, targetUrl)
                        }
                        probe.destroy()
                        return true
                    }
                }
                transport.webView = probe
                resultMsg.sendToTarget()
                return true
            }
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            runCatching {
                val request = DownloadManager.Request(Uri.parse(url)).apply {
                    val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                    setTitle(fileName)
                    setDescription("Downloading file...")
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    addRequestHeader("User-Agent", userAgent)
                    val cookies = getCookieManagerForBrowser(browserId).getCookie(url)
                    if (!cookies.isNullOrBlank()) {
                        addRequestHeader("Cookie", cookies)
                    }
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                }
                val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.enqueue(request)
                callbacks.onInfoMessage("Download started")
            }.onFailure {
                callbacks.onInfoMessage("Download failed")
            }
        }
    }

    fun getCookieManagerForBrowser(browserId: String): CookieManager {
        val profile = getOrCreateProfile(browserId)
        return profile?.cookieManager ?: CookieManager.getInstance()
    }

    suspend fun readCookies(browserId: String, url: String): String = withContext(Dispatchers.Main) {
        if (url.isBlank()) return@withContext ""
        runCatching {
            val cm = getCookieManagerForBrowser(browserId)
            cm.flush()
            cm.getCookie(url).orEmpty()
        }.getOrDefault("")
    }

    fun goBack(browserId: String, tabId: String): Boolean {
        val wv = holders[key(browserId, tabId)]?.webView ?: return false
        if (wv.canGoBack()) {
            wv.goBack()
            return true
        }
        return false
    }

    fun goForward(browserId: String, tabId: String): Boolean {
        val wv = holders[key(browserId, tabId)]?.webView ?: return false
        if (wv.canGoForward()) {
            wv.goForward()
            return true
        }
        return false
    }

    fun reload(browserId: String, tabId: String) {
        holders[key(browserId, tabId)]?.webView?.reload()
    }

    fun stopLoading(browserId: String, tabId: String) {
        holders[key(browserId, tabId)]?.webView?.stopLoading()
    }

    fun destroyTab(browserId: String, tabId: String) {
        val k = key(browserId, tabId)
        if (activeFocusedKey == k) activeFocusedKey = ""
        val holder = holders.remove(k) ?: return
        runCatching { holder.fingerprintScriptHandler?.remove() }
        runCatching { holder.desktopViewportScriptHandler?.remove() }
        holder.webView.stopLoading()
        holder.webView.destroy()
    }

    suspend fun clearBrowserData(browserId: String): Boolean = withContext(Dispatchers.Main) {
        if (activeFocusedKey.startsWith("$browserId:")) activeFocusedKey = ""
        val browserHolders = holders.entries.filter { it.value.browserId == browserId }
        browserHolders.forEach { (k, holder) ->
            runCatching { holder.fingerprintScriptHandler?.remove() }
            runCatching { holder.desktopViewportScriptHandler?.remove() }
            holder.webView.stopLoading()
            holder.webView.clearCache(true)
            holder.webView.clearHistory()
            holder.webView.clearFormData()
            holder.webView.destroy()
            holders.remove(k)
        }

        val cm = getCookieManagerForBrowser(browserId)
        suspendCancellableCoroutine { cont ->
            cm.removeAllCookies {
                cm.flush()
                runCatching {
                    val profile = getOrCreateProfile(browserId)
                    (profile?.webStorage ?: WebStorage.getInstance()).deleteAllData()
                }
                if (cont.isActive) cont.resume(true)
            }
        }
    }

    suspend fun clearMetaCookiesAndStorage(browserId: String): Boolean = withContext(Dispatchers.Main) {
        val metaUrls = listOf(
            "https://meta.com/",
            "https://auth.meta.com/",
            "https://accountscenter.meta.com/",
            "https://www.meta.com/",
            "https://m.meta.com/",
            "https://account.meta.com/",
            "https://business.meta.com/",
            "https://facebook.com/",
            "https://www.facebook.com/",
            "https://m.facebook.com/",
            "https://fbsbx.com/"
        )
        val metaDomains = listOf(
            ".meta.com", "meta.com", "auth.meta.com", "accountscenter.meta.com",
            "www.meta.com", "m.meta.com", "account.meta.com", "business.meta.com",
            ".facebook.com", "facebook.com", "www.facebook.com", "m.facebook.com",
            ".fbsbx.com", "fbsbx.com"
        )

        val browserHolders = holders.values.filter { it.browserId == browserId }
        browserHolders.forEach { holder ->
            val currentUrl = holder.webView.url.orEmpty()
            if (MetaAuthAutoHelper.isMetaUrl(currentUrl) || currentUrl.contains("facebook.com", ignoreCase = true)) {
                holder.webView.stopLoading()
                runCatching {
                    holder.webView.evaluateJavascript(
                        """
                        (function() {
                          try { localStorage.clear(); } catch (e) {}
                          try { sessionStorage.clear(); } catch (e) {}
                          try {
                            if (window.indexedDB && indexedDB.databases) {
                              indexedDB.databases().then(function(dbs) {
                                (dbs || []).forEach(function(db) {
                                  if (db && db.name) indexedDB.deleteDatabase(db.name);
                                });
                              }).catch(function() {});
                            }
                          } catch (e) {}
                          try {
                            if (window.caches && caches.keys) {
                              caches.keys().then(function(keys) {
                                return Promise.all(keys.map(function(k) { return caches.delete(k); }));
                              }).catch(function() {});
                            }
                          } catch (e) {}
                        })();
                        """.trimIndent(),
                        null
                    )
                }
            }
            holder.webView.clearCache(true)
            holder.webView.clearFormData()
        }

        val cm = getCookieManagerForBrowser(browserId)
        val profile = getOrCreateProfile(browserId)
        val storage = runCatching { profile?.webStorage ?: WebStorage.getInstance() }.getOrNull()

        metaUrls.forEach { originUrl ->
            runCatching { storage?.deleteOrigin(originUrl.trimEnd('/')) }
            val rawCookies = runCatching { cm.getCookie(originUrl) }.getOrNull().orEmpty()
            if (rawCookies.isNotBlank()) {
                val names = rawCookies.split(";")
                    .mapNotNull { pair -> pair.substringBefore('=', "").trim().takeIf { it.isNotEmpty() } }
                    .distinct()
                names.forEach { name ->
                    cm.setCookie(originUrl, "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=0; Path=/")
                    metaDomains.forEach { dom ->
                        cm.setCookie(originUrl, "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=0; Path=/; Domain=$dom")
                        cm.setCookie(originUrl, "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=0; Path=/; Domain=$dom; Secure; SameSite=None")
                    }
                }
            }
        }
        runCatching { cm.flush() }

        val leftover = metaUrls.any { u ->
            !runCatching { cm.getCookie(u) }.getOrNull().isNullOrBlank()
        }
        if (leftover) {
            suspendCancellableCoroutine { cont ->
                cm.removeAllCookies {
                    cm.flush()
                    metaUrls.forEach { originUrl ->
                        runCatching { storage?.deleteOrigin(originUrl.trimEnd('/')) }
                    }
                    if (cont.isActive) cont.resume(true)
                }
            }
        } else {
            true
        }
    }

    suspend fun clearInstagramCookiesAndStorage(browserId: String): Boolean = withContext(Dispatchers.Main) {
        val igUrls = listOf(
            "https://instagram.com/",
            "https://www.instagram.com/",
            "https://m.instagram.com/",
            "https://accountscenter.instagram.com/",
            "https://i.instagram.com/"
        )
        val igDomains = listOf(
            ".instagram.com",
            "instagram.com",
            "www.instagram.com",
            "m.instagram.com",
            "accountscenter.instagram.com",
            "i.instagram.com"
        )

        val browserHolders = holders.values.filter { it.browserId == browserId }
        browserHolders.forEach { holder ->
            val currentUrl = holder.webView.url.orEmpty()
            if (MetaManagePassHelper.isInstagramManageUrl(currentUrl)) {
                holder.webView.stopLoading()
                runCatching {
                    holder.webView.evaluateJavascript(
                        """
                        (function() {
                          try { localStorage.clear(); } catch (e) {}
                          try { sessionStorage.clear(); } catch (e) {}
                          try {
                            if (window.indexedDB && indexedDB.databases) {
                              indexedDB.databases().then(function(dbs) {
                                (dbs || []).forEach(function(db) {
                                  if (db && db.name) indexedDB.deleteDatabase(db.name);
                                });
                              }).catch(function() {});
                            }
                          } catch (e) {}
                          try {
                            if (window.caches && caches.keys) {
                              caches.keys().then(function(keys) {
                                return Promise.all(keys.map(function(k) { return caches.delete(k); }));
                              }).catch(function() {});
                            }
                          } catch (e) {}
                        })();
                        """.trimIndent(),
                        null
                    )
                }
            }
            holder.webView.clearCache(true)
            holder.webView.clearFormData()
        }

        val cm = getCookieManagerForBrowser(browserId)
        val profile = getOrCreateProfile(browserId)
        val storage = runCatching { profile?.webStorage ?: WebStorage.getInstance() }.getOrNull()

        igUrls.forEach { originUrl ->
            runCatching { storage?.deleteOrigin(originUrl.trimEnd('/')) }
            val rawCookies = runCatching { cm.getCookie(originUrl) }.getOrNull().orEmpty()
            if (rawCookies.isNotBlank()) {
                val names = rawCookies.split(";")
                    .mapNotNull { pair -> pair.substringBefore('=', "").trim().takeIf { it.isNotEmpty() } }
                    .distinct()
                names.forEach { name ->
                    cm.setCookie(originUrl, "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=0; Path=/")
                    igDomains.forEach { dom ->
                        cm.setCookie(originUrl, "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=0; Path=/; Domain=$dom")
                        cm.setCookie(originUrl, "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=0; Path=/; Domain=$dom; Secure; SameSite=None")
                    }
                }
            }
        }
        runCatching { cm.flush() }
        true
    }

    fun deleteBrowserProfile(browserId: String) {
        ipTimezoneByBrowser.remove(browserId)
        ipGeoByBrowser.remove(browserId)
        localMitmAllowedByBrowser.remove(browserId)
        MetaAuthStateManager.deleteBrowser(appContext, browserId)
        val cm = getCookieManagerForBrowser(browserId)
        val profile = getOrCreateProfile(browserId)
        val browserHolders = holders.entries.filter { it.value.browserId == browserId }
        browserHolders.forEach { (k, holder) ->
            runCatching { holder.fingerprintScriptHandler?.remove() }
            runCatching { holder.desktopViewportScriptHandler?.remove() }
            holder.webView.stopLoading()
            holder.webView.clearCache(true)
            holder.webView.clearHistory()
            holder.webView.clearFormData()
            holder.webView.destroy()
            holders.remove(k)
        }
        runCatching {
            cm.removeAllCookies { cm.flush() }
            (profile?.webStorage ?: WebStorage.getInstance()).deleteAllData()
        }
        if (isMultiProfileSupported()) {
            runCatching {
                ProfileStore.getInstance().deleteProfile("profile_$browserId")
            }
        }
    }

    fun releaseAll() {
        holders.values.forEach { holder ->
            runCatching { holder.fingerprintScriptHandler?.remove() }
            runCatching { holder.desktopViewportScriptHandler?.remove() }
            holder.webView.stopLoading()
            holder.webView.destroy()
        }
        holders.clear()
        ipTimezoneByBrowser.clear()
        ipGeoByBrowser.clear()
        localMitmAllowedByBrowser.clear()
        runCatching { metaExecutor.shutdownNow() }
    }
}
