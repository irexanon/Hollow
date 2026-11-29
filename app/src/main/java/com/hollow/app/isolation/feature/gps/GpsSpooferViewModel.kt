package com.hollow.app.isolation.feature.gps

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hollow.app.isolation.data.entity.AppIsolationConfig
import com.hollow.app.isolation.data.repository.AuditRepository
import com.hollow.app.isolation.data.repository.IsolationConfigRepository
import com.hollow.app.isolation.data.repository.SettingsRepository
import com.hollow.app.isolation.model.AuditAction
import com.hollow.app.isolation.pkg.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

data class CityLocationPreset(
    val label: String,
    val code: String,
    val lat: Double,
    val lng: Double,
    val tz: String,
    val locale: String
)

val CITY_PRESETS = listOf(
    CityLocationPreset("New York", "US", 40.7128, -74.0060, "America/New_York", "en-US"),
    CityLocationPreset("London", "GB", 51.5074, -0.1278, "Europe/London", "en-GB"),
    CityLocationPreset("Tokyo", "JP", 35.6762, 139.6503, "Asia/Tokyo", "ja-JP"),
    CityLocationPreset("Zurich", "CH", 47.3769, 8.5417, "Europe/Zurich", "de-CH"),
    CityLocationPreset("Frankfurt", "DE", 50.1109, 8.6821, "Europe/Berlin", "de-DE"),
    CityLocationPreset("Singapore", "SG", 1.3521, 103.8198, "Asia/Singapore", "en-SG"),
    CityLocationPreset("Sydney", "AU", -33.8688, 151.2093, "Australia/Sydney", "en-AU"),
    CityLocationPreset("San Francisco", "US", 37.7749, -122.4194, "America/Los_Angeles", "en-US")
)

