package mx.ulew.drivesync.data.repository

import android.net.Uri
import mx.ulew.drivesync.data.local.AccountDao
import mx.ulew.drivesync.data.local.FolderPairDao
import mx.ulew.drivesync.data.local.FolderPairEntity
import mx.ulew.drivesync.data.local.PreferencesDataStore
import mx.ulew.drivesync.data.local.SyncLogDao
import mx.ulew.drivesync.data.local.SyncStateDao
import mx.ulew.drivesync.data.remote.DriveRepository
import mx.ulew.drivesync.data.saf.SafFileSystem
import mx.ulew.drivesync.data.sync.SyncWorkScheduler
import mx.ulew.drivesync.domain.model.DriveFolderNode
import mx.ulew.drivesync.domain.model.DriveScopeOption
import mx.ulew.drivesync.domain.model.FolderPair
import mx.ulew.drivesync.domain.model.GoogleAccountInfo
import mx.ulew.drivesync.domain.model.SyncLog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SyncRepository(
    private val accountDao: AccountDao,
    private val folderPairDao: FolderPairDao,
    private val syncStateDao: SyncStateDao,
    private val syncLogDao: SyncLogDao,
    private val driveRepository: DriveRepository,
    private val safFileSystem: SafFileSystem,
    private val preferencesDataStore: PreferencesDataStore,
    private val workScheduler: SyncWorkScheduler
) {
    val accounts: Flow<List<GoogleAccountInfo>> =
        accountDao.observeAccounts().map { list -> list.map { it.toDomain() } }

    val folderPairs: Flow<List<FolderPair>> =
        folderPairDao.observeAllPairs().map { list -> list.map { it.toDomain() } }

    val syncLogs: Flow<List<SyncLog>> =
        syncLogDao.observeLogs().map { list -> list.map { it.toDomain() } }

    val preferredDriveScope: Flow<DriveScopeOption> = preferencesDataStore.preferredScope
    val defaultWifiOnly: Flow<Boolean> = preferencesDataStore.defaultWifiOnly
    val defaultChargingOnly: Flow<Boolean> = preferencesDataStore.defaultChargingOnly

    suspend fun setPreferredScope(scope: DriveScopeOption) {
        preferencesDataStore.setPreferredScope(scope)
    }

    suspend fun setActiveAccount(email: String) {
        accountDao.setActiveAccount(email)
    }

    suspend fun savePair(pair: FolderPair): Long {
        val insertedId = folderPairDao.upsertPair(FolderPairEntity.fromDomain(pair))
        val effectiveId = if (pair.id > 0L) pair.id else insertedId
        val savedPair = pair.copy(id = effectiveId)
        workScheduler.scheduleOrCancelPair(savedPair)
        return effectiveId
    }

    suspend fun togglePairEnabled(pair: FolderPair, enabled: Boolean) {
        folderPairDao.setPairEnabled(pair.id, enabled)
        workScheduler.scheduleOrCancelPair(pair.copy(enabled = enabled))
    }

    suspend fun deletePair(pairId: Long) {
        workScheduler.cancelPairSchedule(pairId)
        syncStateDao.clearStatesForPair(pairId)
        folderPairDao.deletePair(pairId)
    }

    suspend fun clearLogs() {
        syncLogDao.clearLogs()
    }

    suspend fun listDriveFolders(accountEmail: String, parentId: String): List<DriveFolderNode> =
        driveRepository.listFolders(accountEmail, parentId)

    suspend fun createDriveFolder(
        accountEmail: String,
        parentId: String,
        name: String
    ): DriveFolderNode = driveRepository.createFolder(accountEmail, parentId, name)

    fun resolveLocalDisplayPath(treeUri: Uri): String =
        safFileSystem.resolveDisplayName(treeUri)

    fun isLocalUriAccessible(treeUri: String): Boolean =
        safFileSystem.isTreeUriAccessible(treeUri)
}
