# HollowX — v2.2.0 Stealth Core

> **Reclaim your digital sovereignty.** HollowX is an advanced privacy defense suite for Android that isolates untrusted applications, spoofs device fingerprints, and shields your personal identity from tracker networks and telemetry surveillance.

---

## Overview

In modern mobile ecosystems, invasive apps collect device serials, hardware identifiers, network traces, and physical location coordinates to build permanent tracking profiles across your digital life. 

**HollowX** acts as an impenetrable privacy filter between untrusted third-party apps and your device. It feeds controlled, spoofed, or isolated data to invasive apps while keeping your true hardware footprint, location, and network activity completely hidden—without breaking app functionality.

---

## Core Capabilities

### 🛡️ Per-App Identity Spoofing
Take total control over how third-party applications identify your smartphone:
- **Device & System IDs:** Randomize or spoof Android ID (SSAID), IMEI, MEID, device serial numbers, and Google Advertising IDs.
- **Hardware Profile Masking:** Alter the visible device model, manufacturer, build fingerprint, and hardware board to match any desired device profile.
- **Network Fingerprint Protection:** Spoof Wi-Fi MAC addresses, Bluetooth identifiers, and carrier operator tags.
- **Granular Toggles:** Independent on/off controls for hardware identifiers and device credentials per application—you decide what each app sees.

### 📍 Precision GPS Spoofer
Protect your physical whereabouts against location harvesting:
- **App-Specific Geolocation:** Assign unique mock coordinates to individual apps while keeping your system navigation intact.
- **Global Presets & Custom Coordinates:** Choose from curated global locations or specify custom latitude and longitude coordinates.
- **Anti-Detection Concealment:** Runs seamlessly beneath system APIs to prevent third-party apps from identifying mock location status.

### 🎭 App Stealth & Disguise
Keep sensitive and high-priority apps invisible from unauthorized inspection:
- **9-Surface `HideScope` Control:** Granular per-app hiding across Launcher & Drawer, App Suggestions, System Search, App Shortcuts, Shortcut Pickers, Widgets, Notifications, Open With Chooser, and Share Sheet.
- **Android 14+ System-Wide Icon Overlays:** `FabricatedOverlay` / `OverlayManager` integration camouflages disguised apps across Settings, Share Sheet, Recents, and Notification Shade—even in unhooked processes.
- **Realistic Icon Disguises:** Camouflage apps as common everyday utilities including a Calculator, Calendar, Clock, Notes, Weather, or System utility, or import custom PNG icons.
- **Private Space & Profile Isolation:** Seamless management across Main, Work, Cloned, and Android 15+ Private Space profiles, plus ZIP stealth backup & restore.
- **Secret Access Triggers:** Launch disguised apps discreetly using custom dialer secret codes (`*#*#CODE#*#*`) or an inconspicuous Quick Settings tile.

### ⚡ Encrypted Network Proxy & Servers Hub
Shield network traffic and bypass geo-blocking or carrier surveillance:
- **Redesigned Servers Hub:** Dedicated full-screen server manager with **Fastest (Top 10)** view, collapsible **Country-Grouped** directory, real-time Xray delay probing, and one-tap invalid config cleanup.
- **Transparent Proxy Integration:** High-performance network tunneling powered by industry-standard Xray / V2Ray protocols (VLESS, VMess, Trojan, and Shadowsocks).
- **Per-App Split Routing:** Route traffic from selected apps through secure encrypted proxies while keeping standard browsing and system services on direct connections.
- **DNS Leak Prevention:** Enforce encrypted remote DNS resolution to stop ISPs and local network monitors from snooping on your domain queries.

### 🔍 Real-Time Activity & Audit Logs
Gain complete transparency into background app behavior:
- **Live Interception Timeline:** Real-time logging across LSPosed hooks (IMEI, Android ID, GPS, Clipboard, Root/VPN checks), VPN tunnel events, App Hider, and Deadman Switch blocks.
- **Blocked & Spoofed Request Tracking:** See exactly which data points were requested and what randomized data was returned.
- **Search & Filter:** Filter by Blocked, Identity / GPS, Protected, or Allowed events and clear history with a single tap.

---

## Why Choose HollowX?

| Challenge | Traditional Approach | HollowX Solution |
| :--- | :--- | :--- |
| **Tracker Fingerprinting** | Denying app permissions often causes apps to crash or refuse to open. | Supplies believable randomized identifiers so apps function normally without capturing real data. |
| **Physical Tracking** | Disabling GPS disables location for all apps, including genuine navigation. | Granular per-app location spoofing feeds mock locations only to target applications. |
| **Device Inspection** | Hidden apps can often still be found in recent apps or package lists. | Stealth engine conceals apps behind working utility disguises and custom dialer launch triggers. |
| **Network Snooping** | System-wide VPNs route all traffic, slowing down games and streaming apps. | Per-app proxy routing encrypts only high-risk applications, optimizing battery and bandwidth. |

---

## Design & Experience

HollowX is crafted with a cohesive **Material 3 dark interface** powered by `Plus Jakarta Sans` & `JetBrains Mono` typography:
- **Clean Dashboard:** Overflow-safe Bento status tiles and unified screen headers provide instant visibility over active protection layers.
- **Responsive Navigation:** Adaptive layout scaling, 48dp accessible touch targets, and smooth edge-to-edge transitions.
- **Status Indicators:** Semantic color tokens and clear visual badges confirm active protection states at a glance.

---

## Product Philosophy

- **Zero Data Collection:** HollowX operates entirely on your device. No analytics, no diagnostic telemetry, no external telemetry servers.
- **Non-Destructive Defense:** Rather than breaking app logic with hard crashes, HollowX feeds synthetic data that satisfies app queries safely.
- **User Autonomy:** You maintain full authority over every individual permission, toggle, and identity parameter.

---

*HollowX — Ultimate Privacy & Identity Shield for Android.*
