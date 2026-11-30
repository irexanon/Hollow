package com.hollow.app.isolation.v2ray

import android.content.Context
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.mount.MountManager
import com.hollow.app.isolation.util.ShellUtils
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Standard Xray-core v25/v26 JSON configuration builder and native binary locator.
 */
object XrayConfigGenerator {

    const val HOLLOW_API_PORT = 10815
    const val HOLLOW_DNS_PORT = 10853
    const val XRAY_OUTBOUND_SO_MARK = 255

    private val KNOWN_EXTERNAL_XRAY_PATHS = listOf(
        XrayBinaryDownloader.ROOT_XRAY_BIN,
        "/data/adb/modules/netproxy/bin/xray",
        "/data/adb/xray/xray",
        "/data/adb/modules/xray4magisk/xray",
        "/data/adb/modules/box4magisk/bin/xray",
        "/data/local/tmp/xray",
        "/system/bin/xray",
        "/system/xbin/xray"
    )

    // Note: Do NOT include 127.0.0.0/8 here! In NAT REDIRECT mode, redirected UDP/TCP packets
    // can appear with destination 127.0.0.1; routing them to "direct" causes Xray to loop packets back to itself.
    private val PRIVATE_CIDRS = listOf(
        "10.0.0.0/8",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "100.64.0.0/10",
        "169.254.0.0/16",
        "fc00::/7",
        "fe80::/10"
    )

    /**
     * Resolves the executable Xray binary from downloaded app storage, root /data/adb/hollow/bin/xray,
     * nativeLibraryDir, or external root module paths.
     */
    fun resolveXrayBinary(context: Context): File? {
        val downloaded = XrayBinaryDownloader.getLocalXrayFile(context)
        if (downloaded.exists() && downloaded.length() > 1024 * 100) {
            if (!downloaded.canExecute()) {
                try { downloaded.setExecutable(true, false) } catch (_: Throwable) {}
            }
            return downloaded
        }

        val nativeLibDir = context.applicationInfo?.nativeLibraryDir
        if (!nativeLibDir.isNullOrBlank()) {
            val bundled = File(nativeLibDir, "libxray.so")
            if (bundled.exists() && bundled.length() > 1024 * 100) {
                if (!bundled.canExecute()) {
                    try { bundled.setExecutable(true, false) } catch (_: Throwable) {}
                }
                return bundled
            }
        }

        return findExternalXrayBinary()
    }

    /**
     * Resolves the path to the Xray binary, including checking root-only `/data/adb` directories
     * that are not directly visible to non-root `File.exists()`.
     */
    fun resolveXrayBinaryPath(context: Context): String? {
        val qRootDir = ShellUtils.quoteSingle(XrayBinaryDownloader.ROOT_XRAY_DIR)
        val qRootBin = ShellUtils.quoteSingle(XrayBinaryDownloader.ROOT_XRAY_BIN)
        resolveXrayBinary(context)?.let { localFile ->
            // Prefer /data/adb/hollow/bin/xray when root is available to avoid Android 15 noexec on /data/user/0
            if (MountManager.isRootAvailable()) {
                val rootBinCheck = MountManager.runAsRoot("[ -x $qRootBin ] && echo 'OK'")
                if (rootBinCheck.output.contains("OK")) {
                    return XrayBinaryDownloader.ROOT_XRAY_BIN
                }
                // Copy local downloaded binary to root bin dir so it executes cleanly
                val srcDir = localFile.parentFile?.absolutePath ?: ""
                val qLocal = ShellUtils.quoteSingle(localFile.absolutePath)
                val qSrcGeoIp = ShellUtils.quoteSingle("$srcDir/geoip.dat")
                val qDstGeoIp = ShellUtils.quoteSingle("${XrayBinaryDownloader.ROOT_XRAY_DIR}/geoip.dat")
                val qSrcGeoSite = ShellUtils.quoteSingle("$srcDir/geosite.dat")
                val qDstGeoSite = ShellUtils.quoteSingle("${XrayBinaryDownloader.ROOT_XRAY_DIR}/geosite.dat")
                MountManager.runAsRoot(
                    """
                    mkdir -p $qRootDir
                    cp -f $qLocal $qRootBin
                    [ -f $qSrcGeoIp ] && cp -f $qSrcGeoIp $qDstGeoIp
                    [ -f $qSrcGeoSite ] && cp -f $qSrcGeoSite $qDstGeoSite
                    chmod 755 $qRootBin
                    chcon u:object_r:system_file:s0 $qRootBin 2>/dev/null || true
                    """.trimIndent()
                )
                val verifyCopy = MountManager.runAsRoot("[ -x $qRootBin ] && echo 'OK'")
                if (verifyCopy.output.contains("OK")) {
                    return XrayBinaryDownloader.ROOT_XRAY_BIN
                }
            }
            return localFile.absolutePath
        }

        if (MountManager.isRootAvailable()) {
            for (path in KNOWN_EXTERNAL_XRAY_PATHS) {
                val qPath = ShellUtils.quoteSingle(path)
                val res = MountManager.runAsRoot("[ -x $qPath ] && echo 'FOUND'")
                if (res.output.contains("FOUND")) {
                    return path
                }
            }
        }
        return null
    }

