package com.example.browser

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

data class MetaAuthBrowserState(
    val flowStarted: Boolean = false,
    val email: String = "",
    val lastEmail: String = "",
    val generatedNumber: String = "",
    val password: String = DEFAULT_PASSWORD,
    val otpContinuePending: Boolean = false,
    val otpContinueClickedAt: Long = 0L,
    val otpExitedAt: Long = 0L,
    val otpContinueDone: Boolean = false,
    val postOtpAuthRedirected: Boolean = false,
    val picPageSeen: Boolean = false,
    val picSubmitted: Boolean = false,
    val picExitedAt: Long = 0L,
    val humanCheckSeen: Boolean = false,
    val twoFactorNavigated: Boolean = false,
    val twoFactorRedirectPending: Boolean = false,
    val twoFactorRedirectSentAt: Long = 0L,
    val twoFactorSubmitted: Boolean = false,
    val twoFactorSubmittedAt: Long = 0L,
    val contactNavAfter2fa: Boolean = false,
    val mobileAddedForContact: Boolean = false,
    val mobileAddedAt: Long = 0L,
    val contactNavAfterMobile: Boolean = false,
    val lastOtpActive: Boolean = false,
    val panelX: Int = 0,
    val panelY: Int = 0
) {
    fun toJsonString(): String {
        return JSONObject().apply {
            put("flowStarted", flowStarted)
            put("email", email)
            put("lastEmail", lastEmail)
            put("generatedNumber", generatedNumber)
            put("password", password.ifBlank { DEFAULT_PASSWORD })
            put("otpContinuePending", otpContinuePending)
            put("otpContinueClickedAt", otpContinueClickedAt)
            put("otpExitedAt", otpExitedAt)
            put("otpContinueDone", otpContinueDone)
            put("postOtpAuthRedirected", postOtpAuthRedirected)
            put("picPageSeen", picPageSeen)
            put("picSubmitted", picSubmitted)
            put("picExitedAt", picExitedAt)
            put("humanCheckSeen", humanCheckSeen)
            put("twoFactorNavigated", twoFactorNavigated)
            put("twoFactorRedirectPending", twoFactorRedirectPending)
            put("twoFactorRedirectSentAt", twoFactorRedirectSentAt)
            put("twoFactorSubmitted", twoFactorSubmitted)
            put("twoFactorSubmittedAt", twoFactorSubmittedAt)
            put("contactNavAfter2fa", contactNavAfter2fa)
            put("mobileAddedForContact", mobileAddedForContact)
            put("mobileAddedAt", mobileAddedAt)
            put("contactNavAfterMobile", contactNavAfterMobile)
            put("lastOtpActive", lastOtpActive)
            put("panelX", panelX)
            put("panelY", panelY)
        }.toString()
    }

    companion object {
        const val DEFAULT_PASSWORD = "809090"

        fun fromJson(raw: String?): MetaAuthBrowserState {
            if (raw.isNullOrBlank()) return MetaAuthBrowserState()
            return runCatching {
                val j = JSONObject(raw)
                MetaAuthBrowserState(
                    flowStarted = j.optBoolean("flowStarted", false),
                    email = j.optString("email", ""),
                    lastEmail = j.optString("lastEmail", ""),
                    generatedNumber = j.optString("generatedNumber", ""),
                    password = j.optString("password", DEFAULT_PASSWORD).ifBlank { DEFAULT_PASSWORD },
                    otpContinuePending = j.optBoolean("otpContinuePending", false),
                    otpContinueClickedAt = j.optLong("otpContinueClickedAt", 0L),
                    otpExitedAt = j.optLong("otpExitedAt", 0L),
                    otpContinueDone = j.optBoolean("otpContinueDone", false),
                    postOtpAuthRedirected = j.optBoolean("postOtpAuthRedirected", false),
                    picPageSeen = j.optBoolean("picPageSeen", false),
                    picSubmitted = j.optBoolean("picSubmitted", false),
                    picExitedAt = j.optLong("picExitedAt", 0L),
                    humanCheckSeen = j.optBoolean("humanCheckSeen", false),
                    twoFactorNavigated = j.optBoolean("twoFactorNavigated", false),
                    twoFactorRedirectPending = j.optBoolean("twoFactorRedirectPending", false),
                    twoFactorRedirectSentAt = j.optLong("twoFactorRedirectSentAt", 0L),
                    twoFactorSubmitted = j.optBoolean("twoFactorSubmitted", false),
                    twoFactorSubmittedAt = j.optLong("twoFactorSubmittedAt", 0L),
                    contactNavAfter2fa = j.optBoolean("contactNavAfter2fa", false),
                    mobileAddedForContact = j.optBoolean("mobileAddedForContact", false),
                    mobileAddedAt = j.optLong("mobileAddedAt", 0L),
                    contactNavAfterMobile = j.optBoolean("contactNavAfterMobile", false),
                    lastOtpActive = j.optBoolean("lastOtpActive", false),
                    panelX = j.optInt("panelX", 0),
                    panelY = j.optInt("panelY", 0)
                )
            }.getOrDefault(MetaAuthBrowserState())
        }
    }
}

