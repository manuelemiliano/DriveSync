package mx.ulew.drivesync.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import mx.ulew.drivesync.domain.model.SyncStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM google_accounts ORDER BY isActive DESC, addedAtMillis ASC")
    fun observeAccounts(): Flow<List<GoogleAccountEntity>>

    @Query("SELECT * FROM google_accounts")
    suspend fun getAllAccounts(): List<GoogleAccountEntity>

    @Query("SELECT * FROM google_accounts WHERE email = :email LIMIT 1")
    suspend fun getAccountByEmail(email: String): GoogleAccountEntity?

    @Query("SELECT * FROM google_accounts WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveAccount(): GoogleAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(account: GoogleAccountEntity)

    @Query("UPDATE google_accounts SET isActive = 0")
    suspend fun clearActiveFlags()

    @Query("UPDATE google_accounts SET isActive = 1 WHERE email = :email")
    suspend fun markActive(email: String)

    @Transaction
    suspend fun setActiveAccount(email: String) {
        clearActiveFlags()
        markActive(email)
    }

    @Query("UPDATE google_accounts SET driveAuthorized = :authorized, grantedScope = :scope WHERE email = :email")
    suspend fun updateDriveAuthorization(email: String, authorized: Boolean, scope: String)

    @Query("DELETE FROM google_accounts WHERE email = :email")
    suspend fun deleteAccount(email: String)
}

@Dao
interface FolderPairDao {
    @Query("SELECT * FROM folder_pairs ORDER BY id DESC")
    fun observeAllPairs(): Flow<List<FolderPairEntity>>

    @Query("SELECT * FROM folder_pairs WHERE enabled = 1 ORDER BY id ASC")
    suspend fun getEnabledPairs(): List<FolderPairEntity>

    @Query("SELECT * FROM folder_pairs WHERE id = :pairId LIMIT 1")
    suspend fun getPairById(pairId: Long): FolderPairEntity?

    @Query("SELECT * FROM folder_pairs WHERE accountEmail = :email")
    suspend fun getPairsByAccount(email: String): List<FolderPairEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPair(pair: FolderPairEntity): Long

    @Update
    suspend fun updatePair(pair: FolderPairEntity)

    @Query("UPDATE folder_pairs SET enabled = :enabled WHERE id = :pairId")
    suspend fun setPairEnabled(pairId: Long, enabled: Boolean)

    @Query(
        "UPDATE folder_pairs SET lastSyncAtMillis = :timestamp, lastSyncStatus = :status, lastSyncSummary = :summary WHERE id = :pairId"
    )
    suspend fun updateSyncResult(
        pairId: Long,
        timestamp: Long,
        status: SyncStatus,
        summary: String
    )

    @Query("DELETE FROM folder_pairs WHERE id = :pairId")
    suspend fun deletePair(pairId: Long)
}

@Dao
interface SyncStateDao {
    @Query("SELECT * FROM sync_state WHERE pairId = :pairId")
    suspend fun getStatesForPair(pairId: Long): List<SyncStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertState(state: SyncStateEntity)

    @Query("DELETE FROM sync_state WHERE pairId = :pairId AND relativePath = :relativePath")
    suspend fun deleteState(pairId: Long, relativePath: String)

    @Query("DELETE FROM sync_state WHERE pairId = :pairId")
    suspend fun clearStatesForPair(pairId: Long)
}

@Dao
interface SyncLogDao {
    @Query("SELECT * FROM sync_logs ORDER BY startedAtMillis DESC LIMIT 200")
    fun observeLogs(): Flow<List<SyncLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: SyncLogEntity): Long

    @Query("DELETE FROM sync_logs")
    suspend fun clearLogs()
}
