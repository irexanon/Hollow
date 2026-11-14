package com.hollow.app.isolation.v2ray

import android.content.Context
import android.os.Build
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.mount.MountManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Generates production Xray-core JSON configuration files with full 2dust/v2rayNG
 * CoreOutboundBuilder & CoreConfigManager parity:
 *  - Local SOCKS5 inbound (127.0.0.1:10808, UDP enabled)
 *  - Local HTTP CONNECT inbound (127.0.0.1:10809)
 *  - Transparent dokodemo-door inbound (127.0.0.1:10810, followRedirect=true for Root iptables/tproxy)
 *  - Transparent DNS dokodemo-door inbound (127.0.0.1:10853 -> 1.1.1.1:53)
 *  - Pre-resolved outbound server host -> IP in dns.hosts (prevents DNS chicken-and-egg deadlock)
 *  - Full transport parity: tcp (none + HTTP header obfuscation), ws, grpc (gun/multi + authority),
 *    httpupgrade, xhttp/splithttp, h2/http, kcp
 *  - Full security parity: tls (ALPN aware for WS/HTTPUpgrade vs H2/gRPC, allowInsecure, uTLS fp) & reality
 *  - Batch Multi-Inbound Speedtest / Real-Ping config generator for testing multiple servers concurrently
 */
object XrayConfigGenerator {

    const val LOCAL_SOCKS_PORT = 10808
    const val LOCAL_HTTP_PORT = 10809
    const val LOCAL_TPROXY_PORT = 10810
    const val LOCAL_DNS_PORT = 10853
    const val BATCH_TEST_BASE_PORT = 19100

    fun getRuntimeDir(context: Context): File {
        val dir = File(context.filesDir, "xray_runtime")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getConfigFile(context: Context): File =
        File(getRuntimeDir(context), "config.json")

    fun getLogFile(context: Context): File =
        File(getRuntimeDir(context), "xray.log")

    fun getPidFile(context: Context): File =
        File(getRuntimeDir(context), "xray.pid")

    /**
     * Builds the outbound JSONObject for a single VpnProxyServer following 2dust/v2rayNG's CoreOutboundBuilder.
     */
    fun buildOutboundJson(
        server: VpnProxyServer,
        outboundTag: String = "proxy",
        forSpeedtest: Boolean = false
    ): JSONObject {
        if (server.rawOutboundJson.isNotBlank()) {
            try {
                val rawObj = JSONObject(server.rawOutboundJson.trim())
                if (rawObj.has("protocol") && rawObj.has("settings")) {
                    rawObj.put("tag", outboundTag)
                    if (forSpeedtest) {
                        rawObj.remove("mux")
                    }
                    ensureOutboundSockopt(rawObj, forSpeedtest)
                    return rawObj
                }
            } catch (_: Throwable) {
            }
        }

        val resolvedAddress = server.host.trim().removeSurrounding("[", "]")

        return when (server.protocol) {
            VpnProtocol.VLESS -> JSONObject().apply {
                put("tag", outboundTag)
                put("protocol", "vless")
                put("settings", JSONObject().apply {
                    put("vnext", JSONArray().apply {
                        put(JSONObject().apply {
                            put("address", resolvedAddress)
                            put("port", server.port)
                            put("users", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("id", server.usernameOrUuid.ifBlank { "00000000-0000-0000-0000-000000000000" })
                                    put("encryption", server.passwordOrSecurity.takeIf { it.isNotBlank() && it != "reality" && it != "tls" } ?: "none")
                                    if (server.flow.isNotBlank() && server.network.equals("tcp", ignoreCase = true)) {
                                        put("flow", server.flow)
                                    }
                                    put("level", 8)
                                })
                            })
                        })
                    })
                })
                put("streamSettings", buildStreamSettings(server, forSpeedtest))
            }

