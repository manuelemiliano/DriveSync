package mx.ulew.drivesync.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import mx.ulew.drivesync.domain.model.ConflictPolicy
import mx.ulew.drivesync.domain.model.SyncInterval
import mx.ulew.drivesync.domain.model.SyncMode
import mx.ulew.drivesync.domain.model.SyncStatus

class SyncTypeConverters {
    @TypeConverter
    fun fromSyncMode(mode: SyncMode): String = mode.name

    @TypeConverter
    fun toSyncMode(value: String): SyncMode =
        runCatching { SyncMode.valueOf(value) }.getOrDefault(SyncMode.TWO_WAY)

    @TypeConverter
    fun fromConflictPolicy(policy: ConflictPolicy): String = policy.name

    @TypeConverter
    fun toConflictPolicy(value: String): ConflictPolicy =
        runCatching { ConflictPolicy.valueOf(value) }.getOrDefault(ConflictPolicy.NEWEST_WINS)

    @TypeConverter
    fun fromSyncInterval(interval: SyncInterval): String = interval.name

    @TypeConverter
    fun toSyncInterval(value: String): SyncInterval =
        runCatching { SyncInterval.valueOf(value) }.getOrDefault(SyncInterval.HOURS_1)

    @TypeConverter
    fun fromSyncStatus(status: SyncStatus?): String? = status?.name

    @TypeConverter
    fun toSyncStatus(value: String?): SyncStatus? =
        value?.let { runCatching { SyncStatus.valueOf(it) }.getOrNull() }
}

@Database(
    entities = [
        GoogleAccountEntity::class,
        FolderPairEntity::class,
        SyncStateEntity::class,
        SyncLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(SyncTypeConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun folderPairDao(): FolderPairDao
    abstract fun syncStateDao(): SyncStateDao
    abstract fun syncLogDao(): SyncLogDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "drivesync_database.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = false)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
