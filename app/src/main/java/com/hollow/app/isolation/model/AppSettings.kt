package com.hollow.app.isolation.model

import android.content.Context
import com.hollow.app.isolation.util.PinSecurityHelper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/** Manager-wide switches shown in Settings, App Hider, VPN/Proxy Hub, and TopAppBar. */
data class AppSettings(
    /** Material 3 Pro Dark Theme toggle (enabled by default). */
    val darkTheme: Boolean = true,
    /** Material You Dynamic Color on Android 12+. */
    val dynamicColor: Boolean = false,
    /** Whether the user has completed or dismissed the Getting Started & Permissions screen. */
    val hasCompletedOnboarding: Boolean = false,
    /** How Hollow itself appears in launchers & SystemUI. */
    val hollowVisibilityMode: LauncherVisibilityMode = LauncherVisibilityMode.VISIBLE,
    /** Custom spoofed launcher name for Hollow when disguised. */
    val hollowCustomName: String = "Calculator",
    /** Decoy icon preset for Hollow when disguised. */
    val hollowIconPreset: DisguiseIconPreset = DisguiseIconPreset.CALCULATOR,
    /** Optional custom image Base64 for Hollow when disguised. */
    val hollowCustomIconBase64: String = "",
    /** Optional donor app package for Hollow when disguised. */
    val hollowCustomIconDonorPkg: String = "",
    /** Spoof Hollow's own name & icon in System Settings / App Management. */
    val hollowSpoofInSettings: Boolean = true,
    /** Injects a direct stealth entry trigger into SystemUI (Quick Settings Clock/Header long-press). */
    val systemUiTriggerEnabled: Boolean = true,
    /** User-defined custom dialer code (digits only, dialed as *#*#CODE#*#*). Empty if not set. */
    val customDialerCode: String = "",
    /** Selected Hollow launcher icon style when Hollow is visible. */
    val hollowIconTheme: HollowIconTheme = HollowIconTheme.DYNAMIC_MATERIAL_YOU,
    /** Require a PIN / password to open Hollow. */
    val pinLockEnabled: Boolean = false,
    /** PBKDF2-HMAC-SHA256 hash of saved PIN / password code for opening Hollow. */
    val appPinCode: String = "",
    /** Whether the configured PIN consists purely of digits (shows numeric keypad vs full password field). */
    val pinIsNumeric: Boolean = true,
    // Global V2Ray / Proxy & Network Control Suite
    val vpnTunnelEnabled: Boolean = false,
    val connectWholeDevice: Boolean = false,
    val activeProxyServerId: String = "",
    val socksProxyEnabled: Boolean = true,
    val httpProxyEnabled: Boolean = true,
    val webViewProxyEnabled: Boolean = true,
    val trustAllCertificates: Boolean = false,
    val hideProxyConnection: Boolean = true,
    val hideVpnConnection: Boolean = true,
    val vpnKillSwitchEnabled: Boolean = true,
    val matchTimezoneWithIpGlobal: Boolean = true,
    val showIpInfoInToolbar: Boolean = true,
    // Root Advanced Tunneling Suite (NetProxy-Magisk Architecture)
    val rootDnsLeakProtection: Boolean = true,
    val rootBypassLan: Boolean = true,
    val rootTcpBbr: Boolean = false,
    val proxyMode: String = "AUTO", // AUTO, TPROXY, REDIRECT
    val appFilterMode: String = "WHITELIST", // WHITELIST, BLACKLIST
    val blockQuic: Boolean = true,
    val proxyTethering: Boolean = false,
    val disableIpv6OnVpn: Boolean = false,
    val onePlusA16FixEnabled: Boolean = true,
    // OxygenOS 15 / Island Work Profile & Cloned Stealth
    val hideWorkProfileInLauncher: Boolean = false,
    val removeWorkProfileBadge: Boolean = true,
    val removeClonedProfileBadge: Boolean = true,
    // Android 14+ FabricatedOverlay system-wide icon spoofing toggle
    val android14IconOverlaysEnabled: Boolean = true,
    // Default hide scope bitmask for newly hidden apps
    val defaultHideScopesMask: Int = HideScope.DEFAULT_HIDDEN_MASK,
    val customProxyServers: List<VpnProxyServer> = emptyList()
) {
    val allProxyServers: List<VpnProxyServer>
        get() = customProxyServers + VpnProxyPresets.defaultServers

    val activeServer: VpnProxyServer?
        get() = VpnProxyPresets.findById(activeProxyServerId, customProxyServers)
}