    /**
     * Checks if an external Xray executable binary is present and readable in normal userspace.
     */
    fun findExternalXrayBinary(): File? {
        for (path in KNOWN_EXTERNAL_XRAY_PATHS) {
            val f = File(path)
            if (f.exists() && f.canExecute()) {
                return f
            }
        }
        return null
    }

    /**
     * Generates a complete, standalone Xray JSON configuration string matching the selected server.
     */
    fun generateConfigJson(
        server: VpnProxyServer,
        useTproxy: Boolean = false,
        disableIpv6: Boolean = false,
        redirectPort: Int = XrayIptablesManager.HOLLOW_REDIRECT_PORT,
        socksPort: Int = XrayIptablesManager.HOLLOW_SOCKS_PORT,
        httpPort: Int = XrayIptablesManager.HOLLOW_HTTP_PORT,
        dnsPort: Int = HOLLOW_DNS_PORT,
        apiPort: Int = HOLLOW_API_PORT
    ): String {
        val dnsStrategy = if (disableIpv6) "UseIPv4" else "UseIP"
        val root = JSONObject()

        // 1. Log configuration
        root.put("log", JSONObject().apply {
            put("loglevel", "warning")
        })

        // 2. Built-in DNS resolver (used strictly for Xray's own server hostname resolution via direct outbound,
        // preventing UDP DNS deadlocks on TCP-only proxies; app DNS on port 53 uses dns-in -> dns-out TCP over proxy)
        root.put("dns", JSONObject().apply {
            put("tag", "dns-internal")
            put("servers", JSONArray().apply {
                if (!isIpLiteral(server.host)) {
                    put(JSONObject().apply {
                        put("address", "localhost")
                        put("domains", JSONArray().apply {
                            put("full:${server.host}")
                        })
                    })
                }
                put("tcp+local://1.1.1.1")
                put("tcp+local://8.8.8.8")
                put("localhost")
            })
            put("queryStrategy", dnsStrategy)
        })

        // 3. Stats + API + Policy for live byte counters
        root.put("stats", JSONObject())
        root.put("api", JSONObject().apply {
            put("tag", "api")
            put("listen", "127.0.0.1:$apiPort")
            put("services", JSONArray().apply {
                put("StatsService")
                put("HandlerService")
                put("LoggerService")
            })
        })
        root.put("policy", JSONObject().apply {
            put("system", JSONObject().apply {
                put("statsInboundUplink", true)
                put("statsInboundDownlink", true)
                put("statsOutboundUplink", true)
                put("statsOutboundDownlink", true)
            })
        })

        // 4. Inbounds
        val inbounds = JSONArray()

        // Inbound 1: Transparent Redirect / TPROXY (Dokodemo-door) for root iptables
        val redirectInbound = JSONObject().apply {
            put("tag", "transparent-in")
            put("port", redirectPort)
            put("listen", "0.0.0.0")
            put("protocol", "dokodemo-door")
            put("settings", JSONObject().apply {
                put("network", "tcp,udp")
                put("followRedirect", true)
            })
            put("sniffing", JSONObject().apply {
                put("enabled", true)
                put("destOverride", JSONArray().apply {
                    put("http")
                    put("tls")
                    put("quic")
                })
                put("routeOnly", false)
            })
            if (useTproxy) {
                put("streamSettings", JSONObject().apply {
                    put("sockopt", JSONObject().apply {
                        put("tproxy", "tproxy")
                    })
                })
            }
        }
        inbounds.put(redirectInbound)

        // Inbound 2: Dedicated DNS Relay (Dokodemo-door -> 8.8.8.8:53)
        // Solves UDP NAT REDIRECT losing original destination IP on port 53!
        val dnsInbound = JSONObject().apply {
            put("tag", "dns-in")
            put("port", dnsPort)
            put("listen", "127.0.0.1")
            put("protocol", "dokodemo-door")
            put("settings", JSONObject().apply {
                put("address", "8.8.8.8")
                put("port", 53)
                put("network", "tcp,udp")
            })
        }
        inbounds.put(dnsInbound)

        // Inbound 3: Local SOCKS5
        val socksInbound = JSONObject().apply {
            put("tag", "socks-in")
            put("port", socksPort)
            put("listen", "127.0.0.1")
            put("protocol", "socks")
            put("settings", JSONObject().apply {
                put("auth", "noauth")
                put("udp", true)
            })
            put("sniffing", JSONObject().apply {
                put("enabled", true)
                put("destOverride", JSONArray().apply {
                    put("http")
                    put("tls")
                    put("quic")
                })
            })
        }
        inbounds.put(socksInbound)

        // Inbound 4: Local HTTP CONNECT
        val httpInbound = JSONObject().apply {
            put("tag", "http-in")
            put("port", httpPort)
            put("listen", "127.0.0.1")
            put("protocol", "http")
            put("sniffing", JSONObject().apply {
                put("enabled", true)
                put("destOverride", JSONArray().apply {
                    put("http")
                    put("tls")
                    put("quic")
                })
            })
        }
        inbounds.put(httpInbound)

        root.put("inbounds", inbounds)

        // 5. Outbounds
        // CRITICAL ANDROID KERNEL RULE (NetProxy Architecture):
        // Do NOT set sockopt.mark on outbounds! Android's netd stores the active network ID (netId)
        // in the socket's SO_MARK. Overwriting SO_MARK breaks outbound routing on Android.
        // Instead, Xray runs under GID 3005 (setuidgid 0:3005) and iptables bypasses --gid-owner 3005.
        val outbounds = JSONArray()
        val proxyOutbound = buildProxyOutbound(server)
        outbounds.put(proxyOutbound)

        // DNS outbound (converts UDP port 53 queries into TCP DNS queries routed through "proxy")
        outbounds.put(JSONObject().apply {
            put("tag", "dns-out")
            put("protocol", "dns")
            put("settings", JSONObject().apply {
                put("network", "tcp")
                put("address", "8.8.8.8")
                put("port", 53)
            })
        })

        // Direct outbound
        outbounds.put(JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
            put("settings", JSONObject().apply {
                put("domainStrategy", dnsStrategy)
            })
        })

