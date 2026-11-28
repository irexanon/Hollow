package com.hollow.app.isolation.feature.about

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.BuildConfig
import com.hollow.app.isolation.feature.settings.SettingsViewModel
import com.hollow.app.isolation.ui.components.HollowDynamicEmblem
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.isolation.util.GithubReleaseUpdater
import com.hollow.app.ui.theme.JakartaFontFamily
import com.hollow.app.ui.theme.StatusConnected

@Composable
fun AboutScreen(
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onBack: () -> Unit = {},
    onOpenUpdater: () -> Unit = {}
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val settings by viewModel.settings.collectAsState()
    val isRootActive by viewModel.isRootActive.collectAsState()
    val isLsposedActive by viewModel.isLsposedActive.collectAsState()
    val isBinaryReady by viewModel.isBinaryReady.collectAsState()
    val xrayVersion by viewModel.xrayVersion.collectAsState()

    val hasCustomDialer = settings.customDialerCode.isNotBlank()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .padding(horizontal = 18.dp)
            .testTag("about_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp)
    ) {
        // Header Bar
        item(key = "about_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(scheme.surface)
                        .clickable { onBack() }
                        .testTag("top_bar_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = scheme.onSurface,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "About HollowX",
                        fontSize = 25.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = JakartaFontFamily,
                        color = scheme.onBackground
                    )
                    Text(
                        text = "Architecture, features & release info",
                        fontSize = 13.5.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                }
            }
        }

        // Brand Identity Hero Card
        item(key = "about_brand_hero") {
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surface),
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.dp, scheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 24.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(74.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(scheme.surfaceContainerHigh)
                    ) {
                        HollowDynamicEmblem(size = 42.dp)
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "HollowX",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Surface(
                        color = scheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, scheme.outlineVariant)
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} • Build ${BuildConfig.VERSION_CODE}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = scheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "Flagship Android privacy, stealth & network isolation suite in the Hollow ecosystem — powered by LSPosed framework hooks and kernel-level Xray transparent routing.",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        fontFamily = JakartaFontFamily
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onOpenUpdater,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.primary,
                                contentColor = scheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("btn_about_check_updates")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Check Update",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JakartaFontFamily
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(GithubReleaseUpdater.PUBLIC_REPO_URL)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, scheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("btn_about_open_github")
                        ) {
                            Text(
                                text = "GitHub Repo",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                fontFamily = JakartaFontFamily
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        // Core Modules & Capabilities Grouped Card
        item(key = "about_capabilities_card") {
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surface),
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.dp, scheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "CORE MODULES",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily,
                        modifier = Modifier.padding(start = 18.dp, top = 16.dp, bottom = 4.dp)
                    )

                    AboutFeatureRow(
                        icon = Icons.Default.VisibilityOff,
                        title = "App Stealth & Decoy Disguise",
                        description = "Hide target apps from launcher, Recents & Play Store, or camouflage HollowX as Calculator, Notes, Clock, Weather, or a custom icon."
                    )

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = scheme.outlineVariant.copy(alpha = 0.65f),
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )

                    AboutFeatureRow(
                        icon = Icons.Default.Fingerprint,
                        title = "Per-App Hardware Identity Spoofer",
                        description = "Isolate IMEI, Android ID (SSAID), MAC, Build model/fingerprint, Carrier operator, WebRTC, and Root detection per application."
                    )

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = scheme.outlineVariant.copy(alpha = 0.65f),
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )

                    AboutFeatureRow(
                        icon = Icons.Default.GpsFixed,
                        title = "Virtual GPS Teleport",
                        description = "Feed custom coordinates or city presets to individual apps with mock-provider cloak and automatic timezone sync."
                    )

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = scheme.outlineVariant.copy(alpha = 0.65f),
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )

                    AboutFeatureRow(
                        icon = Icons.Default.Public,
                        title = "Xray Transparent Split Proxy",
                        description = "Route selected apps or whole device over VLESS, VMess, Trojan & Shadowsocks with DNS leak protection and Kill Switch."
                    )
                }
            }
        }

        // Stealth Recovery & Runtime Status Card
        item(key = "about_stealth_and_engine") {
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surface),
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.dp, scheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.PhoneAndroid,
                            contentDescription = null,
                            tint = scheme.onSurface,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Stealth Access & Runtime Status",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            fontFamily = JakartaFontFamily
                        )
                    }

                    Text(
                        text = buildString {
                            append("• LSPosed Manager: Open LSPosed → Modules → HollowX → Settings icon\n")
                            if (hasCustomDialer) {
                                append("• Custom Dialer Code: Dial *#*#${settings.customDialerCode}#*#* in Phone app\n")
                            } else {
                                append("• Custom Dialer Code: Not set (configure your own in Settings)\n")
                            }
                            append("• SystemUI Trigger: Long-press Quick Settings Date/Clock header")
                        },
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )

                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.65f))

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        StatusChip(
                            label = "Root",
                            value = if (isRootActive) "Granted" else "Inactive",
                            active = isRootActive
                        )
                        StatusChip(
                            label = "LSPosed",
                            value = if (isLsposedActive) "Active" else "Check Scope",
                            active = isLsposedActive
                        )
                        StatusChip(
                            label = "Xray Core",
                            value = if (isBinaryReady) xrayVersion.take(10) else "On-Demand",
                            active = isBinaryReady
                        )
                    }
                }
            }
        }

        // Hollow Ecosystem Footer
        item(key = "about_footer") {
            Surface(
                color = scheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, scheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = "Part of the Hollow Ecosystem (HollowX • HollowMount • HollowFlix • HollowVPN)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center,
                        fontFamily = JakartaFontFamily
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Public Releases: github.com/${GithubReleaseUpdater.PUBLIC_REPO_SLUG} • Zero Telemetry",
                        fontSize = 11.5.sp,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        fontFamily = JakartaFontFamily
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutFeatureRow(
    icon: ImageVector,
    title: String,
    description: String
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 13.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(scheme.surfaceContainerHigh)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = scheme.onSurface,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                fontFamily = JakartaFontFamily
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = description,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                color = scheme.onSurfaceVariant,
                fontFamily = JakartaFontFamily
            )
        }
    }
}

@Composable
private fun StatusChip(
    label: String,
    value: String,
    active: Boolean
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = if (active) StatusConnected.copy(alpha = 0.12f) else scheme.surfaceContainerHigh,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = label,
                fontSize = 10.5.sp,
                color = scheme.onSurfaceVariant,
                fontFamily = JakartaFontFamily
            )
            Text(
                text = value,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (active) StatusConnected else scheme.onSurface,
                fontFamily = JakartaFontFamily
            )
        }
    }
}
