package com.hollow.app.isolation.feature.settings

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hollow.app.isolation.data.entity.AppIsolationConfig
import com.hollow.app.isolation.data.repository.IsolationConfigRepository
import com.hollow.app.isolation.data.repository.SettingsRepository
import com.hollow.app.isolation.model.AppSettings
import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.HollowIconTheme
import com.hollow.app.isolation.model.LauncherVisibilityMode
import com.hollow.app.isolation.model.VpnProxyPresets
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.mount.MountEntry
import com.hollow.app.isolation.mount.MountManager
import com.hollow.app.isolation.pkg.InstalledAppInfo
import com.hollow.app.isolation.v2ray.BinaryDownloadState
import com.hollow.app.isolation.v2ray.HollowV2RayCore
import com.hollow.app.isolation.v2ray.PublicFetchState
import com.hollow.app.isolation.v2ray.PublicV2RayFetcher
import com.hollow.app.isolation.v2ray.XrayBinaryDownloader
import com.hollow.app.isolation.v2ray.XrayConfigGenerator
import com.hollow.app.isolation.v2ray.XrayIptablesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

class SettingsViewModel(
    private val app: Application,
    private val settingsRepository: SettingsRepository,
    private val configRepository: IsolationConfigRepository
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings
    val isLsposedActive: StateFlow<Boolean> = settingsRepository.isLsposedActive
    val rootStatus: StateFlow<String> = settingsRepository.rootStatus
    val terminalLogs: StateFlow<List<String>> = settingsRepository.terminalLogs
    val systemMounts: StateFlow<List<MountEntry>> = settingsRepository.systemMounts
    val selinuxStatus: StateFlow<String> = settingsRepository.selinuxStatus
    val statusMessage: StateFlow<String?> = settingsRepository.statusMessage
    val allInstalledApps: StateFlow<List<InstalledAppInfo>> = configRepository.allInstalledApps

    val liveLatencyMs: StateFlow<Int> = HollowV2RayCore.liveLatencyMs
    val isV2RayRunning: StateFlow<Boolean> = HollowV2RayCore.isRunningFlow
    val xrayVersion: StateFlow<String> = HollowV2RayCore.xrayVersionFlow
    val isBinaryReady: StateFlow<Boolean> = HollowV2RayCore.isBinaryReadyFlow
    val binaryDownloadState: StateFlow<BinaryDownloadState> = XrayBinaryDownloader.downloadState
    val publicFetchState: StateFlow<PublicFetchState> = PublicV2RayFetcher.fetchState

    private val _showBinaryDownloadDialog = MutableStateFlow(false)
    val showBinaryDownloadDialog: StateFlow<Boolean> = _showBinaryDownloadDialog.asStateFlow()

    private val _pendingConnectAfterDownload = MutableStateFlow(false)

    private val _vpnConnectionError = MutableStateFlow<String?>(null)
    val vpnConnectionError: StateFlow<String?> = _vpnConnectionError.asStateFlow()

    private val _isConnectingVpn = MutableStateFlow(false)
    val isConnectingVpn: StateFlow<Boolean> = _isConnectingVpn.asStateFlow()

    private val _isPingingServers = MutableStateFlow(false)
    val isPingingServers: StateFlow<Boolean> = _isPingingServers.asStateFlow()

    private val _isCleaningServers = MutableStateFlow(false)
    val isCleaningServers: StateFlow<Boolean> = _isCleaningServers.asStateFlow()

    private val _isNetProxyModuleDetected = MutableStateFlow(false)
    val isNetProxyModuleDetectedFlow: StateFlow<Boolean> = _isNetProxyModuleDetected.asStateFlow()

    private val _isTproxySupported = MutableStateFlow(false)
    val isTproxySupportedFlow: StateFlow<Boolean> = _isTproxySupported.asStateFlow()

    private val _isSessionUnlocked = MutableStateFlow(false)
    val isSessionUnlocked: StateFlow<Boolean> = _isSessionUnlocked.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            HollowV2RayCore.checkBundledBinary(app)
            // Safety recovery: if VPN state was saved as enabled or previous broken rules exist while Xray is not running,
            // flush iptables immediately so device internet is never left blackholed.
            if (!HollowV2RayCore.isRunningFlow.value) {
                if (settings.value.vpnTunnelEnabled) {
                    settingsRepository.updateSettings { it.copy(vpnTunnelEnabled = false) }
                }
                if (MountManager.isRootAvailable()) {
                    XrayIptablesManager.flushRules()
                }
            }
            _isNetProxyModuleDetected.value = XrayIptablesManager.isNetProxyModuleDetected()
            _isTproxySupported.value = XrayIptablesManager.isTproxySupportedByKernel()
        }
    }

    fun clearStatusMessage() {
        settingsRepository.clearStatusMessage()
    }

    fun dismissVpnConnectionError() {
        _vpnConnectionError.value = null
    }

    fun openBinaryDownloadDialog(connectAfter: Boolean = false) {
        _pendingConnectAfterDownload.value = connectAfter
        XrayBinaryDownloader.resetState()
        _showBinaryDownloadDialog.value = true
    }

    fun closeBinaryDownloadDialog() {
        _showBinaryDownloadDialog.value = false
        _pendingConnectAfterDownload.value = false
    }

    fun startBinaryDownload() {
        viewModelScope.launch(Dispatchers.IO) {
            val success = XrayBinaryDownloader.downloadAndInstall(app)
            if (success) {
                HollowV2RayCore.checkBundledBinary(app)
                settingsRepository.postStatusMessage("Xray engine installed and verified")
                if (_pendingConnectAfterDownload.value) {
                    _pendingConnectAfterDownload.value = false
                    _showBinaryDownloadDialog.value = false
                    setVpnTunnelEnabled(true)
                }
            }
        }
    }

    fun fetchPublicServersAndTestPings(
        url: String = PublicV2RayFetcher.DEFAULT_EBRASHA_URL,
        onFinished: (Int) -> Unit = {}
    ) {
        if (_isPingingServers.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isPingingServers.value = true
            try {
                val userCustomNodes = settings.value.customProxyServers.filter { it.isCustom }
                val fetchedTop150 = PublicV2RayFetcher.fetchAndPingServers(
                    feedUrl = url,
                    maxKeepServers = PublicV2RayFetcher.TOP_SERVERS_LIMIT,
                    onTopServersUpdated = { partialTop ->
                        val combined = mergeAndSortTopServers(partialTop, userCustomNodes)
                        val fastestId = combined.firstOrNull()?.id ?: settings.value.activeProxyServerId
                        settingsRepository.updateSettings { cur ->
                            cur.copy(
                                customProxyServers = combined,
                                activeProxyServerId = if (cur.vpnTunnelEnabled && cur.activeProxyServerId.isNotBlank()) {
                                    cur.activeProxyServerId
                                } else {
                                    fastestId
                                }
                            )
                        }
                    }
                )
                if (fetchedTop150.isNotEmpty()) {
                    val finalMerged = mergeAndSortTopServers(fetchedTop150, userCustomNodes)
                    val fastestId = finalMerged.firstOrNull()?.id ?: settings.value.activeProxyServerId
                    settingsRepository.updateSettings { cur ->
                        cur.copy(
                            customProxyServers = finalMerged,
                            activeProxyServerId = if (cur.vpnTunnelEnabled && cur.activeProxyServerId.isNotBlank()) {
                                cur.activeProxyServerId
                            } else {
                                fastestId
                            }
                        )
                    }
                    configRepository.syncStealthRulesToHooks()
                    val best = finalMerged.firstOrNull()
                    val pingLabel = if (best != null && best.latencyMs > 0) " (Fastest: ${best.latencyMs} ms)" else ""
                    settingsRepository.postStatusMessage("Listed Top ${finalMerged.size} fastest servers$pingLabel")
                    withContext(Dispatchers.Main) {
                        onFinished(finalMerged.size)
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        onFinished(0)
                    }
                }
            } finally {
                _isPingingServers.value = false
            }
        }
    }

    private fun mergeAndSortTopServers(
        fetched: List<VpnProxyServer>,
        userCustomNodes: List<VpnProxyServer>
    ): List<VpnProxyServer> {
        val fetchedKeys = fetched.map { "${it.protocol.name}:${it.host.lowercase()}:${it.port}:${it.usernameOrUuid}" }.toSet()
        val preservedCustom = userCustomNodes.filterNot {
            "${it.protocol.name}:${it.host.lowercase()}:${it.port}:${it.usernameOrUuid}" in fetchedKeys
        }
        return (fetched + preservedCustom)
            .sortedWith(compareBy<VpnProxyServer> { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE })
            .take(PublicV2RayFetcher.TOP_SERVERS_LIMIT)
    }

    fun retestAllServerPings() {
        val currentServers = settings.value.customProxyServers
        if (_isPingingServers.value) return
        if (currentServers.isEmpty()) {
            fetchPublicServersAndTestPings()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isPingingServers.value = true
            try {
                val updatedTop150 = PublicV2RayFetcher.pingAllServersConcurrently(
                    servers = currentServers,
                    maxKeepServers = PublicV2RayFetcher.TOP_SERVERS_LIMIT,
                    onPartialUpdate = { partialSorted ->
                        val fastest = partialSorted.firstOrNull { it.latencyMs > 0 }
                        settingsRepository.updateSettings { cur ->
                            cur.copy(
                                customProxyServers = partialSorted,
                                activeProxyServerId = if (cur.vpnTunnelEnabled && cur.activeProxyServerId.isNotBlank()) {
                                    cur.activeProxyServerId
                                } else {
                                    fastest?.id ?: cur.activeProxyServerId
                                }
                            )
                        }
                    }
                )

                val fastest = updatedTop150.firstOrNull { it.latencyMs > 0 }
                settingsRepository.updateSettings { cur ->
                    cur.copy(
                        customProxyServers = updatedTop150,
                        activeProxyServerId = if (cur.vpnTunnelEnabled && cur.activeProxyServerId.isNotBlank()) {
                            cur.activeProxyServerId
                        } else {
                            fastest?.id ?: cur.activeProxyServerId
                        }
                    )
                }
                configRepository.syncStealthRulesToHooks()
                val workingCount = updatedTop150.count { it.latencyMs > 0 }
                settingsRepository.postStatusMessage(
                    if (workingCount > 0) "Listed Top $workingCount working servers (Best: ${fastest?.latencyMs} ms)"
                    else "Ping test finished: No servers responded in time"
                )
            } finally {
                _isPingingServers.value = false
            }
        }
    }

    /**
     * Probes all saved proxy servers concurrently with multiple samples and removes dead (timed-out/invalid)
     * or high-ping (> maxPingMs) nodes, keeping up to Top 150 fast working proxies and auto-selecting the lowest-ping server.
     */
    fun cleanDeadOrSlowProxies(maxPingMs: Int = PublicV2RayFetcher.DEFAULT_MAX_PING_MS) {
        val currentServers = settings.value.customProxyServers
        if (currentServers.isEmpty() || _isCleaningServers.value || _isPingingServers.value) {
            if (currentServers.isEmpty()) {
                settingsRepository.postStatusMessage("No saved servers to clean. Tap 'Fetch' to load working servers.")
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isCleaningServers.value = true
            _isPingingServers.value = true
            try {
                val res = PublicV2RayFetcher.cleanDeadAndHighPingServers(
                    servers = currentServers,
                    maxPingMs = maxPingMs,
                    pingTimeoutMs = 1100
                )
                val surviving = res.survivingServers
                val totalRemoved = currentServers.size - surviving.size
                val nextActiveId = when {
                    surviving.isEmpty() -> ""
                    surviving.any { it.id == settings.value.activeProxyServerId } -> surviving.first().id
                    else -> surviving.first().id
                }
                val wasConnected = settings.value.vpnTunnelEnabled
                if (surviving.isEmpty() && wasConnected) {
                    HollowV2RayCore.stop()
                    XrayIptablesManager.flushRules()
                }
                settingsRepository.updateSettings { cur ->
                    cur.copy(
                        customProxyServers = surviving,
                        activeProxyServerId = nextActiveId,
                        vpnTunnelEnabled = wasConnected && surviving.isNotEmpty()
                    )
                }
                configRepository.syncStealthRulesToHooks()
                val msg = if (surviving.isNotEmpty()) {
                    "Cleaned $totalRemoved dead/slow proxies • Listed Top ${surviving.size} fast (${res.bestPingMs} ms)"
                } else {
                    "Removed all $totalRemoved dead/slow servers. Tap 'Fetch' to get fresh working proxies."
                }
                settingsRepository.postStatusMessage(msg)
            } finally {
                _isCleaningServers.value = false
                _isPingingServers.value = false
            }
        }
    }

    fun setDarkTheme(dark: Boolean) {
        settingsRepository.updateSettings { it.copy(darkTheme = dark) }
    }

    fun setDynamicColor(dynamic: Boolean) {
        settingsRepository.updateSettings { it.copy(dynamicColor = dynamic) }
    }

    fun setHollowIconTheme(theme: HollowIconTheme) {
        viewModelScope.launch(Dispatchers.IO) {
            val next = settingsRepository.updateSettings { it.copy(hollowIconTheme = theme) }
            settingsRepository.applyNativeHollowAlias(
                visibilityMode = next.hollowVisibilityMode,
                iconPreset = next.hollowIconPreset,
                iconTheme = theme
            )
            settingsRepository.postStatusMessage("Hollow icon updated to ${theme.label}")
        }
    }

    fun checkRoot() {
        viewModelScope.launch {
            settingsRepository.checkRoot()
        }
    }

    fun runRootCheck() {
        checkRoot()
    }

    fun decodeImageUriToBase64(uri: Uri, onDecoded: (String) -> Unit) {
        viewModelScope.launch {
            val encoded = settingsRepository.decodeImageUriToBase64(uri)
            if (!encoded.isNullOrBlank()) {
                onDecoded(encoded)
            } else {
                settingsRepository.postStatusMessage("Could not decode selected image")
            }
        }
    }

    fun updateHollowStealthConfig(
        visibilityMode: LauncherVisibilityMode,
        customName: String,
        iconPreset: DisguiseIconPreset,
        systemUiTriggerEnabled: Boolean,
        customIconBase64: String = "",
        customIconDonorPkg: String = "",
        spoofInSettings: Boolean = true
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val next = settingsRepository.updateSettings {
                it.copy(
                    hollowVisibilityMode = visibilityMode,
                    hollowCustomName = customName.trim().ifBlank { "Calculator" },
                    hollowIconPreset = iconPreset,
                    systemUiTriggerEnabled = systemUiTriggerEnabled,
                    hollowCustomIconBase64 = customIconBase64,
                    hollowCustomIconDonorPkg = customIconDonorPkg,
                    hollowSpoofInSettings = spoofInSettings
                )
            }
            configRepository.syncStealthRulesToHooksNow()
            settingsRepository.applyNativeHollowAlias(
                visibilityMode = visibilityMode,
                iconPreset = iconPreset,
                iconTheme = next.hollowIconTheme
            )
            MountManager.refreshLaunchersAndStealthCaches(
                context = app,
                refreshPlayStore = false,
                refreshSettings = spoofInSettings
            )

            val msg = when (visibilityMode) {
                LauncherVisibilityMode.HIDDEN -> "Hollow hidden completely • Access via LSPosed or *#*#465569#*#*"
                LauncherVisibilityMode.DISGUISED -> "Hollow disguised as ${next.hollowCustomName}"
                LauncherVisibilityMode.VISIBLE -> "Hollow launcher visibility restored"
            }
            settingsRepository.postStatusMessage(msg)
        }
    }

    fun toggleHideHollowCompletely(hide: Boolean) {
        val current = settings.value
        val targetMode = if (hide) LauncherVisibilityMode.HIDDEN else LauncherVisibilityMode.VISIBLE
        updateHollowStealthConfig(
            visibilityMode = targetMode,
            customName = current.hollowCustomName,
            iconPreset = current.hollowIconPreset,
            systemUiTriggerEnabled = current.systemUiTriggerEnabled,
            customIconBase64 = current.hollowCustomIconBase64,
            customIconDonorPkg = current.hollowCustomIconDonorPkg,
            spoofInSettings = current.hollowSpoofInSettings
        )
    }

    fun setPinLock(pin: String) {
        val clean = pin.trim()
        if (clean.length < 4) {
            settingsRepository.postStatusMessage("PIN or password must be at least 4 characters")
            return
        }
        settingsRepository.updateSettings {
            it.copy(
                pinLockEnabled = true,
                appPinCode = clean
            )
        }
        _isSessionUnlocked.value = true
        settingsRepository.postStatusMessage("PIN / password lock enabled")
    }

    fun disablePinLock() {
        settingsRepository.updateSettings {
            it.copy(
                pinLockEnabled = false,
                appPinCode = ""
            )
        }
        _isSessionUnlocked.value = true
        settingsRepository.postStatusMessage("PIN / password lock removed")
    }

    fun verifyAndUnlockPin(enteredPin: String): Boolean {
        val expected = settings.value.appPinCode
        return if (expected.isBlank() || enteredPin.trim() == expected) {
            _isSessionUnlocked.value = true
            true
        } else {
            false
        }
    }

    fun setVpnTunnelEnabled(enabled: Boolean = !settings.value.vpnTunnelEnabled) {
        if (!enabled) {
            _isConnectingVpn.value = false
            settingsRepository.updateSettings { it.copy(vpnTunnelEnabled = false) }
            configRepository.syncStealthRulesToHooks()
            viewModelScope.launch(Dispatchers.IO) {
                HollowV2RayCore.stop()
                XrayIptablesManager.flushRules()
                settingsRepository.postStatusMessage("Disconnected & restored normal internet routing")
            }
            return
        }

        val currentSettings = settings.value
        val srv = currentSettings.activeServer
        if (srv == null) {
            settingsRepository.updateSettings { it.copy(vpnTunnelEnabled = false) }
            settingsRepository.postStatusMessage("No server selected. Tap 'Auto-Fetch Free Servers' or '+' to add one.")
            return
        }

        if (_isConnectingVpn.value) return

        viewModelScope.launch(Dispatchers.IO) {
            _isConnectingVpn.value = true
            _vpnConnectionError.value = null
            try {
                // Step 1: Confirm Root Access first if device-level routing is used
                val rootOk = MountManager.isRootAvailable(forceRefresh = true)
                if (!rootOk && currentSettings.connectWholeDevice) {
                    settingsRepository.updateSettings { it.copy(vpnTunnelEnabled = false) }
                    _vpnConnectionError.value =
                        "Root access (Magisk / KernelSU / APatch) is required for Whole-Device transparent proxy routing.\n\nPlease grant Root permission to Hollow and try again."
                    return@launch
                }

                // Step 2: Confirm Xray Binary exists BEFORE touching any iptables or state!
                val binPath = XrayConfigGenerator.resolveXrayBinaryPath(app)
                if (binPath.isNullOrBlank()) {
                    settingsRepository.updateSettings { it.copy(vpnTunnelEnabled = false) }
                    _pendingConnectAfterDownload.value = true
                    XrayBinaryDownloader.resetState()
                    _showBinaryDownloadDialog.value = true
                    return@launch
                }

                val pMode = try {
                    XrayIptablesManager.ProxyMode.valueOf(currentSettings.proxyMode)
                } catch (_: Exception) {
                    XrayIptablesManager.ProxyMode.AUTO
                }
                val useTproxy = when (pMode) {
                    XrayIptablesManager.ProxyMode.TPROXY -> XrayIptablesManager.isTproxySupportedByKernel()
                    XrayIptablesManager.ProxyMode.REDIRECT -> false
                    XrayIptablesManager.ProxyMode.AUTO -> false
                }
                _isTproxySupported.value = XrayIptablesManager.isTproxySupportedByKernel()

                // Flush any leftover iptables rules BEFORE starting & verifying Xray tunnel
                if (rootOk) {
                    XrayIptablesManager.flushRules()
                }

                // Step 3: Start Xray daemon and verify end-to-end internet connectivity through the tunnel.
                // If the primary selected server is dead (common with free public lists), automatically try up to 3
                // backup low-ping servers from the user's list and prune dead ones!
                val candidates = buildList {
                    add(srv)
                    currentSettings.customProxyServers
                        .filter { it.id != srv.id }
                        .sortedBy { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }
                        .take(3)
                        .forEach { add(it) }
                }

                var connectedServer: VpnProxyServer? = null
                var lastStartRes: HollowV2RayCore.StartResult? = null
                val deadServerIds = mutableSetOf<String>()

                for (candidate in candidates) {
                    val res = HollowV2RayCore.start(
                        context = app,
                        server = candidate,
                        scope = viewModelScope,
                        useTproxy = useTproxy,
                        verifyEndToEndTunnel = true
                    )
                    lastStartRes = res
                    if (res.isSuccess) {
                        connectedServer = if (res.verifiedTunnelPingMs > 0) {
                            candidate.copy(latencyMs = res.verifiedTunnelPingMs)
                        } else {
                            candidate
                        }
                        break
                    } else if (res.isBinaryMissing) {
                        break
                    } else if (res.isDeadProxyNode) {
                        deadServerIds.add(candidate.id)
                    }
                }

                // Prune any confirmed dead nodes discovered during connection attempt
                if (deadServerIds.isNotEmpty()) {
                    settingsRepository.updateSettings { cur ->
                        cur.copy(
                            customProxyServers = cur.customProxyServers.filterNot { it.id in deadServerIds }
                        )
                    }
                }

                val finalServer = connectedServer
                if (finalServer == null) {
                    HollowV2RayCore.stop()
                    XrayIptablesManager.flushRules()
                    settingsRepository.updateSettings { it.copy(vpnTunnelEnabled = false) }
                    configRepository.syncStealthRulesToHooks()
                    if (lastStartRes?.isBinaryMissing == true) {
                        _pendingConnectAfterDownload.value = true
                        XrayBinaryDownloader.resetState()
                        _showBinaryDownloadDialog.value = true
                    } else {
                        _vpnConnectionError.value = lastStartRes?.errorMessage
                            ?: "Selected proxy server is dead or unreachable. Try 'Clean Dead / Slow' or 'Fetch Working Servers'."
                    }
                    return@launch
                }

                // Step 4: Only NOW that Xray is confirmed listening AND passing real end-to-end traffic, apply Root iptables rules
                val routedInstances = allInstalledApps.value.filter { it.vpnProxyEnabled }
                val routedPkgs = routedInstances.map { it.packageName }.toSet()
                val routedUids = resolveTargetInstanceUids(routedInstances)
                val afMode = try {
                    XrayIptablesManager.AppFilterMode.valueOf(currentSettings.appFilterMode)
                } catch (_: Exception) {
                    XrayIptablesManager.AppFilterMode.WHITELIST
                }

                val iptablesRes = XrayIptablesManager.applyRoutingRules(
                    context = app,
                    serverHost = finalServer.host,
                    connectWholeDevice = currentSettings.connectWholeDevice,
                    targetPackageNames = routedPkgs,
                    enableKillSwitch = currentSettings.vpnKillSwitchEnabled,
                    dnsLeakProtection = currentSettings.rootDnsLeakProtection,
                    bypassLan = currentSettings.rootBypassLan,
                    enableTcpBbr = currentSettings.rootTcpBbr,
                    proxyMode = pMode,
                    appFilterMode = afMode,
                    blockQuic = currentSettings.blockQuic,
                    proxyTethering = currentSettings.proxyTethering,
                    disableIpv6 = currentSettings.disableIpv6OnVpn,
                    applyOemFix = currentSettings.onePlusA16FixEnabled,
                    targetInstanceUids = routedUids
                )

                if (rootOk && !iptablesRes.isSuccess) {
                    // Rollback if iptables failed so phone internet is never broken
                    HollowV2RayCore.stop()
                    XrayIptablesManager.flushRules()
                    settingsRepository.updateSettings { it.copy(vpnTunnelEnabled = false) }
                    _vpnConnectionError.value = "Failed to apply routing rules:\n${iptablesRes.output}"
                    return@launch
                }

                // Mark Connected and update activeProxyServerId if auto-failover switched to a working backup server
                settingsRepository.updateSettings { cur ->
                    cur.copy(
                        vpnTunnelEnabled = true,
                        activeProxyServerId = finalServer.id,
                        customProxyServers = cur.customProxyServers.map {
                            if (it.id == finalServer.id) finalServer else it
                        }
                    )
                }
                configRepository.syncStealthRulesToHooks()

                val modeNote = if (iptablesRes.isRootActive && iptablesRes.isSuccess) {
                    " • ${iptablesRes.effectiveMode} Active"
                } else {
                    " • Local SOCKS5/HTTP (10808/10809)"
                }
                val failoverNote = if (finalServer.id != srv.id) " (Auto-switched from dead node)" else ""
                settingsRepository.postStatusMessage("Connected to ${finalServer.name}$failoverNote (${finalServer.protocol.badge}$modeNote)")
            } finally {
                _isConnectingVpn.value = false
            }
        }
    }

    fun selectActiveProxyServer(proxyId: String) {
        val next = settingsRepository.updateSettings { it.copy(activeProxyServerId = proxyId) }
        configRepository.syncStealthRulesToHooks()
        val srv = next.activeServer ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val rtt = HollowV2RayCore.probeLatency(srv)
            if (rtt > 0) {
                settingsRepository.updateSettings { cur ->
                    cur.copy(
                        customProxyServers = cur.customProxyServers.map {
                            if (it.id == srv.id) it.copy(latencyMs = rtt) else it
                        }
                    )
                }
            }
            if (next.vpnTunnelEnabled) {
                // Reconnect seamlessly to the newly selected server
                setVpnTunnelEnabled(true)
            }
        }
        settingsRepository.postStatusMessage("Selected server: ${srv.name}")
    }

    fun importProxyServerFromUri(rawInput: String): Boolean {
        val parsedList = PublicV2RayFetcher.parseAnyFormat(rawInput)
        val parsed = parsedList.firstOrNull() ?: VpnProxyPresets.parseUri(rawInput)
        if (parsed == null) {
            settingsRepository.postStatusMessage("Could not parse server config or link")
            return false
        }
        val toAdd = (if (parsedList.size > 1) parsedList else listOf(parsed)).map { it.copy(isCustom = true) }
        settingsRepository.updateSettings {
            it.copy(
                customProxyServers = toAdd + it.customProxyServers,
                activeProxyServerId = toAdd.first().id
            )
        }
        configRepository.syncStealthRulesToHooks()
        viewModelScope.launch(Dispatchers.IO) {
            val rtt = HollowV2RayCore.probeLatency(toAdd.first())
            if (rtt > 0) {
                settingsRepository.updateSettings { cur ->
                    cur.copy(
                        customProxyServers = cur.customProxyServers.map {
                            if (it.id == toAdd.first().id) it.copy(latencyMs = rtt) else it
                        }
                    )
                }
            }
        }
        settingsRepository.postStatusMessage(
            if (toAdd.size > 1) "Imported ${toAdd.size} custom servers"
            else "Imported ${parsed.protocol.badge} server: ${parsed.name}"
        )
        return true
    }

    fun addCustomProxyServer(server: VpnProxyServer) {
        val serverToAdd = server.copy(isCustom = true)
        settingsRepository.updateSettings {
            it.copy(
                customProxyServers = it.customProxyServers + serverToAdd,
                activeProxyServerId = serverToAdd.id
            )
        }
        configRepository.syncStealthRulesToHooks()
        settingsRepository.postStatusMessage("Added ${serverToAdd.name} (${serverToAdd.protocol.label})")
    }

    fun deleteCustomProxyServer(proxyId: String) {
        val current = settings.value
        val remainingCustom = current.customProxyServers.filterNot { it.id == proxyId }
        val allRemaining = remainingCustom + VpnProxyPresets.defaultServers
        val nextActive = if (current.activeProxyServerId == proxyId) {
            allRemaining.firstOrNull()?.id ?: ""
        } else {
            current.activeProxyServerId
        }
        val shouldStayConnected = current.vpnTunnelEnabled && allRemaining.isNotEmpty()
        if (!shouldStayConnected && current.vpnTunnelEnabled) {
            viewModelScope.launch(Dispatchers.IO) {
                HollowV2RayCore.stop()
                XrayIptablesManager.flushRules()
            }
        }
        settingsRepository.updateSettings {
            it.copy(
                customProxyServers = remainingCustom,
                activeProxyServerId = nextActive,
                vpnTunnelEnabled = shouldStayConnected
            )
        }
        configRepository.syncStealthRulesToHooks()
        settingsRepository.postStatusMessage("Removed server")
    }

    fun clearAllCustomServers() {
        if (settings.value.vpnTunnelEnabled) {
            viewModelScope.launch(Dispatchers.IO) {
                HollowV2RayCore.stop()
                XrayIptablesManager.flushRules()
            }
        }
        settingsRepository.updateSettings {
            it.copy(
                customProxyServers = emptyList(),
                activeProxyServerId = "",
                vpnTunnelEnabled = false
            )
        }
        configRepository.syncStealthRulesToHooks()
        settingsRepository.postStatusMessage("Cleared all saved servers")
    }

    fun updateProxyingSuiteOptions(
        socksProxy: Boolean = settings.value.socksProxyEnabled,
        httpProxy: Boolean = settings.value.httpProxyEnabled,
        webViewProxy: Boolean = settings.value.webViewProxyEnabled,
        trustAllCerts: Boolean = settings.value.trustAllCertificates,
        hideProxyConn: Boolean = settings.value.hideProxyConnection,
        hideVpnConn: Boolean = settings.value.hideVpnConnection,
        vpnKillSwitch: Boolean = settings.value.vpnKillSwitchEnabled,
        matchTzWithIp: Boolean = settings.value.matchTimezoneWithIpGlobal
    ) {
        settingsRepository.updateSettings {
            it.copy(
                socksProxyEnabled = socksProxy,
                httpProxyEnabled = httpProxy,
                webViewProxyEnabled = webViewProxy,
                trustAllCertificates = trustAllCerts,
                hideProxyConnection = hideProxyConn,
                hideVpnConnection = hideVpnConn,
                vpnKillSwitchEnabled = vpnKillSwitch,
                matchTimezoneWithIpGlobal = matchTzWithIp
            )
        }
        configRepository.syncStealthRulesToHooks()
        settingsRepository.postStatusMessage("Updated VPN & Proxy settings")
    }

    fun toggleConnectWholeDevice(enabled: Boolean = !settings.value.connectWholeDevice) {
        val next = settingsRepository.updateSettings { it.copy(connectWholeDevice = enabled) }
        configRepository.syncStealthRulesToHooks()
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "Whole Phone mode enabled (all apps use proxy)" else "Per-App mode enabled"
        )
    }

    fun toggleVpnGlobalKillSwitch(enabled: Boolean = !settings.value.vpnKillSwitchEnabled) {
        val next = settingsRepository.updateSettings { it.copy(vpnKillSwitchEnabled = enabled) }
        configRepository.syncStealthRulesToHooks()
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "Internet Kill Switch turned ON" else "Internet Kill Switch turned OFF"
        )
    }

    fun toggleRootDnsLeak(enabled: Boolean = !settings.value.rootDnsLeakProtection) {
        val next = settingsRepository.updateSettings { it.copy(rootDnsLeakProtection = enabled) }
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "Private DNS Protection turned ON" else "Private DNS Protection turned OFF"
        )
    }

    fun toggleRootBypassLan(enabled: Boolean = !settings.value.rootBypassLan) {
        val next = settingsRepository.updateSettings { it.copy(rootBypassLan = enabled) }
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "Local Wi-Fi devices (LAN) kept direct" else "All local network traffic routed through proxy"
        )
    }

    fun toggleRootTcpBbr(enabled: Boolean = !settings.value.rootTcpBbr) {
        val next = settingsRepository.updateSettings { it.copy(rootTcpBbr = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            if (enabled) {
                MountManager.runAsRoot("sysctl -w net.ipv4.tcp_congestion_control=bbr 2>/dev/null || true")
            } else {
                MountManager.runAsRoot("sysctl -w net.ipv4.tcp_congestion_control=cubic 2>/dev/null || true")
            }
        }
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "High-Speed TCP Booster (BBR) turned ON" else "High-Speed TCP Booster turned OFF"
        )
    }

    suspend fun inspectIptablesRules(): String = withContext(Dispatchers.IO) {
        XrayIptablesManager.inspectIptablesRules()
    }

    val isNetProxyModuleDetected: Boolean
        get() = _isNetProxyModuleDetected.value

    val isTproxySupported: Boolean
        get() = _isTproxySupported.value

    fun setProxyMode(mode: String) {
        val next = settingsRepository.updateSettings { it.copy(proxyMode = mode) }
        reapplyRoutingIfActive(next)
        val friendly = when (mode) {
            "TPROXY" -> "Full Traffic (TCP + UDP)"
            "REDIRECT" -> "Standard Mode (TCP)"
            else -> "Automatic"
        }
        settingsRepository.postStatusMessage("Connection Mode: $friendly")
    }

    fun setAppFilterMode(mode: String) {
        val next = settingsRepository.updateSettings { it.copy(appFilterMode = mode) }
        reapplyRoutingIfActive(next)
        val label = if (mode == "WHITELIST") "Only Selected Apps use proxy" else "All Apps Except Selected use proxy"
        settingsRepository.postStatusMessage(label)
    }

    fun toggleBlockQuic(enabled: Boolean = !settings.value.blockQuic) {
        val next = settingsRepository.updateSettings { it.copy(blockQuic = enabled) }
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "QUIC blocked (Chrome & YouTube forced through proxy)"
            else "QUIC allowed"
        )
    }

    fun toggleProxyTethering(enabled: Boolean = !settings.value.proxyTethering) {
        val next = settingsRepository.updateSettings { it.copy(proxyTethering = enabled) }
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "Wi-Fi Hotspot proxy sharing turned ON"
            else "Wi-Fi Hotspot proxy sharing turned OFF"
        )
    }

    fun toggleDisableIpv6(enabled: Boolean = !settings.value.disableIpv6OnVpn) {
        val next = settingsRepository.updateSettings { it.copy(disableIpv6OnVpn = enabled) }
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "IPv6 Leak Protection turned ON"
            else "IPv6 Leak Protection turned OFF"
        )
    }

    fun toggleOnePlusA16Fix(enabled: Boolean = !settings.value.onePlusA16FixEnabled) {
        val next = settingsRepository.updateSettings { it.copy(onePlusA16FixEnabled = enabled) }
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "OnePlus / OxygenOS Firewall Fix turned ON"
            else "OnePlus / OxygenOS Firewall Fix turned OFF"
        )
    }

    suspend fun runOemFirewallFix(): String = withContext(Dispatchers.IO) {
        val output = XrayIptablesManager.runOemFirewallFix()
        settingsRepository.postStatusMessage("Cleaned up OEM firewall blocks")
        output
    }

    private fun resolveTargetInstanceUids(instances: List<InstalledAppInfo>): Set<Int> {
        if (instances.isEmpty()) return emptySet()
        val pm = app.packageManager
        val out = LinkedHashSet<Int>()
        for (inst in instances) {
            val baseUid = try {
                pm.getPackageUid(inst.packageName, 0)
            } catch (_: Exception) {
                try {
                    pm.getPackageInfo(
                        inst.packageName,
                        android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES
                    ).applicationInfo?.uid ?: 0
                } catch (_: Exception) {
                    0
                }
            }
            if (baseUid > 0) {
                val appId = baseUid % 100_000
                val instanceUid = inst.userId * 100_000 + appId
                if (instanceUid > 0) {
                    out.add(instanceUid)
                }
            }
        }
        return out
    }

    private fun reapplyRoutingIfActive(next: AppSettings) {
        if (next.vpnTunnelEnabled && HollowV2RayCore.isRunningFlow.value) {
            val srv = next.activeServer ?: return
            viewModelScope.launch(Dispatchers.IO) {
                val routedInstances = allInstalledApps.value.filter { it.vpnProxyEnabled }
                val routedPkgs = routedInstances.map { it.packageName }.toSet()
                val routedUids = resolveTargetInstanceUids(routedInstances)
                val pMode = when (next.proxyMode) {
                    "TPROXY" -> XrayIptablesManager.ProxyMode.TPROXY
                    "REDIRECT" -> XrayIptablesManager.ProxyMode.REDIRECT
                    else -> XrayIptablesManager.ProxyMode.AUTO
                }
                val afMode = when (next.appFilterMode) {
                    "WHITELIST" -> XrayIptablesManager.AppFilterMode.WHITELIST
                    else -> XrayIptablesManager.AppFilterMode.BLACKLIST
                }
                XrayIptablesManager.applyRoutingRules(
                    context = app,
                    serverHost = srv.host,
                    connectWholeDevice = next.connectWholeDevice,
                    targetPackageNames = routedPkgs,
                    enableKillSwitch = next.vpnKillSwitchEnabled,
                    dnsLeakProtection = next.rootDnsLeakProtection,
                    bypassLan = next.rootBypassLan,
                    enableTcpBbr = next.rootTcpBbr,
                    proxyMode = pMode,
                    appFilterMode = afMode,
                    blockQuic = next.blockQuic,
                    proxyTethering = next.proxyTethering,
                    disableIpv6 = next.disableIpv6OnVpn,
                    applyOemFix = next.onePlusA16FixEnabled,
                    targetInstanceUids = routedUids
                )
            }
        }
    }

    fun toggleAppVpnProxy(
        appInfo: InstalledAppInfo,
        enabled: Boolean,
        serverId: String = appInfo.proxyServerId.ifBlank { settings.value.activeProxyServerId },
        requireVpnForNetwork: Boolean = appInfo.requireVpnForNetwork,
        matchTimezoneWithIp: Boolean = appInfo.matchTimezoneWithIp,
        webViewProxyEnabled: Boolean = appInfo.webViewProxyEnabled,
        trustAllCerts: Boolean = appInfo.trustAllCerts
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = configRepository.getConfigForInstance(appInfo.packageName, appInfo.userId)
                ?: AppIsolationConfig(
                    instanceKey = appInfo.instanceKey,
                    packageName = appInfo.packageName,
                    userId = appInfo.userId,
                    appName = appInfo.appName
                )
            val updated = existing.copy(
                vpnProxyEnabled = enabled,
                proxyServerId = serverId,
                requireVpnForNetwork = requireVpnForNetwork,
                matchTimezoneWithIp = matchTimezoneWithIp,
                webViewProxyEnabled = webViewProxyEnabled,
                trustAllCerts = trustAllCerts,
                lastAccessedTimestamp = System.currentTimeMillis()
            )
            configRepository.insertOrUpdateConfig(updated)
            configRepository.syncStealthRulesToHooksNow()

            val srv = VpnProxyPresets.findById(serverId, settings.value.customProxyServers)
            val srvLabel = srv?.name ?: "Proxy"
            settingsRepository.postStatusMessage(
                if (enabled) "${appInfo.appName} added to $srvLabel"
                else "${appInfo.appName} removed from proxy"
            )
        }
    }

    fun setAllAppsVpnProxy(enabled: Boolean, userAppsOnly: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            val activeServerId = settings.value.activeProxyServerId
            val targets = allInstalledApps.value.filter { if (userAppsOnly) !it.isSystemApp else true }
            targets.forEach { appInfo ->
                val existing = configRepository.getConfigForInstance(appInfo.packageName, appInfo.userId)
                    ?: AppIsolationConfig(
                        instanceKey = appInfo.instanceKey,
                        packageName = appInfo.packageName,
                        userId = appInfo.userId,
                        appName = appInfo.appName
                    )
                configRepository.insertOrUpdateConfig(
                    existing.copy(
                        vpnProxyEnabled = enabled,
                        proxyServerId = existing.proxyServerId.ifBlank { activeServerId },
                        lastAccessedTimestamp = System.currentTimeMillis()
                    )
                )
            }
            configRepository.syncStealthRulesToHooksNow()
            settingsRepository.postStatusMessage(
                if (enabled) "Selected ${targets.size} apps for proxy"
                else "Cleared app selection"
            )
        }
    }
}
