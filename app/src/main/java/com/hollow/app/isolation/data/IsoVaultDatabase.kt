package com.hollow.app.isolation.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.hollow.app.isolation.data.dao.IsolationDao
import com.hollow.app.isolation.data.entity.AccessAuditLog
import com.hollow.app.isolation.data.entity.AppIsolationConfig
import com.hollow.app.isolation.model.AuditAction
import com.hollow.app.isolation.model.DeviceProfilePreset
import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.HideScope
import com.hollow.app.isolation.model.LauncherVisibilityMode

class IsoVaultConverters {
    @TypeConverter
    fun fromAuditAction(action: AuditAction): String = action.name

    @TypeConverter
    fun toAuditAction(name: String): AuditAction = try {
        AuditAction.valueOf(name)
    } catch (_: Exception) {
        AuditAction.REDIRECTED
    }

    @TypeConverter
    fun fromLauncherVisibilityMode(mode: LauncherVisibilityMode): String = mode.name

    @TypeConverter
    fun toLauncherVisibilityMode(name: String): LauncherVisibilityMode = try {
        LauncherVisibilityMode.valueOf(name)
    } catch (_: Exception) {
        LauncherVisibilityMode.VISIBLE
    }

    @TypeConverter
    fun fromDisguiseIconPreset(preset: DisguiseIconPreset): String = preset.name

    @TypeConverter
    fun toDisguiseIconPreset(name: String): DisguiseIconPreset = try {
        DisguiseIconPreset.valueOf(name)
    } catch (_: Exception) {
        DisguiseIconPreset.CALCULATOR
    }

    @TypeConverter
    fun fromDeviceProfilePreset(preset: DeviceProfilePreset): String = preset.name

    @TypeConverter
    fun toDeviceProfilePreset(name: String): DeviceProfilePreset = try {
        DeviceProfilePreset.valueOf(name)
    } catch (_: Exception) {
        DeviceProfilePreset.REAL_HARDWARE
    }
}

@Database(
    entities = [
        AppIsolationConfig::class,
        AccessAuditLog::class
    ],
    version = 13,
    exportSchema = false
)
@TypeConverters(IsoVaultConverters::class)
abstract class IsoVaultDatabase : RoomDatabase() {
    abstract fun isolationDao(): IsolationDao

