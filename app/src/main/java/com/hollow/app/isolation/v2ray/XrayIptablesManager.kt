package com.hollow.app.isolation.v2ray

import android.content.Context
import android.os.Process
import android.util.Log
import com.hollow.app.isolation.mount.MountManager
import java.io.File
import java.net.InetAddress

/**
 * Advanced Linux kernel transparent proxy manager implementing NetProxy-Magisk architecture.
 *
 * Capabilities:
 *  1. Dual transparent proxy modes: TPROXY (TCP + UDP via mangle table & policy routing)
 *     and REDIRECT (reliable TCP via NAT table).
 *  2. Kernel feature auto-detection (TPROXY support probe).
 *  3. Policy routing: table 2025 with fwmark 20.
 *  4. Per-app Whitelist mode (proxy selected UIDs) and Blacklist mode (bypass selected UIDs).
 *  5. QUIC (HTTP/3 UDP:443) blocking to force TCP TLS and avoid UDP packet drops.
 *  6. Comprehensive RFC 1918 & carrier NAT bypass list.
 *  7. Tethering & Hotspot transparent proxying (ip_forward + wlan2/rndis+).
 *  8. OnePlus Android 16 (ColorOS) & REDMAGIC/ZTE multi-device firewall fix (cleans fw_INPUT/fw_OUTPUT/zte_fw_gms).
 *  9. IPv6 leak protection (sysctl disable_ipv6 toggle).
 * 10. Clean idempotent teardown & live kernel rule inspector.
 */
object XrayIptablesManager {

    private const val TAG = "XrayIptablesManager"

    const val HOLLOW_REDIRECT_PORT = 10810
    const val HOLLOW_SOCKS_PORT = 10808
    const val HOLLOW_HTTP_PORT = 10809
    const val HOLLOW_TPROXY_PORT = 10810
    const val HOLLOW_DNS_PORT = 10853
    const val XRAY_OUTBOUND_SO_MARK = 255

    const val MARK_VALUE = 20
    const val TABLE_ID = 2025

    private const val CHAIN_MANGLE_PRE = "HOLLOW_PRE"
    private const val CHAIN_MANGLE_OUT = "HOLLOW_OUT"
    private const val CHAIN_MANGLE_BYPASS = "HOLLOW_BYPASS"

    private const val CHAIN_NAT_PRE = "HOLLOW_NAT_PRE"
    private const val CHAIN_NAT_OUT = "HOLLOW_NAT_OUT"

    private const val CHAIN_KILL_SWITCH = "HOLLOW_KILL"
    private const val PREV_IPV6_DISABLE_FILE = "/data/adb/hollow/prev_disable_ipv6"

    // NetProxy standard RFC 1918 & carrier-grade NAT bypass subnets
    const val BYPASS_IPv4_LIST = "0.0.0.0/8 10.0.0.0/8 100.64.0.0/10 127.0.0.0/8 169.254.0.0/16 172.16.0.0/12 192.0.0.0/24 192.0.2.0/24 192.88.99.0/24 192.168.0.0/16 198.51.100.0/24 203.0.113.0/24 224.0.0.0/4 240.0.0.0/4 255.255.255.255/32"

    data class RoutingResult(
        val isSuccess: Boolean,
        val output: String,
        val isRootActive: Boolean,
        val effectiveMode: String = "REDIRECT"
    )

    enum class ProxyMode {
        AUTO,
        TPROXY,
        REDIRECT
    }

    enum class AppFilterMode {
        WHITELIST, // Proxy only selected apps
        BLACKLIST  // Proxy all apps, bypass selected apps
    }

    @Volatile
    private var cachedNetProxyDetected: Boolean? = null

    @Volatile
    private var cachedTproxySupported: Boolean? = null

    /**
     * Checks if NetProxy Magisk/KernelSU module is installed on the device.
     */
    fun isNetProxyModuleDetected(): Boolean {
        cachedNetProxyDetected?.let { return it }
        val detected = listOf(
            "/data/adb/modules/netproxy",
            "/data/adb/modules/netproxy/bin/xray",
            "/data/adb/modules/netproxy/scripts/network/tproxy.sh"
        ).any { File(it).exists() }
        cachedNetProxyDetected = detected
        return detected
    }

