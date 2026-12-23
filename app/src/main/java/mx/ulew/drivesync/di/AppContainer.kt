package mx.ulew.drivesync.di

import android.content.Context
import mx.ulew.drivesync.BuildConfig
import mx.ulew.drivesync.data.auth.GoogleAuthManager
import mx.ulew.drivesync.data.auth.GoogleUserInfoApi
import mx.ulew.drivesync.data.local.AppDatabase
import mx.ulew.drivesync.data.local.PreferencesDataStore
import mx.ulew.drivesync.data.local.TokenStorage
import mx.ulew.drivesync.data.remote.DriveApiService
import mx.ulew.drivesync.data.remote.DriveRepository
import mx.ulew.drivesync.data.repository.SyncRepository
import mx.ulew.drivesync.data.saf.SafFileSystem
import mx.ulew.drivesync.data.sync.SyncEngine
import mx.ulew.drivesync.data.sync.SyncWorkScheduler
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase = AppDatabase.getInstance(appContext)
    val tokenStorage: TokenStorage = TokenStorage(appContext)
    val preferencesDataStore: PreferencesDataStore = PreferencesDataStore(appContext)
    val safFileSystem: SafFileSystem = SafFileSystem(appContext)
    val workScheduler: SyncWorkScheduler = SyncWorkScheduler(appContext)

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .apply {
            if (BuildConfig.DEBUG) {
                // Only log basic lines, never headers or bodies containing OAuth tokens
                addInterceptor(
                    HttpLoggingInterceptor().apply {
                        level = HttpLoggingInterceptor.Level.BASIC
                    }
                )
            }
        }
        .build()

    private val driveRetrofit: Retrofit = Retrofit.Builder()
        .baseUrl("https://www.googleapis.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()

    private val driveApiService: DriveApiService =
        driveRetrofit.create(DriveApiService::class.java)

    private val googleUserInfoApi: GoogleUserInfoApi =
        driveRetrofit.create(GoogleUserInfoApi::class.java)

    val authManager: GoogleAuthManager = GoogleAuthManager(
        appContext = appContext,
        accountDao = database.accountDao(),
        tokenStorage = tokenStorage,
        userInfoApi = googleUserInfoApi
    )

    val driveRepository: DriveRepository = DriveRepository(
        api = driveApiService,
        authManager = authManager,
        moshi = moshi
    )

    val syncEngine: SyncEngine = SyncEngine(
        folderPairDao = database.folderPairDao(),
        syncStateDao = database.syncStateDao(),
        syncLogDao = database.syncLogDao(),
        safFileSystem = safFileSystem,
        driveRepository = driveRepository
    )

    val syncRepository: SyncRepository = SyncRepository(
        accountDao = database.accountDao(),
        folderPairDao = database.folderPairDao(),
        syncStateDao = database.syncStateDao(),
        syncLogDao = database.syncLogDao(),
        driveRepository = driveRepository,
        safFileSystem = safFileSystem,
        preferencesDataStore = preferencesDataStore,
        workScheduler = workScheduler
    )
}
