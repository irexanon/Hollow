package com.hollow.app.isolation.model

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.Base64
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt


/**
 * Controls how an app (or Hollow itself) appears across Android System Framework,
 * SystemUI, System Settings, and any existing or newly installed launcher.
 */
enum class LauncherVisibilityMode(
    val title: String,
    val description: String,
    val badge: String
) {
    VISIBLE(
        title = "Visible (Normal)",
        description = "App appears with its real name and icon in launchers and SystemUI.",
        badge = "Normal"
    ),
    DISGUISED(
        title = "Disguise Name & Icon",
        description = "Replaces the app's name and icon across launchers, System Settings, and SystemUI.",
        badge = "Disguised"
    ),
    HIDDEN(
        title = "Hide Completely (LSPosed Access)",
        description = "Removes the app from every launcher drawer system-wide. Open Hollow directly from LSPosed Manager or dial *#*#465569#*#*.",
        badge = "Hidden"
    )
}

/**
 * Disguise icon options: supports Custom Image from Gallery, Cloning any Installed App's Icon,
 * or built-in decoy icon presets.
 */
enum class DisguiseIconPreset(
    val label: String,
    val suggestedName: String
) {
    CUSTOM_IMAGE("Custom Image", ""),
    CLONED_APP("Clone App Icon", ""),
    CALCULATOR("Calculator", "Calculator"),
    NOTES("Notes", "Notes"),
    CALENDAR("Calendar", "Calendar"),
    CLOCK("Clock", "Clock"),
    WEATHER("Weather", "Weather"),
    SYSTEM_UTILITY("System Service", "System Service"),
    DEFAULT("Original Icon", "")
}

enum class AuditAction(val label: String, val isSevere: Boolean) {
    REDIRECTED("Kept Separate", false),
    ENCRYPTED("Saved Privately", false),
    BLOCKED("Hidden & Blocked", true),
    SPOOFED_EMPTY("Blank Gallery Shown", false),
    PERMITTED("Allowed Folder", false),
    IDENTITY_SPOOFED("Identity Spoofed", false)
}

/**
 * Hardware device profile presets for Per-App Device Identity & Privacy Spoofing.
 * REAL_HARDWARE starts with the user's real device values so any single field can be tweaked.
 */
