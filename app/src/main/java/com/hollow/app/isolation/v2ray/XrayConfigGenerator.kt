package com.hollow.app.isolation.v2ray

import android.content.Context
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyServer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Standard Xray-core v25/v26 JSON configuration builder and native binary locator.
 *
 * Locates either:
 *  1. The bundled native Xray binary packaged inside the APK (`nativeLibraryDir/libxray.so`)
 *  2. An external root Magisk/KernelSU module binary (`/data/adb/modules/netproxy/bin/xray`, etc.)
 *
 * Generates full, valid Xray JSON configuration for:
 *  - Dokodemo-door (Transparent proxy TPROXY / REDIRECT inbound on 10810)
 *  - SOCKS5 inbound (10808) & HTTP CONNECT inbound (10809)
 *  - VLESS (with XTLS Vision + REALITY uTLS), VMess, Trojan, Shadowsocks, SOCKS5, HTTP outbounds
 *  - Live gRPC StatsService API on 127.0.0.1:10815 for real-time byte counters
 */
object XrayConfigGenerator {

    const val HOLLOW_API_PORT = 10815

    private val KNOWN_EXTERNAL_XRAY_PATHS = listOf(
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
     * Resolves the executable Xray binary, preferring the APK-bundled `libxray.so` in
     * `applicationInfo.nativeLibraryDir` or an installed NetProxy/Xray root binary.
     */
    fun resolveXrayBinary(context: Context): File? {
        val nativeLibDir = context.applicationInfo?.nativeLibraryDir
        if (!nativeLibDir.isNullOrBlank()) {
            val bundled = File(nativeLibDir, "libxray.so")
            if (bundled.exists()) {
                if (!bundled.canExecute()) {
                    try { bundled.setExecutable(true, false) } catch (_: Throwable) {}
                }
                return bundled
            }
        }
        return findExternalXrayBinary()
    }

    /**
     * Checks if an external Xray executable binary is present on the device.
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
        val logObj = JSONObject().apply {
            put("loglevel", "warning")
        }
        root.put("log", logObj)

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

                val isReality = server.security.equals("reality", true) ||
                        server.passwordOrSecurity.equals("reality", true) ||
                        server.pbk.isNotBlank()
                val isTls = !isReality && (server.security.equals("tls", true) || server.port == 443)

                val streamSettings = JSONObject().apply {
                    put("network", server.network.ifBlank { "tcp" })
                    if (isReality) {
                        put("security", "reality")
                        put("realitySettings", JSONObject().apply {
                            put("show", false)
                            put("fingerprint", server.fp.ifBlank { "chrome" })
                            put("serverName", server.sni.ifBlank { server.host })
                            put("publicKey", server.pbk)
                            put("shortId", server.sid)
                            put("spiderX", "")
                        })
                    } else if (isTls) {
                        put("security", "tls")
                        put("tlsSettings", JSONObject().apply {
                            put("serverName", server.sni.ifBlank { server.host })
                            put("allowInsecure", false)
                            if (server.fp.isNotBlank()) {
                                put("fingerprint", server.fp)
                            }
                        })
                    } else {
                        put("security", "none")
                    }
                }
                proxyOutbound.put("streamSettings", streamSettings)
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
                val isTls = server.security.equals("tls", true) || server.port == 443
                proxyOutbound.put("streamSettings", JSONObject().apply {
                    put("network", server.network.ifBlank { "tcp" })
                    put("security", if (isTls) "tls" else "none")
                    if (isTls) {
                        put("tlsSettings", JSONObject().apply {
                            put("serverName", server.sni.ifBlank { server.host })
                        })
                    }
                })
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
                proxyOutbound.put("streamSettings", JSONObject().apply {
                    put("network", server.network.ifBlank { "tcp" })
                    put("security", "tls")
                    put("tlsSettings", JSONObject().apply {
                        put("serverName", server.sni.ifBlank { server.host })
                    })
                })
            }
            VpnProtocol.SHADOWSOCKS -> {
                proxyOutbound.put("protocol", "shadowsocks")
                val servers = JSONArray()
                servers.put(JSONObject().apply {
                    put("address", server.host)
                    put("port", server.port)
                    put("method", "chacha20-ietf-poly1305")
                    put("password", server.passwordOrSecurity.ifBlank { server.usernameOrUuid })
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
        outbounds.put(proxyOutbound)

        // Direct outbound
        val directOutbound = JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
            put("settings", JSONObject())
        }
        outbounds.put(directOutbound)

        // Block outbound
        val blockOutbound = JSONObject().apply {
            put("tag", "block")
            put("protocol", "blackhole")
            put("settings", JSONObject().apply {
                put("response", JSONObject().apply { put("type", "none") })
            })
        }
        outbounds.put(blockOutbound)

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
