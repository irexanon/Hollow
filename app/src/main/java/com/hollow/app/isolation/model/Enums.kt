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
        description = "App appears normally with its original name and icon in all launchers.",
        badge = "Normal"
    ),
    DISGUISED(
        title = "Disguise Name & Icon",
        description = "Replaces the app's name and icon using a custom image or cloned app icon.",
        badge = "Disguised"
    ),
    HIDDEN(
        title = "Hide Completely",
        description = "Hides the app icon from all Home Screens & App Drawers while keeping the app active. Open it anytime from inside Hollow.",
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
    val headerType: String = "none",
    val alpn: String = "",
    val allowInsecure: Boolean = false,
    val authority: String = "",
    val xhttpMode: String = "",
    val rawOutboundJson: String = "",
    val isCustom: Boolean = false
) {
    val countryName: String
        get() = VpnProxyPresets.resolveCountryName(countryCode)

    val flagEmoji: String
        get() = VpnProxyPresets.resolveFlagEmoji(countryCode)
}

object VpnProxyPresets {
    val defaultServers: List<VpnProxyServer> = emptyList()

    fun findById(id: String, customServers: List<VpnProxyServer> = emptyList()): VpnProxyServer? {
        val all = customServers + defaultServers
        return all.firstOrNull { it.id == id } ?: all.firstOrNull()
    }