enum class DeviceProfilePreset(
    val label: String,
    val brand: String,
    val manufacturer: String,
    val model: String,
    val device: String,
    val product: String,
    val board: String,
    val fingerprint: String,
    val glRenderer: String = "Adreno (TM) 750",
    val glVendor: String = "Qualcomm"
) {
    REAL_HARDWARE(
        label = "Real Device (Editable)",
        brand = Build.BRAND ?: "google",
        manufacturer = Build.MANUFACTURER ?: "Google",
        model = Build.MODEL ?: "Pixel",
        device = Build.DEVICE ?: "generic",
        product = Build.PRODUCT ?: "generic",
        board = Build.BOARD ?: "generic",
        fingerprint = Build.FINGERPRINT ?: "google/generic/generic:15/AP3A.241005.015/12366759:user/release-keys",
        glRenderer = "Adreno (TM) 740",
        glVendor = "Qualcomm"
    ),
    PIXEL_9_PRO(
        label = "Pixel 9 Pro",
        brand = "google",
        manufacturer = "Google",
        model = "Pixel 9 Pro",
        device = "caiman",
        product = "caiman",
        board = "caiman",
        fingerprint = "google/caiman/caiman:15/AP3A.241005.015/12366759:user/release-keys",
        glRenderer = "Mali-G715-Immortalis MC11",
        glVendor = "ARM"
    ),
    SAMSUNG_S24_ULTRA(
        label = "Galaxy S24 Ultra",
        brand = "samsung",
        manufacturer = "samsung",
        model = "SM-S928B",
        device = "e3q",
        product = "e3qxeea",
        board = "pineapple",
        fingerprint = "samsung/e3qxeea/e3q:14/UP1A.231005.007/S928BXXS3AXFE:user/release-keys",
        glRenderer = "Adreno (TM) 750",
        glVendor = "Qualcomm"
    ),
    ONEPLUS_12(
        label = "OnePlus 12",
        brand = "OnePlus",
        manufacturer = "OnePlus",
        model = "CPH2581",
        device = "OP5929L1",
        product = "CPH2581",
        board = "pineapple",
        fingerprint = "OnePlus/CPH2581/OP5929L1:14/UKQ1.230924.001/U.16992ef-1-2:user/release-keys",
        glRenderer = "Adreno (TM) 750",
        glVendor = "Qualcomm"
    ),
    XIAOMI_14_ULTRA(
        label = "Xiaomi 14 Ultra",
        brand = "Xiaomi",
        manufacturer = "Xiaomi",
        model = "24030PN60G",
        device = "aurora",
        product = "aurora_global",
        board = "aurora",
        fingerprint = "Xiaomi/aurora_global/aurora:14/UKQ1.231003.002/V816.0.8.0.UNAMIXM:user/release-keys",
        glRenderer = "Adreno (TM) 750",
        glVendor = "Qualcomm"
    ),
    NOTHING_PHONE_2(
        label = "Nothing Phone (2)",
        brand = "Nothing",
        manufacturer = "Nothing",
        model = "A065",
        device = "Pong",
        product = "Pong",
        board = "taro",
        fingerprint = "Nothing/Pong/Pong:14/UQ1A.240205.004/2404121810:user/release-keys",
        glRenderer = "Adreno (TM) 730",
        glVendor = "Qualcomm"
    ),
    CUSTOM(
        label = "Custom Model",
        brand = Build.BRAND ?: "google",
        manufacturer = Build.MANUFACTURER ?: "Google",
        model = Build.MODEL ?: "Pixel 9 Pro",
        device = Build.DEVICE ?: "caiman",
        product = Build.PRODUCT ?: "caiman",
        board = Build.BOARD ?: "caiman",
        fingerprint = Build.FINGERPRINT ?: "google/caiman/caiman:15/AP3A.241005.015/12366759:user/release-keys",
        glRenderer = "Adreno (TM) 750",
        glVendor = "Qualcomm"
    )
}

/**
 * Snapshot of the actual unhooked device hardware & browser environment read directly from the phone.
 */
data class RealHardwareSnapshot(
    val brand: String,
    val manufacturer: String,
    val model: String,
    val device: String,
    val product: String,
    val board: String,
    val hardware: String,
    val bootloader: String,
    val fingerprint: String,
    val serial: String,
    val androidId: String,
    val carrierName: String,
    val simOperator: String,
    val glVendor: String,
    val glRenderer: String,
    val cpuCores: Int,
    val ramGb: Int,
    val screenResolution: String,
    val screenDpi: Int,
    val timezoneId: String,
    val localeTag: String,
    val userAgent: String,
    val releaseVersion: String,
    val sdkInt: Int
)

object RealDeviceHardware {
    @Volatile
    private var cached: RealHardwareSnapshot? = null