object SettingsStore {
    private const val FILE = "isovault_settings"
    private const val ONBOARDING_SENTINEL_FILE = ".hollow_onboarding_done_v3"
    private const val K_DARK = "dark_theme_v2"
    private const val K_DYNAMIC = "dynamic_color"
    private const val K_ONBOARDING_COMPLETED = "onboarding_completed_v3"
    private const val K_HOLLOW_VISIBILITY = "hollow_visibility_mode"
    private const val K_HOLLOW_NAME = "hollow_custom_name"
    private const val K_HOLLOW_ICON = "hollow_icon_preset"
    private const val K_HOLLOW_CUSTOM_ICON_B64 = "hollow_custom_icon_b64"
    private const val K_HOLLOW_DONOR_PKG = "hollow_donor_pkg"
    private const val K_HOLLOW_SPOOF_SETTINGS = "hollow_spoof_settings"
    private const val K_SYSTEMUI_TRIGGER = "systemui_trigger_enabled"
    private const val K_CUSTOM_DIALER_CODE = "custom_dialer_code"
    private const val K_HOLLOW_ICON_THEME = "hollow_icon_theme"
    private const val K_PIN_LOCK_ENABLED = "pin_lock_enabled"
    private const val K_APP_PIN_CODE = "app_pin_code"
    private const val K_PIN_IS_NUMERIC = "pin_is_numeric"
    // VPN / Proxy keys
    private const val K_VPN_ENABLED = "vpn_tunnel_enabled"
    private const val K_CONNECT_WHOLE_DEVICE = "vpn_connect_whole_device"
    private const val K_ACTIVE_PROXY_ID = "active_proxy_server_id"
    private const val K_SOCKS_PROXY = "socks_proxy_enabled"
    private const val K_HTTP_PROXY = "http_proxy_enabled"
    private const val K_WEBVIEW_PROXY = "webview_proxy_enabled"
    private const val K_TRUST_ALL_CERTS = "trust_all_certs"
    private const val K_HIDE_PROXY_CONN = "hide_proxy_conn"
    private const val K_HIDE_VPN_CONN = "hide_vpn_conn"
    private const val K_VPN_KILL_SWITCH = "vpn_kill_switch"
    private const val K_MATCH_TZ_WITH_IP = "match_tz_with_ip_global"
    private const val K_SHOW_IP_INFO = "show_ip_info_toolbar"
    private const val K_ROOT_DNS_LEAK = "root_dns_leak_protection"
    private const val K_ROOT_BYPASS_LAN = "root_bypass_lan"
    private const val K_ROOT_TCP_BBR = "root_tcp_bbr"
    private const val K_PROXY_MODE = "netproxy_proxy_mode"
    private const val K_APP_FILTER_MODE = "netproxy_app_filter_mode"
    private const val K_BLOCK_QUIC = "netproxy_block_quic"
    private const val K_PROXY_TETHERING = "netproxy_proxy_tethering"
    private const val K_DISABLE_IPV6 = "netproxy_disable_ipv6"
    private const val K_ONEPLUS_FIX = "netproxy_oneplus_fix"
    private const val K_HIDE_WORK_PROFILE = "hide_work_profile_in_launcher"
    private const val K_REMOVE_WORK_BADGE = "remove_work_profile_badge"
    private const val K_REMOVE_CLONED_BADGE = "remove_cloned_profile_badge"
    private const val K_A14_ICON_OVERLAYS = "android14_icon_overlays_enabled"
    private const val K_DEFAULT_HIDE_SCOPES = "default_hide_scopes_mask"
    private const val K_CUSTOM_SERVERS_JSON = "custom_proxy_servers_json"