    /**
     * Probes if the current Android kernel supports the TPROXY target in the mangle table.
     */
    fun isTproxySupportedByKernel(): Boolean {
        cachedTproxySupported?.let { return it }
        if (!MountManager.isRootAvailable()) {
            cachedTproxySupported = false
            return false
        }
        val probe = MountManager.runAsRoot(
            "iptables -t mangle -N HOLLOW_PROBE 2>/dev/null || true; " +
            "iptables -t mangle -A HOLLOW_PROBE -p tcp -j TPROXY --on-port 10810 --tproxy-mark 20 2>/dev/null; " +
            "RET=$?; iptables -t mangle -F HOLLOW_PROBE 2>/dev/null; iptables -t mangle -X HOLLOW_PROBE 2>/dev/null; exit \$RET",
            timeoutSeconds = 4
        )
        val supported = probe.exitCode == 0
        cachedTproxySupported = supported
        return supported
    }

    private fun resolveServerIps(host: String): List<String> {
        return try {
            InetAddress.getAllByName(host)
                .mapNotNull { it.hostAddress }
                .filter { it.isNotBlank() && !it.contains(":") } // IPv4 addresses for iptables
                .distinct()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to resolve server IPs for $host: ${e.message}")
            emptyList()
        }
    }

    fun resolveUseTproxy(proxyMode: ProxyMode): Boolean = when (proxyMode) {
        ProxyMode.TPROXY -> isTproxySupportedByKernel()
        ProxyMode.REDIRECT -> false
        ProxyMode.AUTO -> false
    }

    fun resolveUseTproxy(proxyModeRaw: String): Boolean {
        val parsed = try {
            ProxyMode.valueOf(proxyModeRaw)
        } catch (_: Exception) {
            ProxyMode.AUTO
        }
        return resolveUseTproxy(parsed)
    }

    /**
     * Applies full root transparent proxying adhering to NetProxy-Magisk kernel architecture.
     */
    fun applyRoutingRules(
        context: Context,
        serverHost: String,
        connectWholeDevice: Boolean,
        targetPackageNames: Set<String>,
        enableKillSwitch: Boolean = false,
        dnsLeakProtection: Boolean = true,
        bypassLan: Boolean = true,
        enableTcpBbr: Boolean = false,
        proxyMode: ProxyMode = ProxyMode.AUTO,
        appFilterMode: AppFilterMode = AppFilterMode.WHITELIST,
        blockQuic: Boolean = true,
        proxyTethering: Boolean = false,
        disableIpv6: Boolean = false,
        applyOemFix: Boolean = true,
        targetInstanceUids: Set<Int> = emptySet()
    ): RoutingResult {
        if (!MountManager.isRootAvailable()) {
            Log.w(TAG, "Root privileges not available. Transparent proxying requires root.")
            return RoutingResult(false, "Root access not available", false)
        }

        val myUid = Process.myUid()
        val serverIps = resolveServerIps(serverHost)

        // Resolve UIDs strictly per instance when targetInstanceUids is supplied
        val targetUids = mutableListOf<Int>()
        if (targetInstanceUids.isNotEmpty()) {
            for (uid in targetInstanceUids) {
                if (uid != myUid && uid > 0) {
                    targetUids.add(uid)
                }
            }
        } else {
            val pm = context.packageManager
            for (pkg in targetPackageNames) {
                try {
                    val uid = pm.getPackageUid(pkg, 0)
                    if (uid != myUid && uid > 0) {
                        targetUids.add(uid)
                    }
                } catch (_: Exception) {
                }
            }
        }

        // If user hasn't picked specific apps in WHITELIST mode, route the whole phone so VPN works out of the box
        val effectiveWholeDevice = connectWholeDevice || (appFilterMode == AppFilterMode.WHITELIST && targetUids.isEmpty())

        val useTproxy = resolveUseTproxy(proxyMode)
        val effectiveModeStr = if (useTproxy) "TPROXY (TCP+UDP)" else "REDIRECT (TCP+DNS)"

        val script = buildRoutingScript(
            myUid = myUid,
            serverIps = serverIps,
            targetUids = targetUids,
            effectiveWholeDevice = effectiveWholeDevice,
            useTproxy = useTproxy,
            dnsLeakProtection = dnsLeakProtection,
            bypassLan = bypassLan,
            enableTcpBbr = enableTcpBbr,
            appFilterMode = appFilterMode,
            blockQuic = blockQuic,
            proxyTethering = proxyTethering,
            disableIpv6 = disableIpv6,
            applyOemFix = applyOemFix
        )

        val res = MountManager.runAsRoot(script, timeoutSeconds = 10)
        val ok = res.exitCode == 0 && res.output.contains("NETPROXY_HOLLOW_IPTABLES_OK")
        Log.i(TAG, "Applied NetProxy-grade routing ($effectiveModeStr, ok=$ok): ${res.output}")
        return RoutingResult(ok, res.output, true, effectiveModeStr)
    }