    fun read(context: Context): RealHardwareSnapshot {
        cached?.let { return it }
        val androidId = try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
                ?: "9774d56d682e549c"
        } catch (_: Throwable) {
            "9774d56d682e549c"
        }
        val tm = try {
            context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        } catch (_: Throwable) {
            null
        }
        val carrier = try {
            tm?.networkOperatorName?.takeIf { it.isNotBlank() }
                ?: tm?.simOperatorName?.takeIf { it.isNotBlank() }
                ?: "T-Mobile"
        } catch (_: Throwable) {
            "T-Mobile"
        }
        val simOp = try {
            tm?.simOperator?.takeIf { it.isNotBlank() }
                ?: tm?.networkOperator?.takeIf { it.isNotBlank() }
                ?: "310260"
        } catch (_: Throwable) {
            "310260"
        }
        val cores = try {
            Runtime.getRuntime().availableProcessors().coerceAtLeast(4)
        } catch (_: Throwable) {
            8
        }
        val ramGb = try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            if (memInfo.totalMem > 0) {
                (memInfo.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)).roundToInt().coerceAtLeast(4)
            } else 8
        } catch (_: Throwable) {
            8
        }
        val dm = context.resources.displayMetrics
        val widthPx = dm.widthPixels.coerceAtLeast(1080)
        val heightPx = dm.heightPixels.coerceAtLeast(2400)
        val dpi = dm.densityDpi.coerceAtLeast(420)
        val tz = try {
            TimeZone.getDefault().id
        } catch (_: Throwable) {
            "America/New_York"
        }
        val localeTag = try {
            Locale.getDefault().toLanguageTag()
        } catch (_: Throwable) {
            "en-US"
        }
        val releaseVer = Build.VERSION.RELEASE ?: "15"
        val modelName = Build.MODEL ?: "Pixel"
        val defaultUa = "Mozilla/5.0 (Linux; Android $releaseVer; $modelName) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.200 Mobile Safari/537.36"
        val brand = Build.BRAND ?: "google"
        val isGoogle = brand.equals("google", ignoreCase = true)
        val glVendor = if (isGoogle) "ARM" else "Qualcomm"
        val glRenderer = if (isGoogle) "Mali-G715-Immortalis MC11" else "Adreno (TM) 740"

        val snapshot = RealHardwareSnapshot(
            brand = Build.BRAND ?: "google",
            manufacturer = Build.MANUFACTURER ?: "Google",
            model = Build.MODEL ?: "Pixel",
            device = Build.DEVICE ?: "generic",
            product = Build.PRODUCT ?: "generic",
            board = Build.BOARD ?: "generic",
            hardware = Build.HARDWARE ?: "qcom",
            bootloader = Build.BOOTLOADER ?: "unknown",
            fingerprint = Build.FINGERPRINT ?: "google/generic/generic:15/AP3A.241005.015/12366759:user/release-keys",
            serial = try {
                @Suppress("DEPRECATION")
                Build.SERIAL?.takeIf { it.isNotBlank() && it != "unknown" } ?: "R58N91Z7X2K"
            } catch (_: Throwable) {
                "R58N91Z7X2K"
            },
            androidId = androidId,
            carrierName = carrier,
            simOperator = simOp,
            glVendor = glVendor,
            glRenderer = glRenderer,
            cpuCores = cores,
            ramGb = ramGb,
            screenResolution = "${widthPx}x${heightPx}",
            screenDpi = dpi,
            timezoneId = tz,
            localeTag = localeTag,
            userAgent = defaultUa,
            releaseVersion = Build.VERSION.RELEASE ?: "15",
            sdkInt = Build.VERSION.SDK_INT
        )
        cached = snapshot
        return snapshot
    }
}

/**
 * Supported V2Ray / Proxy protocols for per-app & global VPN/Proxy routing.
 */
enum class VpnProtocol(val label: String, val badge: String, val defaultPort: Int) {
    VLESS("VLESS + XTLS Reality", "VLESS", 443),
    VMESS("V2Ray VMess + WS/TLS", "VMess", 443),
    SHADOWSOCKS("Shadowsocks AEAD", "SS", 8388),
    TROJAN("Trojan-GFW TLS", "Trojan", 443),
    SOCKS5("SOCKS5 Proxy", "SOCKS5", 1080),
    HTTP("HTTP / CONNECT Proxy", "HTTP", 8080)
}

/**
 * V2Ray / Proxy server profile with automatic Exit IP Geolocation & IANA Timezone mapping.
 */
data class VpnProxyServer(
    val id: String,
    val name: String,
    val protocol: VpnProtocol,
    val host: String,
    val port: Int,
    val exitIp: String,
    val countryCode: String,
    val city: String,
    val timezoneId: String,
    val localeTag: String,
    val latitude: Double,
    val longitude: Double,
    val latencyMs: Int = 0,
    val usernameOrUuid: String = "",
    val passwordOrSecurity: String = "auto",
    val flow: String = "",
    val security: String = "none",
    val sni: String = "",
    val pbk: String = "",
    val sid: String = "",
    val fp: String = "chrome",
    val network: String = "tcp",
    val path: String = "",
    val hostHeader: String = "",
    val rawOutboundJson: String = ""
)