class GpsSpooferViewModel(
    private val app: Application,
    private val configRepository: IsolationConfigRepository,
    private val settingsRepository: SettingsRepository,
    private val auditRepository: AuditRepository
) : ViewModel() {

    val allInstalledApps: StateFlow<List<InstalledAppInfo>> = configRepository.allInstalledApps

    val locationSpoofedCount: StateFlow<Int> = configRepository.locationSpoofedCount.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        0
    )

    fun toggleAppGps(appInfo: InstalledAppInfo, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = configRepository.getConfigForInstance(appInfo.packageName, appInfo.userId)
                ?: AppIsolationConfig(
                    instanceKey = appInfo.instanceKey,
                    packageName = appInfo.packageName,
                    userId = appInfo.userId,
                    appName = appInfo.appName
                )
            val updated = existing.copy(
                spoofLocationEnabled = enabled,
                lastAccessedTimestamp = System.currentTimeMillis()
            )
            configRepository.insertOrUpdateConfig(updated)
            configRepository.syncStealthRulesToHooksNow()
            if (enabled) {
                val coords = String.format(Locale.US, "%.4f, %.4f", existing.spoofLatitude, existing.spoofLongitude)
                auditRepository.recordEvent(
                    scope = viewModelScope,
                    packageName = appInfo.packageName,
                    appName = appInfo.appName,
                    requestedPath = "GPS Location Spoofed • $coords",
                    action = AuditAction.REDIRECTED,
                    operation = "GPS_SPOOF"
                )
                settingsRepository.postStatusMessage("${appInfo.appName}: Virtual GPS activated (${existing.spoofLatitude}, ${existing.spoofLongitude})")
            } else {
                auditRepository.recordEvent(
                    scope = viewModelScope,
                    packageName = appInfo.packageName,
                    appName = appInfo.appName,
                    requestedPath = "Real GPS Location Restored",
                    action = AuditAction.PERMITTED,
                    operation = "GPS_SPOOF"
                )
                settingsRepository.postStatusMessage("${appInfo.appName}: Real GPS location restored")
            }
        }
    }

    fun saveAppGpsConfig(
        appInfo: InstalledAppInfo,
        enabled: Boolean,
        latitude: Double,
        longitude: Double,
        hideMockLocation: Boolean,
        autoSyncTimezone: Boolean,
        timezoneId: String,
        localeTag: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = configRepository.getConfigForInstance(appInfo.packageName, appInfo.userId)
                ?: AppIsolationConfig(
                    instanceKey = appInfo.instanceKey,
                    packageName = appInfo.packageName,
                    userId = appInfo.userId,
                    appName = appInfo.appName
                )
            val updated = existing.copy(
                spoofLocationEnabled = enabled,
                spoofLatitude = latitude,
                spoofLongitude = longitude,
                hideMockLocation = hideMockLocation,
                autoSyncTimezone = autoSyncTimezone,
                spoofTimezoneId = timezoneId.trim(),
                spoofLocaleTag = localeTag.trim(),
                lastAccessedTimestamp = System.currentTimeMillis()
            )
            configRepository.insertOrUpdateConfig(updated)
            configRepository.syncStealthRulesToHooksNow()
            if (enabled) {
                val coords = String.format(Locale.US, "%.4f, %.4f", latitude, longitude)
                auditRepository.recordEvent(
                    scope = viewModelScope,
                    packageName = appInfo.packageName,
                    appName = appInfo.appName,
                    requestedPath = "GPS Location Teleported • $coords",
                    action = AuditAction.REDIRECTED,
                    operation = "GPS_SPOOF"
                )
                settingsRepository.postStatusMessage("${appInfo.appName}: Teleported to $latitude, $longitude")
            } else {
                auditRepository.recordEvent(
                    scope = viewModelScope,
                    packageName = appInfo.packageName,
                    appName = appInfo.appName,
                    requestedPath = "Real GPS Location Restored",
                    action = AuditAction.PERMITTED,
                    operation = "GPS_SPOOF"
                )
                settingsRepository.postStatusMessage("${appInfo.appName}: Real GPS location restored")
            }
        }
    }

    fun setAllAppsGps(enabled: Boolean, defaultCity: CityLocationPreset = CITY_PRESETS.first()) {
        viewModelScope.launch(Dispatchers.IO) {
            val all = allInstalledApps.value
            for (appItem in all) {
                val existing = configRepository.getConfigForInstance(appItem.packageName, appItem.userId)
                    ?: AppIsolationConfig(
                        instanceKey = appItem.instanceKey,
                        packageName = appItem.packageName,
                        userId = appItem.userId,
                        appName = appItem.appName
                    )
                val updated = existing.copy(
                    spoofLocationEnabled = enabled,
                    spoofLatitude = if (enabled) defaultCity.lat else existing.spoofLatitude,
                    spoofLongitude = if (enabled) defaultCity.lng else existing.spoofLongitude,
                    spoofTimezoneId = if (enabled) defaultCity.tz else existing.spoofTimezoneId,
                    spoofLocaleTag = if (enabled) defaultCity.locale else existing.spoofLocaleTag,
                    autoSyncTimezone = true,
                    hideMockLocation = true,
                    lastAccessedTimestamp = System.currentTimeMillis()
                )
                configRepository.insertOrUpdateConfig(updated)
            }
            configRepository.syncStealthRulesToHooksNow()
            auditRepository.recordEvent(
                scope = viewModelScope,
                packageName = app.packageName,
                appName = "GPS Spoofer",
                requestedPath = if (enabled) {
                    "GPS Location Teleported (${all.size} apps) • ${defaultCity.label}"
                } else {
                    "Real GPS Restored (All Apps)"
                },
                action = if (enabled) AuditAction.REDIRECTED else AuditAction.PERMITTED,
                operation = "GPS_BATCH"
            )
            settingsRepository.postStatusMessage(
                if (enabled) "Virtual GPS enabled for all apps [${defaultCity.label}]"
                else "Real GPS restored for all apps"
            )
        }
    }
}