    fun load(context: Context): AppSettings {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val hollowVis = try {
            LauncherVisibilityMode.valueOf(
                p.getString(K_HOLLOW_VISIBILITY, LauncherVisibilityMode.VISIBLE.name)
                    ?: LauncherVisibilityMode.VISIBLE.name
            )
        } catch (_: IllegalArgumentException) {
            LauncherVisibilityMode.VISIBLE
        }
        val hollowIcon = try {
            DisguiseIconPreset.valueOf(
                p.getString(K_HOLLOW_ICON, DisguiseIconPreset.CALCULATOR.name)
                    ?: DisguiseIconPreset.CALCULATOR.name
            )
        } catch (_: IllegalArgumentException) {
            DisguiseIconPreset.CALCULATOR
        }
        val iconTheme = try {
            HollowIconTheme.valueOf(
                p.getString(K_HOLLOW_ICON_THEME, HollowIconTheme.DYNAMIC_MATERIAL_YOU.name)
                    ?: HollowIconTheme.DYNAMIC_MATERIAL_YOU.name
            )
        } catch (_: IllegalArgumentException) {
            HollowIconTheme.DYNAMIC_MATERIAL_YOU
        }
        val customServers = decodeCustomServers(p.getString(K_CUSTOM_SERVERS_JSON, "") ?: "")
        val hasAnyServer = (customServers + VpnProxyPresets.defaultServers).isNotEmpty()
        val rawStoredPin = p.getString(K_APP_PIN_CODE, "") ?: ""
        val migratedPinHash: String
        val resolvedPinIsNumeric: Boolean
        if (rawStoredPin.isNotBlank() && !PinSecurityHelper.isHashedPin(rawStoredPin)) {
            resolvedPinIsNumeric = rawStoredPin.all { it.isDigit() }
            migratedPinHash = PinSecurityHelper.hashPin(rawStoredPin)
            p.edit()
                .putString(K_APP_PIN_CODE, migratedPinHash)
                .putBoolean(K_PIN_IS_NUMERIC, resolvedPinIsNumeric)
                .commit()
        } else {
            migratedPinHash = rawStoredPin
            resolvedPinIsNumeric = p.getBoolean(K_PIN_IS_NUMERIC, true)
        }
        val onboardingDone = resolveOnboardingCompleted(context, p)
        return AppSettings(
            darkTheme = p.getBoolean(K_DARK, true),
            dynamicColor = p.getBoolean(K_DYNAMIC, false),
            hasCompletedOnboarding = onboardingDone,
            hollowVisibilityMode = hollowVis,
            hollowCustomName = p.getString(K_HOLLOW_NAME, "Calculator") ?: "Calculator",
            hollowIconPreset = hollowIcon,
            hollowCustomIconBase64 = p.getString(K_HOLLOW_CUSTOM_ICON_B64, "") ?: "",
            hollowCustomIconDonorPkg = p.getString(K_HOLLOW_DONOR_PKG, "") ?: "",
            hollowSpoofInSettings = p.getBoolean(K_HOLLOW_SPOOF_SETTINGS, true),
            systemUiTriggerEnabled = p.getBoolean(K_SYSTEMUI_TRIGGER, true),
            customDialerCode = p.getString(K_CUSTOM_DIALER_CODE, "")?.filter { it.isDigit() } ?: "",
            hollowIconTheme = iconTheme,
            pinLockEnabled = p.getBoolean(K_PIN_LOCK_ENABLED, false),
            appPinCode = migratedPinHash,
            pinIsNumeric = resolvedPinIsNumeric,
            vpnTunnelEnabled = hasAnyServer && p.getBoolean(K_VPN_ENABLED, false),
            connectWholeDevice = p.getBoolean(K_CONNECT_WHOLE_DEVICE, false),
            activeProxyServerId = p.getString(K_ACTIVE_PROXY_ID, "") ?: "",
            socksProxyEnabled = p.getBoolean(K_SOCKS_PROXY, true),
            httpProxyEnabled = p.getBoolean(K_HTTP_PROXY, true),
            webViewProxyEnabled = p.getBoolean(K_WEBVIEW_PROXY, true),
            trustAllCertificates = p.getBoolean(K_TRUST_ALL_CERTS, false),
            hideProxyConnection = p.getBoolean(K_HIDE_PROXY_CONN, true),
            hideVpnConnection = p.getBoolean(K_HIDE_VPN_CONN, true),
            vpnKillSwitchEnabled = p.getBoolean(K_VPN_KILL_SWITCH, true),
            matchTimezoneWithIpGlobal = p.getBoolean(K_MATCH_TZ_WITH_IP, true),
            showIpInfoInToolbar = p.getBoolean(K_SHOW_IP_INFO, true),
            rootDnsLeakProtection = p.getBoolean(K_ROOT_DNS_LEAK, true),
            rootBypassLan = p.getBoolean(K_ROOT_BYPASS_LAN, true),
            rootTcpBbr = p.getBoolean(K_ROOT_TCP_BBR, false),
            proxyMode = p.getString(K_PROXY_MODE, "AUTO") ?: "AUTO",
            appFilterMode = p.getString(K_APP_FILTER_MODE, "WHITELIST") ?: "WHITELIST",
            blockQuic = p.getBoolean(K_BLOCK_QUIC, true),
            proxyTethering = p.getBoolean(K_PROXY_TETHERING, false),
            disableIpv6OnVpn = p.getBoolean(K_DISABLE_IPV6, false),
            onePlusA16FixEnabled = p.getBoolean(K_ONEPLUS_FIX, true),
            hideWorkProfileInLauncher = p.getBoolean(K_HIDE_WORK_PROFILE, false),
            removeWorkProfileBadge = p.getBoolean(K_REMOVE_WORK_BADGE, true),
            removeClonedProfileBadge = p.getBoolean(K_REMOVE_CLONED_BADGE, true),
            android14IconOverlaysEnabled = p.getBoolean(K_A14_ICON_OVERLAYS, true),
            defaultHideScopesMask = p.getInt(K_DEFAULT_HIDE_SCOPES, HideScope.DEFAULT_HIDDEN_MASK),
            customProxyServers = customServers
        )
    }