object VpnProxyPresets {
    val defaultServers: List<VpnProxyServer> = emptyList()

    fun findById(id: String, customServers: List<VpnProxyServer> = emptyList()): VpnProxyServer? {
        val all = customServers + defaultServers
        return all.firstOrNull { it.id == id } ?: all.firstOrNull()
    }

    /**
     * Parses vless://, vmess://, ss://, trojan://, socks://, or host:port strings into a VpnProxyServer.
     */
    fun parseUri(raw: String): VpnProxyServer? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val lower = trimmed.lowercase()
            val protocol = when {
                lower.startsWith("vless://") -> VpnProtocol.VLESS
                lower.startsWith("vmess://") -> VpnProtocol.VMESS
                lower.startsWith("ss://") -> VpnProtocol.SHADOWSOCKS
                lower.startsWith("trojan://") -> VpnProtocol.TROJAN
                lower.startsWith("socks") -> VpnProtocol.SOCKS5
                lower.startsWith("http://") || lower.startsWith("https://") -> VpnProtocol.HTTP
                else -> VpnProtocol.VLESS
            }

            if (protocol == VpnProtocol.VMESS && !trimmed.substringAfter("://").contains("@")) {
                val b64 = trimmed.substringAfter("://").substringBefore("#").trim()
                val decoded = String(Base64.decode(b64, Base64.DEFAULT))
                val json = org.json.JSONObject(decoded)
                val host = json.optString("add", "").trim()
                if (host.isEmpty()) return null
                val port = json.optString("port", "443").toIntOrNull() ?: json.optInt("port", 443)
                val uuid = json.optString("id", "").trim()
                val remark = json.optString("ps", "").trim()
                val net = json.optString("net", "tcp").ifBlank { "tcp" }
                val tls = json.optString("tls", "none").ifBlank { "none" }
                val sni = json.optString("sni", json.optString("host", "")).trim()
                val fp = json.optString("fp", "chrome").ifBlank { "chrome" }
                val path = json.optString("path", "").trim()
                val hostHeader = json.optString("host", "").trim()
                return buildServerNode(
                    protocol = protocol,
                    host = host,
                    port = port,
                    userPart = uuid,
                    remark = remark,
                    securityParam = tls,
                    flowParam = "",
                    sniParam = sni,
                    pbkParam = "",
                    sidParam = "",
                    fpParam = fp,
                    networkParam = net,
                    pathParam = path,
                    hostHeaderParam = hostHeader
                )
            }

            if (protocol == VpnProtocol.SHADOWSOCKS) {
                val afterScheme = trimmed.substringAfter("://")
                val remark = afterScheme.substringAfter("#", "").let {
                    try { java.net.URLDecoder.decode(it, "UTF-8") } catch (_: Throwable) { it }
                }.trim()
                val mainPart = afterScheme.substringBefore("#").substringBefore("?")
                val resolvedMain = if (!mainPart.contains("@")) {
                    try {
                        String(Base64.decode(mainPart, Base64.URL_SAFE or Base64.NO_WRAP or Base64.DEFAULT))
                    } catch (_: Throwable) { mainPart }
                } else mainPart
                val userInfo = resolvedMain.substringBeforeLast("@", "")
                val decodedUser = if (!userInfo.contains(":") && userInfo.isNotBlank()) {
                    try {
                        String(Base64.decode(userInfo, Base64.URL_SAFE or Base64.NO_WRAP or Base64.DEFAULT))
                    } catch (_: Throwable) { userInfo }
                } else userInfo
                val hostPort = resolvedMain.substringAfterLast("@", resolvedMain)
                val host = hostPort.substringBeforeLast(":").trim()
                val port = hostPort.substringAfterLast(":", "8388").toIntOrNull() ?: 8388
                if (host.isEmpty()) return null
                val method = decodedUser.substringBefore(":", "chacha20-ietf-poly1305")
                val password = decodedUser.substringAfter(":", decodedUser)
                return buildServerNode(
                    protocol = protocol,
                    host = host,
                    port = port,
                    userPart = password,
                    remark = remark,
                    securityParam = method,
                    flowParam = "",
                    sniParam = "",
                    pbkParam = "",
                    sidParam = "",
                    fpParam = "",
                    networkParam = "tcp"
                )
            }