object MetaAuthStateManager {

    private const val PREFS_NAME = "blast_meta_auth_state"
    private const val KEY_PREFIX = "meta_state_"
    private const val TEMP_TF_API_BASE = "https://temp.tf/api"

    private val lock = Any()
    private val cache = ConcurrentHashMap<String, MetaAuthBrowserState>()
    private val _activeByBrowser = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val activeByBrowser: StateFlow<Map<String, Boolean>> = _activeByBrowser.asStateFlow()

    @Volatile
    private var initialized = false

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val activeMap = mutableMapOf<String, Boolean>()
            prefs.all.forEach { (key, value) ->
                if (key.startsWith(KEY_PREFIX) && value is String) {
                    val bId = key.removePrefix(KEY_PREFIX)
                    if (bId.isNotBlank()) {
                        val st = MetaAuthBrowserState.fromJson(value)
                        cache[bId] = st
                        activeMap[bId] = st.flowStarted
                    }
                }
            }
            _activeByBrowser.value = activeMap
            initialized = true
        }
    }

    fun getState(context: Context, browserId: String): MetaAuthBrowserState {
        ensureInitialized(context)
        if (browserId.isBlank()) return MetaAuthBrowserState()
        return cache[browserId] ?: MetaAuthBrowserState()
    }

    fun isFlowActive(context: Context, browserId: String): Boolean {
        return getState(context, browserId).flowStarted
    }

    fun startNewRun(context: Context, browserId: String): MetaAuthBrowserState {
        ensureInitialized(context)
        if (browserId.isBlank()) return MetaAuthBrowserState(flowStarted = true)
        synchronized(lock) {
            val prev = cache[browserId] ?: MetaAuthBrowserState()
            val fresh = MetaAuthBrowserState(
                flowStarted = true,
                password = MetaAuthBrowserState.DEFAULT_PASSWORD,
                panelX = prev.panelX,
                panelY = prev.panelY
            )
            persistLocked(context, browserId, fresh)
            return fresh
        }
    }

    fun setFlowActive(context: Context, browserId: String, active: Boolean): MetaAuthBrowserState {
        ensureInitialized(context)
        if (browserId.isBlank()) return MetaAuthBrowserState(flowStarted = active)
        synchronized(lock) {
            val cur = cache[browserId] ?: MetaAuthBrowserState()
            val updated = cur.copy(flowStarted = active)
            persistLocked(context, browserId, updated)
            return updated
        }
    }

    fun resetStepFlagsKeepEmail(context: Context, browserId: String): MetaAuthBrowserState {
        ensureInitialized(context)
        if (browserId.isBlank()) return MetaAuthBrowserState()
        synchronized(lock) {
            val cur = cache[browserId] ?: MetaAuthBrowserState()
            val updated = MetaAuthBrowserState(
                flowStarted = cur.flowStarted,
                email = cur.email,
                lastEmail = cur.lastEmail,
                password = MetaAuthBrowserState.DEFAULT_PASSWORD,
                panelX = cur.panelX,
                panelY = cur.panelY
            )
            persistLocked(context, browserId, updated)
            return updated
        }
    }

    fun savePatch(context: Context, browserId: String, jsonPatch: String): MetaAuthBrowserState {
        ensureInitialized(context)
        if (browserId.isBlank() || jsonPatch.isBlank()) return getState(context, browserId)
        synchronized(lock) {
            val cur = cache[browserId] ?: MetaAuthBrowserState()
            val j = runCatching { JSONObject(jsonPatch) }.getOrNull() ?: return cur
            val updated = cur.copy(
                flowStarted = if (j.has("flowStarted")) j.optBoolean("flowStarted", cur.flowStarted) else cur.flowStarted,
                email = if (j.has("email")) j.optString("email", cur.email) else cur.email,
                lastEmail = if (j.has("lastEmail")) j.optString("lastEmail", cur.lastEmail) else cur.lastEmail,
                generatedNumber = if (j.has("generatedNumber")) j.optString("generatedNumber", cur.generatedNumber) else cur.generatedNumber,
                password = if (j.has("password")) j.optString("password", cur.password).ifBlank { MetaAuthBrowserState.DEFAULT_PASSWORD } else cur.password,
                otpContinuePending = if (j.has("otpContinuePending")) j.optBoolean("otpContinuePending", cur.otpContinuePending) else cur.otpContinuePending,
                otpContinueClickedAt = if (j.has("otpContinueClickedAt")) j.optLong("otpContinueClickedAt", cur.otpContinueClickedAt) else cur.otpContinueClickedAt,
                otpExitedAt = if (j.has("otpExitedAt")) j.optLong("otpExitedAt", cur.otpExitedAt) else cur.otpExitedAt,
                otpContinueDone = if (j.has("otpContinueDone")) j.optBoolean("otpContinueDone", cur.otpContinueDone) else cur.otpContinueDone,
                postOtpAuthRedirected = if (j.has("postOtpAuthRedirected")) j.optBoolean("postOtpAuthRedirected", cur.postOtpAuthRedirected) else cur.postOtpAuthRedirected,
                picPageSeen = if (j.has("picPageSeen")) j.optBoolean("picPageSeen", cur.picPageSeen) else cur.picPageSeen,
                picSubmitted = if (j.has("picSubmitted")) j.optBoolean("picSubmitted", cur.picSubmitted) else cur.picSubmitted,
                picExitedAt = if (j.has("picExitedAt")) j.optLong("picExitedAt", cur.picExitedAt) else cur.picExitedAt,
                humanCheckSeen = if (j.has("humanCheckSeen")) j.optBoolean("humanCheckSeen", cur.humanCheckSeen) else cur.humanCheckSeen,
                twoFactorNavigated = if (j.has("twoFactorNavigated")) j.optBoolean("twoFactorNavigated", cur.twoFactorNavigated) else cur.twoFactorNavigated,
                twoFactorRedirectPending = if (j.has("twoFactorRedirectPending")) j.optBoolean("twoFactorRedirectPending", cur.twoFactorRedirectPending) else cur.twoFactorRedirectPending,
                twoFactorRedirectSentAt = if (j.has("twoFactorRedirectSentAt")) j.optLong("twoFactorRedirectSentAt", cur.twoFactorRedirectSentAt) else cur.twoFactorRedirectSentAt,
                twoFactorSubmitted = if (j.has("twoFactorSubmitted")) j.optBoolean("twoFactorSubmitted", cur.twoFactorSubmitted) else cur.twoFactorSubmitted,
                twoFactorSubmittedAt = if (j.has("twoFactorSubmittedAt")) j.optLong("twoFactorSubmittedAt", cur.twoFactorSubmittedAt) else cur.twoFactorSubmittedAt,
                contactNavAfter2fa = if (j.has("contactNavAfter2fa")) j.optBoolean("contactNavAfter2fa", cur.contactNavAfter2fa) else cur.contactNavAfter2fa,
                mobileAddedForContact = if (j.has("mobileAddedForContact")) j.optBoolean("mobileAddedForContact", cur.mobileAddedForContact) else cur.mobileAddedForContact,
                mobileAddedAt = if (j.has("mobileAddedAt")) j.optLong("mobileAddedAt", cur.mobileAddedAt) else cur.mobileAddedAt,
                contactNavAfterMobile = if (j.has("contactNavAfterMobile")) j.optBoolean("contactNavAfterMobile", cur.contactNavAfterMobile) else cur.contactNavAfterMobile,
                lastOtpActive = if (j.has("lastOtpActive")) j.optBoolean("lastOtpActive", cur.lastOtpActive) else cur.lastOtpActive,
                panelX = if (j.has("panelX")) j.optInt("panelX", cur.panelX) else cur.panelX,
                panelY = if (j.has("panelY")) j.optInt("panelY", cur.panelY) else cur.panelY
            )
            persistLocked(context, browserId, updated)
            return updated
        }
    }

    fun deleteBrowser(context: Context, browserId: String) {
        ensureInitialized(context)
        if (browserId.isBlank()) return
        synchronized(lock) {
            cache.remove(browserId)
            _activeByBrowser.update { it - browserId }
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove("$KEY_PREFIX$browserId")
                .apply()
        }
    }

    private fun persistLocked(context: Context, browserId: String, state: MetaAuthBrowserState) {
        cache[browserId] = state
        _activeByBrowser.update { it + (browserId to state.flowStarted) }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("$KEY_PREFIX$browserId", state.toJsonString())
            .apply()
    }

    fun createTempTfMailbox(context: Context, browserId: String): Result<String> {
        return runCatching {
            val url = "$TEMP_TF_API_BASE/account?_t=${System.currentTimeMillis()}"
            val json = executeJsonHttp("GET", url, null)
            val address = json.optString("email", "").trim()
            if (address.isBlank()) {
                throw IllegalStateException("No email returned from temp.tf")
            }
            synchronized(lock) {
                ensureInitialized(context)
                val cur = cache[browserId] ?: MetaAuthBrowserState()
                val updated = MetaAuthBrowserState(
                    flowStarted = cur.flowStarted,
                    email = address,
                    lastEmail = address,
                    password = MetaAuthBrowserState.DEFAULT_PASSWORD,
                    panelX = cur.panelX,
                    panelY = cur.panelY
                )
                persistLocked(context, browserId, updated)
            }
            address
        }
    }

    fun checkTempTfInbox(email: String): Result<JSONObject> {
        return runCatching {
            val body = JSONObject().put("email", email.trim()).toString()
            executeJsonHttp("POST", "$TEMP_TF_API_BASE/check", body)
        }
    }

    fun fetchImageAsBase64(urls: List<String>): Result<String> {
        var lastError: Throwable? = null
        for (urlStr in urls) {
            val res = runCatching {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "image/jpeg,image/*,*/*")
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/134.0.0.0 Mobile Safari/537.36")
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        throw IllegalStateException("HTTP $code")
                    }
                    val buffer = ByteArrayOutputStream()
                    conn.inputStream.use { input ->
                        val chunk = ByteArray(8192)
                        while (true) {
                            val read = input.read(chunk)
                            if (read <= 0) break
                            buffer.write(chunk, 0, read)
                        }
                    }
                    val bytes = buffer.toByteArray()
                    if (bytes.isEmpty()) throw IllegalStateException("Empty image")
                    Base64.encodeToString(bytes, Base64.NO_WRAP)
                } finally {
                    conn.disconnect()
                }
            }
            if (res.isSuccess) return res
            lastError = res.exceptionOrNull()
        }
        return Result.failure(lastError ?: IllegalStateException("Failed to fetch image"))
    }

    private fun executeJsonHttp(method: String, urlStr: String, jsonBody: String?): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/134.0.0.0 Mobile Safari/537.36")
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (jsonBody != null) {
                conn.outputStream.use { os ->
                    os.write(jsonBody.toByteArray(StandardCharsets.UTF_8))
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            val parsed = runCatching {
                if (text.isBlank()) JSONObject() else JSONObject(text)
            }.getOrElse {
                JSONObject().put("raw", text)
            }
            if (code !in 200..299) {
                val msg = parsed.optString("error")
                    .ifBlank { parsed.optString("message") }
                    .ifBlank { "HTTP $code" }
                throw IllegalStateException(msg)
            }
            return parsed
        } finally {
            conn.disconnect()
        }
    }
}
