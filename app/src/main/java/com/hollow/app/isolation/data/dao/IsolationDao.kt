package com.hollow.app.isolation.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.hollow.app.isolation.data.entity.AccessAuditLog
import com.hollow.app.isolation.data.entity.AppIsolationConfig
import kotlinx.coroutines.flow.Flow

@Dao
interface IsolationDao {
    // Configs
    @Query("SELECT * FROM app_isolation_configs ORDER BY isHiddenOrDisguised DESC, appName ASC")
    fun getAllConfigs(): Flow<List<AppIsolationConfig>>

    @Query("SELECT * FROM app_isolation_configs ORDER BY isHiddenOrDisguised DESC, appName ASC")
    suspend fun getAllConfigsSync(): List<AppIsolationConfig>

    @Query("SELECT * FROM app_isolation_configs WHERE instanceKey = :instanceKey LIMIT 1")
    suspend fun getConfigForInstance(instanceKey: String): AppIsolationConfig?

    @Query("SELECT * FROM app_isolation_configs WHERE packageName = :pkg AND userId = 0 LIMIT 1")
    suspend fun getConfigForPackage(pkg: String): AppIsolationConfig?

    @Query("SELECT * FROM app_isolation_configs WHERE isHiddenOrDisguised = 1")
    fun getHiddenOrDisguisedConfigs(): Flow<List<AppIsolationConfig>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateConfig(config: AppIsolationConfig)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConfigs(configs: List<AppIsolationConfig>)

    @Update
    suspend fun updateConfig(config: AppIsolationConfig)

    @Query("DELETE FROM app_isolation_configs WHERE instanceKey = :instanceKey")
    suspend fun deleteConfigForInstance(instanceKey: String)

    @Query("DELETE FROM app_isolation_configs WHERE userId = :userId")
    suspend fun deleteConfigsForUser(userId: Int)

    // Audit Logs
    @Query("SELECT * FROM access_audit_logs ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentAuditLogs(limit: Int = 200): Flow<List<AccessAuditLog>>

    @Query("SELECT * FROM access_audit_logs WHERE packageName = :pkg ORDER BY timestamp DESC LIMIT :limit")
    fun getLogsForPackage(pkg: String, limit: Int = 50): Flow<List<AccessAuditLog>>

    @Insert
    suspend fun insertAuditLog(log: AccessAuditLog)

    @Query("DELETE FROM access_audit_logs WHERE id NOT IN (SELECT id FROM access_audit_logs ORDER BY timestamp DESC LIMIT :maxRows)")
    suspend fun pruneAuditLogs(maxRows: Int = 500)

    @Query("DELETE FROM access_audit_logs")
    suspend fun clearAuditLogs()

    // Statistics
    @Query("SELECT COUNT(*) FROM app_isolation_configs WHERE isHiddenOrDisguised = 1 AND launcherVisibilityMode != 'VISIBLE'")
    fun getHiddenOrDisguisedAppsCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM app_isolation_configs WHERE isIdentitySpoofed = 1")
    fun getIdentitySpoofedAppsCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM app_isolation_configs WHERE spoofLocationEnabled = 1")
    fun getLocationSpoofedAppsCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM access_audit_logs")
    fun getTotalAuditCount(): Flow<Int>
}