            val body = trimmed.substringAfter("://", trimmed)
            val remark = trimmed.substringAfter("#", "").let {
                try { java.net.URLDecoder.decode(it, "UTF-8") } catch (_: Throwable) { it }
            }.trim()
            val hostPart = body.substringAfter("@", body).substringBefore("?").substringBefore("#").substringBefore("/")
            val host = hostPart.substringBefore(":").trim()
            if (host.isEmpty()) return null
            val port = hostPart.substringAfter(":", "${protocol.defaultPort}").toIntOrNull() ?: protocol.defaultPort
            val userPart = if (body.contains("@")) body.substringBefore("@").trim() else ""

            val queryStr = if (body.contains("?")) body.substringAfter("?").substringBefore("#") else ""
            val queryParams = mutableMapOf<String, String>()
            if (queryStr.isNotBlank()) {
                queryStr.split("&").forEach { pair ->
                    val k = pair.substringBefore("=").lowercase()
                    val v = pair.substringAfter("=", "")
                    queryParams[k] = try { java.net.URLDecoder.decode(v, "UTF-8") } catch (_: Throwable) { v }
                }
            }
            val securityParam = queryParams["security"] ?: if (port == 443) "tls" else "none"
            val flowParam = queryParams["flow"] ?: ""
            val sniParam = queryParams["sni"] ?: queryParams["peer"] ?: queryParams["host"] ?: ""
            val pbkParam = queryParams["pbk"] ?: ""
            val sidParam = queryParams["sid"] ?: ""
            val fpParam = queryParams["fp"] ?: "chrome"
            val networkParam = queryParams["type"] ?: queryParams["network"] ?: "tcp"
            val pathParam = queryParams["path"] ?: queryParams["servicename"] ?: ""
            val hostHeaderParam = queryParams["host"] ?: ""

