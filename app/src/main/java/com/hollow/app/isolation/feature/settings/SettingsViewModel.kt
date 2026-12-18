package com.hollow.app.isolation.feature.settings

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hollow.app.isolation.data.entity.AppIsolationConfig
import com.hollow.app.isolation.data.repository.AuditRepository
import com.hollow.app.isolation.data.repository.IsolationConfigRepository
import com.hollow.app.isolation.data.repository.SettingsRepository
import com.hollow.app.isolation.model.AppSettings
import com.hollow.app.isolation.model.AuditAction
import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.HollowIconTheme
import com.hollow.app.isolation.model.LauncherVisibilityMode
import com.hollow.app.isolation.model.VpnProxyPresets
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.mount.MountEntry
import com.hollow.app.isolation.mount.MountManager
import com.hollow.app.isolation.pkg.InstalledAppInfo
import com.hollow.app.isolation.util.GithubReleaseInfo
import com.hollow.app.isolation.util.GithubReleaseUpdater
import com.hollow.app.isolation.util.PinSecurityHelper
import com.hollow.app.isolation.util.ReleaseUpdateState
import com.hollow.app.isolation.util.StealthBackupManager
import com.hollow.app.isolation.v2ray.BinaryDownloadState
import com.hollow.app.isolation.v2ray.GeoIpBatchEnricher
import com.hollow.app.isolation.v2ray.HollowV2RayCore
import com.hollow.app.isolation.v2ray.ProtocolRanker
import com.hollow.app.isolation.v2ray.PublicFetchState
import com.hollow.app.isolation.v2ray.PublicV2RayFetcher
import com.hollow.app.isolation.v2ray.XrayBinaryDownloader
import com.hollow.app.isolation.v2ray.XrayConfigGenerator
import com.hollow.app.isolation.v2ray.XrayEndToEndProber
import com.hollow.app.isolation.v2ray.XrayIptablesManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

sealed interface PinUnlockResult {
    data object Success : PinUnlockResult
    data object Invalid : PinUnlockResult
    data class LockedOut(val remainingSeconds: Int) : PinUnlockResult
}

