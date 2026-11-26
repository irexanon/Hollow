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
        dnsPort: Int = HOLLOW_DNS_PORT,
        apiPort: Int = HOLLOW_API_PORT
    ): String {
        val root = JSONObject()

        // 1. Log configuration
        root.put("log", JSONObject().apply {
            put("loglevel", "warning")
        })

        // 2. Built-in DNS resolver, modelled on NetProxy-Magisk v6.0.1 (02_dns.json).
        // DNS is sent THROUGH the proxy outbound, and many VLESS/VMess-over-WebSocket (CDN-fronted) servers do
        // not carry UDP, so plain UDP DNS hangs even though the server is healthy. Like NetProxy we use DoH
        // (TCP/443, works on every proxy that carries TCP) and pin the DoH hostnames in "hosts" so resolving
        // the resolver never needs DNS itself. dns.google goes first: CDN worker proxies often cannot reach
        // Cloudflare-hosted IPs, so cloudflare-dns.com is the second choice, plain DNS-over-TCP the last.
        root.put("dns", JSONObject().apply {
            put("hosts", JSONObject().apply {
                put("dns.google", JSONArray().apply { put("8.8.8.8"); put("8.8.4.4") })
                put("one.one.one.one", JSONArray().apply { put("1.1.1.1"); put("1.0.0.1") })
                put("cloudflare-dns.com", JSONArray().apply { put("104.16.249.249"); put("104.16.248.249") })
                put("dns.cloudflare.com", JSONArray().apply { put("104.16.132.229"); put("104.16.133.229") })
                put("dns.quad9.net", JSONArray().apply { put("9.9.9.9"); put("149.112.112.112") })
            })
            put("servers", JSONArray().apply {
                put("https://dns.google/dns-query")
                put("https://cloudflare-dns.com/dns-query")
                put("tcp://8.8.8.8")
            })
            put("queryStrategy", "UseIPv4")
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

        // DNS outbound with NO forwarder settings (NetProxy 04_outbounds.json): hijacked port-53 queries are
        // answered by the built-in resolver above (DoH through "proxy") instead of being re-sent as raw
        // DNS to 8.8.8.8.
        outbounds.put(JSONObject().apply {
            put("tag", "dns-out")
            put("protocol", "dns")
        })

        // Direct outbound
        outbounds.put(JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
            put("settings", JSONObject().apply {
                put("domainStrategy", "UseIPv4")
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

        // 6. Routing (Standalone RFC 1918 CIDRs + DNS routing — no external geoip.dat required)
        val routing = JSONObject().apply {
            // AsIs: never resolve domains locally just to evaluate IP rules. Domain targets are forwarded to the
            // proxy server, which resolves them (same behaviour as v2rayNG's real-delay test). IPIfNonMatch made
            // Xray do a client-side UDP DNS lookup through the proxy before every domain connection.
            put("domainStrategy", "AsIs")
            val rules = JSONArray()
            // Route hijacked DNS traffic from any inbound to dns-out (which resolves via TCP over proxy)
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
            // Block UDP/443 (QUIC) so browsers fall back to TCP; proxies without UDP support (most CDN-fronted
            // WS servers) otherwise stall on HTTP/3. Same as NetProxy's "block UDP 443" rule.
            rules.put(JSONObject().apply {
                put("type", "field")
                put("network", "udp")
                put("port", "443")
                put("outboundTag", "block")
            })
            // DoH resolvers always go through the proxy (NetProxy "Cloudflare DNS via proxy" rule)
            rules.put(JSONObject().apply {
                put("type", "field")
                put("domain", JSONArray().apply {
                    put("domain:dns.google")
                    put("domain:cloudflare-dns.com")
                    put("domain:dns.cloudflare.com")
                })
                put("outboundTag", "proxy")
            })
            // Route private LAN subnets directly
            rules.put(JSONObject().apply {
                put("type", "field")
                put("outboundTag", "direct")
                put("ip", JSONArray().apply {
                    PRIVATE_CIDRS.forEach { put(it) }
                })
            })
            // Final rule: everything else goes through "proxy" (NetProxy "final proxy")
            rules.put(JSONObject().apply {
                put("type", "field")
                put("port", "0-65535")
                put("outboundTag", "proxy")
            })
            put("rules", rules)
        }
        root.put("routing", routing)

        return root.toString(2)
    }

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

    private fun sanitizeRawOutbound(rawObj: JSONObject, tag: String): JSONObject {
        rawObj.put("tag", tag)
        rawObj.remove("proxySettings")
        val stream = rawObj.optJSONObject("streamSettings")
        if (stream != null) {
            stream.optJSONObject("sockopt")?.let { sockopt ->
                sockopt.remove("mark")
                sockopt.remove("tproxy")
                sockopt.remove("interface")
                sockopt.remove("dialerProxy")
                if (sockopt.length() == 0) {
                    stream.remove("sockopt")
                }
            }
            stream.optJSONObject("tlsSettings")?.let { tls ->
                tls.put("allowInsecure", true)
            }
        }
        return rawObj
    }

    internal fun buildProxyOutbound(server: VpnProxyServer, tag: String = "proxy"): JSONObject {
        if (server.rawOutboundJson.isNotBlank()) {
            try {
                return sanitizeRawOutbound(JSONObject(server.rawOutboundJson), tag)
            } catch (_: Throwable) {
            }
        }

        val proxyOutbound = JSONObject()
        proxyOutbound.put("tag", tag)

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
                        put("allowInsecure", true)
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
     * Builds a throw-away Xray config used ONLY for v2rayNG-style "real delay" testing.
     *
     * One loopback SOCKS5 inbound is created per server and routed (by inboundTag) to that server's own
     * outbound, so a whole batch of servers can be tested through a single Xray process. Nothing here
     * touches iptables, TPROXY, the stats API or the ports used by the live tunnel.
     */
    fun generateDelayTestConfigJson(entries: List<Pair<VpnProxyServer, Int>>): String {
        val root = JSONObject()
        root.put("log", JSONObject().apply { put("loglevel", "none") })

        val inbounds = JSONArray()
        val outbounds = JSONArray()
        val rules = JSONArray()

        entries.forEachIndexed { i, (server, port) ->
            val inTag = "in-$i"
            val outTag = "out-$i"
            inbounds.put(JSONObject().apply {
                put("tag", inTag)
                put("listen", "127.0.0.1")
                put("port", port)
                put("protocol", "socks")
                put("settings", JSONObject().apply {
                    put("auth", "noauth")
                    put("udp", false)
                })
            })
            outbounds.put(buildProxyOutbound(server, outTag))
            rules.put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().put(inTag))
                put("outboundTag", outTag)
            })
        }
        outbounds.put(JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
        })

        root.put("inbounds", inbounds)
        root.put("outbounds", outbounds)
        root.put("routing", JSONObject().apply {
            put("domainStrategy", "AsIs")
            put("rules", rules)
        })
        return root.toString()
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