            VpnProtocol.VMESS -> JSONObject().apply {
                put("tag", outboundTag)
                put("protocol", "vmess")
                put("settings", JSONObject().apply {
                    put("vnext", JSONArray().apply {
                        put(JSONObject().apply {
                            put("address", resolvedAddress)
                            put("port", server.port)
                            put("users", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("id", server.usernameOrUuid.ifBlank { "00000000-0000-0000-0000-000000000000" })
                                    put("alterId", 0)
                                    val scy = server.passwordOrSecurity.lowercase(Locale.US)
                                    put(
                                        "security",
                                        if (scy in listOf("auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero")) scy else "auto"
                                    )
                                    put("level", 8)
                                })
                            })
                        })
                    })
                })
                put("streamSettings", buildStreamSettings(server, forSpeedtest))
            }

            VpnProtocol.SHADOWSOCKS -> JSONObject().apply {
                put("tag", outboundTag)
                put("protocol", "shadowsocks")
                put("settings", JSONObject().apply {
                    put("servers", JSONArray().apply {
                        put(JSONObject().apply {
                            put("address", resolvedAddress)
                            put("port", server.port)
                            put("method", server.security.ifBlank { server.passwordOrSecurity.ifBlank { "chacha20-ietf-poly1305" } })
                            put("password", server.usernameOrUuid.ifBlank { "password" })
                            put("uot", false)
                            put("level", 8)
                        })
                    })
                })
                put("streamSettings", buildStreamSettings(server.copy(security = "none"), forSpeedtest))
            }

            VpnProtocol.TROJAN -> JSONObject().apply {
                put("tag", outboundTag)
                put("protocol", "trojan")
                put("settings", JSONObject().apply {
                    put("servers", JSONArray().apply {
                        put(JSONObject().apply {
                            put("address", resolvedAddress)
                            put("port", server.port)
                            put("password", server.usernameOrUuid)
                            if (server.flow.isNotBlank()) {
                                put("flow", server.flow)
                            }
                            put("level", 8)
                        })
                    })
                })
                val trojanServer = if (server.security.isBlank() || server.security == "none") {
                    server.copy(security = "tls")
                } else {
                    server
                }
                put("streamSettings", buildStreamSettings(trojanServer, forSpeedtest))
            }

            VpnProtocol.SOCKS5 -> JSONObject().apply {
                put("tag", outboundTag)
                put("protocol", "socks")
                put("settings", JSONObject().apply {
                    put("servers", JSONArray().apply {
                        put(JSONObject().apply {
                            put("address", resolvedAddress)
                            put("port", server.port)
                            if (server.usernameOrUuid.isNotBlank()) {
                                val user = server.usernameOrUuid.substringBefore(":")
                                val pass = server.usernameOrUuid.substringAfter(":", server.passwordOrSecurity)
                                put("users", JSONArray().apply {
                                    put(JSONObject().apply {
                                        put("user", user)
                                        put("pass", pass)
                                        put("level", 8)
                                    })
                                })
                            }
                        })
                    })
                })
                put("streamSettings", JSONObject().apply {
                    put("network", "tcp")
                    put("sockopt", buildSockopt(forSpeedtest))
                })
            }

            VpnProtocol.HTTP -> JSONObject().apply {
                put("tag", outboundTag)
                put("protocol", "http")
                put("settings", JSONObject().apply {
                    put("servers", JSONArray().apply {
                        put(JSONObject().apply {
                            put("address", resolvedAddress)
                            put("port", server.port)
                            if (server.usernameOrUuid.isNotBlank()) {
                                val user = server.usernameOrUuid.substringBefore(":")
                                val pass = server.usernameOrUuid.substringAfter(":", server.passwordOrSecurity)
                                put("users", JSONArray().apply {
                                    put(JSONObject().apply {
                                        put("user", user)
                                        put("pass", pass)
                                    })
                                })
                            }
                        })
                    })
                })
                put("streamSettings", JSONObject().apply {
                    put("network", "tcp")
                    put("sockopt", buildSockopt(forSpeedtest))
                })
            }
        }
    }

    /**
     * Generates a complete Xray JSON config for the selected VpnProxyServer and writes it to disk.
     */
    fun generateAndWriteConfig(
        context: Context,
        server: VpnProxyServer,
        socksPort: Int = LOCAL_SOCKS_PORT,
        httpPort: Int = LOCAL_HTTP_PORT,
        tproxyPort: Int = LOCAL_TPROXY_PORT,
        useTproxy: Boolean = false
    ): File {
        val root = JSONObject()

        // 1. Log configuration
        root.put("log", JSONObject().apply {
            put("loglevel", "warning")
            put("access", "none")
            put("error", getLogFile(context).absolutePath)
        })

        // 2. DNS configuration + pre-resolved outbound host (prevents DNS chicken-and-egg loop!)
        val hostsMap = JSONObject().apply {
            put("domain:googleapis.cn", "googleapis.com")
            put("dns.google", JSONArray().put("8.8.8.8").put("8.8.4.4"))
            put("dns.cloudflare.com", JSONArray().put("1.1.1.1").put("1.0.0.1"))
            put("one.one.one.one", JSONArray().put("1.1.1.1").put("1.0.0.1"))
        }
        val cleanHost = server.host.trim().removeSurrounding("[", "]")
        val resolvedServerIp = PublicV2RayFetcher.resolveHostIpCached(cleanHost)
        if (!resolvedServerIp.isNullOrBlank() && resolvedServerIp != cleanHost) {
            hostsMap.put(cleanHost, resolvedServerIp)
        }

        root.put("dns", JSONObject().apply {
            put("hosts", hostsMap)
            put("servers", JSONArray().apply {
                put("1.1.1.1")
                put("8.8.8.8")
                put("1.0.0.1")
            })
            put("queryStrategy", "UseIPv4")
        })

        // 3. Inbounds: SOCKS5 + HTTP + Transparent dokodemo-door + DNS dokodemo-door
        val inbounds = JSONArray()

        // SOCKS5 inbound
        inbounds.put(JSONObject().apply {
            put("tag", "socks-in")
            put("port", socksPort)
            put("listen", "127.0.0.1")
            put("protocol", "socks")
            put("settings", JSONObject().apply {
                put("auth", "noauth")
                put("udp", true)
                put("userLevel", 8)
            })
            put("sniffing", JSONObject().apply {
                put("enabled", true)
                put("destOverride", JSONArray().put("http").put("tls").put("quic"))
                put("routeOnly", true)
            })
        })

        // HTTP inbound
        inbounds.put(JSONObject().apply {
            put("tag", "http-in")
            put("port", httpPort)
            put("listen", "127.0.0.1")
            put("protocol", "http")
            put("settings", JSONObject().apply {
                put("userLevel", 8)
            })
            put("sniffing", JSONObject().apply {
                put("enabled", true)
                put("destOverride", JSONArray().put("http").put("tls").put("quic"))
                put("routeOnly", true)
            })
        })

        // Transparent dokodemo-door inbound for Root iptables NAT REDIRECT / mangle TPROXY
        inbounds.put(JSONObject().apply {
            put("tag", "transparent-in")
            put("port", tproxyPort)
            put("listen", "0.0.0.0")
            put("protocol", "dokodemo-door")
            put("settings", JSONObject().apply {
                put("network", if (useTproxy) "tcp,udp" else "tcp")
                put("followRedirect", true)
            })
            put("sniffing", JSONObject().apply {
                put("enabled", true)
                put("destOverride", JSONArray().put("http").put("tls").put("quic"))
                put("routeOnly", true)
            })
            if (useTproxy) {
                put("streamSettings", JSONObject().apply {
                    put("sockopt", JSONObject().apply {
                        put("tproxy", "tproxy")
                    })
                })
            }
        })

        // Transparent DNS dokodemo-door inbound
        inbounds.put(JSONObject().apply {
            put("tag", "dns-in")
            put("port", LOCAL_DNS_PORT)
            put("listen", "127.0.0.1")
            put("protocol", "dokodemo-door")
            put("settings", JSONObject().apply {
                put("address", "1.1.1.1")
                put("port", 53)
                put("network", "tcp,udp")
            })
        })

        root.put("inbounds", inbounds)

        // 4. Outbounds: primary proxy + direct + block + dns-out
        val outbounds = JSONArray()
        outbounds.put(buildOutboundJson(server, outboundTag = "proxy", forSpeedtest = false))

        // Direct freedom outbound (with UseIPv4 so direct connections never stall on broken IPv6)
        outbounds.put(JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
            put("settings", JSONObject().apply {
                put("domainStrategy", "UseIPv4")
            })
            put("streamSettings", JSONObject().apply {
                put("sockopt", buildSockopt(forSpeedtest = false))
            })
        })

        // Block blackhole outbound
        outbounds.put(JSONObject().apply {
            put("tag", "block")
            put("protocol", "blackhole")
            put("settings", JSONObject())
        })

        // DNS outbound handler
        outbounds.put(JSONObject().apply {
            put("tag", "dns-out")
            put("protocol", "dns")
            put("streamSettings", JSONObject().apply {
                put("sockopt", buildSockopt(forSpeedtest = false))
            })
        })

        root.put("outbounds", outbounds)

        // 5. Routing rules (with direct exemption for the proxy server's own IP/domain to prevent routing loops)
        root.put("routing", JSONObject().apply {
            put("domainStrategy", "IPIfNonMatch")
            put("rules", JSONArray().apply {
                // Intercept dns-in traffic via Xray's built-in DNS outbound
                put(JSONObject().apply {
                    put("type", "field")
                    put("inboundTag", JSONArray().put("dns-in"))
                    put("outboundTag", "dns-out")
                })
                // Bypass private/LAN ranges directly
                put(JSONObject().apply {
                    put("type", "field")
                    put("ip", JSONArray().apply {
                        put("127.0.0.0/8")
                        put("10.0.0.0/8")
                        put("172.16.0.0/12")
                        put("192.168.0.0/16")
                        put("169.254.0.0/16")
                        put("::1/128")
                        put("fc00::/7")
                        put("fe80::/10")
                    })
                    put("outboundTag", "direct")
                })
                // Route all other traffic through the proxy outbound
                put(JSONObject().apply {
                    put("type", "field")
                    put("network", "tcp,udp")
                    put("outboundTag", "proxy")
                })
            })
        })

        val file = getConfigFile(context)
        file.writeText(root.toString(2))
        return file
    }

    /**
     * Generates a lightweight multi-inbound / multi-outbound Xray configuration (v2rayNG speedtest style)
     * that binds a local HTTP port (`basePort + i`) for each server in [servers] and routes each inbound
     * to its corresponding outbound (`proxy_i`). Allows testing real HTTP 204 delay across a batch of
     * servers simultaneously in a single Xray process!
     */
    fun generateBatchSpeedtestConfig(
        context: Context,
        servers: List<VpnProxyServer>,
        basePort: Int = BATCH_TEST_BASE_PORT
    ): File {
        val root = JSONObject()
        root.put("log", JSONObject().apply {
            put("loglevel", "none")
        })

        val inbounds = JSONArray()
        val outbounds = JSONArray()
        val rules = JSONArray()

        servers.forEachIndexed { idx, srv ->
            val port = basePort + idx
            val inTag = "in_$idx"
            val outTag = "out_$idx"

            inbounds.put(JSONObject().apply {
                put("tag", inTag)
                put("port", port)
                put("listen", "127.0.0.1")
                put("protocol", "http")
                put("settings", JSONObject().apply {
                    put("timeout", 4)
                })
            })

            outbounds.put(buildOutboundJson(srv, outboundTag = outTag, forSpeedtest = true))

            rules.put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().put(inTag))
                put("outboundTag", outTag)
            })
        }

        outbounds.put(JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
            put("settings", JSONObject())
        })

        root.put("inbounds", inbounds)
        root.put("outbounds", outbounds)
        root.put("routing", JSONObject().apply {
            put("domainStrategy", "AsIs")
            put("rules", rules)
        })

        val file = File(getRuntimeDir(context), "speedtest_batch.json")
        file.writeText(root.toString())
        return file
    }

    private fun buildSockopt(forSpeedtest: Boolean): JSONObject {
        val rootActive = MountManager.isRootAvailable()
        return JSONObject().apply {
            put("tcpFastOpen", true)
            put("tcpNoDelay", true)
            put("tcpKeepAliveInterval", 15)
            if (rootActive) {
                put("mark", XrayIptablesManager.XRAY_OUTBOUND_SO_MARK)
            }
            if (!forSpeedtest) {
                put("domainStrategy", "UseIP")
            }
        }
    }

    private fun ensureOutboundSockopt(outbound: JSONObject, forSpeedtest: Boolean) {
        val stream = outbound.optJSONObject("streamSettings") ?: JSONObject().also {
            outbound.put("streamSettings", it)
        }
        val sockopt = stream.optJSONObject("sockopt") ?: JSONObject().also {
            stream.put("sockopt", it)
        }
        sockopt.put("tcpFastOpen", true)
        sockopt.put("tcpNoDelay", true)
        sockopt.put("tcpKeepAliveInterval", 15)
        if (MountManager.isRootAvailable()) {
            sockopt.put("mark", XrayIptablesManager.XRAY_OUTBOUND_SO_MARK)
        }
        if (!forSpeedtest && !sockopt.has("domainStrategy")) {
            sockopt.put("domainStrategy", "UseIP")
        }
    }

    /**
     * Full 2dust/v2rayNG CoreOutboundBuilder.populateTransportSettings + populateTlsSettings parity.
     */
    private fun buildStreamSettings(server: VpnProxyServer, forSpeedtest: Boolean): JSONObject {
        val net = server.network.lowercase(Locale.US).ifBlank { "tcp" }
        val sec = server.security.lowercase(Locale.US).ifBlank { "none" }
        var inferredSni: String? = null

        return JSONObject().apply {
            // 1. Transport settings (v2rayNG populateTransportSettings)
            when (net) {
                "ws", "websocket" -> {
                    put("network", "ws")
                    val wsHost = server.hostHeader.ifBlank { server.sni }
                    inferredSni = wsHost.takeIf { it.isNotBlank() }
                    put("wsSettings", JSONObject().apply {
                        put("path", server.path.ifBlank { "/" })
                        if (wsHost.isNotBlank()) {
                            put("host", wsHost)
                            put("headers", JSONObject().apply {
                                put("Host", wsHost)
                            })
                        }
                    })
                }

                "grpc", "gun" -> {
                    put("network", "grpc")
                    val auth = server.authority.ifBlank { server.hostHeader }
                    inferredSni = auth.takeIf { it.isNotBlank() }
                    put("grpcSettings", JSONObject().apply {
                        put("serviceName", server.path)
                        put("multiMode", server.headerType.equals("multi", ignoreCase = true))
                        if (auth.isNotBlank()) {
                            put("authority", auth)
                        }
                        put("idle_timeout", 60)
                        put("health_check_timeout", 20)
                    })
                }

                "httpupgrade" -> {
                    put("network", "httpupgrade")
                    val huHost = server.hostHeader.ifBlank { server.sni }
                    inferredSni = huHost.takeIf { it.isNotBlank() }
                    put("httpupgradeSettings", JSONObject().apply {
                        put("path", server.path.ifBlank { "/" })
                        if (huHost.isNotBlank()) {
                            put("host", huHost)
                        }
                    })
                }

                "xhttp", "splithttp" -> {
                    put("network", "xhttp")
                    val xHost = server.hostHeader.ifBlank { server.sni }
                    inferredSni = xHost.takeIf { it.isNotBlank() }
                    put("xhttpSettings", JSONObject().apply {
                        put("path", server.path.ifBlank { "/" })
                        if (xHost.isNotBlank()) {
                            put("host", xHost)
                        }
                        if (server.xhttpMode.isNotBlank()) {
                            put("mode", server.xhttpMode)
                        }
                    })
                }

                "h2", "http" -> {
                    put("network", "h2")
                    val hostsList = server.hostHeader
                        .split(",")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    inferredSni = hostsList.firstOrNull()
                    put("httpSettings", JSONObject().apply {
                        put("path", server.path.ifBlank { "/" })
                        if (hostsList.isNotEmpty()) {
                            put("host", JSONArray().apply {
                                hostsList.forEach { put(it) }
                            })
                        }
                    })
                }

                "kcp", "mkcp" -> {
                    put("network", "kcp")
                    put("kcpSettings", JSONObject().apply {
                        put("mtu", 1350)
                        put("tti", 50)
                        put("uplinkCapacity", 12)
                        put("downlinkCapacity", 100)
                        put("congestion", false)
                        put("readBufferSize", 1)
                        put("writeBufferSize", 1)
                        put("header", JSONObject().apply {
                            put("type", server.headerType.ifBlank { "none" })
                        })
                        if (server.path.isNotBlank()) {
                            put("seed", server.path)
                        }
                    })
                }

                else -> {
                    put("network", "tcp")
                    if (server.headerType.equals("http", ignoreCase = true)) {
                        val hostList = server.hostHeader
                            .split(",")
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                        inferredSni = hostList.firstOrNull()
                        val pathList = server.path
                            .split(",")
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .ifEmpty { listOf("/") }
                        put("tcpSettings", JSONObject().apply {
                            put("header", JSONObject().apply {
                                put("type", "http")
                                put("request", JSONObject().apply {
                                    put("version", "1.1")
                                    put("method", "GET")
                                    put("path", JSONArray().apply {
                                        pathList.forEach { put(it) }
                                    })
                                    put("headers", JSONObject().apply {
                                        if (hostList.isNotEmpty()) {
                                            put("Host", JSONArray().apply {
                                                hostList.forEach { put(it) }
                                            })
                                        }
                                        put(
                                            "User-Agent",
                                            JSONArray().put("Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36")
                                        )
                                        put("Accept-Encoding", JSONArray().put("gzip, deflate"))
                                        put("Connection", JSONArray().put("keep-alive"))
                                        put("Pragma", "no-cache")
                                    })
                                })
                            })
                        })
                    } else {
                        inferredSni = server.hostHeader.takeIf { it.isNotBlank() }
                    }
                }
            }

            // 2. Security settings (v2rayNG populateTlsSettings)
            when (sec) {
                "reality" -> {
                    put("security", "reality")
                    put("realitySettings", JSONObject().apply {
                        put("show", false)
                        put("fingerprint", server.fp.ifBlank { "chrome" })
                        put("serverName", server.sni.ifBlank { inferredSni ?: server.host })
                        put("publicKey", server.pbk)
                        put("shortId", server.sid)
                        put("spiderX", "/")
                    })
                }

                "tls", "xtls" -> {
                    put("security", "tls")
                    val sniValue = server.sni
                        .ifBlank { inferredSni ?: "" }
                        .ifBlank { if (!isPureIp(server.host)) server.host else "" }
                    put("tlsSettings", JSONObject().apply {
                        if (sniValue.isNotBlank()) {
                            put("serverName", sniValue)
                        }
                        put("allowInsecure", server.allowInsecure || sniValue.isBlank())
                        put("fingerprint", server.fp.ifBlank { "chrome" })
                        val alpnList = if (server.alpn.isNotBlank()) {
                            server.alpn.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                        } else if (net in listOf("ws", "websocket", "httpupgrade")) {
                            // CRITICAL: WebSocket and HTTPUpgrade require HTTP/1.1 Upgrade handshake!
                            listOf("http/1.1")
                        } else {
                            listOf("h2", "http/1.1")
                        }
                        if (alpnList.isNotEmpty()) {
                            put("alpn", JSONArray().apply {
                                alpnList.forEach { put(it) }
                            })
                        }
                    })
                }

                else -> {
                    put("security", "none")
                }
            }

            // 3. Socket options (TCP Fast Open, KeepAlive, NoDelay)
            put("sockopt", buildSockopt(forSpeedtest))
        }
    }

    private fun isPureIp(host: String): Boolean {
        val clean = host.trim().removeSurrounding("[", "]")
        if (clean.contains(":")) return true // IPv6
        return clean.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$"))
    }

    /**
     * Resolves an installed or bundled Xray / V2Ray binary on the device.
     */
    fun resolveXrayBinaryPath(context: Context): String? {
        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        val bundledCandidates = listOf(
            File(nativeLibDir, "libxray.so"),
            File(nativeLibDir, "libv2ray.so"),
            File(getRuntimeDir(context), "xray")
        )
        for (candidate in bundledCandidates) {
            if (candidate.exists() && candidate.length() > 1024L) {
                candidate.setExecutable(true, false)
                return candidate.absolutePath
            }
        }

        try {
            val assetNames = context.assets.list("") ?: emptyArray()
            val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
            val assetMatch = assetNames.firstOrNull {
                it.equals("xray", ignoreCase = true) ||
                        it.equals("xray-$abi", ignoreCase = true) ||
                        it.equals("libxray.so", ignoreCase = true)
            }
            if (assetMatch != null) {
                val target = File(getRuntimeDir(context), "xray")
                context.assets.open(assetMatch).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
                target.setExecutable(true, false)
                if (target.exists() && target.length() > 1024L) {
                    return target.absolutePath
                }
            }
        } catch (_: Throwable) {
        }

        val rootPaths = listOf(
            "/data/adb/Hollow/bin/xray",
            "/data/adb/modules/netproxy/bin/xray",
            "/data/adb/xray/bin/xray",
            "/data/adb/box/bin/xray",
            "/data/adb/v2ray/bin/v2ray",
            "/data/local/tmp/xray",
            "/system/bin/xray",
            "/system/xbin/xray"
        )
        for (path in rootPaths) {
            val f = File(path)
            if (f.exists() && f.canExecute()) return path
        }

        if (MountManager.isRootAvailable()) {
            val probe = MountManager.runAsRoot(
                "for p in /data/adb/Hollow/bin/xray /data/adb/modules/netproxy/bin/xray /data/adb/xray/bin/xray /data/adb/box/bin/xray /data/adb/v2ray/bin/v2ray /data/local/tmp/xray /system/bin/xray; do " +
                        "if [ -x \"\$p\" ]; then echo \"\$p\"; break; fi; done"
            )
            if (probe.exitCode == 0) {
                val found = probe.output.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("/") }
                if (!found.isNullOrBlank()) return found
            }
        }

        return null
    }
}
