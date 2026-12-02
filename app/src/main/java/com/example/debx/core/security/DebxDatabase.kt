package com.example.debx.core.security

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.debx.core.model.PermissionLayer
import com.example.debx.core.model.PolicyAction
import com.example.debx.core.model.XenusScope
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "xenus_policies")
data class XenusPolicyEntity(
    @PrimaryKey val scopeName: String,
    val actionName: String,
    val updatedAtEpochMs: Long
)

@Entity(tableName = "xenus_audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampEpochMs: Long,
    val scopeName: String,
    val layerName: String,
    val operation: String,
    val target: String,
    val allowed: Boolean,
    val detail: String
)

@Entity(tableName = "debx_packages")
data class PackageEntity(
    @PrimaryKey val name: String,
    val version: String,
    val latestVersion: String,
    val architecture: String,
    val description: String,
    val repository: String,
    val packageType: String,
    val installed: Boolean,
    val upgradeAvailable: Boolean,
    val installedAtEpochMs: Long?
)

@Entity(tableName = "debx_distros")
data class DistroRecordEntity(
    @PrimaryKey val id: String,
    val stateName: String,
    val rootfsPath: String,
    val installedSizeBytes: Long,
    val lastVerifiedSha256: String?,
    val statusDetail: String,
    val updatedAtEpochMs: Long
)

@Dao
interface XenusPolicyDao {
    @Query("SELECT * FROM xenus_policies")
    fun observeAll(): Flow<List<XenusPolicyEntity>>

    @Query("SELECT * FROM xenus_policies WHERE scopeName = :scopeName LIMIT 1")
    suspend fun getByScope(scopeName: String): XenusPolicyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: XenusPolicyEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(entities: List<XenusPolicyEntity>)
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM xenus_audit_logs ORDER BY timestampEpochMs DESC, id DESC LIMIT 200")
    fun observeRecent(): Flow<List<AuditLogEntity>>

    @Insert
    suspend fun insert(entry: AuditLogEntity)

    @Query("DELETE FROM xenus_audit_logs")
    suspend fun clearAll()
}

@Dao
interface PackageDao {
    @Query("SELECT * FROM debx_packages ORDER BY installed DESC, name ASC")
    fun observeAll(): Flow<List<PackageEntity>>

    @Query("SELECT * FROM debx_packages WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): PackageEntity?

    @Query("SELECT * FROM debx_packages")
    suspend fun getAllOnce(): List<PackageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PackageEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(entities: List<PackageEntity>)
}

@Dao
interface DistroDao {
    @Query("SELECT * FROM debx_distros")
    fun observeAll(): Flow<List<DistroRecordEntity>>

    @Query("SELECT * FROM debx_distros WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DistroRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DistroRecordEntity)
}

@Database(
    entities = [
        XenusPolicyEntity::class,
        AuditLogEntity::class,
        PackageEntity::class,
        DistroRecordEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class DebxDatabase : RoomDatabase() {
    abstract fun xenusPolicyDao(): XenusPolicyDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun packageDao(): PackageDao
    abstract fun distroDao(): DistroDao

    companion object {
        @Volatile
        private var instance: DebxDatabase? = null

        fun getInstance(context: Context): DebxDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DebxDatabase::class.java,
                    "debx_core.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}

fun XenusScope.defaultEntity(): XenusPolicyEntity = XenusPolicyEntity(
    scopeName = name,
    actionName = defaultAction.name,
    updatedAtEpochMs = System.currentTimeMillis()
)

fun AuditLogEntity.toDomain(): com.example.debx.core.model.AuditLogRecord =
    com.example.debx.core.model.AuditLogRecord(
        id = id,
        timestampEpochMs = timestampEpochMs,
        scope = runCatching { XenusScope.valueOf(scopeName) }.getOrDefault(XenusScope.PROCESSES),
        layer = runCatching { PermissionLayer.valueOf(layerName) }.getOrDefault(PermissionLayer.XENUS_POLICY),
        operation = operation,
        target = target,
        allowed = allowed,
        detail = detail
    )

fun XenusPolicyEntity.toDomain(): com.example.debx.core.model.XenusPolicyRule {
    val scope = runCatching { XenusScope.valueOf(scopeName) }.getOrDefault(XenusScope.PROCESSES)
    val action = runCatching { PolicyAction.valueOf(actionName) }.getOrDefault(PolicyAction.ALLOW)
    return com.example.debx.core.model.XenusPolicyRule(scope, action, updatedAtEpochMs)
}