class SettingsViewModel(
    private val app: Application,
    private val settingsRepository: SettingsRepository,
    private val configRepository: IsolationConfigRepository,
    private val auditRepository: AuditRepository
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings
    val isLsposedActive: StateFlow<Boolean> = settingsRepository.isLsposedActive
    val isRootActive: StateFlow<Boolean> = settingsRepository.isRootActive
    val rootStatus: StateFlow<String> = settingsRepository.rootStatus
    val terminalLogs: StateFlow<List<String>> = settingsRepository.terminalLogs
    val systemMounts: StateFlow<List<MountEntry>> = settingsRepository.systemMounts
    val selinuxStatus: StateFlow<String> = settingsRepository.selinuxStatus
    val statusMessage: StateFlow<String?> = settingsRepository.statusMessage
    val allInstalledApps: StateFlow<List<InstalledAppInfo>> = configRepository.allInstalledApps

    val liveLatencyMs: StateFlow<Int> = HollowV2RayCore.liveLatencyMs
    val uplinkBytes: StateFlow<Long> = HollowV2RayCore.uplinkBytesFlow
    val downlinkBytes: StateFlow<Long> = HollowV2RayCore.downlinkBytesFlow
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

    private val _pingingServerIds = MutableStateFlow<Set<String>>(emptySet())
    val pingingServerIds: StateFlow<Set<String>> = _pingingServerIds.asStateFlow()

    private val _isNetProxyModuleDetected = MutableStateFlow(false)
    val isNetProxyModuleDetectedFlow: StateFlow<Boolean> = _isNetProxyModuleDetected.asStateFlow()

    private val _isTproxySupported = MutableStateFlow(false)
    val isTproxySupportedFlow: StateFlow<Boolean> = _isTproxySupported.asStateFlow()

    private val _isSessionUnlocked = MutableStateFlow(false)
    val isSessionUnlocked: StateFlow<Boolean> = _isSessionUnlocked.asStateFlow()

    private val _releaseUpdateState = MutableStateFlow<ReleaseUpdateState>(ReleaseUpdateState.Idle)
    val releaseUpdateState: StateFlow<ReleaseUpdateState> = _releaseUpdateState.asStateFlow()

    private val _android14OverlayStatus = MutableStateFlow(MountManager.Android14OverlayStatus())
    val android14OverlayStatus: StateFlow<MountManager.Android14OverlayStatus> = _android14OverlayStatus.asStateFlow()

    private val _isBackupBusy = MutableStateFlow(false)
    val isBackupBusy: StateFlow<Boolean> = _isBackupBusy.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val backgroundPingDispatcher = Dispatchers.IO.limitedParallelism(10)
    private var activePingOrFetchJob: Job? = null
    private var selectServerJob: Job? = null

    private var failedPinAttempts = 0
    private var pinLockoutUntilMs = 0L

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
            _android14OverlayStatus.value = MountManager.getAndroid14OverlayStatus()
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
        onFirstBatch: () -> Unit = {},
        onFinished: (Int) -> Unit = {}
    ) {
        activePingOrFetchJob?.cancel()
        activePingOrFetchJob = viewModelScope.launch(backgroundPingDispatcher) {
            var notifiedFirstBatch = false
            val streamedByKey = LinkedHashMap<String, VpnProxyServer>()
            val existingUserCustom = settings.value.customProxyServers.filter { it.isCustom }

            val fetched = PublicV2RayFetcher.fetchAndPingServers(
                sourceUrl = url,
                context = app,
                onBatchVerified = { enrichedBatch ->
                    enrichedBatch.forEach { srv ->
                        streamedByKey[ProtocolRanker.dedupKey(srv)] = srv
                    }
                    val streamedList = streamedByKey.values.toList()
                    val keptCustom = existingUserCustom.filterNot {
                        ProtocolRanker.dedupKey(it) in streamedByKey
                    }
                    val mergedLive = (keptCustom + streamedList).sortedWith(
                        compareBy<VpnProxyServer> { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }
                            .thenBy { ProtocolRanker.protocolTier(it) }
                    )
                    val curActiveId = settings.value.activeProxyServerId
                    val curActiveValid = mergedLive.any { it.id == curActiveId && it.latencyMs > 0 }
                    val nextActiveId = if (curActiveValid) {
                        curActiveId
                    } else {
                        mergedLive.firstOrNull { it.latencyMs > 0 }?.id
                            ?: mergedLive.firstOrNull()?.id
                            ?: curActiveId
                    }
                    settingsRepository.updateSettings(persist = false) {
                        it.copy(
                            customProxyServers = mergedLive,
                            activeProxyServerId = nextActiveId
                        )
                    }
                    if (!notifiedFirstBatch && enrichedBatch.isNotEmpty()) {
                        notifiedFirstBatch = true
                        withContext(Dispatchers.Main) {
                            onFirstBatch()
                        }
                    }
                }
            )
            if (fetched.isNotEmpty()) {
                val userCustom = settings.value.customProxyServers.filter { it.isCustom }
                val fetchedKeys = fetched.map { ProtocolRanker.dedupKey(it) }.toSet()
                val keptCustom = userCustom.filterNot {
                    ProtocolRanker.dedupKey(it) in fetchedKeys
                }
                val merged = (keptCustom + fetched).sortedWith(
                    compareBy<VpnProxyServer> { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }
                        .thenBy { ProtocolRanker.protocolTier(it) }
                )

                val fastestId = merged.firstOrNull { it.latencyMs > 0 }?.id
                    ?: merged.firstOrNull()?.id
                    ?: settings.value.activeProxyServerId
                settingsRepository.updateSettings(persist = true) {
                    it.copy(
                        customProxyServers = merged,
                        activeProxyServerId = fastestId
                    )
                }
                configRepository.syncStealthRulesToHooks()
                val best = merged.firstOrNull { it.latencyMs > 0 }
                val pingLabel = if (best != null) " (Fastest: ${best.countryName} ${best.latencyMs} ms)" else ""
                settingsRepository.postStatusMessage("Verified ${fetched.size} working servers$pingLabel")
                withContext(Dispatchers.Main) {
                    onFinished(fetched.size)
                }
            } else {
                withContext(Dispatchers.Main) {
                    onFinished(0)
                }
            }
        }
    }

    fun retestAllServerPings() {
        val currentServers = settings.value.customProxyServers
        if (currentServers.isEmpty() || _isPingingServers.value) return
        activePingOrFetchJob?.cancel()
        activePingOrFetchJob = viewModelScope.launch(backgroundPingDispatcher) {
            _isPingingServers.value = true
            val totalCount = currentServers.size
            val testedCounter = AtomicInteger(0)
            val workingCounter = AtomicInteger(0)
            val bestPingAtomic = AtomicInteger(Int.MAX_VALUE)
            val pendingLatencyUpdates = ConcurrentHashMap<String, Int>()
            val pendingEnrichedNodes = ConcurrentHashMap<String, VpnProxyServer>()
            var lastUiFlushMs = 0L

            fun flushPingUpdates(force: Boolean = false) {
                val now = System.currentTimeMillis()
                if (!force && (now - lastUiFlushMs) < 300L) return
                if (pendingLatencyUpdates.isEmpty() && pendingEnrichedNodes.isEmpty()) return
                lastUiFlushMs = now
                val latSnapshot = HashMap(pendingLatencyUpdates)
                val enrichedSnapshot = HashMap(pendingEnrichedNodes)
                pendingLatencyUpdates.keys.removeAll(latSnapshot.keys)
                pendingEnrichedNodes.keys.removeAll(enrichedSnapshot.keys)
                settingsRepository.updateSettings(persist = false) { cur ->
                    cur.copy(
                        customProxyServers = cur.customProxyServers.map { existing ->
                            enrichedSnapshot[existing.id]
                                ?: latSnapshot[existing.id]?.let { existing.copy(latencyMs = it) }
                                ?: existing
                        }
                    )
                }
            }

            PublicV2RayFetcher.updateTestingProgress(
                tested = 0,
                total = totalCount,
                workingFound = 0,
                bestPingMs = 0
            )

            try {
                // Stage 1: Bounded TCP reachability check
                val tcpSem = Semaphore(10)
                val tcpAliveServers = mutableListOf<VpnProxyServer>()

                currentServers.chunked(12).forEach { tcpChunk ->
                    _pingingServerIds.value = tcpChunk.map { it.id }.toSet()
                    val chunkResults = coroutineScope {
                        tcpChunk.map { srv ->
                            async(backgroundPingDispatcher) {
                                tcpSem.withPermit {
                                    val rtt = PublicV2RayFetcher.measureTcpPing(srv.host, srv.port, 1200)
                                    srv to rtt
                                }
                            }
                        }.awaitAll()
                    }

                    chunkResults.forEach { (srv, tcpRtt) ->
                        if (tcpRtt > 0) {
                            tcpAliveServers.add(srv)
                        } else {
                            pendingLatencyUpdates[srv.id] = -1
                            testedCounter.incrementAndGet()
                        }
                    }

                    flushPingUpdates(force = false)

                    val curBest = bestPingAtomic.get()
                    PublicV2RayFetcher.updateTestingProgress(
                        tested = testedCounter.get(),
                        total = totalCount,
                        workingFound = workingCounter.get(),
                        bestPingMs = if (curBest == Int.MAX_VALUE) 0 else curBest
                    )
                    delay(12)
                }

                // Stage 2: Streaming Xray end-to-end verification + GeoIP resolution
                if (tcpAliveServers.isNotEmpty()) {
                    val hasXrayBinary = !XrayConfigGenerator.resolveXrayBinaryPath(app).isNullOrBlank()
                    if (hasXrayBinary) {
                        tcpAliveServers.chunked(8).forEach { chunk ->
                            _pingingServerIds.value = chunk.map { it.id }.toSet()
                            val chunkMap = XrayEndToEndProber.probeServersBatchViaXray(
                                context = app,
                                servers = chunk,
                                batchSize = 8,
                                timeoutMs = 2600
                            )
                            val workingInChunk = chunk.mapNotNull { srv ->
                                val rtt = chunkMap[srv.id] ?: -1
                                if (rtt > 0) {
                                    workingCounter.incrementAndGet()
                                    bestPingAtomic.updateAndGet { cur -> minOf(cur, rtt) }
                                    srv.copy(latencyMs = rtt)
                                } else {
                                    pendingLatencyUpdates[srv.id] = -1
                                    null
                                }
                            }
                            if (workingInChunk.isNotEmpty()) {
                                val enrichedWorking = GeoIpBatchEnricher.enrichCountries(workingInChunk)
                                enrichedWorking.forEach { enriched ->
                                    pendingEnrichedNodes[enriched.id] = enriched
                                }
                            }

                            flushPingUpdates(force = false)

                            val doneNow = testedCounter.addAndGet(chunk.size).coerceAtMost(totalCount)
                            val curBest = bestPingAtomic.get()
                            PublicV2RayFetcher.updateTestingProgress(
                                tested = doneNow,
                                total = totalCount,
                                workingFound = workingCounter.get(),
                                bestPingMs = if (curBest == Int.MAX_VALUE) 0 else curBest
                            )
                            delay(20)
                        }
                    } else {
                        tcpAliveServers.chunked(10).forEach { chunk ->
                            _pingingServerIds.value = chunk.map { it.id }.toSet()
                            val withTcpPing = chunk.map { srv ->
                                val tcpRtt = PublicV2RayFetcher.measureTcpPing(srv.host, srv.port, 1200)
                                if (tcpRtt > 0) {
                                    workingCounter.incrementAndGet()
                                    bestPingAtomic.updateAndGet { cur -> minOf(cur, tcpRtt) }
                                    srv.copy(latencyMs = tcpRtt)
                                } else {
                                    pendingLatencyUpdates[srv.id] = -1
                                    srv.copy(latencyMs = -1)
                                }
                            }
                            val workingTcp = withTcpPing.filter { it.latencyMs > 0 }
                            if (workingTcp.isNotEmpty()) {
                                GeoIpBatchEnricher.enrichCountries(workingTcp).forEach { enriched ->
                                    pendingEnrichedNodes[enriched.id] = enriched
                                }
                            }

                            flushPingUpdates(force = false)

                            val doneNow = testedCounter.addAndGet(chunk.size).coerceAtMost(totalCount)
                            val curBest = bestPingAtomic.get()
                            PublicV2RayFetcher.updateTestingProgress(
                                tested = doneNow,
                                total = totalCount,
                                workingFound = workingCounter.get(),
                                bestPingMs = if (curBest == Int.MAX_VALUE) 0 else curBest
                            )
                            delay(15)
                        }
                    }
                }

                flushPingUpdates(force = true)

                // Finalize order & persist once cleanly
                val finalState = settingsRepository.updateSettings(persist = true) { cur ->
                    val sorted = cur.customProxyServers.sortedWith(
                        compareBy<VpnProxyServer> { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }
                            .thenBy { ProtocolRanker.protocolTier(it) }
                    )
                    val fastest = sorted.firstOrNull { it.latencyMs > 0 }
                    val curActive = sorted.firstOrNull { it.id == cur.activeProxyServerId }
                    val nextActiveId = when {
                        curActive != null && curActive.latencyMs > 0 -> curActive.id
                        fastest != null -> fastest.id
                        else -> cur.activeProxyServerId
                    }
                    cur.copy(
                        customProxyServers = sorted,
                        activeProxyServerId = nextActiveId
                    )
                }

                val updated = finalState.customProxyServers
                val fastest = updated.firstOrNull { it.latencyMs > 0 }
                val workingCount = updated.count { it.latencyMs > 0 }
                settingsRepository.postStatusMessage(
                    if (workingCount > 0 && fastest != null) {
                        "Verified $workingCount/${updated.size} servers · Fastest: ${fastest.countryName} (${fastest.latencyMs} ms)"
                    } else {
                        "Tested ${updated.size} servers, none passed proxy check"
                    }
                )
            } catch (c: CancellationException) {
                throw c
            } finally {
                _pingingServerIds.value = emptySet()
                _isPingingServers.value = false
                PublicV2RayFetcher.resetState()
            }
        }
    }

    fun pingSingleServer(proxyId: String) {
        val srv = settings.value.customProxyServers.firstOrNull { it.id == proxyId } ?: return
        if (proxyId in _pingingServerIds.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _pingingServerIds.value = _pingingServerIds.value + proxyId
            try {
                val rtt = XrayEndToEndProber.probeSingleServerRealDelay(app, srv, timeoutMs = 3200)
                val newLatency = if (rtt > 0) rtt else -1
                settingsRepository.updateSettings { cur ->
                    cur.copy(
                        customProxyServers = cur.customProxyServers.map {
                            if (it.id == proxyId) it.copy(latencyMs = newLatency) else it
                        }
                    )
                }
                settingsRepository.postStatusMessage(
                    if (newLatency > 0) "${srv.name} verified: $newLatency ms"
                    else "${srv.name} (${srv.host}:${srv.port}) timed out"
                )
            } finally {
                _pingingServerIds.value = _pingingServerIds.value - proxyId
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
            settingsRepository.postStatusMessage("HollowX icon updated to ${theme.label}")
        }
    }

    fun checkGithubAppUpdate() {
        if (_releaseUpdateState.value is ReleaseUpdateState.Checking ||
            _releaseUpdateState.value is ReleaseUpdateState.Downloading
        ) return
        viewModelScope.launch {
            _releaseUpdateState.value = ReleaseUpdateState.Checking
            GithubReleaseUpdater.checkLatestRelease().fold(
                onSuccess = { info ->
                    _releaseUpdateState.value = ReleaseUpdateState.Checked(info)
                },
                onFailure = { err ->
                    _releaseUpdateState.value = ReleaseUpdateState.Error(
                        err.message ?: "Could not check for updates. Check your network connection."
                    )
                }
            )
        }
    }

    fun downloadAndInstallGithubUpdate(info: GithubReleaseInfo) {
        if (_releaseUpdateState.value is ReleaseUpdateState.Downloading) return
        viewModelScope.launch {
            _releaseUpdateState.value = ReleaseUpdateState.Downloading(info, 0)
            val res = GithubReleaseUpdater.downloadAndInstallApk(app, info) { pct ->
                _releaseUpdateState.value = ReleaseUpdateState.Downloading(info, pct)
            }
            res.fold(
                onSuccess = { msg ->
                    _releaseUpdateState.value = ReleaseUpdateState.Checked(info)
                    settingsRepository.postStatusMessage(msg)
                },
                onFailure = { err ->
                    val msg = err.message ?: "Could not download update right now"
                    _releaseUpdateState.value = ReleaseUpdateState.Error(msg)
                    settingsRepository.postStatusMessage(msg)
                }
            )
        }
    }

    fun checkRoot() {
        viewModelScope.launch {
            settingsRepository.checkRoot()
        }
    }

    fun refreshDiagnostics() {
        viewModelScope.launch {
            settingsRepository.refreshDiagnostics(forceRefresh = true)
        }
    }

    fun completeOnboarding() {
        settingsRepository.completeOnboarding()
    }

    fun postNotice(message: String) {
        settingsRepository.postStatusMessage(message)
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
        spoofInSettings: Boolean = true,
        customDialerCode: String = settings.value.customDialerCode
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val cleanDialer = customDialerCode.filter { it.isDigit() }
            val next = settingsRepository.updateSettings {
                it.copy(
                    hollowVisibilityMode = visibilityMode,
                    hollowCustomName = customName.trim().ifBlank { "Calculator" },
                    hollowIconPreset = iconPreset,
                    systemUiTriggerEnabled = systemUiTriggerEnabled,
                    hollowCustomIconBase64 = customIconBase64,
                    hollowCustomIconDonorPkg = customIconDonorPkg,
                    hollowSpoofInSettings = spoofInSettings,
                    customDialerCode = cleanDialer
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

            val dialerHint = if (next.customDialerCode.isNotBlank()) {
                " or *#*#${next.customDialerCode}#*#*"
            } else {
                ""
            }
            val msg = when (visibilityMode) {
                LauncherVisibilityMode.HIDDEN -> "HollowX hidden completely • Access via LSPosed$dialerHint"
                LauncherVisibilityMode.DISGUISED -> "HollowX disguised as ${next.hollowCustomName}"
                LauncherVisibilityMode.VISIBLE -> "HollowX launcher visibility restored"
            }
            val auditAction = when (visibilityMode) {
                LauncherVisibilityMode.HIDDEN -> AuditAction.SPOOFED_EMPTY
                LauncherVisibilityMode.DISGUISED -> AuditAction.ENCRYPTED
                LauncherVisibilityMode.VISIBLE -> AuditAction.PERMITTED
            }
            auditRepository.recordEvent(
                scope = viewModelScope,
                packageName = app.packageName,
                appName = "HollowX Stealth",
                requestedPath = msg,
                action = auditAction,
                operation = "SELF_STEALTH"
            )
            settingsRepository.postStatusMessage(msg)
        }
    }

    fun setCustomDialerCode(code: String) {
        val clean = code.filter { it.isDigit() }
        if (clean.length < 3) {
            settingsRepository.postStatusMessage("Dialer code must be at least 3 digits")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.updateSettings {
                it.copy(customDialerCode = clean)
            }
            configRepository.syncStealthRulesToHooksNow()
            settingsRepository.postStatusMessage("Dialer code set to *#*#$clean#*#*")
        }
    }

    fun clearCustomDialerCode() {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.updateSettings {
                it.copy(customDialerCode = "")
            }
            configRepository.syncStealthRulesToHooksNow()
            settingsRepository.postStatusMessage("Custom dialer code removed")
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
            spoofInSettings = current.hollowSpoofInSettings,
            customDialerCode = current.customDialerCode
        )
    }

    fun refreshOverlayStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            _android14OverlayStatus.value = MountManager.getAndroid14OverlayStatus()
        }
    }

    fun setAndroid14IconOverlaysEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.updateSettings { it.copy(android14IconOverlaysEnabled = enabled) }
            configRepository.syncStealthRulesToHooksNow()
            MountManager.refreshLaunchersAndStealthCaches(
                context = app,
                refreshPlayStore = false,
                refreshSettings = true
            )
            _android14OverlayStatus.value = MountManager.getAndroid14OverlayStatus()
            settingsRepository.postStatusMessage(
                if (enabled) "Android 14+ system-wide icon overlays enabled"
                else "Android 14+ icon overlays disabled (removing overlays)"
            )
        }
    }

    fun exportSepolicyModuleZip(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                app.assets.open("hollow_sepolicy.zip").use { input ->
                    val out = app.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("Unable to open destination file")
                    out.use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }
                settingsRepository.postStatusMessage("Exported hollow_sepolicy.zip • Flash in Magisk / KernelSU & reboot")
            } catch (t: Throwable) {
                settingsRepository.postStatusMessage("Export failed: ${t.message ?: "Unable to write zip"}")
            }
        }
    }

    fun clearAllSystemIconOverlays() {
        viewModelScope.launch(Dispatchers.IO) {
            val (ok, count) = MountManager.clearAllSystemIconOverlays()
            _android14OverlayStatus.value = MountManager.getAndroid14OverlayStatus()
            if (ok) {
                MountManager.refreshLaunchersAndStealthCaches(app, refreshSettings = true)
                settingsRepository.postStatusMessage(
                    if (count > 0) "Cleared $count system icon overlay(s)"
                    else "Cleaned overlay icon directory (no active overlays)"
                )
            } else {
                settingsRepository.postStatusMessage("Root access required to clear system overlays")
            }
        }
    }

    fun exportStealthBackup(uri: Uri) {
        if (_isBackupBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isBackupBusy.value = true
            try {
                val allConfigs = configRepository.getAllConfigsSync()
                val curSettings = settings.value
                val summary = app.contentResolver.openOutputStream(uri)?.use { out ->
                    StealthBackupManager.exportToZip(out, allConfigs, curSettings)
                } ?: throw IllegalStateException("Unable to open backup destination")
                auditRepository.recordEvent(
                    scope = viewModelScope,
                    packageName = app.packageName,
                    appName = "HollowX Backup",
                    requestedPath = "Exported ${summary.exportedRuleCount} stealth rule(s), ${summary.exportedIconCount} icon(s)",
                    action = AuditAction.PERMITTED,
                    operation = "BACKUP_EXPORT"
                )
                settingsRepository.postStatusMessage(
                    "Exported ${summary.exportedRuleCount} stealth rule(s) & ${summary.exportedIconCount} icon(s)"
                )
            } catch (t: Throwable) {
                settingsRepository.postStatusMessage("Backup export failed: ${t.message ?: "Unknown error"}")
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun importStealthBackup(uri: Uri) {
        if (_isBackupBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isBackupBusy.value = true
            try {
                val payload = app.contentResolver.openInputStream(uri)?.use { input ->
                    StealthBackupManager.importFromZip(input)
                } ?: throw IllegalStateException("Unable to open backup file")

                var restoredCount = 0
                for (importedCfg in payload.appConfigs) {
                    val existing = configRepository.getConfigForInstance(importedCfg.packageName, importedCfg.userId)
                    val merged = if (existing != null) {
                        existing.copy(
                            appName = importedCfg.appName.ifBlank { existing.appName },
                            lastAccessedTimestamp = System.currentTimeMillis(),
                            isHiddenOrDisguised = importedCfg.isHiddenOrDisguised,
                            launcherVisibilityMode = importedCfg.launcherVisibilityMode,
                            customLauncherLabel = importedCfg.customLauncherLabel,
                            disguiseIconPreset = importedCfg.disguiseIconPreset,
                            hideInSystemUiRecents = importedCfg.hideInSystemUiRecents,
                            hideFromPlayStore = importedCfg.hideFromPlayStore,
                            spoofInSettings = importedCfg.spoofInSettings,
                            customIconBase64 = importedCfg.customIconBase64,
                            customIconDonorPkg = importedCfg.customIconDonorPkg,
                            hideScopesMask = importedCfg.hideScopesMask,
                            hideScopeCustomized = importedCfg.hideScopeCustomized,
                            hideCloneEnvironment = importedCfg.hideCloneEnvironment
                        )
                    } else {
                        importedCfg
                    }
                    configRepository.insertOrUpdateConfig(merged)
                    restoredCount++
                }

                val self = payload.selfStealth
                val next = settingsRepository.updateSettings { cur ->
                    cur.copy(
                        hollowVisibilityMode = self.hollowVisibilityMode,
                        hollowCustomName = self.hollowCustomName,
                        hollowIconPreset = self.hollowIconPreset,
                        systemUiTriggerEnabled = self.systemUiTriggerEnabled,
                        hollowSpoofInSettings = self.hollowSpoofInSettings,
                        customDialerCode = self.customDialerCode,
                        hideWorkProfileInLauncher = self.hideWorkProfileInLauncher,
                        removeWorkProfileBadge = self.removeWorkProfileBadge,
                        removeClonedProfileBadge = self.removeClonedProfileBadge,
                        android14IconOverlaysEnabled = self.android14IconOverlaysEnabled,
                        defaultHideScopesMask = self.defaultHideScopesMask,
                        hollowCustomIconBase64 = self.hollowCustomIconBase64,
                        hollowCustomIconDonorPkg = self.hollowCustomIconDonorPkg
                    )
                }

                settingsRepository.applyNativeHollowAlias(
                    visibilityMode = next.hollowVisibilityMode,
                    iconPreset = next.hollowIconPreset,
                    iconTheme = next.hollowIconTheme
                )
                configRepository.syncStealthRulesToHooksNow()
                MountManager.refreshLaunchersAndStealthCaches(
                    context = app,
                    refreshPlayStore = true,
                    refreshSettings = true
                )
                _android14OverlayStatus.value = MountManager.getAndroid14OverlayStatus()

                auditRepository.recordEvent(
                    scope = viewModelScope,
                    packageName = app.packageName,
                    appName = "HollowX Backup",
                    requestedPath = "Restored $restoredCount stealth rule(s) from zip backup",
                    action = AuditAction.ENCRYPTED,
                    operation = "BACKUP_IMPORT"
                )
                settingsRepository.postStatusMessage(
                    "Restored $restoredCount stealth rule(s) & preferences (PIN unchanged)"
                )
            } catch (t: Throwable) {
                settingsRepository.postStatusMessage("Restore failed: ${t.message ?: "Invalid backup"}")
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun setPinLock(pin: String) {
        val clean = pin.trim()
        if (clean.length < 4) {
            settingsRepository.postStatusMessage("PIN or password must be at least 4 characters")
            return
        }
        val isNumeric = clean.all { it.isDigit() }
        val hashed = PinSecurityHelper.hashPin(clean)
        settingsRepository.updateSettings {
            it.copy(
                pinLockEnabled = true,
                appPinCode = hashed,
                pinIsNumeric = isNumeric
            )
        }
        failedPinAttempts = 0
        pinLockoutUntilMs = 0L
        _isSessionUnlocked.value = true
        settingsRepository.postStatusMessage("PIN / password lock enabled")
    }

    fun disablePinLock() {
        settingsRepository.updateSettings {
            it.copy(
                pinLockEnabled = false,
                appPinCode = "",
                pinIsNumeric = true
            )
        }
        failedPinAttempts = 0
        pinLockoutUntilMs = 0L
        _isSessionUnlocked.value = true
        settingsRepository.postStatusMessage("PIN / password lock removed")
    }

    fun lockSession() {
        if (settings.value.pinLockEnabled) {
            _isSessionUnlocked.value = false
        }
    }

    fun verifyCurrentPin(candidate: String): Boolean {
        val stored = settings.value.appPinCode
        if (stored.isBlank()) return true
        return PinSecurityHelper.verifyPin(candidate, stored)
    }

    fun verifyPinForUnlock(enteredPin: String): PinUnlockResult {
        val now = System.currentTimeMillis()
        if (now < pinLockoutUntilMs) {
            val secs = ((pinLockoutUntilMs - now + 999L) / 1000L).toInt().coerceAtLeast(1)
            return PinUnlockResult.LockedOut(secs)
        }
        val expected = settings.value.appPinCode
        if (!settings.value.pinLockEnabled || expected.isBlank()) {
            failedPinAttempts = 0
            pinLockoutUntilMs = 0L
            _isSessionUnlocked.value = true
            return PinUnlockResult.Success
        }
        return if (PinSecurityHelper.verifyPin(enteredPin, expected)) {
            failedPinAttempts = 0
            pinLockoutUntilMs = 0L
            _isSessionUnlocked.value = true
            PinUnlockResult.Success
        } else {
            failedPinAttempts++
            if (failedPinAttempts >= 5) {
                val backoffSec = minOf(300L, 15L * (1L shl (failedPinAttempts - 5).coerceAtMost(4)))
                pinLockoutUntilMs = now + backoffSec * 1000L
                PinUnlockResult.LockedOut(backoffSec.toInt())
            } else {
                PinUnlockResult.Invalid
            }
        }
    }

    fun verifyAndUnlockPin(enteredPin: String): Boolean {
        return verifyPinForUnlock(enteredPin) == PinUnlockResult.Success
    }

    fun setVpnTunnelEnabled(enabled: Boolean = !settings.value.vpnTunnelEnabled) {
        if (!enabled) {
            _isConnectingVpn.value = false
            settingsRepository.updateSettings { it.copy(vpnTunnelEnabled = false) }
            configRepository.syncStealthRulesToHooks()
            viewModelScope.launch(Dispatchers.IO) {
                HollowV2RayCore.stop()
                XrayIptablesManager.flushRules()
                auditRepository.recordEvent(
                    scope = viewModelScope,
                    packageName = app.packageName,
                    appName = "HollowX VPN",
                    requestedPath = "VPN Disconnected • Direct routing restored",
                    action = AuditAction.PERMITTED,
                    operation = "DISCONNECT"
                )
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
                val useTproxy = XrayIptablesManager.resolveUseTproxy(pMode)
                _isTproxySupported.value = XrayIptablesManager.isTproxySupportedByKernel()

                // Flush any leftover iptables rules BEFORE starting & verifying Xray tunnel
                if (rootOk) {
                    XrayIptablesManager.flushRules()
                }

                // Step 3: Start Xray daemon and verify end-to-end internet connectivity through the tunnel.
                // If the primary selected server is dead (common with free public lists), automatically try up to 7
                // backup low-ping servers from the user's list and prune dead ones!
                val candidates = buildList {
                    add(srv)
                    currentSettings.customProxyServers
                        .filter { it.id != srv.id }
                        .sortedBy { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }
                        .take(7)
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
                        disableIpv6 = currentSettings.disableIpv6OnVpn,
                        verifyEndToEndTunnel = true,
                        onTunnelStalled = {
                            triggerSmartFailover(candidate.id)
                        }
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
                        auditRepository.recordEvent(
                            scope = viewModelScope,
                            packageName = app.packageName,
                            appName = "HollowX VPN",
                            requestedPath = "VPN Connection Failed • ${srv.host}:${srv.port}",
                            action = AuditAction.BLOCKED,
                            operation = "CONNECT_ERR",
                            details = _vpnConnectionError.value.orEmpty()
                        )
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
                auditRepository.recordEvent(
                    scope = viewModelScope,
                    packageName = app.packageName,
                    appName = "HollowX VPN",
                    requestedPath = "VPN Connected • ${finalServer.countryName} (${finalServer.protocol.badge}) • ${finalServer.host}:${finalServer.port}",
                    action = AuditAction.REDIRECTED,
                    operation = "CONNECT",
                    targetResolvedPath = "127.0.0.1:10808",
                    details = "${finalServer.name}$modeNote$failoverNote"
                )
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
        selectServerJob?.cancel()
        selectServerJob = viewModelScope.launch(Dispatchers.IO) {
            val rtt = XrayEndToEndProber.probeSingleServerRealDelay(app, srv, timeoutMs = 3000)
            val updatedLatency = if (rtt > 0) rtt else -1
            settingsRepository.updateSettings { cur ->
                cur.copy(
                    customProxyServers = cur.customProxyServers.map {
                        if (it.id == srv.id) it.copy(latencyMs = updatedLatency) else it
                    }
                )
            }
            if (next.vpnTunnelEnabled) {
                setVpnTunnelEnabled(true)
            }
        }
        settingsRepository.postStatusMessage("Selected server: ${srv.name}")
    }

    private fun triggerSmartFailover(stalledServerId: String) {
        if (_isConnectingVpn.value || !settings.value.vpnTunnelEnabled) return
        val nextCandidate = settings.value.customProxyServers
            .filter { it.id != stalledServerId }
            .sortedWith(
                compareBy<VpnProxyServer> { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }
                    .thenBy { ProtocolRanker.protocolTier(it) }
            )
            .firstOrNull() ?: return
        settingsRepository.updateSettings { cur ->
            cur.copy(
                activeProxyServerId = nextCandidate.id,
                customProxyServers = cur.customProxyServers.map {
                    if (it.id == stalledServerId) it.copy(latencyMs = -1) else it
                }
            )
        }
        auditRepository.recordEvent(
            scope = viewModelScope,
            packageName = app.packageName,
            appName = "HollowX VPN",
            requestedPath = "VPN Failover • Switched to ${nextCandidate.name}",
            action = AuditAction.REDIRECTED,
            operation = "FAILOVER"
        )
        settingsRepository.postStatusMessage("Connection stalled — switching to ${nextCandidate.name}")
        setVpnTunnelEnabled(true)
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
            val first = toAdd.first()
            val rtt = XrayEndToEndProber.probeSingleServerRealDelay(app, first, timeoutMs = 3000)
            if (rtt > 0) {
                settingsRepository.updateSettings { cur ->
                    cur.copy(
                        customProxyServers = cur.customProxyServers.map {
                            if (it.id == first.id) it.copy(latencyMs = rtt) else it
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
        deleteProxyServersByIds(setOf(proxyId))
    }

    fun deleteProxyServersByIds(proxyIds: Set<String>) {
        if (proxyIds.isEmpty()) return
        val current = settings.value
        val remainingCustom = current.customProxyServers.filterNot { it.id in proxyIds }
        val allRemaining = remainingCustom + VpnProxyPresets.defaultServers
        val nextActive = if (current.activeProxyServerId in proxyIds) {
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
        val removedCount = current.customProxyServers.size - remainingCustom.size
        settingsRepository.postStatusMessage(
            if (removedCount == 1) "Removed server" else "Removed $removedCount servers"
        )
    }

    fun deleteDuplicateProxyServers() {
        val current = settings.value.customProxyServers
        if (current.isEmpty()) return
        val seen = HashSet<String>()
        val duplicateIds = LinkedHashSet<String>()
        val prioritized = current.sortedWith(
            compareByDescending<VpnProxyServer> { it.id == settings.value.activeProxyServerId }
                .thenBy { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }
        )
        prioritized.forEach { srv ->
            if (!seen.add(ProtocolRanker.dedupKey(srv))) {
                duplicateIds.add(srv.id)
            }
        }
        if (duplicateIds.isEmpty()) {
            settingsRepository.postStatusMessage("No duplicate servers found")
        } else {
            deleteProxyServersByIds(duplicateIds)
        }
    }

    fun deleteInvalidProxyServers() {
        val current = settings.value.customProxyServers
        val invalidIds = current
            .filter { !PublicV2RayFetcher.isServerConfigValid(it) }
            .map { it.id }
            .toSet()
        if (invalidIds.isEmpty()) {
            settingsRepository.postStatusMessage("No invalid servers found")
        } else {
            deleteProxyServersByIds(invalidIds)
        }
    }

    fun updateCustomProxyServerJson(proxyId: String, updatedJson: String): Boolean {
        val trimmed = updatedJson.trim()
        return try {
            val obj = org.json.JSONObject(trimmed)
            val outboundObj = if (obj.has("outbounds")) {
                val arr = obj.optJSONArray("outbounds")
                var found: org.json.JSONObject? = null
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val p = item.optString("protocol", "").lowercase()
                        if (p !in setOf("freedom", "blackhole", "dns")) {
                            found = item
                            break
                        }
                    }
                }
                found ?: return false
            } else {
                if (!obj.has("protocol") || !obj.has("settings")) return false
                obj
            }
            val parsedUpdated = PublicV2RayFetcher.parseAnyFormat(outboundObj.toString()).firstOrNull()
            settingsRepository.updateSettings { cur ->
                cur.copy(
                    customProxyServers = cur.customProxyServers.map { existing ->
                        if (existing.id != proxyId) existing
                        else if (parsedUpdated != null) {
                            parsedUpdated.copy(
                                id = existing.id,
                                name = existing.name,
                                latencyMs = existing.latencyMs,
                                isCustom = existing.isCustom,
                                rawOutboundJson = outboundObj.toString()
                            )
                        } else {
                            existing.copy(rawOutboundJson = outboundObj.toString())
                        }
                    }
                )
            }
            configRepository.syncStealthRulesToHooks()
            settingsRepository.postStatusMessage("Updated server configuration")
            true
        } catch (_: Throwable) {
            false
        }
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
        auditRepository.recordEvent(
            scope = viewModelScope,
            packageName = app.packageName,
            appName = "HollowX VPN",
            requestedPath = if (enabled) "VPN Internet Kill-Switch Enabled" else "VPN Internet Kill-Switch Disabled",
            action = if (enabled) AuditAction.BLOCKED else AuditAction.PERMITTED,
            operation = "KILLSWITCH"
        )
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
            auditRepository.recordEvent(
                scope = viewModelScope,
                packageName = appInfo.packageName,
                appName = appInfo.appName,
                requestedPath = if (enabled) "Proxy Routing Enabled • $srvLabel" else "Proxy Routing Disabled",
                action = if (enabled) AuditAction.REDIRECTED else AuditAction.PERMITTED,
                operation = "APP_PROXY"
            )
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
            auditRepository.recordEvent(
                scope = viewModelScope,
                packageName = app.packageName,
                appName = "HollowX VPN",
                requestedPath = if (enabled) "Proxy Routing Enabled (${targets.size} apps)" else "Proxy Routing Cleared (${targets.size} apps)",
                action = if (enabled) AuditAction.REDIRECTED else AuditAction.PERMITTED,
                operation = "APP_PROXY_BATCH"
            )
            settingsRepository.postStatusMessage(
                if (enabled) "Selected ${targets.size} apps for proxy"
                else "Cleared app selection"
            )
        }
    }
}