            buildServerNode(
                protocol = protocol,
                host = host,
                port = port,
                userPart = userPart,
                remark = remark,
                securityParam = securityParam,
                flowParam = flowParam,
                sniParam = sniParam,
                pbkParam = pbkParam,
                sidParam = sidParam,
                fpParam = fpParam,
                networkParam = networkParam,
                pathParam = pathParam,
                hostHeaderParam = hostHeaderParam
            )
        } catch (_: Throwable) {
            null
        }
    }

    internal fun buildServerNode(
        protocol: VpnProtocol,
        host: String,
        port: Int,
        userPart: String,
        remark: String,
        securityParam: String,
        flowParam: String,
        sniParam: String,
        pbkParam: String,
        sidParam: String,
        fpParam: String,
        networkParam: String,
        pathParam: String = "",
        hostHeaderParam: String = "",
        rawOutboundJson: String = "",
        uniqueSuffix: String = ""
    ): VpnProxyServer {
        val combinedHint = "$remark $host"
        val guessedCountry = when {
            combinedHint.contains("US", true) || combinedHint.contains("United States", true) || combinedHint.contains("America", true) || combinedHint.contains("🇺🇸") -> "US"
            combinedHint.contains("DE", true) || combinedHint.contains("Germany", true) || combinedHint.contains("Frankfurt", true) || combinedHint.contains("🇩🇪") -> "DE"
            combinedHint.contains("NL", true) || combinedHint.contains("Netherlands", true) || combinedHint.contains("Amsterdam", true) || combinedHint.contains("🇳🇱") -> "NL"
            combinedHint.contains("GB", true) || combinedHint.contains("UK", true) || combinedHint.contains("London", true) || combinedHint.contains("🇬🇧") -> "GB"
            combinedHint.contains("FR", true) || combinedHint.contains("France", true) || combinedHint.contains("Paris", true) || combinedHint.contains("🇫🇷") -> "FR"
            combinedHint.contains("FI", true) || combinedHint.contains("Finland", true) || combinedHint.contains("Helsinki", true) || combinedHint.contains("🇫🇮") -> "FI"
            combinedHint.contains("JP", true) || combinedHint.contains("Japan", true) || combinedHint.contains("Tokyo", true) || combinedHint.contains("🇯🇵") -> "JP"
            combinedHint.contains("SG", true) || combinedHint.contains("Singapore", true) || combinedHint.contains("🇸🇬") -> "SG"
            combinedHint.contains("CA", true) || combinedHint.contains("Canada", true) || combinedHint.contains("🇨🇦") -> "CA"
            combinedHint.contains("CH", true) || combinedHint.contains("Switzerland", true) || combinedHint.contains("Zurich", true) || combinedHint.contains("🇨🇭") -> "CH"
            combinedHint.contains("TR", true) || combinedHint.contains("Turkey", true) || combinedHint.contains("🇹🇷") -> "TR"
            else -> "GL"
        }
        val guessedTz = when (guessedCountry) {
            "GB" -> "Europe/London"
            "DE", "NL", "FR", "CH" -> "Europe/Berlin"
            "FI", "TR" -> "Europe/Helsinki"
            "JP" -> "Asia/Tokyo"
            "SG" -> "Asia/Singapore"
            "US", "CA" -> "America/New_York"
            else -> "UTC"
        }
        val guessedCity = when (guessedCountry) {
            "GB" -> "London, UK"
            "DE" -> "Frankfurt, Germany"
            "NL" -> "Amsterdam, NL"
            "FR" -> "Paris, France"
            "FI" -> "Helsinki, Finland"
            "JP" -> "Tokyo, Japan"
            "SG" -> "Singapore"
            "CH" -> "Zurich, Switzerland"
            "US" -> "United States"
            "CA" -> "Canada"
            "TR" -> "Istanbul, Turkey"
            else -> "Global Node"
        }
        val cleanId = "node_${host.hashCode().toUInt()}_${port}_${protocol.name}_${uniqueSuffix.ifBlank { System.nanoTime().toString() }}"
        return VpnProxyServer(
            id = cleanId,
            name = remark.ifBlank { "${protocol.badge} • $host:$port" },
            protocol = protocol,
            host = host,
            port = port,
            exitIp = host,
            countryCode = guessedCountry,
            city = guessedCity,
            timezoneId = guessedTz,
            localeTag = if (guessedCountry == "JP") "ja-JP" else "en-US",
            latitude = 37.7749,
            longitude = -122.4194,
            latencyMs = 0,
            usernameOrUuid = userPart,
            passwordOrSecurity = securityParam,
            flow = flowParam,
            security = securityParam,
            sni = sniParam,
            pbk = pbkParam,
            sid = sidParam,
            fp = fpParam,
            network = networkParam,
            path = pathParam,
            hostHeader = hostHeaderParam,
            rawOutboundJson = rawOutboundJson
        )
    }
}

enum class MountEngineStatus {
    ACTIVE_LSPOSED,
    STANDALONE_USERSPACE,
    ROOT_FUSE_ATTACHED,
    INACTIVE
}

/**
 * Selectable launcher icon styles for Hollow when visible in the home launcher.
 * Supports Android 12+ dynamic wallpaper-reactive colors and Android 13+ monochrome themed icons.
 */
enum class HollowIconTheme(
    val label: String,
    val subtitle: String,
    val aliasClassName: String?
) {
    DYNAMIC_MATERIAL_YOU(
        label = "Phantom Shield",
        subtitle = "Armored cyber-phantom shield & neon-cyan H",
        aliasClassName = null
    ),
    CYBER_ECLIPSE(
        label = "Cyber Cyan",
        subtitle = "Obsidian & electric cyan portal",
        aliasClassName = "com.hollow.app.MainActivityCyberAlias"
    ),
    CRIMSON_VOID(
        label = "Crimson",
        subtitle = "Carbon black & crimson ring",
        aliasClassName = "com.hollow.app.MainActivityCrimsonAlias"
    ),
    OBSIDIAN_MINIMAL(
        label = "Minimal",
        subtitle = "Stealth monochrome titanium",
        aliasClassName = "com.hollow.app.MainActivityMinimalAlias"
    )
}