    internal fun buildRoutingScript(
        myUid: Int,
        serverIps: List<String>,
        targetUids: List<Int>,
        effectiveWholeDevice: Boolean,
        useTproxy: Boolean,
        dnsLeakProtection: Boolean = true,
        bypassLan: Boolean = true,
        enableTcpBbr: Boolean = false,
        appFilterMode: AppFilterMode = AppFilterMode.WHITELIST,
        blockQuic: Boolean = true,
        proxyTethering: Boolean = false,
        disableIpv6: Boolean = false,
        applyOemFix: Boolean = true
    ): String {
        return buildString {
            appendLine("#!/system/bin/sh")
            appendLine("set -e")

            // 0. Multi-device OEM Compatibility Fix (OnePlus ColorOS + REDMAGIC/ZTE)
            if (applyOemFix) {
                appendLine("# OnePlus & REDMAGIC OEM Firewall Cleanup")
                appendLine("for chain in fw_INPUT fw_OUTPUT zte_fw_gms; do")
                appendLine("  if iptables -t filter -L \$chain >/dev/null 2>&1; then")
                appendLine("    for num in $(iptables -t filter -nvL \$chain --line-numbers 2>/dev/null | awk '/REJECT|DROP/ {print \$1}' | sort -rn); do")
                appendLine("      iptables -t filter -D \$chain \$num 2>/dev/null || true")
                appendLine("    done")
                appendLine("  fi")
                appendLine("done")
            }

            // 1. Flush any prior rules & policy routes
            appendLine("# Teardown prior state")
            appendLine("iptables -t mangle -D PREROUTING -j $CHAIN_MANGLE_PRE 2>/dev/null || true")
            appendLine("iptables -t mangle -D OUTPUT -j $CHAIN_MANGLE_OUT 2>/dev/null || true")
            appendLine("iptables -t mangle -F $CHAIN_MANGLE_PRE 2>/dev/null || true")
            appendLine("iptables -t mangle -X $CHAIN_MANGLE_PRE 2>/dev/null || true")
            appendLine("iptables -t mangle -F $CHAIN_MANGLE_OUT 2>/dev/null || true")
            appendLine("iptables -t mangle -X $CHAIN_MANGLE_OUT 2>/dev/null || true")
            appendLine("iptables -t mangle -F $CHAIN_MANGLE_BYPASS 2>/dev/null || true")
            appendLine("iptables -t mangle -X $CHAIN_MANGLE_BYPASS 2>/dev/null || true")

            appendLine("iptables -t nat -D PREROUTING -j $CHAIN_NAT_PRE 2>/dev/null || true")
            appendLine("iptables -t nat -D OUTPUT -j $CHAIN_NAT_OUT 2>/dev/null || true")
            appendLine("iptables -t nat -D OUTPUT -p tcp -j $CHAIN_NAT_OUT 2>/dev/null || true")
            appendLine("iptables -t nat -F $CHAIN_NAT_PRE 2>/dev/null || true")
            appendLine("iptables -t nat -X $CHAIN_NAT_PRE 2>/dev/null || true")
            appendLine("iptables -t nat -F $CHAIN_NAT_OUT 2>/dev/null || true")
            appendLine("iptables -t nat -X $CHAIN_NAT_OUT 2>/dev/null || true")

            appendLine("iptables -D OUTPUT -j $CHAIN_KILL_SWITCH 2>/dev/null || true")
            appendLine("iptables -F $CHAIN_KILL_SWITCH 2>/dev/null || true")
            appendLine("iptables -X $CHAIN_KILL_SWITCH 2>/dev/null || true")

            appendLine("ip rule del fwmark $MARK_VALUE table $TABLE_ID pref $TABLE_ID 2>/dev/null || true")
            appendLine("ip route del local 0.0.0.0/0 dev lo table $TABLE_ID 2>/dev/null || true")

            // 2. IPv6 Leak Shield (preserve prior sysctl value for clean restore on teardown)
            if (disableIpv6) {
                appendLine("mkdir -p /data/adb/hollow 2>/dev/null || true")
                appendLine("if [ ! -f $PREV_IPV6_DISABLE_FILE ] && [ -r /proc/sys/net/ipv6/conf/all/disable_ipv6 ]; then")
                appendLine("  cat /proc/sys/net/ipv6/conf/all/disable_ipv6 > $PREV_IPV6_DISABLE_FILE 2>/dev/null || true")
                appendLine("fi")
                appendLine("echo 1 > /proc/sys/net/ipv6/conf/all/disable_ipv6 2>/dev/null || true")
            } else {
                appendLine("if [ -f $PREV_IPV6_DISABLE_FILE ]; then")
                appendLine("  PREV_V6=\$(cat $PREV_IPV6_DISABLE_FILE 2>/dev/null | tr -dc '01')")
                appendLine("  [ -n \"\$PREV_V6\" ] && echo \"\$PREV_V6\" > /proc/sys/net/ipv6/conf/all/disable_ipv6 2>/dev/null || true")
                appendLine("  rm -f $PREV_IPV6_DISABLE_FILE 2>/dev/null || true")
                appendLine("fi")
            }

            // 3. QUIC Blocking (Forces apps to use TCP TLS for reliable proxying)
            if (blockQuic) {
                appendLine("iptables -D OUTPUT -p udp --dport 443 -j REJECT 2>/dev/null || true")
                appendLine("iptables -I OUTPUT -p udp --dport 443 -j REJECT 2>/dev/null || true")
            }

            // 4. TCP BBR Congestion Control
            if (enableTcpBbr) {
                appendLine("sysctl -w net.ipv4.tcp_congestion_control=bbr 2>/dev/null || true")
            }

            // 5. Build Routing Chains (NetProxy-Magisk / NetProxy-XTLS-KernelSU Architecture)
            if (useTproxy) {
                // TPROXY Architecture
                appendLine("# Setup TPROXY Policy Routing (Table $TABLE_ID)")
                appendLine("ip rule add fwmark $MARK_VALUE table $TABLE_ID pref $TABLE_ID")
                appendLine("ip route add local 0.0.0.0/0 dev lo table $TABLE_ID")
                appendLine("echo 1 > /proc/sys/net/ipv4/ip_forward")

                appendLine("iptables -t mangle -N $CHAIN_MANGLE_PRE")
                appendLine("iptables -t mangle -N $CHAIN_MANGLE_OUT")
                appendLine("iptables -t mangle -N $CHAIN_MANGLE_BYPASS")

                // Bypass loopback and Proxy Server IPs in HOLLOW_BYPASS
                appendLine("iptables -t mangle -A $CHAIN_MANGLE_BYPASS -d 127.0.0.0/8 -j RETURN")
                for (sip in serverIps) {
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_BYPASS -d $sip -j RETURN")
                }

                // Bypass RFC 1918 & carrier NAT subnets (except UDP/TCP port 53 DNS)
                if (bypassLan) {
                    for (subnet in BYPASS_IPv4_LIST.split(" ")) {
                        if (subnet.isNotBlank()) {
                            appendLine("iptables -t mangle -A $CHAIN_MANGLE_BYPASS -d $subnet -p udp ! --dport 53 -j RETURN")
                            appendLine("iptables -t mangle -A $CHAIN_MANGLE_BYPASS -d $subnet -p tcp ! --dport 53 -j RETURN")
                        }
                    }
                }

                // === HOLLOW_OUT (Local Device Traffic) ===
                // 1. Bypass Xray core (--mark 255 & --gid-owner 3005) and Hollow app UID.
                //    CRITICAL: Do NOT bypass --uid-owner 0! Android's netd DNS daemon runs as UID 0, GID 0.
                //    Bypassing SO_MARK 255 + GID 3005 lets Xray's own sockets go direct while capturing netd DNS!
                appendLine("iptables -t mangle -A $CHAIN_MANGLE_OUT -m mark --mark $XRAY_OUTBOUND_SO_MARK -j RETURN")
                appendLine("iptables -t mangle -A $CHAIN_MANGLE_OUT -m owner --gid-owner 3005 -j RETURN")
                appendLine("iptables -t mangle -A $CHAIN_MANGLE_OUT -m owner --uid-owner $myUid -j RETURN")

                // 2. Apply subnet & server IP bypasses
                appendLine("iptables -t mangle -A $CHAIN_MANGLE_OUT -j $CHAIN_MANGLE_BYPASS")

                // 3. DNS Hijack (Mark port 53 from netd / apps so it routes into Xray)
                if (dnsLeakProtection) {
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_OUT -p udp --dport 53 -j MARK --set-mark $MARK_VALUE")
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_OUT -p tcp --dport 53 -j MARK --set-mark $MARK_VALUE")
                }

                // 4. App Traffic Marking in OUTPUT
                if (effectiveWholeDevice) {
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_OUT -p tcp -j MARK --set-mark $MARK_VALUE")
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_OUT -p udp -j MARK --set-mark $MARK_VALUE")
                } else if (appFilterMode == AppFilterMode.WHITELIST) {
                    for (uid in targetUids) {
                        appendLine("iptables -t mangle -A $CHAIN_MANGLE_OUT -m owner --uid-owner $uid -p tcp -j MARK --set-mark $MARK_VALUE")
                        appendLine("iptables -t mangle -A $CHAIN_MANGLE_OUT -m owner --uid-owner $uid -p udp -j MARK --set-mark $MARK_VALUE")
                    }
                } else {
                    // Blacklist mode: bypass selected UIDs, proxy all others
                    for (uid in targetUids) {
                        appendLine("iptables -t mangle -A $CHAIN_MANGLE_OUT -m owner --uid-owner $uid -j RETURN")
                    }
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_OUT -p tcp -j MARK --set-mark $MARK_VALUE")
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_OUT -p udp -j MARK --set-mark $MARK_VALUE")
                }

                // === HOLLOW_PRE (PREROUTING) ===
                // CRITICAL NetProxy Rule:
                // Only TPROXY packets that were marked with MARK_VALUE in OUTPUT (and looped back via table 2025 lo),
                // plus optional hotspot/tethering interfaces. NEVER run unconditional TPROXY on unmarked wlan0/rmnet+
                // packets, otherwise incoming response packets from the proxy server to Xray get hijacked!
                appendLine("iptables -t mangle -A $CHAIN_MANGLE_PRE -p tcp -m mark --mark $MARK_VALUE -j TPROXY --on-ip 127.0.0.1 --on-port $HOLLOW_TPROXY_PORT --tproxy-mark $MARK_VALUE")
                appendLine("iptables -t mangle -A $CHAIN_MANGLE_PRE -p udp -m mark --mark $MARK_VALUE -j TPROXY --on-ip 127.0.0.1 --on-port $HOLLOW_TPROXY_PORT --tproxy-mark $MARK_VALUE")

                // Tethering / Hotspot proxy
                if (proxyTethering) {
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_PRE -j $CHAIN_MANGLE_BYPASS")
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_PRE -i wlan2 -p tcp -j TPROXY --on-ip 127.0.0.1 --on-port $HOLLOW_TPROXY_PORT --tproxy-mark $MARK_VALUE 2>/dev/null || true")
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_PRE -i wlan2 -p udp -j TPROXY --on-ip 127.0.0.1 --on-port $HOLLOW_TPROXY_PORT --tproxy-mark $MARK_VALUE 2>/dev/null || true")
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_PRE -i rndis+ -p tcp -j TPROXY --on-ip 127.0.0.1 --on-port $HOLLOW_TPROXY_PORT --tproxy-mark $MARK_VALUE 2>/dev/null || true")
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_PRE -i rndis+ -p udp -j TPROXY --on-ip 127.0.0.1 --on-port $HOLLOW_TPROXY_PORT --tproxy-mark $MARK_VALUE 2>/dev/null || true")
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_PRE -s 192.168.43.0/24 -p tcp -j TPROXY --on-ip 127.0.0.1 --on-port $HOLLOW_TPROXY_PORT --tproxy-mark $MARK_VALUE 2>/dev/null || true")
                    appendLine("iptables -t mangle -A $CHAIN_MANGLE_PRE -s 192.168.43.0/24 -p udp -j TPROXY --on-ip 127.0.0.1 --on-port $HOLLOW_TPROXY_PORT --tproxy-mark $MARK_VALUE 2>/dev/null || true")
                }

                // Insert into main mangle chains
                appendLine("iptables -t mangle -I PREROUTING -j $CHAIN_MANGLE_PRE")
                appendLine("iptables -t mangle -I OUTPUT -j $CHAIN_MANGLE_OUT")

            } else {
                // REDIRECT Architecture (100% compatible with Android netd fwmarks)
                appendLine("# Setup NAT REDIRECT")
                appendLine("iptables -t nat -N $CHAIN_NAT_PRE")
                appendLine("iptables -t nat -N $CHAIN_NAT_OUT")

                // 1. CRITICAL: Bypass Xray's own outbound traffic (--mark 255 & --gid-owner 3005)
                //    and Hollow app UID. Do NOT bypass --uid-owner 0 so Android's netd DNS (UID 0, GID 0)
                //    is properly redirected to port 10853!
                appendLine("iptables -t nat -A $CHAIN_NAT_OUT -m mark --mark $XRAY_OUTBOUND_SO_MARK -j RETURN")
                appendLine("iptables -t nat -A $CHAIN_NAT_OUT -m owner --gid-owner 3005 -j RETURN")
                appendLine("iptables -t nat -A $CHAIN_NAT_OUT -m owner --uid-owner $myUid -j RETURN")

                // 2. Always bypass loopback and the proxy server's resolved IPv4 addresses
                appendLine("iptables -t nat -A $CHAIN_NAT_OUT -d 127.0.0.0/8 -j RETURN")
                for (sip in serverIps) {
                    appendLine("iptables -t nat -A $CHAIN_NAT_OUT -d $sip -j RETURN")
                }

                // 3. Redirect DNS (Port 53 from netd / apps) to Xray's dedicated DNS relay port (10853 -> 8.8.8.8:53)
                //    BEFORE LAN bypass so local router DNS (e.g. 192.168.1.1:53) is also tunnelled cleanly!
                if (dnsLeakProtection) {
                    appendLine("iptables -t nat -A $CHAIN_NAT_OUT -p udp --dport 53 -j REDIRECT --to-ports $HOLLOW_DNS_PORT 2>/dev/null || true")
                    appendLine("iptables -t nat -A $CHAIN_NAT_OUT -p tcp --dport 53 -j REDIRECT --to-ports $HOLLOW_DNS_PORT 2>/dev/null || true")
                }

                // 4. Bypass LAN & private subnets
                if (bypassLan) {
                    for (subnet in BYPASS_IPv4_LIST.split(" ")) {
                        if (subnet.isNotBlank()) {
                            appendLine("iptables -t nat -A $CHAIN_NAT_OUT -d $subnet -j RETURN")
                        }
                    }
                }

                // 5. Redirect App TCP Traffic to port 10810
                if (effectiveWholeDevice) {
                    appendLine("iptables -t nat -A $CHAIN_NAT_OUT -p tcp -j REDIRECT --to-ports $HOLLOW_REDIRECT_PORT")
                } else if (appFilterMode == AppFilterMode.WHITELIST) {
                    for (uid in targetUids) {
                        appendLine("iptables -t nat -A $CHAIN_NAT_OUT -m owner --uid-owner $uid -p tcp -j REDIRECT --to-ports $HOLLOW_REDIRECT_PORT")
                    }
                } else {
                    for (uid in targetUids) {
                        appendLine("iptables -t nat -A $CHAIN_NAT_OUT -m owner --uid-owner $uid -j RETURN")
                    }
                    appendLine("iptables -t nat -A $CHAIN_NAT_OUT -p tcp -j REDIRECT --to-ports $HOLLOW_REDIRECT_PORT")
                }

                // 6. Tethering / Hotspot NAT REDIRECT in PREROUTING (only on hotspot interfaces)
                if (proxyTethering) {
                    appendLine("echo 1 > /proc/sys/net/ipv4/ip_forward")
                    appendLine("iptables -t nat -A $CHAIN_NAT_PRE -d 127.0.0.0/8 -j RETURN")
                    for (sip in serverIps) {
                        appendLine("iptables -t nat -A $CHAIN_NAT_PRE -d $sip -j RETURN")
                    }
                    if (dnsLeakProtection) {
                        appendLine("iptables -t nat -A $CHAIN_NAT_PRE -s 192.168.43.0/24 -p udp --dport 53 -j REDIRECT --to-ports $HOLLOW_DNS_PORT 2>/dev/null || true")
                        appendLine("iptables -t nat -A $CHAIN_NAT_PRE -i wlan2 -p udp --dport 53 -j REDIRECT --to-ports $HOLLOW_DNS_PORT 2>/dev/null || true")
                        appendLine("iptables -t nat -A $CHAIN_NAT_PRE -i rndis+ -p udp --dport 53 -j REDIRECT --to-ports $HOLLOW_DNS_PORT 2>/dev/null || true")
                    }
                    if (bypassLan) {
                        for (subnet in BYPASS_IPv4_LIST.split(" ")) {
                            if (subnet.isNotBlank()) {
                                appendLine("iptables -t nat -A $CHAIN_NAT_PRE -d $subnet -j RETURN")
                            }
                        }
                    }
                    appendLine("iptables -t nat -A $CHAIN_NAT_PRE -s 192.168.43.0/24 -p tcp -j REDIRECT --to-ports $HOLLOW_REDIRECT_PORT 2>/dev/null || true")
                    appendLine("iptables -t nat -A $CHAIN_NAT_PRE -i wlan2 -p tcp -j REDIRECT --to-ports $HOLLOW_REDIRECT_PORT 2>/dev/null || true")
                    appendLine("iptables -t nat -A $CHAIN_NAT_PRE -i rndis+ -p tcp -j REDIRECT --to-ports $HOLLOW_REDIRECT_PORT 2>/dev/null || true")
                    appendLine("iptables -t nat -I PREROUTING -j $CHAIN_NAT_PRE")
                }

                appendLine("iptables -t nat -I OUTPUT -j $CHAIN_NAT_OUT")
            }

            appendLine("echo 'NETPROXY_HOLLOW_IPTABLES_OK'")
        }
    }

