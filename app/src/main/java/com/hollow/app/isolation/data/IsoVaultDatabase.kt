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
    version = 10,
    exportSchema = false
)
@TypeConverters(IsoVaultConverters::class)
abstract class IsoVaultDatabase : RoomDatabase() {
    abstract fun isolationDao(): IsolationDao

    companion object {
        @Volatile
        private var INSTANCE: IsoVaultDatabase? = null

        fun getDatabase(context: Context): IsoVaultDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    IsoVaultDatabase::class.java,
                    "isovault_database"
                )
                    .fallbackToDestructiveMigration()
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