        // Block outbound
        outbounds.put(JSONObject().apply {
            put("tag", "block")
            put("protocol", "blackhole")
            put("settings", JSONObject().apply {
                put("response", JSONObject().apply { put("type", "none") })
            })
        })

        root.put("outbounds", outbounds)

        // 6. Routing (AsIs prevents blocking every domain connection on UDP DNS over TCP-only proxies)
        val routing = JSONObject().apply {
            put("domainStrategy", "AsIs")
            val rules = JSONArray()
            // Keep Xray's own internal DNS queries direct so resolving proxy server hostnames never deadlocks
            rules.put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().apply { put("dns-internal") })
                put("outboundTag", "direct")
            })
            // Route hijacked DNS traffic from any inbound to dns-out (which resolves via TCP:53 over proxy)
            rules.put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().apply {
                    put("dns-in")
                    put("transparent-in")
                    put("socks-in")
                    put("http-in")
                })
                put("port", 53)
                put("outboundTag", "dns-out")
            })
            rules.put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().apply { put("dns-in") })
                put("outboundTag", "dns-out")
            })
            // Route private LAN subnets directly
            rules.put(JSONObject().apply {
                put("type", "field")
                put("outboundTag", "direct")
                put("ip", JSONArray().apply {
                    PRIVATE_CIDRS.forEach { put(it) }
                })
            })
            // Default: everything else (including dns-out's upstream 8.8.8.8:53 TCP connection) goes through "proxy"
            put("rules", rules)
        }
        root.put("routing", routing)

        return root.toString(2)
    }

    private fun isIpLiteral(host: String): Boolean {
        val trimmed = host.trim().removePrefix("[").removeSuffix("]")
        if (trimmed.contains(":")) return true // IPv6 literal
        val parts = trimmed.split(".")
        return parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }
    }

    /**
     * Normalizes Shadowsocks cipher names to Xray-core v25/v26 supported values,
     * returning null if the cipher is legacy/unsupported by Xray.
     */
    fun normalizeShadowsocksMethod(raw: String): String? {
        val m = raw.trim().lowercase()
        if (m.isEmpty()) return null
        return when (m) {
            "aes-128-gcm", "aead_aes_128_gcm" -> "aes-128-gcm"
            "aes-256-gcm", "aead_aes_256_gcm" -> "aes-256-gcm"
            "chacha20-poly1305", "chacha20-ietf-poly1305", "aead_chacha20_poly1305" -> "chacha20-ietf-poly1305"
            "xchacha20-poly1305", "xchacha20-ietf-poly1305" -> "xchacha20-ietf-poly1305"
            "2022-blake3-aes-128-gcm",
            "2022-blake3-aes-256-gcm",
            "2022-blake3-chacha20-poly1305",
            "none", "plain" -> m
            else -> null
        }
    }

    private fun sanitizeRawOutbound(rawObj: JSONObject, serverAllowInsecure: Boolean): JSONObject {
        rawObj.put("tag", "proxy")
        // Remove broken dialerProxy / proxySettings chains referencing missing outbound tags
        rawObj.remove("proxySettings")
        val stream = rawObj.optJSONObject("streamSettings")
        if (stream != null) {
            stream.optJSONObject("sockopt")?.let { sockopt ->
                // Never overwrite Android netd SO_MARK or bind missing interfaces/dialerProxies
                sockopt.remove("mark")
                sockopt.remove("tproxy")
                sockopt.remove("interface")
                sockopt.remove("dialerProxy")
                if (sockopt.length() == 0) {
                    stream.remove("sockopt")
                }
            }
            stream.optJSONObject("tlsSettings")?.let { tls ->
                if (serverAllowInsecure) {
                    tls.put("allowInsecure", true)
                } else if (!tls.has("allowInsecure")) {
                    tls.put("allowInsecure", false)
                }
            }
        }
        return rawObj
    }

    fun buildProxyOutbound(server: VpnProxyServer): JSONObject {
        if (server.rawOutboundJson.isNotBlank()) {
            try {
                return sanitizeRawOutbound(JSONObject(server.rawOutboundJson), server.allowInsecure)
            } catch (_: Throwable) {
            }
        }

        val proxyOutbound = JSONObject()
        proxyOutbound.put("tag", "proxy")

        when (server.protocol) {
            VpnProtocol.VLESS -> {
                proxyOutbound.put("protocol", "vless")
                val vnext = JSONArray()
                val serverNode = JSONObject().apply {
                    put("address", server.host)
                    put("port", server.port)
                    val userObj = JSONObject().apply {
                        put("id", server.usernameOrUuid)
                        put("encryption", "none")
                        if (server.flow.isNotBlank()) {
                            put("flow", server.flow)
                        }
                    }
                    put("users", JSONArray().apply { put(userObj) })
                }
                vnext.put(serverNode)
                proxyOutbound.put("settings", JSONObject().apply { put("vnext", vnext) })
                proxyOutbound.put("streamSettings", buildStreamSettings(server))
            }
            VpnProtocol.VMESS -> {
                proxyOutbound.put("protocol", "vmess")
                val vnext = JSONArray()
                val serverNode = JSONObject().apply {
                    put("address", server.host)
                    put("port", server.port)
                    put("users", JSONArray().apply {
                        put(JSONObject().apply {
                            put("id", server.usernameOrUuid)
                            put("alterId", 0)
                            put("security", "auto")
                        })
                    })
                }
                vnext.put(serverNode)
                proxyOutbound.put("settings", JSONObject().apply { put("vnext", vnext) })
                proxyOutbound.put("streamSettings", buildStreamSettings(server))
            }
            VpnProtocol.TROJAN -> {
                proxyOutbound.put("protocol", "trojan")
                val servers = JSONArray()
                servers.put(JSONObject().apply {
                    put("address", server.host)
                    put("port", server.port)
                    put("password", server.usernameOrUuid)
                })
                proxyOutbound.put("settings", JSONObject().apply { put("servers", servers) })
                proxyOutbound.put("streamSettings", buildStreamSettings(server, defaultTls = true))
            }
            VpnProtocol.SHADOWSOCKS -> {
                proxyOutbound.put("protocol", "shadowsocks")
                val servers = JSONArray()
                val method = normalizeShadowsocksMethod(server.security)
                    ?: normalizeShadowsocksMethod(server.passwordOrSecurity)
                    ?: "chacha20-ietf-poly1305"
                servers.put(JSONObject().apply {
                    put("address", server.host)
                    put("port", server.port)
                    put("method", method)
                    put("password", server.usernameOrUuid.ifBlank { server.passwordOrSecurity })
                })
                proxyOutbound.put("settings", JSONObject().apply { put("servers", servers) })
            }
            VpnProtocol.SOCKS5 -> {
                proxyOutbound.put("protocol", "socks")
                val servers = JSONArray()
                servers.put(JSONObject().apply {
                    put("address", server.host)
                    put("port", server.port)
                    resolveSocksHttpCredentials(server)?.let { (user, pass) ->
                        put("users", JSONArray().apply {
                            put(JSONObject().apply {
                                put("user", user)
                                put("pass", pass)
                            })
                        })
                    }
                })
                proxyOutbound.put("settings", JSONObject().apply { put("servers", servers) })
            }
            VpnProtocol.HTTP -> {
                proxyOutbound.put("protocol", "http")
                val servers = JSONArray()
                servers.put(JSONObject().apply {
                    put("address", server.host)
                    put("port", server.port)
                    resolveSocksHttpCredentials(server)?.let { (user, pass) ->
                        put("users", JSONArray().apply {
                            put(JSONObject().apply {
                                put("user", user)
                                put("pass", pass)
                            })
                        })
                    }
                })
                proxyOutbound.put("settings", JSONObject().apply { put("servers", servers) })
            }
        }
        return proxyOutbound
    }

    internal fun resolveSocksHttpCredentials(server: VpnProxyServer): Pair<String, String>? {
        val rawUser = server.usernameOrUuid.trim()
        if (rawUser.isBlank()) return null
        val rawPass = server.passwordOrSecurity.trim()
        return if (rawUser.contains(":")) {
            rawUser.substringBefore(":") to rawUser.substringAfter(":")
        } else {
            val pass = if (
                rawPass.equals("auto", ignoreCase = true) ||
                rawPass.equals("none", ignoreCase = true) ||
                rawPass.equals("tls", ignoreCase = true)
            ) "" else rawPass
            rawUser to pass
        }
    }

    private fun buildStreamSettings(server: VpnProxyServer, defaultTls: Boolean = false): JSONObject {
        val net = server.network.lowercase().ifBlank { "tcp" }
        val explicitSecurity = server.security.trim().lowercase()
        val isReality = explicitSecurity == "reality" ||
                server.passwordOrSecurity.equals("reality", true) ||
                server.pbk.isNotBlank()
        val isExplicitNone = explicitSecurity == "none"
        val isTls = !isReality && !isExplicitNone && (
            explicitSecurity == "tls" ||
                defaultTls ||
                (explicitSecurity.isBlank() && server.port == 443)
            )

        return JSONObject().apply {
            put("network", net)
            when {
                isReality -> {
                    put("security", "reality")
                    put("realitySettings", JSONObject().apply {
                        put("show", false)
                        put("fingerprint", server.fp.ifBlank { "chrome" })
                        put("serverName", server.sni.ifBlank { server.host })
                        put("publicKey", server.pbk)
                        put("shortId", server.sid)
                        put("spiderX", "")
                    })
                }
                isTls -> {
                    put("security", "tls")
                    put("tlsSettings", JSONObject().apply {
                        put("serverName", server.sni.ifBlank { server.hostHeader.ifBlank { server.host } })
                        put("allowInsecure", server.allowInsecure)
                        if (server.fp.isNotBlank()) {
                            put("fingerprint", server.fp)
                        }
                    })
                }
                else -> {
                    put("security", "none")
                }
            }

            when (net) {
                "ws" -> {
                    put("wsSettings", JSONObject().apply {
                        put("path", server.path.ifBlank { "/" })
                        val hostHdr = server.hostHeader.ifBlank { server.sni }
                        if (hostHdr.isNotBlank()) {
                            put("headers", JSONObject().apply {
                                put("Host", hostHdr)
                            })
                        }
                    })
                }
                "grpc" -> {
                    put("grpcSettings", JSONObject().apply {
                        put("serviceName", server.path)
                    })
                }
                "httpupgrade" -> {
                    put("httpupgradeSettings", JSONObject().apply {
                        put("path", server.path.ifBlank { "/" })
                        if (server.hostHeader.isNotBlank()) {
                            put("host", server.hostHeader)
                        }
                    })
                }
                "xhttp" -> {
                    put("xhttpSettings", JSONObject().apply {
                        put("path", server.path.ifBlank { "/" })
                        if (server.hostHeader.isNotBlank()) {
                            put("host", server.hostHeader)
                        }
                    })
                }
                "splithttp" -> {
                    put("splithttpSettings", JSONObject().apply {
                        put("path", server.path.ifBlank { "/" })
                        if (server.hostHeader.isNotBlank()) {
                            put("host", server.hostHeader)
                        }
                    })
                }
                "h2", "http" -> {
                    put("httpSettings", JSONObject().apply {
                        put("path", server.path.ifBlank { "/" })
                        val hostHdr = server.hostHeader.ifBlank { server.sni }
                        if (hostHdr.isNotBlank()) {
                            put("host", JSONArray().apply { put(hostHdr) })
                        }
                    })
                }
            }
        }
    }

    /**
     * Writes generated config file to private files directory.
     */
    fun saveConfigFile(
        context: Context,
        server: VpnProxyServer,
        useTproxy: Boolean = false,
        disableIpv6: Boolean = false
    ): File {
        val dir = File(context.filesDir, "xray").apply { mkdirs() }
        val configFile = File(dir, "config.json")
        configFile.writeText(generateConfigJson(server, useTproxy = useTproxy, disableIpv6 = disableIpv6))
        return configFile
    }
}