    /**
     * Completely flushes all mangle and nat chains and restores policy routing.
     */
    fun flushRules(): RoutingResult {
        if (!MountManager.isRootAvailable()) {
            return RoutingResult(true, "Root not available, no rules to flush", false)
        }

        val res = MountManager.runAsRoot(buildFlushScript(), timeoutSeconds = 6)
        val ok = res.exitCode == 0
        Log.i(TAG, "Flushed NetProxy iptables rules (ok=$ok): ${res.output}")
        return RoutingResult(ok, res.output, true)
    }

    internal fun buildFlushScript(): String = """
        #!/system/bin/sh
        iptables -t mangle -D PREROUTING -j $CHAIN_MANGLE_PRE 2>/dev/null || true
        iptables -t mangle -D OUTPUT -j $CHAIN_MANGLE_OUT 2>/dev/null || true
        iptables -t mangle -F $CHAIN_MANGLE_PRE 2>/dev/null || true
        iptables -t mangle -X $CHAIN_MANGLE_PRE 2>/dev/null || true
        iptables -t mangle -F $CHAIN_MANGLE_OUT 2>/dev/null || true
        iptables -t mangle -X $CHAIN_MANGLE_OUT 2>/dev/null || true
        iptables -t mangle -F $CHAIN_MANGLE_BYPASS 2>/dev/null || true
        iptables -t mangle -X $CHAIN_MANGLE_BYPASS 2>/dev/null || true

        iptables -t nat -D PREROUTING -j $CHAIN_NAT_PRE 2>/dev/null || true
        iptables -t nat -D OUTPUT -j $CHAIN_NAT_OUT 2>/dev/null || true
        iptables -t nat -D OUTPUT -p tcp -j $CHAIN_NAT_OUT 2>/dev/null || true
        iptables -t nat -F $CHAIN_NAT_PRE 2>/dev/null || true
        iptables -t nat -X $CHAIN_NAT_PRE 2>/dev/null || true
        iptables -t nat -F $CHAIN_NAT_OUT 2>/dev/null || true
        iptables -t nat -X $CHAIN_NAT_OUT 2>/dev/null || true

        iptables -D OUTPUT -j $CHAIN_KILL_SWITCH 2>/dev/null || true
        iptables -F $CHAIN_KILL_SWITCH 2>/dev/null || true
        iptables -X $CHAIN_KILL_SWITCH 2>/dev/null || true

        iptables -D OUTPUT -p udp --dport 443 -j REJECT 2>/dev/null || true

        ip rule del fwmark $MARK_VALUE table $TABLE_ID pref $TABLE_ID 2>/dev/null || true
        ip route del local 0.0.0.0/0 dev lo table $TABLE_ID 2>/dev/null || true

        if [ -f $PREV_IPV6_DISABLE_FILE ]; then
          PREV_V6=${'$'}(cat $PREV_IPV6_DISABLE_FILE 2>/dev/null | tr -dc '01')
          [ -n "${'$'}PREV_V6" ] && echo "${'$'}PREV_V6" > /proc/sys/net/ipv6/conf/all/disable_ipv6 2>/dev/null || true
          rm -f $PREV_IPV6_DISABLE_FILE 2>/dev/null || true
        fi

        echo 'NETPROXY_HOLLOW_IPTABLES_FLUSHED'
    """.trimIndent()