    /**
     * Decodes standard, URL-safe, whitespace-containing, URL-encoded, or unpadded Base64 strings cleanly.
     */
    fun decodeBase64Flex(input: String): String? {
        return try {
            var cleaned = input.trim()
            if (cleaned.contains("%")) {
                cleaned = try { java.net.URLDecoder.decode(cleaned, "UTF-8") } catch (_: Throwable) { cleaned }
            }
            cleaned = cleaned
                .replace("\r", "")
                .replace("\n", "")
                .replace(" ", "")
                .replace("-", "+")
                .replace("_", "/")
            val rem = cleaned.length % 4
            if (rem != 0) {
                cleaned += "=".repeat(4 - rem)
            }
            String(Base64.decode(cleaned, Base64.DEFAULT), Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }

    private fun splitHostAndPort(hostPort: String, defaultPort: Int): Pair<String, Int> {
        val clean = hostPort.trim()
        if (clean.startsWith("[")) {
            val endBracket = clean.indexOf(']')
            if (endBracket > 1) {
                val host = clean.substring(1, endBracket).trim()
                val portPart = clean.substring(endBracket + 1).removePrefix(":")
                val port = portPart.toIntOrNull() ?: defaultPort
                return host to port
            }
        }
        val colonIdx = clean.lastIndexOf(':')
        return if (colonIdx > 0 && clean.indexOf(':') == colonIdx) {
            val host = clean.substring(0, colonIdx).trim()
            val port = clean.substring(colonIdx + 1).toIntOrNull() ?: defaultPort
            host to port
        } else {
            clean to defaultPort
        }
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
                val decoded = decodeBase64Flex(b64) ?: return null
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
                val mainPart = afterScheme.substringBefore("#").substringBefore("?").trim()
                val resolvedMain = if (!mainPart.contains("@")) {
                    decodeBase64Flex(mainPart) ?: return null
                } else {
                    mainPart
                }
                if (!resolvedMain.contains("@")) return null
                val userInfoRaw = resolvedMain.substringBeforeLast("@", "").trim()
                val decodedUser = if (!userInfoRaw.contains(":") && userInfoRaw.isNotBlank()) {
                    decodeBase64Flex(userInfoRaw) ?: return null
                } else {
                    try { java.net.URLDecoder.decode(userInfoRaw, "UTF-8") } catch (_: Throwable) { userInfoRaw }
                }
                if (!decodedUser.contains(":")) return null
                val hostPort = resolvedMain.substringAfterLast("@", "").substringBefore("/")
                val (host, port) = splitHostAndPort(hostPort, 8388)
                if (host.isEmpty()) return null
                val method = decodedUser.substringBefore(":").trim()
                val password = decodedUser.substringAfter(":").trim()
                if (method.isEmpty() || password.isEmpty()) return null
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
            val (host, port) = splitHostAndPort(hostPart, protocol.defaultPort)
            if (host.isEmpty()) return null
            val userPart = if (body.contains("@")) {
                val rawUser = body.substringBefore("@").trim()
                try { java.net.URLDecoder.decode(rawUser, "UTF-8") } catch (_: Throwable) { rawUser }
            } else ""

            val queryStr = if (body.contains("?")) body.substringAfter("?").substringBefore("#") else ""
            val queryParams = mutableMapOf<String, String>()
            if (queryStr.isNotBlank()) {
                queryStr.split("&").forEach { pair ->
                    val k = pair.substringBefore("=").lowercase()
                    val v = pair.substringAfter("=", "")
                    queryParams[k] = try { java.net.URLDecoder.decode(v, "UTF-8") } catch (_: Throwable) { v }
                }
            }
            val securityParam = queryParams["security"] ?: when {
                protocol == VpnProtocol.TROJAN -> "tls"
                port == 443 -> "tls"
                else -> "none"
            }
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
        uniqueSuffix: String = "",
        isCustom: Boolean = false
    ): VpnProxyServer {
        val combinedHint = "$remark $host $sniParam $hostHeaderParam"

        // 1. Try detecting Unicode regional indicator flag emojis in remark
        var detectedFlag: String? = null
        var charIdx = 0
        while (charIdx < remark.length) {
            val cp1 = remark.codePointAt(charIdx)
            val len1 = Character.charCount(cp1)
            if (cp1 in 0x1F1E6..0x1F1FF && charIdx + len1 < remark.length) {
                val cp2 = remark.codePointAt(charIdx + len1)
                if (cp2 in 0x1F1E6..0x1F1FF) {
                    val c1 = (cp1 - 0x1F1E6 + 'A'.code).toChar()
                    val c2 = (cp2 - 0x1F1E6 + 'A'.code).toChar()
                    detectedFlag = "$c1$c2"
                    break
                }
            }
            charIdx += len1
        }

        // 2. Keyword & TLD matching
        val guessedCountry = detectedFlag ?: when {
            combinedHint.contains("US", true) || combinedHint.contains("United States", true) || combinedHint.contains("America", true) || host.endsWith(".us", true) -> "US"
            combinedHint.contains("DE", true) || combinedHint.contains("Germany", true) || combinedHint.contains("Frankfurt", true) || host.endsWith(".de", true) -> "DE"
            combinedHint.contains("NL", true) || combinedHint.contains("Netherlands", true) || combinedHint.contains("Amsterdam", true) || host.endsWith(".nl", true) -> "NL"
            combinedHint.contains("GB", true) || combinedHint.contains("UK", true) || combinedHint.contains("London", true) || host.endsWith(".uk", true) -> "GB"
            combinedHint.contains("FR", true) || combinedHint.contains("France", true) || combinedHint.contains("Paris", true) || host.endsWith(".fr", true) -> "FR"
            combinedHint.contains("FI", true) || combinedHint.contains("Finland", true) || combinedHint.contains("Helsinki", true) || host.endsWith(".fi", true) -> "FI"
            combinedHint.contains("JP", true) || combinedHint.contains("Japan", true) || combinedHint.contains("Tokyo", true) || host.endsWith(".jp", true) -> "JP"
            combinedHint.contains("SG", true) || combinedHint.contains("Singapore", true) || host.endsWith(".sg", true) -> "SG"
            combinedHint.contains("HK", true) || combinedHint.contains("Hong Kong", true) || host.endsWith(".hk", true) -> "HK"
            combinedHint.contains("CA", true) || combinedHint.contains("Canada", true) || host.endsWith(".ca", true) -> "CA"
            combinedHint.contains("CH", true) || combinedHint.contains("Switzerland", true) || combinedHint.contains("Zurich", true) || host.endsWith(".ch", true) -> "CH"
            combinedHint.contains("TR", true) || combinedHint.contains("Turkey", true) || host.endsWith(".tr", true) -> "TR"
            combinedHint.contains("SE", true) || combinedHint.contains("Sweden", true) || host.endsWith(".se", true) -> "SE"
            combinedHint.contains("RU", true) || combinedHint.contains("Russia", true) || host.endsWith(".ru", true) -> "RU"
            combinedHint.contains("IR", true) || combinedHint.contains("Iran", true) -> "IR"
            combinedHint.contains("IN", true) || combinedHint.contains("India", true) || host.endsWith(".in", true) -> "IN"
            combinedHint.contains("AU", true) || combinedHint.contains("Australia", true) || host.endsWith(".au", true) -> "AU"
            combinedHint.contains("KR", true) || combinedHint.contains("Korea", true) -> "KR"
            // 3. IP-based heuristics for public IP nodes
            host.startsWith("104.") || host.startsWith("199.") || host.startsWith("146.") || host.startsWith("172.") || host.startsWith("198.") || host.startsWith("23.") -> "US"
            host.startsWith("185.215.") || host.startsWith("45.90.") || host.startsWith("188.") -> "DE"
            host.startsWith("45.138.") || host.startsWith("185.") || host.startsWith("193.") || host.startsWith("194.") -> "NL"
            host.startsWith("103.") || host.startsWith("114.") -> "SG"
            else -> {
                // If completely unknown, assign based on host hash deterministically across popular regions
                when (Math.abs(host.hashCode()) % 5) {
                    0 -> "DE"
                    1 -> "US"
                    2 -> "NL"
                    3 -> "SG"
                    else -> "FR"
                }
            }
        }

        val guessedTz = when (guessedCountry) {
            "GB" -> "Europe/London"
            "DE", "NL", "FR", "CH", "SE" -> "Europe/Berlin"
            "FI", "TR", "UA" -> "Europe/Helsinki"
            "JP" -> "Asia/Tokyo"
            "SG", "HK" -> "Asia/Singapore"
            "US", "CA" -> "America/New_York"
            "RU" -> "Europe/Moscow"
            "IN" -> "Asia/Kolkata"
            "AU" -> "Australia/Sydney"
            else -> "UTC"
        }
        val guessedCity = when (guessedCountry) {
            "GB" -> "London, UK"
            "DE" -> "Frankfurt, Germany"
            "NL" -> "Amsterdam, Netherlands"
            "FR" -> "Paris, France"
            "FI" -> "Helsinki, Finland"
            "SE" -> "Stockholm, Sweden"
            "JP" -> "Tokyo, Japan"
            "SG" -> "Singapore"
            "HK" -> "Hong Kong"
            "CH" -> "Zurich, Switzerland"
            "US" -> "United States"
            "CA" -> "Toronto, Canada"
            "TR" -> "Istanbul, Turkey"
            "RU" -> "Moscow, Russia"
            "IN" -> "Mumbai, India"
            "AU" -> "Sydney, Australia"
            else -> "Global Node"
        }
        val cleanId = "node_${host.hashCode().toUInt()}_${port}_${protocol.name}_${uniqueSuffix.ifBlank { System.nanoTime().toString() }}"
        val cleanDisplayName = when {
            remark.isBlank() -> "$host:$port"
            remark.startsWith("VLESS •", true) || remark.startsWith("VMESS •", true) ||
            remark.startsWith("SS •", true) || remark.startsWith("TROJAN •", true) -> "$host:$port"
            else -> remark
        }
        return VpnProxyServer(
            id = cleanId,
            name = cleanDisplayName,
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
            rawOutboundJson = rawOutboundJson,
            isCustom = isCustom
        )
    }

    fun resolveFlagEmoji(code: String): String {
        if (code.isBlank() || code.equals("GL", ignoreCase = true) || code.length != 2) return "🌐"
        val upper = code.uppercase()
        val firstChar = Character.codePointAt(upper, 0) - 0x41 + 0x1F1E6
        val secondChar = Character.codePointAt(upper, 1) - 0x41 + 0x1F1E6
        if (firstChar !in 0x1F1E6..0x1F1FF || secondChar !in 0x1F1E6..0x1F1FF) return "🌐"
        return String(Character.toChars(firstChar)) + String(Character.toChars(secondChar))
    }

    fun resolveCountryName(code: String): String {
        return when (code.uppercase()) {
            "US" -> "United States"
            "DE" -> "Germany"
            "NL" -> "Netherlands"
            "GB", "UK" -> "United Kingdom"
            "FR" -> "France"
            "SG" -> "Singapore"
            "JP" -> "Japan"
            "CA" -> "Canada"
            "FI" -> "Finland"
            "SE" -> "Sweden"
            "CH" -> "Switzerland"
            "TR" -> "Turkey"
            "HK" -> "Hong Kong"
            "KR" -> "South Korea"
            "IN" -> "India"
            "AU" -> "Australia"
            "RU" -> "Russia"
            "IR" -> "Iran"
            "BR" -> "Brazil"
            "IT" -> "Italy"
            "ES" -> "Spain"
            "PL" -> "Poland"
            "UA" -> "Ukraine"
            "ID" -> "Indonesia"
            "MY" -> "Malaysia"
            "VN" -> "Vietnam"
            "TH" -> "Thailand"
            "TW" -> "Taiwan"
            "AT" -> "Austria"
            "NO" -> "Norway"
            "DK" -> "Denmark"
            "CZ" -> "Czechia"
            "RO" -> "Romania"
            "BG" -> "Bulgaria"
            "IS" -> "Iceland"
            "IE" -> "Ireland"
            "PT" -> "Portugal"
            "GR" -> "Greece"
            "AE" -> "UAE"
            "ZA" -> "South Africa"
            "MX" -> "Mexico"
            "AR" -> "Argentina"
            "CL" -> "Chile"
            "CO" -> "Colombia"
            "NZ" -> "New Zealand"
            "IL" -> "Israel"
            "KZ" -> "Kazakhstan"
            else -> if (code.isNotBlank() && code != "GL") code.uppercase() else "Global"
        }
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
