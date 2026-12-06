package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.TelegramActivity
import com.example.browser.PrivacyFingerprintShield
import com.example.data.model.BrowserActionEvent
import com.example.data.model.BrowserSession
import com.example.data.model.PinnedLink
import com.example.viewmodel.BrowserViewModel
import com.example.viewmodel.PinnedLinksViewModel
import kotlinx.coroutines.launch

@Composable
fun BlastBrowserScreen(
    browserViewModel: BrowserViewModel,
    pinnedLinksViewModel: PinnedLinksViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }

    val browserSessions by browserViewModel.browserSessions.collectAsStateWithLifecycle()
    val activeBrowserId by browserViewModel.activeBrowserId.collectAsStateWithLifecycle()
    val appSettings by browserViewModel.appSettings.collectAsStateWithLifecycle()
    val proxyState by browserViewModel.proxyState.collectAsStateWithLifecycle()
    val tunnelState by browserViewModel.tunnelState.collectAsStateWithLifecycle()
    val utlsState by browserViewModel.utlsState.collectAsStateWithLifecycle()
    val clearInProgress by browserViewModel.clearInProgress.collectAsStateWithLifecycle()
    val metaAutoEnabled by browserViewModel.metaAutoEnabled.collectAsStateWithLifecycle()
    val metaStartInProgress by browserViewModel.metaStartInProgress.collectAsStateWithLifecycle()
    val metaManagePassEnabled by browserViewModel.metaManagePassEnabled.collectAsStateWithLifecycle()
    val managePassStartInProgress by browserViewModel.managePassStartInProgress.collectAsStateWithLifecycle()
    val pinnedLinks by pinnedLinksViewModel.pinnedLinks.collectAsStateWithLifecycle()

    val activeBrowser = remember(browserSessions, activeBrowserId) {
        browserSessions.firstOrNull { it.id == activeBrowserId } ?: browserSessions.firstOrNull()
    }
    val activeTab = activeBrowser?.activeTab

    LaunchedEffect(activeBrowserId) {
        if (activeBrowserId.isNotBlank()) {
            pinnedLinksViewModel.setBrowserId(activeBrowserId)
        }
    }

    var showBrowserSelectorSheet by remember { mutableStateOf(false) }
    var browserToClose by remember { mutableStateOf<BrowserSession?>(null) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var showCookieKeyDialog by remember { mutableStateOf(false) }
    var showProxyDialog by remember { mutableStateOf(false) }
    var showSaveSettingsDialog by remember { mutableStateOf(false) }
    var showUserAgentSheet by remember { mutableStateOf(false) }
    var showPrivacyShieldDialog by remember { mutableStateOf(false) }
    var showTunnelDialog by remember { mutableStateOf(false) }
    var showUtlsDialog by remember { mutableStateOf(false) }
    var showMultiProfileNotice by remember { mutableStateOf(false) }
    var showManagePassDialog by remember { mutableStateOf(false) }
    var managePassNumberInput by remember { mutableStateOf("") }
    var managePassPasswordInput by remember { mutableStateOf("809090") }

    var showPinnedLinkSheet by remember { mutableStateOf(false) }
    var editingPinnedLink by remember { mutableStateOf<PinnedLink?>(null) }

    var pendingPickedSaveUri by remember { mutableStateOf<String?>(null) }
    var pendingFileChooserCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val openExistingDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            pendingPickedSaveUri = uri.toString()
        }
    }

    val createTxtDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            pendingPickedSaveUri = uri.toString()
        }
    }

    val createXlsxDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            pendingPickedSaveUri = uri.toString()
        }
    }

    val webFileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        pendingFileChooserCallback?.onReceiveValue(
            if (uris.isEmpty()) null else uris.toTypedArray()
        )
        pendingFileChooserCallback = null
    }

    LaunchedEffect(Unit) {
        browserViewModel.events.collect { event ->
            when (event) {
                is BrowserActionEvent.Message -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(event.text)
                }
                BrowserActionEvent.OpenSaveSettings -> {
                    pendingPickedSaveUri = null
                    showSaveSettingsDialog = true
                }
                BrowserActionEvent.OpenProxySettings -> showProxyDialog = true
                BrowserActionEvent.OpenCookieKeyDialog -> showCookieKeyDialog = true
                BrowserActionEvent.OpenUtlsDialog -> showUtlsDialog = true
                BrowserActionEvent.MultiProfileUnavailable -> showMultiProfileNotice = true
                is BrowserActionEvent.OpenTelegramVault -> {
                    context.startActivity(
                        TelegramActivity.createIntent(
                            context = context,
                            targetHash = event.targetHash,
                            popupMode = event.popupMode
                        )
                    )
                }
            }
        }
    }

    BackHandler(enabled = drawerState.isOpen || (activeTab != null && activeTab.url.isNotBlank())) {
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        } else {
            browserViewModel.goBack()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            AboutDrawerSheet(
                onCloseMenu = { scope.launch { drawerState.close() } },
                onOpenPhoneVersions = { showUserAgentSheet = true },
                onOpenUtlsEngine = { showUtlsDialog = true },
                onOpenTelegram = {
                    context.startActivity(TelegramActivity.createIntent(context))
                }
            )
        }
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                    ) {
                        BrowserChipRail(
                            browserSessions = browserSessions,
                            activeBrowserId = activeBrowserId,
                            onOpenDrawer = { scope.launch { drawerState.open() } },
                            onBrowserSelected = { browserViewModel.switchBrowser(it) },
                            onBrowserClosed = { browserToClose = it },
                            onAddBrowser = { showBrowserSelectorSheet = true },
                            onLongPressAddBrowser = { showBrowserSelectorSheet = true },
                            isDesktopMode = activeBrowser?.desktopModeEnabled ?: false,
                            onToggleDesktopMode = { browserViewModel.toggleDesktopMode() },
                            onOpenTelegram = {
                                context.startActivity(TelegramActivity.createIntent(context))
                            }
                        )

                        if (activeBrowser != null) {
                            TabChipStrip(
                                tabs = activeBrowser.tabs,
                                activeTabIndex = activeBrowser.activeTabIndex,
                                activeUaLabel = activeBrowser.selectedProfileLabel.ifBlank { activeBrowser.userAgent.shortName },
                                onTabSelected = { browserViewModel.switchTab(it) },
                                onTabClosed = { browserViewModel.closeTab(it) },
                                onAddTab = { browserViewModel.addTab() },
                                onOpenUserAgentPicker = { showUserAgentSheet = true }
                            )
                        }

                        AddressBar(
                            currentUrl = activeTab?.url.orEmpty(),
                            isLoading = activeTab?.isLoading ?: false,
                            progress = activeTab?.progress ?: 0,
                            canGoBack = activeTab?.canGoBack ?: false,
                            canGoForward = activeTab?.canGoForward ?: false,
                            onBack = { browserViewModel.goBack() },
                            onForward = { browserViewModel.goForward() },
                            onNavigate = { browserViewModel.navigateToUrl(it) },
                            onReload = { browserViewModel.reload() },
                            onStop = { browserViewModel.stopLoading() },
                            onHome = { browserViewModel.goHome() }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    }
                }
            },
            bottomBar = {
                BottomActionMenu(
                    proxyState = proxyState,
                    tunnelState = tunnelState,
                    utlsState = utlsState,
                    privacyShieldEnabled = activeBrowser?.shieldEnabled ?: true,
                    autoSignupEnabled = activeBrowser?.autoEnabled ?: false,
                    configuredCookieKey = appSettings.cookieKey,
                    isSaveConfigured = appSettings.isSaveConfigured,
                    clearInProgress = clearInProgress,
                    onToggleTunnel = { browserViewModel.toggleTunnel() },
                    onShowTunnelDialog = { showTunnelDialog = true },
                    onRotateTunnelIp = { browserViewModel.rotateTunnelIp() },
                    onRandomizeDevice = { browserViewModel.randomizeDeviceIdentity() },
                    onClearData = { browserViewModel.clearBrowserData() },
                    onCopyAllCookies = { browserViewModel.copyAllCookies() },
                    onCopyCookieKey = { browserViewModel.copyCookieKey() },
                    onConfigureCookieKey = { showCookieKeyDialog = true },
                    onSaveClick = { browserViewModel.saveToFile() },
                    onConfigureSave = {
                        pendingPickedSaveUri = null
                        showSaveSettingsDialog = true
                    },
                    onToggleProxy = { browserViewModel.toggleProxy() },
                    onConfigureProxy = { showProxyDialog = true },
                    onTogglePrivacyShield = { browserViewModel.togglePrivacyShield() },
                    onShowPrivacyShieldInfo = { showPrivacyShieldDialog = true },
                    onToggleUtls = { browserViewModel.toggleUtlsEngine() },
                    onShowUtlsDialog = { showUtlsDialog = true },
                    onToggleAutoSignup = { browserViewModel.toggleAutoSignup() },
                    metaAutoEnabled = metaAutoEnabled,
                    metaStartInProgress = metaStartInProgress,
                    onMetaStart = { browserViewModel.startMetaAuth() },
                    onMetaStop = { browserViewModel.stopMetaAuth() },
                    managePassActive = metaManagePassEnabled,
                    managePassInProgress = managePassStartInProgress,
                    onManagePassStart = {
                        val (num, pwd) = browserViewModel.currentMetaCredentials()
                        if (num.isNotBlank()) {
                            browserViewModel.startMetaManagePass()
                        } else {
                            managePassNumberInput = ""
                            managePassPasswordInput = pwd.ifBlank { "809090" }
                            showManagePassDialog = true
                        }
                    },
                    onManagePassStop = { browserViewModel.stopMetaManagePass() },
                    onOpenUserAgent = { showUserAgentSheet = true }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
            ) {
                if (activeBrowser != null && activeTab != null) {
                    if (activeTab.url.isBlank()) {
                        val activeShield = activeBrowser.shieldEnabled
                        val hardwareSummary = remember(
                            activeBrowser.customUserAgent,
                            activeBrowser.identitySeed,
                            activeBrowser.selectedProfileLabel,
                            activeBrowser.phoneProfileId,
                            activeShield
                        ) {
                            if (activeShield) {
                                PrivacyFingerprintShield.summaryForSeed(
                                    activeBrowser.customUserAgent,
                                    activeBrowser.identitySeed,
                                    activeBrowser.selectedProfileLabel,
                                    activeBrowser.phoneProfileId
                                )
                            } else {
                                "Real hardware exposed (Shield OFF)"
                            }
                        }
                        HomeQuickLaunchGrid(
                            browserName = activeBrowser.name,
                            activeUaLabel = activeBrowser.selectedProfileLabel.ifBlank { activeBrowser.userAgent.displayName },
                            hardwareSummary = hardwareSummary,
                            tunnelState = tunnelState,
                            pinnedLinks = pinnedLinks,
                            onLinkClick = { link -> browserViewModel.navigateToUrl(link.url) },
                            onLinkLongClick = { link ->
                                editingPinnedLink = link
                                showPinnedLinkSheet = true
                            },
                            onAddLink = {
                                editingPinnedLink = null
                                showPinnedLinkSheet = true
                            },
                            onOpenPhoneVersions = { showUserAgentSheet = true },
                            onRandomizeDevice = { browserViewModel.randomizeDeviceIdentity() },
                            onToggleTunnel = { browserViewModel.toggleTunnel() },
                            onRotateTunnelIp = { browserViewModel.rotateTunnelIp() },
                            onShowTunnelDialog = { showTunnelDialog = true },
                            metaAutoEnabled = metaAutoEnabled,
                            metaStartInProgress = metaStartInProgress,
                            onMetaStart = { browserViewModel.startMetaAuth() }
                        )
                    } else {
                        WebViewHost(
                            browserId = activeBrowser.id,
                            tabId = activeTab.id,
                            url = activeTab.url,
                            loadRequestId = activeTab.loadRequestId,
                            userAgentString = activeBrowser.customUserAgent,
                            identitySeed = activeBrowser.identitySeed,
                            profileLabel = activeBrowser.selectedProfileLabel,
                            phoneProfileId = activeBrowser.phoneProfileId,
                            privacyShieldEnabled = activeBrowser.shieldEnabled,
                            autoSignupEnabled = activeBrowser.autoEnabled,
                            metaAutoEnabled = metaAutoEnabled,
                            managePassActive = metaManagePassEnabled,
                            desktopModeEnabled = activeBrowser.desktopModeEnabled,
                            store = browserViewModel.webViewStore,
                            onPageStarted = { tabId, u ->
                                browserViewModel.onPageStarted(activeBrowser.id, tabId, u)
                            },
                            onPageFinished = { tabId, u, back, fwd ->
                                browserViewModel.onPageFinished(activeBrowser.id, tabId, u, back, fwd)
                            },
                            onUrlChanged = { tabId, u, back, fwd ->
                                browserViewModel.onUrlChanged(activeBrowser.id, tabId, u, back, fwd)
                            },
                            onTitleChanged = { tabId, t ->
                                browserViewModel.onTitleChanged(activeBrowser.id, tabId, t)
                            },
                            onProgress = { tabId, p ->
                                browserViewModel.onProgressChanged(activeBrowser.id, tabId, p)
                            },
                            onOpenInNewTab = { bId, u ->
                                browserViewModel.openInNewTab(bId, u)
                            },
                            onFileChooser = { callback, params ->
                                pendingFileChooserCallback?.onReceiveValue(null)
                                pendingFileChooserCallback = callback
                                val accept = params.acceptTypes.firstOrNull { it.isNotBlank() } ?: "*/*"
                                webFileChooserLauncher.launch(accept)
                                true
                            },
                            onProxyHttpAuth = { handler ->
                                browserViewModel.handleProxyHttpAuth(handler)
                            },
                            onProxyOrNetworkError = { msg ->
                                browserViewModel.notifyMessage(msg, isError = true)
                            },
                            onInfoMessage = { msg ->
                                browserViewModel.notifyMessage(msg)
                            },
                            onMultiProfileStatus = { supported ->
                                browserViewModel.onMultiProfileStatus(supported)
                            },
                            onVerifyLocalCaCert = { error ->
                                browserViewModel.verifyLocalCaCert(error)
                            },
                            onRequestOtpFromTelegram = {
                                browserViewModel.requestOtpFromBridge()
                            },
                            onHumanOrErrorDetected = { reason ->
                                browserViewModel.onHumanOrErrorFromBridge(reason)
                            },
                            onSignupCompletedCandidate = { bId ->
                                browserViewModel.onSignupCompletedCandidateFromBridge(bId)
                            },
                            onMetaRestartRequested = { bId, tId ->
                                browserViewModel.startMetaAuth(bId, tId)
                            },
                            onMetaManagePassRequested = { bId, tId ->
                                val (num, pwd) = browserViewModel.currentMetaCredentials()
                                if (num.isNotBlank()) {
                                    browserViewModel.startMetaManagePass(bId, tId)
                                } else {
                                    managePassNumberInput = ""
                                    managePassPasswordInput = pwd.ifBlank { "809090" }
                                    showManagePassDialog = true
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showBrowserSelectorSheet) {
        BrowserSelectorSheet(
            onSelectPhoneAndBrowser = { customName, phoneProfile, preset ->
                browserViewModel.addBrowser(customName, preset, phoneProfile)
            },
            onDismiss = { showBrowserSelectorSheet = false }
        )
    }

    browserToClose?.let { target ->
        CloseBrowserDialog(
            browserName = target.name,
            onDismiss = { browserToClose = null },
            onConfirm = {
                browserViewModel.closeBrowser(target.id)
                browserToClose = null
            }
        )
    }

    if (showClearDataDialog && activeBrowser != null) {
        ClearDataDialog(
            browserName = activeBrowser.name,
            onDismiss = { showClearDataDialog = false },
            onConfirm = {
                browserViewModel.clearBrowserData()
                showClearDataDialog = false
            }
        )
    }

    if (showCookieKeyDialog) {
        CookieKeyDialog(
            currentKey = appSettings.cookieKey,
            onDismiss = { showCookieKeyDialog = false },
            onConfirm = { key ->
                browserViewModel.setCookieKey(key)
                showCookieKeyDialog = false
            }
        )
    }

    if (showProxyDialog) {
        ProxySettingsDialog(
            currentProxy = browserViewModel.currentProxyInputDisplay(),
            onDismiss = { showProxyDialog = false },
            onSave = { raw ->
                browserViewModel.setProxy(raw)
                showProxyDialog = false
            },
            onClearProxy = {
                browserViewModel.clearProxyConfig()
                showProxyDialog = false
            }
        )
    }

    if (showSaveSettingsDialog) {
        SaveSettingsDialog(
            currentFileUri = appSettings.saveFileUri,
            currentFormat = appSettings.saveFileFormat,
            currentSeparator = appSettings.saveSeparator,
            currentColumns = appSettings.saveColumns,
            currentRemoveDuplicates = appSettings.saveRemoveDuplicates,
            pendingPickedUri = pendingPickedSaveUri,
            onSelectExistingFile = {
                openExistingDocumentLauncher.launch(
                    arrayOf(
                        "text/plain",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                    )
                )
            },
            onCreateNewFile = { name, format ->
                if (format == "xlsx") {
                    val fileName = if (name.endsWith(".xlsx")) name else "$name.xlsx"
                    createXlsxDocumentLauncher.launch(fileName)
                } else {
                    val fileName = if (name.endsWith(".txt")) name else "$name.txt"
                    createTxtDocumentLauncher.launch(fileName)
                }
            },
            onReset = {
                browserViewModel.resetSaveConfig()
                pendingPickedSaveUri = null
                showSaveSettingsDialog = false
            },
            onDismiss = {
                pendingPickedSaveUri = null
                showSaveSettingsDialog = false
            },
            onConfirm = { uri, fmt, sep, cols, dedup ->
                browserViewModel.setSaveConfig(uri, fmt, sep, cols, dedup)
                pendingPickedSaveUri = null
                showSaveSettingsDialog = false
            }
        )
    }

    if (showUserAgentSheet && activeBrowser != null) {
        UserAgentSheet(
            currentType = activeBrowser.userAgent,
            currentUserAgent = activeBrowser.customUserAgent,
            currentProfileLabel = activeBrowser.selectedProfileLabel,
            onSelectQuickType = { type -> browserViewModel.setUserAgent(type) },
            onSelectPhoneProfile = { profile -> browserViewModel.setPhoneProfile(profile) },
            onApplyCustomUa = { rawUa -> browserViewModel.setCustomUserAgentString(rawUa) },
            onDismiss = { showUserAgentSheet = false }
        )
    }

    if (showPinnedLinkSheet) {
        PinnedLinkSheet(
            editingLink = editingPinnedLink,
            onDismiss = {
                showPinnedLinkSheet = false
                editingPinnedLink = null
            },
            onSave = { title, url, isDefaultOpen ->
                val editing = editingPinnedLink
                if (editing == null) {
                    pinnedLinksViewModel.addLink(title, url, isDefaultOpen)
                } else {
                    pinnedLinksViewModel.updateLink(editing, title, url, isDefaultOpen)
                }
                showPinnedLinkSheet = false
                editingPinnedLink = null
            },
            onDelete = { link ->
                pinnedLinksViewModel.deleteLink(link.id)
                showPinnedLinkSheet = false
                editingPinnedLink = null
            }
        )
    }

    if (showPrivacyShieldDialog) {
        PrivacyShieldDialog(
            enabled = activeBrowser?.shieldEnabled ?: true,
            onToggle = { browserViewModel.togglePrivacyShield() },
            onDismiss = { showPrivacyShieldDialog = false }
        )
    }

    if (showTunnelDialog) {
        TunnelStatusDialog(
            tunnelState = tunnelState,
            customPoolText = browserViewModel.getCustomTunnelPool(),
            onToggleTunnel = { browserViewModel.toggleTunnel() },
            onRotateIp = { browserViewModel.rotateTunnelIp() },
            onSaveCustomPool = { browserViewModel.saveCustomTunnelPool(it) },
            onDismiss = { showTunnelDialog = false }
        )
    }

    if (showUtlsDialog) {
        UtlsEngineDialog(
            utlsState = utlsState,
            currentProfileKey = browserViewModel.currentUtlsProfileKey(),
            onInstallCa = {
                scope.launch {
                    when (val action = browserViewModel.prepareUtlsCaInstallAction()) {
                        is com.example.browser.CaInstallAction.LaunchLegacyInstaller -> {
                            browserViewModel.markPendingUtlsCaInstall()
                            showUtlsDialog = false
                            runCatching { context.startActivity(action.intent) }
                                .onFailure {
                                    browserViewModel.notifyMessage("Couldn't open certificate installer", isError = true)
                                }
                        }
                        is com.example.browser.CaInstallAction.SavedToDownloadsAndOpenSettings -> {
                            browserViewModel.markPendingUtlsCaInstall()
                            showUtlsDialog = false
                            browserViewModel.notifyMessage("Saved ${action.fileName} to Downloads → Install CA certificate")
                            runCatching { context.startActivity(action.settingsIntent) }
                                .onFailure {
                                    browserViewModel.notifyMessage("Saved ${action.fileName} to Downloads. Open Settings → Security → Install CA.", isError = true)
                                }
                        }
                        is com.example.browser.CaInstallAction.Failure -> {
                            browserViewModel.notifyMessage(action.reason, isError = true)
                        }
                    }
                }
            },
            onToggleUtls = { browserViewModel.toggleUtlsEngine() },
            onDismiss = { showUtlsDialog = false }
        )
    }

    if (showMultiProfileNotice) {
        MultiProfileUnavailableDialog(onDismiss = { showMultiProfileNotice = false })
    }

    if (showManagePassDialog) {
        AlertDialog(
            onDismissRequest = { showManagePassDialog = false },
            title = { Text("Manage Pass (Instagram)") },
            text = {
                Column {
                    Text(
                        text = "Enter the phone number and password used for your Meta account:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = managePassNumberInput,
                        onValueChange = { managePassNumberInput = it },
                        label = { Text("Phone (+8801...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = managePassPasswordInput,
                        onValueChange = { managePassPasswordInput = it },
                        label = { Text("Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showManagePassDialog = false
                        browserViewModel.startMetaManagePass(
                            customNumber = managePassNumberInput,
                            customPassword = managePassPasswordInput
                        )
                    }
                ) {
                    Text("Start")
                }
            },
            dismissButton = {
                TextButton(onClick = { showManagePassDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
