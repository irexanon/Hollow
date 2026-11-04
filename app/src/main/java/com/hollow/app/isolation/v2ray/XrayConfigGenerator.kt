package com.hollow.app.isolation.v2ray

import android.content.Context
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.mount.MountManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Standard Xray-core v25/v26 JSON configuration builder and native binary locator.
 */
object XrayConfigGenerator {

    const val HOLLOW_API_PORT = 10815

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

    private val PRIVATE_CIDRS = listOf(
        "10.0.0.0/8",
        "127.0.0.0/8",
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
        resolveXrayBinary(context)?.let { localFile ->
            // Prefer /data/adb/hollow/bin/xray when root is available to avoid Android 15 noexec on /data/user/0
            if (MountManager.isRootAvailable()) {
                val rootBinCheck = MountManager.runAsRoot("[ -x '${XrayBinaryDownloader.ROOT_XRAY_BIN}' ] && echo 'OK'")
                if (rootBinCheck.output.contains("OK")) {
                    return XrayBinaryDownloader.ROOT_XRAY_BIN
                }
                // Copy local downloaded binary to root bin dir so it executes cleanly
                val srcDir = localFile.parentFile?.absolutePath ?: ""
                MountManager.runAsRoot(
                    """
                    mkdir -p ${XrayBinaryDownloader.ROOT_XRAY_DIR}
                    cp -f "${localFile.absolutePath}" "${XrayBinaryDownloader.ROOT_XRAY_BIN}"
                    [ -f "$srcDir/geoip.dat" ] && cp -f "$srcDir/geoip.dat" "${XrayBinaryDownloader.ROOT_XRAY_DIR}/geoip.dat"
                    [ -f "$srcDir/geosite.dat" ] && cp -f "$srcDir/geosite.dat" "${XrayBinaryDownloader.ROOT_XRAY_DIR}/geosite.dat"
                    chmod 755 "${XrayBinaryDownloader.ROOT_XRAY_BIN}"
                    chcon u:object_r:system_file:s0 "${XrayBinaryDownloader.ROOT_XRAY_BIN}" 2>/dev/null || true
                    """.trimIndent()
                )
                val verifyCopy = MountManager.runAsRoot("[ -x '${XrayBinaryDownloader.ROOT_XRAY_BIN}' ] && echo 'OK'")
                if (verifyCopy.output.contains("OK")) {
                    return XrayBinaryDownloader.ROOT_XRAY_BIN
                }
            }
            return localFile.absolutePath
        }

        if (MountManager.isRootAvailable()) {
            for (path in KNOWN_EXTERNAL_XRAY_PATHS) {
                val res = MountManager.runAsRoot("[ -x '$path' ] && echo 'FOUND'")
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
        redirectPort: Int = XrayIptablesManager.HOLLOW_REDIRECT_PORT,
        socksPort: Int = XrayIptablesManager.HOLLOW_SOCKS_PORT,
        httpPort: Int = XrayIptablesManager.HOLLOW_HTTP_PORT,
        apiPort: Int = HOLLOW_API_PORT
    ): String {
        val root = JSONObject()

        // 1. Log configuration
        root.put("log", JSONObject().apply {
            put("loglevel", "warning")
        })

        // 2. Stats + API + Policy for live byte counters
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

        // 3. Inbounds
        val inbounds = JSONArray()

        // Inbound: Transparent Redirect / TPROXY (Dokodemo-door) for root iptables
        val redirectInbound = JSONObject().apply {
            put("tag", "transparent-in")
            put("port", redirectPort)
            put("listen", if (useTproxy) "0.0.0.0" else "127.0.0.1")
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

        // Inbound: Local SOCKS5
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

        // Inbound: Local HTTP CONNECT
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

        // 4. Outbounds
        val outbounds = JSONArray()
        val proxyOutbound = buildProxyOutbound(server)
        outbounds.put(proxyOutbound)

        // Direct outbound
        outbounds.put(JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
            put("settings", JSONObject())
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

        // 5. Routing (Standalone RFC 1918 & loopback CIDRs — no external geoip.dat required)
        val routing = JSONObject().apply {
            put("domainStrategy", "IPIfNonMatch")
            val rules = JSONArray()
            rules.put(JSONObject().apply {
                put("type", "field")
                put("outboundTag", "direct")
                put("ip", JSONArray().apply {
                    PRIVATE_CIDRS.forEach { put(it) }
                })
            })
            put("rules", rules)
        }
        root.put("routing", routing)

        return root.toString(2)
    }

    private fun buildProxyOutbound(server: VpnProxyServer): JSONObject {
        if (server.rawOutboundJson.isNotBlank()) {
            try {
                return JSONObject(server.rawOutboundJson).apply {
                    put("tag", "proxy")
                }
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
                val validMethods = setOf(
                    "aes-128-gcm", "aes-256-gcm", "chacha20-poly1305",
                    "chacha20-ietf-poly1305", "xchacha20-poly1305",
                    "xchacha20-ietf-poly1305", "2022-blake3-aes-128-gcm",
                    "2022-blake3-aes-256-gcm", "2022-blake3-chacha20-poly1305", "none", "plain"
                )
                val method = if (server.security.lowercase() in validMethods) {
                    server.security.lowercase()
                } else {
                    "chacha20-ietf-poly1305"
                }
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
                })
                proxyOutbound.put("settings", JSONObject().apply { put("servers", servers) })
            }
            VpnProtocol.HTTP -> {
                proxyOutbound.put("protocol", "http")
                val servers = JSONArray()
                servers.put(JSONObject().apply {
                    put("address", server.host)
                    put("port", server.port)
                })
                proxyOutbound.put("settings", JSONObject().apply { put("servers", servers) })
            }
        }
        return proxyOutbound
    }

    private fun buildStreamSettings(server: VpnProxyServer, defaultTls: Boolean = false): JSONObject {
        val net = server.network.lowercase().ifBlank { "tcp" }
        val isReality = server.security.equals("reality", true) ||
                server.passwordOrSecurity.equals("reality", true) ||
                server.pbk.isNotBlank()
        val isTls = !isReality && (defaultTls || server.security.equals("tls", true) || server.port == 443)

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
                        put("allowInsecure", false)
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
                        if (server.hostHeader.isNotBlank() || server.sni.isNotBlank()) {
                            put("headers", JSONObject().apply {
                                put("Host", server.hostHeader.ifBlank { server.sni })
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
            }
        }
    }

    /**
     * Writes generated config file to private files directory.
     */
    fun saveConfigFile(context: Context, server: VpnProxyServer, useTproxy: Boolean = false): File {
        val dir = File(context.filesDir, "xray").apply { mkdirs() }
        val configFile = File(dir, "config.json")
        configFile.writeText(generateConfigJson(server, useTproxy = useTproxy))
        return configFile
    }
}