    fun save(context: Context, settings: AppSettings) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean(K_DARK, settings.darkTheme)
            .putBoolean(K_DYNAMIC, settings.dynamicColor)
            .putBoolean(K_ONBOARDING_COMPLETED, settings.hasCompletedOnboarding)
            .putString(K_HOLLOW_VISIBILITY, settings.hollowVisibilityMode.name)
            .putString(K_HOLLOW_NAME, settings.hollowCustomName)
            .putString(K_HOLLOW_ICON, settings.hollowIconPreset.name)
            .putString(K_HOLLOW_CUSTOM_ICON_B64, settings.hollowCustomIconBase64)
            .putString(K_HOLLOW_DONOR_PKG, settings.hollowCustomIconDonorPkg)
            .putBoolean(K_HOLLOW_SPOOF_SETTINGS, settings.hollowSpoofInSettings)
            .putBoolean(K_SYSTEMUI_TRIGGER, settings.systemUiTriggerEnabled)
            .putString(K_CUSTOM_DIALER_CODE, settings.customDialerCode.filter { it.isDigit() })
            .putString(K_HOLLOW_ICON_THEME, settings.hollowIconTheme.name)
            .putBoolean(K_PIN_LOCK_ENABLED, settings.pinLockEnabled)
            .putString(
                K_APP_PIN_CODE,
                if (settings.appPinCode.isNotBlank() && !PinSecurityHelper.isHashedPin(settings.appPinCode)) {
                    PinSecurityHelper.hashPin(settings.appPinCode)
                } else {
                    settings.appPinCode
                }
            )
            .putBoolean(K_PIN_IS_NUMERIC, settings.pinIsNumeric)
            .putBoolean(K_VPN_ENABLED, settings.vpnTunnelEnabled)
            .putBoolean(K_CONNECT_WHOLE_DEVICE, settings.connectWholeDevice)
            .putString(K_ACTIVE_PROXY_ID, settings.activeProxyServerId)
            .putBoolean(K_SOCKS_PROXY, settings.socksProxyEnabled)
            .putBoolean(K_HTTP_PROXY, settings.httpProxyEnabled)
            .putBoolean(K_WEBVIEW_PROXY, settings.webViewProxyEnabled)
            .putBoolean(K_TRUST_ALL_CERTS, settings.trustAllCertificates)
            .putBoolean(K_HIDE_PROXY_CONN, settings.hideProxyConnection)
            .putBoolean(K_HIDE_VPN_CONN, settings.hideVpnConnection)
            .putBoolean(K_VPN_KILL_SWITCH, settings.vpnKillSwitchEnabled)
            .putBoolean(K_MATCH_TZ_WITH_IP, settings.matchTimezoneWithIpGlobal)
            .putBoolean(K_SHOW_IP_INFO, settings.showIpInfoInToolbar)
            .putBoolean(K_ROOT_DNS_LEAK, settings.rootDnsLeakProtection)
            .putBoolean(K_ROOT_BYPASS_LAN, settings.rootBypassLan)
            .putBoolean(K_ROOT_TCP_BBR, settings.rootTcpBbr)
            .putString(K_PROXY_MODE, settings.proxyMode)
            .putString(K_APP_FILTER_MODE, settings.appFilterMode)
            .putBoolean(K_BLOCK_QUIC, settings.blockQuic)
            .putBoolean(K_PROXY_TETHERING, settings.proxyTethering)
            .putBoolean(K_DISABLE_IPV6, settings.disableIpv6OnVpn)
            .putBoolean(K_ONEPLUS_FIX, settings.onePlusA16FixEnabled)
            .putBoolean(K_HIDE_WORK_PROFILE, settings.hideWorkProfileInLauncher)
            .putBoolean(K_REMOVE_WORK_BADGE, settings.removeWorkProfileBadge)
            .putBoolean(K_REMOVE_CLONED_BADGE, settings.removeClonedProfileBadge)
            .putBoolean(K_A14_ICON_OVERLAYS, settings.android14IconOverlaysEnabled)
            .putInt(K_DEFAULT_HIDE_SCOPES, settings.defaultHideScopesMask)
            .putString(K_CUSTOM_SERVERS_JSON, encodeCustomServers(settings.customProxyServers))
            .commit()
        if (settings.hasCompletedOnboarding) {
            writeOnboardingSentinel(context)
        }
        IsolationRuleManager.publishSystemUiTrigger(
            enabled = settings.systemUiTriggerEnabled,
            customDialerCode = settings.customDialerCode.filter { it.isDigit() }
        )
        IsolationRuleManager.publishWorkAndLauncherSettings(
            hideWorkTab = settings.hideWorkProfileInLauncher,
            removeWorkBadge = settings.removeWorkProfileBadge,
            removeClonedBadge = settings.removeClonedProfileBadge,
            android14IconOverlaysEnabled = settings.android14IconOverlaysEnabled
        )
    }

    fun markOnboardingCompleted(context: Context) {
        try {
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(K_ONBOARDING_COMPLETED, true)
                .commit()
        } catch (_: Throwable) {
        }
        writeOnboardingSentinel(context)
    }

    private fun resolveOnboardingCompleted(
        context: Context,
        prefs: android.content.SharedPreferences
    ): Boolean {
        val fromPrefs = prefs.getBoolean(K_ONBOARDING_COMPLETED, false)
        val fromSentinel = hasOnboardingSentinel(context)
        val completed = fromPrefs || fromSentinel
        if (completed) {
            if (!fromPrefs) {
                try {
                    prefs.edit().putBoolean(K_ONBOARDING_COMPLETED, true).commit()
                } catch (_: Throwable) {
                }
            }
            if (!fromSentinel) {
                writeOnboardingSentinel(context)
            }
        }
        return completed
    }

    private fun onboardingSentinelLocations(context: Context): List<File> {
        return buildList {
            try {
                add(File(context.noBackupFilesDir, ONBOARDING_SENTINEL_FILE))
            } catch (_: Throwable) {
            }
            try {
                add(File(context.filesDir, ONBOARDING_SENTINEL_FILE))
            } catch (_: Throwable) {
            }
        }
    }

    private fun hasOnboardingSentinel(context: Context): Boolean {
        return onboardingSentinelLocations(context).any { it.exists() }
    }

    private fun writeOnboardingSentinel(context: Context) {
        onboardingSentinelLocations(context).forEach { file ->
            try {
                file.parentFile?.mkdirs()
                if (!file.exists()) {
                    FileOutputStream(file).use { out ->
                        out.write('1'.code)
                        out.flush()
                        out.fd.sync()
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun encodeCustomServers(servers: List<VpnProxyServer>): String {
        val arr = JSONArray()
        servers.forEach { s ->
            val obj = JSONObject()
                .put("id", s.id)
                .put("name", s.name)
                .put("protocol", s.protocol.name)
                .put("host", s.host)
                .put("port", s.port)
                .put("exitIp", s.exitIp)
                .put("countryCode", s.countryCode)
                .put("city", s.city)
                .put("timezoneId", s.timezoneId)
                .put("localeTag", s.localeTag)
                .put("latitude", s.latitude)
                .put("longitude", s.longitude)
                .put("latencyMs", s.latencyMs)
                .put("usernameOrUuid", s.usernameOrUuid)
                .put("passwordOrSecurity", s.passwordOrSecurity)
                .put("flow", s.flow)
                .put("security", s.security)
                .put("sni", s.sni)
                .put("pbk", s.pbk)
                .put("sid", s.sid)
                .put("fp", s.fp)
                .put("network", s.network)
                .put("path", s.path)
                .put("hostHeader", s.hostHeader)
                .put("headerType", s.headerType)
                .put("alpn", s.alpn)
                .put("allowInsecure", s.allowInsecure)
                .put("authority", s.authority)
                .put("xhttpMode", s.xhttpMode)
                .put("rawOutboundJson", s.rawOutboundJson)
                .put("isCustom", s.isCustom)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeCustomServers(raw: String): List<VpnProxyServer> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<VpnProxyServer>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val proto = try {
                    VpnProtocol.valueOf(o.optString("protocol", VpnProtocol.VLESS.name))
                } catch (_: Throwable) {
                    VpnProtocol.VLESS
                }
                list.add(
                    VpnProxyServer(
                        id = o.optString("id", "custom_$i"),
                        name = o.optString("name", "Custom Node"),
                        protocol = proto,
                        host = o.optString("host", "54.169.200.246"),
                        port = o.optInt("port", 41688),
                        exitIp = o.optString("exitIp", "54.169.200.246"),
                        countryCode = o.optString("countryCode", "SG"),
                        city = o.optString("city", "Singapore"),
                        timezoneId = o.optString("timezoneId", "Asia/Singapore"),
                        localeTag = o.optString("localeTag", "en-SG"),
                        latitude = o.optDouble("latitude", 1.3521),
                        longitude = o.optDouble("longitude", 103.8198),
                        latencyMs = o.optInt("latencyMs", 28),
                        usernameOrUuid = o.optString("usernameOrUuid", ""),
                        passwordOrSecurity = o.optString("passwordOrSecurity", "reality"),
                        flow = o.optString("flow", ""),
                        security = o.optString("security", "reality"),
                        sni = o.optString("sni", "www.intel.com"),
                        pbk = o.optString("pbk", ""),
                        sid = o.optString("sid", ""),
                        fp = o.optString("fp", "chrome"),
                        network = o.optString("network", "tcp"),
                        path = o.optString("path", ""),
                        hostHeader = o.optString("hostHeader", ""),
                        headerType = o.optString("headerType", "none"),
                        alpn = o.optString("alpn", ""),
                        allowInsecure = o.optBoolean("allowInsecure", false),
                        authority = o.optString("authority", ""),
                        xhttpMode = o.optString("xhttpMode", ""),
                        rawOutboundJson = o.optString("rawOutboundJson", ""),
                        isCustom = o.optBoolean("isCustom", o.optString("id", "").startsWith("custom_"))
                    )
                )
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }
}