    companion object {
        @Volatile
        private var INSTANCE: IsoVaultDatabase? = null

        val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `app_isolation_configs_new` (
                        `instanceKey` TEXT NOT NULL,
                        `packageName` TEXT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `appName` TEXT NOT NULL,
                        `lastAccessedTimestamp` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `isHiddenOrDisguised` INTEGER NOT NULL,
                        `launcherVisibilityMode` TEXT NOT NULL,
                        `customLauncherLabel` TEXT NOT NULL,
                        `disguiseIconPreset` TEXT NOT NULL,
                        `hideInSystemUiRecents` INTEGER NOT NULL,
                        `hideFromPlayStore` INTEGER NOT NULL,
                        `spoofInSettings` INTEGER NOT NULL,
                        `customIconBase64` TEXT NOT NULL,
                        `customIconDonorPkg` TEXT NOT NULL,
                        `isIdentitySpoofed` INTEGER NOT NULL,
                        `deviceProfilePreset` TEXT NOT NULL,
                        `spoofBrand` TEXT NOT NULL,
                        `spoofModel` TEXT NOT NULL,
                        `spoofDevice` TEXT NOT NULL,
                        `spoofAndroidId` TEXT NOT NULL,
                        `spoofImei` TEXT NOT NULL,
                        `spoofAdvertisingId` TEXT NOT NULL,
                        `spoofMacAddress` TEXT NOT NULL,
                        `spoofCarrierName` TEXT NOT NULL,
                        `spoofSimOperator` TEXT NOT NULL,
                        `spoofSerial` TEXT NOT NULL,
                        `spoofLocationEnabled` INTEGER NOT NULL,
                        `spoofLatitude` REAL NOT NULL,
                        `spoofLongitude` REAL NOT NULL,
                        `hideMockLocation` INTEGER NOT NULL,
                        `preventScreenshots` INTEGER NOT NULL,
                        `hideOtherApps` INTEGER NOT NULL,
                        `disableLogcatLogging` INTEGER NOT NULL,
                        `fakeBatteryEnabled` INTEGER NOT NULL,
                        `fakeBatteryLevel` INTEGER NOT NULL,
                        `knoxWarrantyBitSpoof` INTEGER NOT NULL,
                        `hideRootAndXposed` INTEGER NOT NULL,
                        `hideAdbAndDevOptions` INTEGER NOT NULL,
                        `hideVpnAndProxy` INTEGER NOT NULL,
                        `blockClipboardRead` INTEGER NOT NULL,
                        `spoofGpuFingerprint` INTEGER NOT NULL,
                        `spoofBrowserUserAgent` INTEGER NOT NULL,
                        `anonymizeSensors` INTEGER NOT NULL,
                        `blockCellTowerTracking` INTEGER NOT NULL,
                        `autoSyncTimezone` INTEGER NOT NULL,
                        `disableAllNetworking` INTEGER NOT NULL,
                        `spoofManufacturer` TEXT NOT NULL,
                        `spoofProduct` TEXT NOT NULL,
                        `spoofBoard` TEXT NOT NULL,
                        `spoofHardware` TEXT NOT NULL,
                        `spoofBootloader` TEXT NOT NULL,
                        `spoofFingerprint` TEXT NOT NULL,
                        `spoofGpuVendor` TEXT NOT NULL,
                        `spoofGpuRenderer` TEXT NOT NULL,
                        `spoofCpuCores` INTEGER NOT NULL,
                        `spoofRamGb` INTEGER NOT NULL,
                        `spoofScreenResolution` TEXT NOT NULL,
                        `spoofScreenDpi` INTEGER NOT NULL,
                        `spoofTimezoneId` TEXT NOT NULL,
                        `spoofLocaleTag` TEXT NOT NULL,
                        `customUserAgent` TEXT NOT NULL,
                        `spoofWebRtc` INTEGER NOT NULL,
                        `spoofCanvasNoise` INTEGER NOT NULL,
                        `spoofAudioContext` INTEGER NOT NULL,
                        `spoofClientHints` INTEGER NOT NULL,
                        `spoofFontEnumeration` INTEGER NOT NULL,
                        `vpnProxyEnabled` INTEGER NOT NULL,
                        `proxyServerId` TEXT NOT NULL,
                        `requireVpnForNetwork` INTEGER NOT NULL,
                        `matchTimezoneWithIp` INTEGER NOT NULL,
                        `webViewProxyEnabled` INTEGER NOT NULL,
                        `trustAllCerts` INTEGER NOT NULL,
                        `privacyProfileId` TEXT NOT NULL,
                        `deadmanSwitchEnabled` INTEGER NOT NULL,
                        `spoofDrmWidevine` INTEGER NOT NULL,
                        `sensorBiasNeutralizer` INTEGER NOT NULL,
                        `spoofWifiBssid` INTEGER NOT NULL,
                        `spoofNetworkType` TEXT NOT NULL,
                        `spoofWifiSsid` TEXT NOT NULL,
                        `spoofWifiBssidValue` TEXT NOT NULL,
                        `spoofWifiRssi` INTEGER NOT NULL,
                        `spoofWifiLinkSpeed` INTEGER NOT NULL,
                        `spoofNetworkCountryIso` TEXT NOT NULL,
                        `spoofNetworkOperatorNumeric` TEXT NOT NULL,
                        `hideCloneEnvironment` INTEGER NOT NULL,
                        PRIMARY KEY(`instanceKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `app_isolation_configs_new` (
                        instanceKey, packageName, userId, appName, lastAccessedTimestamp, createdAt,
                        isHiddenOrDisguised, launcherVisibilityMode, customLauncherLabel, disguiseIconPreset,
                        hideInSystemUiRecents, hideFromPlayStore, spoofInSettings, customIconBase64, customIconDonorPkg,
                        isIdentitySpoofed, deviceProfilePreset, spoofBrand, spoofModel, spoofDevice,
                        spoofAndroidId, spoofImei, spoofAdvertisingId, spoofMacAddress, spoofCarrierName,
                        spoofSimOperator, spoofSerial, spoofLocationEnabled, spoofLatitude, spoofLongitude,
                        hideMockLocation, preventScreenshots, hideOtherApps, disableLogcatLogging,
                        fakeBatteryEnabled, fakeBatteryLevel, knoxWarrantyBitSpoof,
                        hideRootAndXposed, hideAdbAndDevOptions, hideVpnAndProxy, blockClipboardRead,
                        spoofGpuFingerprint, spoofBrowserUserAgent, anonymizeSensors, blockCellTowerTracking,
                        autoSyncTimezone, disableAllNetworking,
                        spoofManufacturer, spoofProduct, spoofBoard, spoofHardware, spoofBootloader,
                        spoofFingerprint, spoofGpuVendor, spoofGpuRenderer, spoofCpuCores, spoofRamGb,
                        spoofScreenResolution, spoofScreenDpi, spoofTimezoneId, spoofLocaleTag, customUserAgent,
                        spoofWebRtc, spoofCanvasNoise, spoofAudioContext, spoofClientHints, spoofFontEnumeration,
                        vpnProxyEnabled, proxyServerId, requireVpnForNetwork, matchTimezoneWithIp,
                        webViewProxyEnabled, trustAllCerts,
                        privacyProfileId, deadmanSwitchEnabled, spoofDrmWidevine, sensorBiasNeutralizer, spoofWifiBssid,
                        spoofNetworkType, spoofWifiSsid, spoofWifiBssidValue, spoofWifiRssi, spoofWifiLinkSpeed,
                        spoofNetworkCountryIso, spoofNetworkOperatorNumeric, hideCloneEnvironment
                    )
                    SELECT
                        packageName, packageName, 0, appName, lastAccessedTimestamp, createdAt,
                        isHiddenOrDisguised, launcherVisibilityMode, customLauncherLabel, disguiseIconPreset,
                        hideInSystemUiRecents, hideFromPlayStore, spoofInSettings, customIconBase64, customIconDonorPkg,
                        isIdentitySpoofed, deviceProfilePreset, spoofBrand, spoofModel, spoofDevice,
                        spoofAndroidId, spoofImei, spoofAdvertisingId, spoofMacAddress, spoofCarrierName,
                        spoofSimOperator, spoofSerial, spoofLocationEnabled, spoofLatitude, spoofLongitude,
                        hideMockLocation, preventScreenshots, hideOtherApps, disableLogcatLogging,
                        fakeBatteryEnabled, fakeBatteryLevel, knoxWarrantyBitSpoof,
                        hideRootAndXposed, hideAdbAndDevOptions, hideVpnAndProxy, blockClipboardRead,
                        spoofGpuFingerprint, spoofBrowserUserAgent, anonymizeSensors, blockCellTowerTracking,
                        autoSyncTimezone, disableAllNetworking,
                        spoofManufacturer, spoofProduct, spoofBoard, spoofHardware, spoofBootloader,
                        spoofFingerprint, spoofGpuVendor, spoofGpuRenderer, spoofCpuCores, spoofRamGb,
                        spoofScreenResolution, spoofScreenDpi, spoofTimezoneId, spoofLocaleTag, customUserAgent,
                        spoofWebRtc, spoofCanvasNoise, spoofAudioContext, spoofClientHints, spoofFontEnumeration,
                        vpnProxyEnabled, proxyServerId, requireVpnForNetwork, matchTimezoneWithIp,
                        webViewProxyEnabled, trustAllCerts,
                        privacyProfileId, deadmanSwitchEnabled, spoofDrmWidevine, sensorBiasNeutralizer, spoofWifiBssid,
                        spoofNetworkType, spoofWifiSsid, spoofWifiBssidValue, spoofWifiRssi, spoofWifiLinkSpeed,
                        spoofNetworkCountryIso, spoofNetworkOperatorNumeric, 1
                    FROM `app_isolation_configs`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `app_isolation_configs`")
                db.execSQL("ALTER TABLE `app_isolation_configs_new` RENAME TO `app_isolation_configs`")
            }
        }

        val MIGRATION_11_12 = object : androidx.room.migration.Migration(11, 12) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_access_audit_logs_timestamp` ON `access_audit_logs` (`timestamp`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_access_audit_logs_packageName_timestamp` ON `access_audit_logs` (`packageName`, `timestamp`)"
                )
            }
        }

        val MIGRATION_12_13 = object : androidx.room.migration.Migration(12, 13) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `app_isolation_configs` ADD COLUMN `hideScopesMask` INTEGER NOT NULL DEFAULT ${HideScope.DEFAULT_HIDDEN_MASK}"
                )
                db.execSQL(
                    "ALTER TABLE `app_isolation_configs` ADD COLUMN `hideScopeCustomized` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        fun getDatabase(context: Context): IsoVaultDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    IsoVaultDatabase::class.java,
                    "isovault_database"
                )
                    .addMigrations(MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13)
                    .fallbackToDestructiveMigration()
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
