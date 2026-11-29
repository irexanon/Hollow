package com.hollow.app.isolation.data.repository

import com.hollow.app.isolation.data.dao.IsolationDao
import com.hollow.app.isolation.data.entity.AccessAuditLog
import com.hollow.app.isolation.model.AuditAction
import com.hollow.app.isolation.util.HollowResult
import com.hollow.app.isolation.util.runHollowCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

class AuditRepository(
    private val dao: IsolationDao
) {
    val recentAuditLogs: Flow<List<AccessAuditLog>> = dao.getRecentAuditLogs(200)
    val totalAuditCount: Flow<Int> = dao.getTotalAuditCount()

    private val insertCounter = AtomicInteger(0)

    fun getLogsForPackage(packageName: String, limit: Int = 50): Flow<List<AccessAuditLog>> =
        dao.getLogsForPackage(packageName, limit)

    suspend fun insertAuditLog(log: AccessAuditLog): HollowResult<Unit> =
        runHollowCatching("AuditRepository") {
            dao.insertAuditLog(log)
            if (insertCounter.incrementAndGet() % 25 == 0) {
                dao.pruneAuditLogs(500)
            }
        }

    fun recordEvent(
        scope: CoroutineScope,
        packageName: String,
        appName: String,
        requestedPath: String,
        action: AuditAction,
        operation: String = "SHIELD",
        targetResolvedPath: String = "",
        details: String = ""
    ) {
        scope.launch(Dispatchers.IO) {
            insertAuditLog(
                AccessAuditLog(
                    packageName = packageName,
                    appName = appName,
                    requestedPath = requestedPath,
                    targetResolvedPath = targetResolvedPath,
                    action = action,
                    operation = operation,
                    details = details
                )
            )
        }
    }

    suspend fun clearAuditLogs(): HollowResult<Unit> =
        runHollowCatching("AuditRepository") {
            dao.clearAuditLogs()
        }
}
