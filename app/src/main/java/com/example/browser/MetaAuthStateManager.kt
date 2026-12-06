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
    val panelY: Int = 0,
    val metaFullName: String = "",
    val managePassActive: Boolean = false,
    val manageUsername: String = "",
    val manageNewPassword: String = "",
    val manageIgCookies: String = "",
    val managePassCompleted: Boolean = false,
    val stepLoginDone: Boolean = false,
    val stepMetaPickDone: Boolean = false,
    val stepNameDone: Boolean = false,
    val stepUserDone: Boolean = false,
    val stepS5Done: Boolean = false,
    val stepS6Done: Boolean = false,
    val stepRedirectManageDone: Boolean = false,
    val stepManageClickDone: Boolean = false,
    val stepMoveOutDone: Boolean = false,
    val stepYesContinueDone: Boolean = false,
    val stepLoseAccessDone: Boolean = false,
    val stepNewPassDone: Boolean = false,
    val stepFinishMovingDone: Boolean = false,
    val stepOk14Done: Boolean = false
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
            put("metaFullName", metaFullName)
            put("managePassActive", managePassActive)
            put("manageUsername", manageUsername)
            put("manageNewPassword", manageNewPassword)
            put("manageIgCookies", manageIgCookies)
            put("managePassCompleted", managePassCompleted)
            put("stepLoginDone", stepLoginDone)
            put("stepMetaPickDone", stepMetaPickDone)
            put("stepNameDone", stepNameDone)
            put("stepUserDone", stepUserDone)
            put("stepS5Done", stepS5Done)
            put("stepS6Done", stepS6Done)
            put("stepRedirectManageDone", stepRedirectManageDone)
            put("stepManageClickDone", stepManageClickDone)
            put("stepMoveOutDone", stepMoveOutDone)
            put("stepYesContinueDone", stepYesContinueDone)
            put("stepLoseAccessDone", stepLoseAccessDone)
            put("stepNewPassDone", stepNewPassDone)
            put("stepFinishMovingDone", stepFinishMovingDone)
            put("stepOk14Done", stepOk14Done)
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
                    panelY = j.optInt("panelY", 0),
                    metaFullName = j.optString("metaFullName", ""),
                    managePassActive = j.optBoolean("managePassActive", false),
                    manageUsername = j.optString("manageUsername", ""),
                    manageNewPassword = j.optString("manageNewPassword", ""),
                    manageIgCookies = j.optString("manageIgCookies", ""),
                    managePassCompleted = j.optBoolean("managePassCompleted", false),
                    stepLoginDone = j.optBoolean("stepLoginDone", false),
                    stepMetaPickDone = j.optBoolean("stepMetaPickDone", false),
                    stepNameDone = j.optBoolean("stepNameDone", false),
                    stepUserDone = j.optBoolean("stepUserDone", false),
                    stepS5Done = j.optBoolean("stepS5Done", false),
                    stepS6Done = j.optBoolean("stepS6Done", false),
                    stepRedirectManageDone = j.optBoolean("stepRedirectManageDone", false),
                    stepManageClickDone = j.optBoolean("stepManageClickDone", false),
                    stepMoveOutDone = j.optBoolean("stepMoveOutDone", false),
                    stepYesContinueDone = j.optBoolean("stepYesContinueDone", false),
                    stepLoseAccessDone = j.optBoolean("stepLoseAccessDone", false),
                    stepNewPassDone = j.optBoolean("stepNewPassDone", false),
                    stepFinishMovingDone = j.optBoolean("stepFinishMovingDone", false),
                    stepOk14Done = j.optBoolean("stepOk14Done", false)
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
    private val _activeManagePassByBrowser = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val activeManagePassByBrowser: StateFlow<Map<String, Boolean>> = _activeManagePassByBrowser.asStateFlow()

    @Volatile
    private var initialized = false

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val activeMap = mutableMapOf<String, Boolean>()
            val manageMap = mutableMapOf<String, Boolean>()
            prefs.all.forEach { (key, value) ->
                if (key.startsWith(KEY_PREFIX) && value is String) {
                    val bId = key.removePrefix(KEY_PREFIX)
                    if (bId.isNotBlank()) {
                        val st = MetaAuthBrowserState.fromJson(value)
                        cache[bId] = st
                        activeMap[bId] = st.flowStarted
                        manageMap[bId] = st.managePassActive
                    }
                }
            }
            _activeByBrowser.value = activeMap
            _activeManagePassByBrowser.value = manageMap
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

    fun isManagePassActive(context: Context, browserId: String): Boolean {
        return getState(context, browserId).managePassActive
    }

    fun normalizeBdNumber10(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.startsWith("880") && digits.length >= 13 -> digits.substring(3, 13)
            digits.startsWith("0") && digits.length >= 11 -> digits.substring(1, 11)
            digits.length == 10 -> digits
            else -> digits
        }
    }

    fun startManagePassFlow(
        context: Context,
        browserId: String,
        numberOverride: String = "",
        passwordOverride: String = ""
    ): MetaAuthBrowserState {
        ensureInitialized(context)
        if (browserId.isBlank()) return MetaAuthBrowserState(managePassActive = true)
        synchronized(lock) {
            val cur = cache[browserId] ?: MetaAuthBrowserState()
            val cleanNumber = if (numberOverride.isNotBlank()) {
                normalizeBdNumber10(numberOverride)
            } else {
                cur.generatedNumber
            }
            val cleanPass = passwordOverride.trim().ifBlank {
                cur.password.ifBlank { MetaAuthBrowserState.DEFAULT_PASSWORD }
            }
            val updated = cur.copy(
                flowStarted = false,
                generatedNumber = cleanNumber,
                password = cleanPass,
                managePassActive = true,
                manageUsername = "",
                manageNewPassword = "",
                manageIgCookies = "",
                managePassCompleted = false,
                stepLoginDone = false,
                stepMetaPickDone = false,
                stepNameDone = false,
                stepUserDone = false,
                stepS5Done = false,
                stepS6Done = false,
                stepRedirectManageDone = false,
                stepManageClickDone = false,
                stepMoveOutDone = false,
                stepYesContinueDone = false,
                stepLoseAccessDone = false,
                stepNewPassDone = false,
                stepFinishMovingDone = false,
                stepOk14Done = false
            )
            persistLocked(context, browserId, updated)
            return updated
        }
    }

    fun stopManagePassFlow(context: Context, browserId: String): MetaAuthBrowserState {
        ensureInitialized(context)
        if (browserId.isBlank()) return MetaAuthBrowserState(managePassActive = false)
        synchronized(lock) {
            val cur = cache[browserId] ?: MetaAuthBrowserState()
            val updated = cur.copy(managePassActive = false)
            persistLocked(context, browserId, updated)
            return updated
        }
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
                panelY = if (j.has("panelY")) j.optInt("panelY", cur.panelY) else cur.panelY,
                metaFullName = if (j.has("metaFullName")) j.optString("metaFullName", cur.metaFullName) else cur.metaFullName,
                managePassActive = if (j.has("managePassActive")) j.optBoolean("managePassActive", cur.managePassActive) else cur.managePassActive,
                manageUsername = if (j.has("manageUsername")) j.optString("manageUsername", cur.manageUsername) else cur.manageUsername,
                manageNewPassword = if (j.has("manageNewPassword")) j.optString("manageNewPassword", cur.manageNewPassword) else cur.manageNewPassword,
                manageIgCookies = if (j.has("manageIgCookies")) j.optString("manageIgCookies", cur.manageIgCookies) else cur.manageIgCookies,
                managePassCompleted = if (j.has("managePassCompleted")) j.optBoolean("managePassCompleted", cur.managePassCompleted) else cur.managePassCompleted,
                stepLoginDone = if (j.has("stepLoginDone")) j.optBoolean("stepLoginDone", cur.stepLoginDone) else cur.stepLoginDone,
                stepMetaPickDone = if (j.has("stepMetaPickDone")) j.optBoolean("stepMetaPickDone", cur.stepMetaPickDone) else cur.stepMetaPickDone,
                stepNameDone = if (j.has("stepNameDone")) j.optBoolean("stepNameDone", cur.stepNameDone) else cur.stepNameDone,
                stepUserDone = if (j.has("stepUserDone")) j.optBoolean("stepUserDone", cur.stepUserDone) else cur.stepUserDone,
                stepS5Done = if (j.has("stepS5Done")) j.optBoolean("stepS5Done", cur.stepS5Done) else cur.stepS5Done,
                stepS6Done = if (j.has("stepS6Done")) j.optBoolean("stepS6Done", cur.stepS6Done) else cur.stepS6Done,
                stepRedirectManageDone = if (j.has("stepRedirectManageDone")) j.optBoolean("stepRedirectManageDone", cur.stepRedirectManageDone) else cur.stepRedirectManageDone,
                stepManageClickDone = if (j.has("stepManageClickDone")) j.optBoolean("stepManageClickDone", cur.stepManageClickDone) else cur.stepManageClickDone,
                stepMoveOutDone = if (j.has("stepMoveOutDone")) j.optBoolean("stepMoveOutDone", cur.stepMoveOutDone) else cur.stepMoveOutDone,
                stepYesContinueDone = if (j.has("stepYesContinueDone")) j.optBoolean("stepYesContinueDone", cur.stepYesContinueDone) else cur.stepYesContinueDone,
                stepLoseAccessDone = if (j.has("stepLoseAccessDone")) j.optBoolean("stepLoseAccessDone", cur.stepLoseAccessDone) else cur.stepLoseAccessDone,
                stepNewPassDone = if (j.has("stepNewPassDone")) j.optBoolean("stepNewPassDone", cur.stepNewPassDone) else cur.stepNewPassDone,
                stepFinishMovingDone = if (j.has("stepFinishMovingDone")) j.optBoolean("stepFinishMovingDone", cur.stepFinishMovingDone) else cur.stepFinishMovingDone,
                stepOk14Done = if (j.has("stepOk14Done")) j.optBoolean("stepOk14Done", cur.stepOk14Done) else cur.stepOk14Done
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
            _activeManagePassByBrowser.update { it - browserId }
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove("$KEY_PREFIX$browserId")
                .apply()
        }
    }

    private fun persistLocked(context: Context, browserId: String, state: MetaAuthBrowserState) {
        cache[browserId] = state
        _activeByBrowser.update { it + (browserId to state.flowStarted) }
        _activeManagePassByBrowser.update { it + (browserId to state.managePassActive) }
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