    /**
     * Executes the OnePlus ColorOS and REDMAGIC/ZTE multi-device firewall fix on demand.
     */
    fun runOemFirewallFix(): String {
        if (!MountManager.isRootAvailable()) return "Root unavailable"
        val script = """
            #!/system/bin/sh
            REPORT=""
            for chain in fw_INPUT fw_OUTPUT zte_fw_gms; do
              if iptables -t filter -L ${'$'}chain >/dev/null 2>&1; then
                COUNT=0
                for num in $(iptables -t filter -nvL ${'$'}chain --line-numbers 2>/dev/null | awk '/REJECT|DROP/ {print ${'$'}1}' | sort -rn); do
                  iptables -t filter -D ${'$'}chain ${'$'}num 2>/dev/null && COUNT=$((COUNT+1)) || true
                done
                REPORT="${'$'}REPORT Cleaned ${'$'}COUNT rules in ${'$'}chain."
              fi
            done
            echo "${'$'}REPORT"
        """.trimIndent()
        val res = MountManager.runAsRoot(script)
        return res.output.ifBlank { "No OEM blocking rules found." }
    }

    /**
     * Inspects live Xray-core daemon telemetry, kernel packet counters, chains, ip rules, and NetProxy status.
     */
    fun inspectIptablesRules(): String {
        val coreVer = HollowV2RayCore.xrayVersionFlow.value
        val coreBin = HollowV2RayCore.binaryPathFlow.value.ifBlank { "libxray.so (APK nativeLibraryDir)" }
        val coreRunning = HollowV2RayCore.isRunningFlow.value
        val recentLogs = HollowV2RayCore.coreLogsFlow.value.takeLast(8).joinToString("\n")

        val header = buildString {
            appendLine("=== NATIVE XRAY-CORE ENGINE ===")
            appendLine("Binary: $coreBin")
            appendLine("Version: $coreVer")
            appendLine("Daemon Running: ${if (coreRunning) "YES (Ports 10808/10809/10810/10815)" else "STOPPED"}")
            if (recentLogs.isNotBlank()) {
                appendLine("--- Recent Xray Core Logs ---")
                appendLine(recentLogs)
            }
            appendLine("")
        }

        if (!MountManager.isRootAvailable()) {
            return header + "=== KERNEL ROUTING ===\nRoot access unavailable.\nKernel iptables inspection requires root."
        }
        val netproxyDetected = isNetProxyModuleDetected()
        val tproxySupp = isTproxySupportedByKernel()

        val script = """
            #!/system/bin/sh
            echo "=== NETPROXY-MAGISK TELEMETRY ==="
            echo "Module Detected: ${if (netproxyDetected) "YES (/data/adb/modules/netproxy)" else "NO (Bundled libxray.so Core)"}"
            echo "Kernel TPROXY Support: ${if (tproxySupp) "SUPPORTED" else "REDIRECT Fallback"}"
            echo "Xray Process PID: $(pidof libxray.so xray 2>/dev/null || echo 'userspace')"
            echo ""
            echo "=== IP RULES ==="
            ip rule show
            echo ""
            echo "=== TABLE 2025 ROUTES ==="
            ip route show table 2025 2>/dev/null || echo "(table 2025 empty)"
            echo ""
            echo "=== MANGLE TABLE (TPROXY) ==="
            iptables -t mangle -L $CHAIN_MANGLE_OUT -v -n 2>&1 || echo "($CHAIN_MANGLE_OUT not loaded)"
            echo ""
            echo "=== NAT TABLE (REDIRECT) ==="
            iptables -t nat -L $CHAIN_NAT_OUT -v -n 2>&1 || echo "($CHAIN_NAT_OUT not loaded)"
        """.trimIndent()

        val res = MountManager.runAsRoot(script)
        return header + res.output.ifBlank { "No active rules found." }
    }

    fun getTcpCongestionControl(): String {
        if (!MountManager.isRootAvailable()) return "cubic (default)"
        val res = MountManager.runAsRoot("sysctl -n net.ipv4.tcp_congestion_control 2>/dev/null || cat /proc/sys/net/ipv4/tcp_congestion_control 2>/dev/null")
        return res.output.trim().ifBlank { "cubic" }
    }
}
