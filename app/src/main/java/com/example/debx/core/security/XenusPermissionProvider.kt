package com.example.debx.core.security

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import androidx.core.content.ContextCompat
import com.example.debx.core.model.AuditLogRecord
import com.example.debx.core.model.PermissionLayer
import com.example.debx.core.model.PolicyAction
import com.example.debx.core.model.XenusDecision
import com.example.debx.core.model.XenusPolicyRule
import com.example.debx.core.model.XenusScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Dedicated XENUS permission provider interface.
 * Preserves modularity for future XENUS policy daemon / IPC integration while
 * enforcing pre-execution validation and immutable audit logging today.
 */
interface XenusPermissionProvider {
    fun observePolicies(): Flow<List<XenusPolicyRule>>
    fun observeAuditLogs(): Flow<List<AuditLogRecord>>
    suspend fun initializeDefaults()
    suspend fun setPolicy(scope: XenusScope, action: PolicyAction)
    suspend fun evaluateAndAudit(
        scope: XenusScope,
        operation: String,
        target: String,
        layer: PermissionLayer = PermissionLayer.XENUS_POLICY
    ): XenusDecision
    suspend fun recordLayerEvent(
        scope: XenusScope,
        layer: PermissionLayer,
        operation: String,
        target: String,
        allowed: Boolean,
        detail: String
    )
    suspend fun clearAuditLogs()
    fun inspectAndroidPermissions(context: Context): List<AndroidPermissionStatus>
    fun inspectLinuxPrivilegeBoundary(): LinuxPrivilegeBoundary
}

data class AndroidPermissionStatus(
    val permissionName: String,
    val label: String,
    val granted: Boolean,
    val layerNote: String
)

data class LinuxPrivilegeBoundary(
    val appUid: Int,
    val effectiveUsername: String,
    val isRooted: Boolean,
    val privilegeSummary: String
)

class DefaultXenusPermissionProvider(
    private val context: Context,
    private val policyDao: XenusPolicyDao,
    private val auditLogDao: AuditLogDao
) : XenusPermissionProvider {

    override fun observePolicies(): Flow<List<XenusPolicyRule>> {
        return policyDao.observeAll().map { entities ->
            val map = entities.associateBy { it.scopeName }
            XenusScope.entries.map { scope ->
                map[scope.name]?.toDomain() ?: XenusPolicyRule(
                    scope = scope,
                    action = scope.defaultAction,
                    updatedAtEpochMs = 0L
                )
            }
        }
    }

    override fun observeAuditLogs(): Flow<List<AuditLogRecord>> {
        return auditLogDao.observeRecent().map { list -> list.map { it.toDomain() } }
    }

    override suspend fun initializeDefaults() {
        policyDao.insertAllIgnore(XenusScope.entries.map { it.defaultEntity() })
    }

    override suspend fun setPolicy(scope: XenusScope, action: PolicyAction) {
        val now = System.currentTimeMillis()
        policyDao.upsert(
            XenusPolicyEntity(
                scopeName = scope.name,
                actionName = action.name,
                updatedAtEpochMs = now
            )
        )
        auditLogDao.insert(
            AuditLogEntity(
                timestampEpochMs = now,
                scopeName = scope.name,
                layerName = PermissionLayer.XENUS_POLICY.name,
                operation = "policy.update",
                target = scope.name,
                allowed = true,
                detail = "XENUS policy updated to ${action.label}"
            )
        )
    }

    override suspend fun evaluateAndAudit(
        scope: XenusScope,
        operation: String,
        target: String,
        layer: PermissionLayer
    ): XenusDecision {
        initializeDefaults()
        val entity = policyDao.getByScope(scope.name)
        val action = entity?.let {
            runCatching { PolicyAction.valueOf(it.actionName) }.getOrDefault(scope.defaultAction)
        } ?: scope.defaultAction

        val now = System.currentTimeMillis()
        return when (action) {
            PolicyAction.ALLOW, PolicyAction.AUDIT_ONLY -> {
                val note = if (action == PolicyAction.AUDIT_ONLY) {
                    "Permitted under XENUS audit-only enforcement"
                } else {
                    "Permitted by XENUS ${scope.title} policy"
                }
                auditLogDao.insert(
                    AuditLogEntity(
                        timestampEpochMs = now,
                        scopeName = scope.name,
                        layerName = layer.name,
                        operation = operation,
                        target = target,
                        allowed = true,
                        detail = note
                    )
                )
                XenusDecision.Granted(scope, note)
            }

            PolicyAction.DENY -> {
                val reason = "XENUS policy denied [$operation] on [$target]: ${scope.title} is set to DENY."
                auditLogDao.insert(
                    AuditLogEntity(
                        timestampEpochMs = now,
                        scopeName = scope.name,
                        layerName = layer.name,
                        operation = operation,
                        target = target,
                        allowed = false,
                        detail = reason
                    )
                )
                XenusDecision.Denied(scope, reason)
            }
        }
    }

    override suspend fun recordLayerEvent(
        scope: XenusScope,
        layer: PermissionLayer,
        operation: String,
        target: String,
        allowed: Boolean,
        detail: String
    ) {
        auditLogDao.insert(
            AuditLogEntity(
                timestampEpochMs = System.currentTimeMillis(),
                scopeName = scope.name,
                layerName = layer.name,
                operation = operation,
                target = target,
                allowed = allowed,
                detail = detail
            )
        )
    }

    override suspend fun clearAuditLogs() {
        auditLogDao.clearAll()
    }

    override fun inspectAndroidPermissions(context: Context): List<AndroidPermissionStatus> {
        val internetGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.INTERNET
        ) == PackageManager.PERMISSION_GRANTED
        val networkStateGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_NETWORK_STATE
        ) == PackageManager.PERMISSION_GRANTED

        return listOf(
            AndroidPermissionStatus(
                permissionName = Manifest.permission.INTERNET,
                label = "Android INTERNET (Install-time)",
                granted = internetGranted,
                layerNote = "Required for pkg repository fetches and rootfs archive downloads."
            ),
            AndroidPermissionStatus(
                permissionName = Manifest.permission.ACCESS_NETWORK_STATE,
                label = "Android ACCESS_NETWORK_STATE (Install-time)",
                granted = networkStateGranted,
                layerNote = "Checks connectivity before repository or archive downloads."
            ),
            AndroidPermissionStatus(
                permissionName = "Scoped App Storage + SAF OpenDocument",
                label = "Persistent App FilesDir + SAF Import",
                granted = true,
                layerNote = "Play-compliant zero-permission storage inside app sandbox; no broad external storage permissions requested."
            )
        )
    }

    override fun inspectLinuxPrivilegeBoundary(): LinuxPrivilegeBoundary {
        val uid = Process.myUid()
        return LinuxPrivilegeBoundary(
            appUid = uid,
            effectiveUsername = "u0_a${uid % 100000}",
            isRooted = false,
            privilegeSummary = "Unprivileged Android App UID $uid. DEBX never claims kernel root; Debian rootless UID mapping requires native libproot.so."
        )
    }
}
