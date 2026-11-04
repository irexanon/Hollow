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
import com.hollow.app.isolation.v2ray.HollowV2RayCore
import com.hollow.app.isolation.v2ray.XrayIptablesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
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

    fun clearStatusMessage() {
        settingsRepository.clearStatusMessage()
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
                LauncherVisibilityMode.HIDDEN -> "Hollow hidden from launcher"
                LauncherVisibilityMode.DISGUISED -> "Hollow disguised as ${next.hollowCustomName}"
                LauncherVisibilityMode.VISIBLE -> "Hollow launcher visibility restored"
            }
            settingsRepository.postStatusMessage(msg)
        }
    }

    val liveLatencyMs: StateFlow<Int> = HollowV2RayCore.liveLatencyMs
    val isV2RayRunning: StateFlow<Boolean> = HollowV2RayCore.isRunningFlow
    val xrayVersion: StateFlow<String> = HollowV2RayCore.xrayVersionFlow

    private val _isNetProxyModuleDetected = kotlinx.coroutines.flow.MutableStateFlow(false)
    val isNetProxyModuleDetectedFlow: StateFlow<Boolean> = _isNetProxyModuleDetected

    private val _isTproxySupported = kotlinx.coroutines.flow.MutableStateFlow(false)
    val isTproxySupportedFlow: StateFlow<Boolean> = _isTproxySupported

    init {
        viewModelScope.launch(Dispatchers.IO) {
            HollowV2RayCore.checkBundledBinary(app)
            _isNetProxyModuleDetected.value = XrayIptablesManager.isNetProxyModuleDetected()
            _isTproxySupported.value = XrayIptablesManager.isTproxySupportedByKernel()
        }
    }

    fun setVpnTunnelEnabled(enabled: Boolean = !settings.value.vpnTunnelEnabled) {
        val next = settingsRepository.updateSettings { it.copy(vpnTunnelEnabled = enabled) }
        configRepository.syncStealthRulesToHooks()
        val srv = next.activeServer

        if (enabled) {
            if (srv == null) {
                settingsRepository.updateSettings { it.copy(vpnTunnelEnabled = false) }
                settingsRepository.postStatusMessage("No proxy node configured. Please import a node first.")
                return
            }

            viewModelScope.launch(Dispatchers.IO) {
                val pMode = try {
                    XrayIptablesManager.ProxyMode.valueOf(next.proxyMode)
                } catch (_: Exception) {
                    XrayIptablesManager.ProxyMode.AUTO
                }
                val useTproxy = when (pMode) {
                    XrayIptablesManager.ProxyMode.TPROXY -> true
                    XrayIptablesManager.ProxyMode.REDIRECT -> false
                    XrayIptablesManager.ProxyMode.AUTO -> XrayIptablesManager.isTproxySupportedByKernel()
                }
                _isTproxySupported.value = XrayIptablesManager.isTproxySupportedByKernel()

                // 1. Start native libxray.so core process
                HollowV2RayCore.start(app, srv, viewModelScope, useTproxy = useTproxy)

                // 2. If root available, apply iptables transparent proxy & bypass rules
                val routedPkgs = allInstalledApps.value.filter { it.vpnProxyEnabled }.map { it.packageName }.toSet()
                val afMode = try {
                    XrayIptablesManager.AppFilterMode.valueOf(next.appFilterMode)
                } catch (_: Exception) {
                    XrayIptablesManager.AppFilterMode.WHITELIST
                }

                val iptablesRes = XrayIptablesManager.applyRoutingRules(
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
                    applyOemFix = next.onePlusA16FixEnabled
                )

                val modeNote = if (iptablesRes.isRootActive && iptablesRes.isSuccess) {
                    " • ${iptablesRes.effectiveMode} Active"
                } else if (iptablesRes.isRootActive) {
                    " • Root rules updated"
                } else {
                    " • Native Xray Core (10808/10809)"
                }

                settingsRepository.postStatusMessage("Connected to ${srv.name} (${srv.protocol.label}$modeNote)")
            }
        } else {
            viewModelScope.launch(Dispatchers.IO) {
                // Stop core engine & flush root iptables rules
                HollowV2RayCore.stop()
                XrayIptablesManager.flushRules()
                settingsRepository.postStatusMessage("Xray Core & Root iptables stopped")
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
        }
        settingsRepository.postStatusMessage("Selected endpoint: ${srv.name} (${srv.protocol.label})")
    }

    fun importProxyServerFromUri(rawInput: String): Boolean {
        val parsed = VpnProxyPresets.parseUri(rawInput)
        if (parsed == null) {
            settingsRepository.postStatusMessage("Invalid proxy URI or host:port format")
            return false
        }
        settingsRepository.updateSettings {
            it.copy(
                customProxyServers = it.customProxyServers + parsed,
                activeProxyServerId = parsed.id
            )
        }
        configRepository.syncStealthRulesToHooks()
        viewModelScope.launch(Dispatchers.IO) {
            val rtt = HollowV2RayCore.probeLatency(parsed)
            if (rtt > 0) {
                settingsRepository.updateSettings { cur ->
                    cur.copy(
                        customProxyServers = cur.customProxyServers.map {
                            if (it.id == parsed.id) it.copy(latencyMs = rtt) else it
                        }
                    )
                }
            }
        }
        settingsRepository.postStatusMessage("Imported ${parsed.protocol.label} node: ${parsed.name}")
        return true
    }

    fun addCustomProxyServer(server: VpnProxyServer) {
        settingsRepository.updateSettings {
            it.copy(
                customProxyServers = it.customProxyServers + server,
                activeProxyServerId = server.id
            )
        }
        configRepository.syncStealthRulesToHooks()
        settingsRepository.postStatusMessage("Added ${server.name} (${server.protocol.label})")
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
        settingsRepository.postStatusMessage("Removed custom proxy endpoint")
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
        settingsRepository.postStatusMessage("Updated VPN & Proxying Suite security policy")
    }

    fun toggleConnectWholeDevice(enabled: Boolean = !settings.value.connectWholeDevice) {
        val next = settingsRepository.updateSettings { it.copy(connectWholeDevice = enabled) }
        configRepository.syncStealthRulesToHooks()
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "Whole device VPN routing enabled" else "Whole device VPN routing disabled"
        )
    }

    fun toggleVpnGlobalKillSwitch(enabled: Boolean = !settings.value.vpnKillSwitchEnabled) {
        val next = settingsRepository.updateSettings { it.copy(vpnKillSwitchEnabled = enabled) }
        configRepository.syncStealthRulesToHooks()
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "Global VPN Kill-Switch Armed" else "Global VPN Kill-Switch Disarmed"
        )
    }

    fun toggleRootDnsLeak(enabled: Boolean = !settings.value.rootDnsLeakProtection) {
        val next = settingsRepository.updateSettings { it.copy(rootDnsLeakProtection = enabled) }
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "Root DNS Leak Protection Enabled (Port 53 redirect)" else "DNS Leak Protection Disabled"
        )
    }

    fun toggleRootBypassLan(enabled: Boolean = !settings.value.rootBypassLan) {
        val next = settingsRepository.updateSettings { it.copy(rootBypassLan = enabled) }
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "Local Subnets Bypassed (192.168.x / 10.x)" else "Bypass LAN Disabled (All Traffic Tunneled)"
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
            if (enabled) "TCP BBR Congestion Control Enabled" else "TCP Congestion Control Reset to Cubic"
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
        settingsRepository.postStatusMessage("Proxy Mode set to $mode")
    }

    fun setAppFilterMode(mode: String) {
        val next = settingsRepository.updateSettings { it.copy(appFilterMode = mode) }
        reapplyRoutingIfActive(next)
        val label = if (mode == "WHITELIST") "Whitelist (Only selected apps)" else "Blacklist (All apps except selected)"
        settingsRepository.postStatusMessage("Routing Filter: $label")
    }

    fun toggleBlockQuic(enabled: Boolean = !settings.value.blockQuic) {
        val next = settingsRepository.updateSettings { it.copy(blockQuic = enabled) }
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "QUIC (UDP 443) Blocked (HTTP/3 falls back to TCP TLS)"
            else "QUIC (UDP 443) Allowed"
        )
    }

    fun toggleProxyTethering(enabled: Boolean = !settings.value.proxyTethering) {
        val next = settingsRepository.updateSettings { it.copy(proxyTethering = enabled) }
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "Hotspot / Tethering Proxy Enabled"
            else "Hotspot / Tethering Proxy Disabled"
        )
    }

    fun toggleDisableIpv6(enabled: Boolean = !settings.value.disableIpv6OnVpn) {
        val next = settingsRepository.updateSettings { it.copy(disableIpv6OnVpn = enabled) }
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "IPv6 Leak Shield Enabled (sysctl disable_ipv6=1)"
            else "IPv6 Leak Shield Disabled"
        )
    }

    fun toggleOnePlusA16Fix(enabled: Boolean = !settings.value.onePlusA16FixEnabled) {
        val next = settingsRepository.updateSettings { it.copy(onePlusA16FixEnabled = enabled) }
        reapplyRoutingIfActive(next)
        settingsRepository.postStatusMessage(
            if (enabled) "OnePlus/REDMAGIC OEM Firewall Auto-Fix Enabled"
            else "OnePlus/REDMAGIC OEM Firewall Auto-Fix Disabled"
        )
    }

    suspend fun runOemFirewallFix(): String = withContext(Dispatchers.IO) {
        val output = XrayIptablesManager.runOemFirewallFix()
        settingsRepository.postStatusMessage("Executed OEM Firewall cleanup")
        output
    }

    private fun reapplyRoutingIfActive(next: AppSettings) {
        if (next.vpnTunnelEnabled) {
            val srv = next.activeServer ?: return
            viewModelScope.launch(Dispatchers.IO) {
                val routedPkgs = allInstalledApps.value.filter { it.vpnProxyEnabled }.map { it.packageName }.toSet()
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
                    applyOemFix = next.onePlusA16FixEnabled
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
            val existing = configRepository.getConfigForPackage(appInfo.packageName) ?: AppIsolationConfig(
                packageName = appInfo.packageName,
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
            val srvLabel = srv?.name ?: "Proxy Node"
            settingsRepository.postStatusMessage(
                if (enabled) "${appInfo.appName}: routed through $srvLabel"
                else "${appInfo.appName}: direct connection restored"
            )
        }
    }

    fun setAllAppsVpnProxy(enabled: Boolean, userAppsOnly: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            val activeServerId = settings.value.activeProxyServerId
            val targets = allInstalledApps.value.filter { if (userAppsOnly) !it.isSystemApp else true }
            targets.forEach { appInfo ->
                val existing = configRepository.getConfigForPackage(appInfo.packageName) ?: AppIsolationConfig(
                    packageName = appInfo.packageName,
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
                if (enabled) "Routed ${targets.size} apps through Proxy Tunnel"
                else "Cleared per-app proxy routing"
            )
        }
    }
}
