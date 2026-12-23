package mx.ulew.drivesync.ui.viewmodel

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import mx.ulew.drivesync.data.auth.DriveAuthResult
import mx.ulew.drivesync.data.auth.GoogleAuthManager
import mx.ulew.drivesync.data.repository.SyncRepository
import mx.ulew.drivesync.data.sync.SyncEngine
import mx.ulew.drivesync.di.AppContainer
import mx.ulew.drivesync.domain.model.DriveFolderNode
import mx.ulew.drivesync.domain.model.DriveScopeOption
import mx.ulew.drivesync.domain.model.FolderPair
import mx.ulew.drivesync.domain.model.GoogleAccountInfo
import mx.ulew.drivesync.domain.model.SyncLog
import mx.ulew.drivesync.domain.model.SyncProgress
import mx.ulew.drivesync.domain.model.SyncSummary
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AuthFeedback(
    val message: String,
    val isError: Boolean
)

sealed class DriveBrowserStatus {
    data object Idle : DriveBrowserStatus()
    data object Loading : DriveBrowserStatus()
    data class Loaded(val folders: List<DriveFolderNode>) : DriveBrowserStatus()
    data class Error(val message: String) : DriveBrowserStatus()
}

data class DriveBrowserUiState(
    val isVisible: Boolean = false,
    val accountEmail: String = "",
    val breadcrumb: List<DriveFolderNode> = listOf(DriveFolderNode("root", "Mi unidad")),
    val status: DriveBrowserStatus = DriveBrowserStatus.Idle,
    val isCreatingFolder: Boolean = false
) {
    val currentFolder: DriveFolderNode
        get() = breadcrumb.lastOrNull() ?: DriveFolderNode("root", "Mi unidad")

    val formattedPath: String
        get() = breadcrumb.joinToString(" / ") { it.name }
}

class DriveSyncViewModel(
    private val repository: SyncRepository,
    private val authManager: GoogleAuthManager,
    private val syncEngine: SyncEngine
) : ViewModel() {

    val accounts: StateFlow<List<GoogleAccountInfo>> = repository.accounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pairs: StateFlow<List<FolderPair>> = repository.folderPairs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val logs: StateFlow<List<SyncLog>> = repository.syncLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val preferredScope: StateFlow<DriveScopeOption> = repository.preferredDriveScope
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DriveScopeOption.DRIVE)

    val syncProgress: StateFlow<SyncProgress?> = syncEngine.progress

    val appPackageName: String
        get() = authManager.getAppPackageName()

    val signingSha1: String by lazy { authManager.getSigningSha1Fingerprint() }

    private val _isAuthLoading = MutableStateFlow(false)
    val isAuthLoading: StateFlow<Boolean> = _isAuthLoading.asStateFlow()

    private val _authFeedback = MutableStateFlow<AuthFeedback?>(null)
    val authFeedback: StateFlow<AuthFeedback?> = _authFeedback.asStateFlow()

    private val _lastSummary = MutableStateFlow<SyncSummary?>(null)
    val lastSummary: StateFlow<SyncSummary?> = _lastSummary.asStateFlow()

    // Event stream so launching IntentSender is never cancelled by recomposition
    private val _driveResolutionEvents =
        MutableSharedFlow<DriveAuthResult.ResolutionRequired>(extraBufferCapacity = 4)
    val driveResolutionEvents: SharedFlow<DriveAuthResult.ResolutionRequired> =
        _driveResolutionEvents.asSharedFlow()

    // Persisted across configuration changes while Play Services consent UI is in foreground
    private var activeConsentEmail: String = ""
    private var activeConsentScope: DriveScopeOption = DriveScopeOption.DRIVE

    private val _browserState = MutableStateFlow(DriveBrowserUiState())
    val browserState: StateFlow<DriveBrowserUiState> = _browserState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun dismissAuthFeedback() {
        _authFeedback.value = null
    }

    fun reportAuthError(message: String) {
        _authFeedback.value = AuthFeedback(message, isError = true)
        _messages.tryEmit(message)
    }

    fun setPreferredScope(scope: DriveScopeOption) {
        viewModelScope.launch {
            repository.setPreferredScope(scope)
        }
    }

    fun onSystemGoogleAccountSelected(email: String) {
        viewModelScope.launch {
            _isAuthLoading.value = true
            _authFeedback.value = null
            try {
                val scope = preferredScope.value
                val account = authManager.registerChosenGoogleAccount(email, scope)
                _authFeedback.value = AuthFeedback(
                    "Cuenta seleccionada (${account.email}). Solicitando permiso de Google Drive…",
                    isError = false
                )
                performDriveAuthorization(account.email, scope)
            } finally {
                _isAuthLoading.value = false
            }
        }
    }

    fun authorizeDriveForAccount(email: String, scopeOption: DriveScopeOption = preferredScope.value) {
        viewModelScope.launch {
            _isAuthLoading.value = true
            _authFeedback.value = null
            try {
                performDriveAuthorization(email, scopeOption)
            } finally {
                _isAuthLoading.value = false
            }
        }
    }

    private suspend fun performDriveAuthorization(
        email: String,
        scopeOption: DriveScopeOption
    ) {
        when (val result = authManager.requestDriveAuthorization(email, scopeOption)) {
            is DriveAuthResult.Authorized -> {
                val msg = "Google Drive autorizado para $email"
                _authFeedback.value = AuthFeedback(msg, isError = false)
                _messages.tryEmit(msg)
            }
            is DriveAuthResult.ResolutionRequired -> {
                activeConsentEmail = result.email
                activeConsentScope = result.scopeOption
                _driveResolutionEvents.emit(result)
            }
            is DriveAuthResult.Error -> {
                _authFeedback.value = AuthFeedback(result.message, isError = true)
                _messages.tryEmit(result.message)
            }
        }
    }

    fun onDriveAuthorizationActivityResult(
        resultCode: Int,
        intentData: Intent?
    ) {
        val email = activeConsentEmail
        val scopeOption = activeConsentScope
        if (email.isBlank()) {
            reportAuthError("No se encontró una solicitud de autorización de Drive pendiente.")
            return
        }
        viewModelScope.launch {
            _isAuthLoading.value = true
            try {
                when (
                    val result = authManager.handleDriveAuthorizationIntent(
                        email = email,
                        scopeOption = scopeOption,
                        resultCode = resultCode,
                        intentData = intentData
                    )
                ) {
                    is DriveAuthResult.Authorized -> {
                        val msg = "Permiso de Google Drive concedido a $email"
                        _authFeedback.value = AuthFeedback(msg, isError = false)
                        _messages.tryEmit(msg)
                    }
                    is DriveAuthResult.Error -> {
                        _authFeedback.value = AuthFeedback(result.message, isError = true)
                        _messages.tryEmit(result.message)
                    }
                    is DriveAuthResult.ResolutionRequired -> {
                        activeConsentEmail = result.email
                        activeConsentScope = result.scopeOption
                        _driveResolutionEvents.emit(result)
                    }
                }
            } finally {
                _isAuthLoading.value = false
            }
        }
    }

    fun setActiveAccount(email: String) {
        viewModelScope.launch {
            repository.setActiveAccount(email)
            _messages.tryEmit("Cuenta activa: $email")
        }
    }

    fun signOutAccount(email: String) {
        viewModelScope.launch {
            authManager.signOutAccount(email)
            _messages.tryEmit("Sesión cerrada: $email")
        }
    }

    fun savePair(pair: FolderPair, onSaved: () -> Unit) {
        viewModelScope.launch {
            repository.savePair(pair)
            _messages.tryEmit("Par '${pair.name}' guardado y programado")
            onSaved()
        }
    }

    fun togglePairEnabled(pair: FolderPair, enabled: Boolean) {
        viewModelScope.launch {
            repository.togglePairEnabled(pair, enabled)
        }
    }

    fun deletePair(pair: FolderPair) {
        viewModelScope.launch {
            repository.deletePair(pair.id)
            _messages.tryEmit("Par '${pair.name}' eliminado")
        }
    }

    fun syncPairNow(pairId: Long) {
        viewModelScope.launch {
            val summary = syncEngine.syncPair(pairId)
            _lastSummary.value = summary
            _messages.tryEmit("${summary.pairName}: ${summary.toShortText()}")
        }
    }

    fun syncAllNow() {
        viewModelScope.launch {
            val summaries = syncEngine.syncAllEnabledPairs()
            if (summaries.isEmpty()) {
                _messages.tryEmit("No hay pares activos para sincronizar.")
                return@launch
            }
            val totalUp = summaries.sumOf { it.uploaded }
            val totalDown = summaries.sumOf { it.downloaded }
            val totalDel = summaries.sumOf { it.deletedLocal + it.deletedRemote }
            val totalErrors = summaries.sumOf { it.errors.size }
            _lastSummary.value = summaries.last()
            _messages.tryEmit(
                "Global completado: ↑$totalUp · ↓$totalDown · ✕$totalDel" +
                    if (totalErrors > 0) " · ⚠$totalErrors errores" else ""
            )
        }
    }

    fun dismissSummaryBanner() {
        _lastSummary.value = null
    }

    fun clearLogs() {
        viewModelScope.launch {
            repository.clearLogs()
            _messages.tryEmit("Historial de actividad limpiado")
        }
    }

    fun resolveLocalFolderDisplayPath(uri: Uri): String =
        repository.resolveLocalDisplayPath(uri)

    // --- Interactive Google Drive Folder Browser ---

    fun openDriveBrowser(accountEmail: String) {
        val root = DriveFolderNode(id = "root", name = "Mi unidad")
        _browserState.value = DriveBrowserUiState(
            isVisible = true,
            accountEmail = accountEmail,
            breadcrumb = listOf(root),
            status = DriveBrowserStatus.Loading
        )
        loadDriveFolders(accountEmail, root.id)
    }

    fun closeDriveBrowser() {
        _browserState.value = _browserState.value.copy(isVisible = false)
    }

    fun navigateIntoDriveFolder(folder: DriveFolderNode) {
        val current = _browserState.value
        val nextBreadcrumb = current.breadcrumb + folder
        _browserState.value = current.copy(
            breadcrumb = nextBreadcrumb,
            status = DriveBrowserStatus.Loading
        )
        loadDriveFolders(current.accountEmail, folder.id)
    }

    fun navigateUpDriveFolder() {
        val current = _browserState.value
        if (current.breadcrumb.size <= 1) return
        val nextBreadcrumb = current.breadcrumb.dropLast(1)
        val parent = nextBreadcrumb.last()
        _browserState.value = current.copy(
            breadcrumb = nextBreadcrumb,
            status = DriveBrowserStatus.Loading
        )
        loadDriveFolders(current.accountEmail, parent.id)
    }

    fun reloadCurrentDriveFolder() {
        val current = _browserState.value
        if (current.accountEmail.isBlank()) return
        _browserState.value = current.copy(status = DriveBrowserStatus.Loading)
        loadDriveFolders(current.accountEmail, current.currentFolder.id)
    }

    fun createDriveFolderInCurrent(folderName: String) {
        val current = _browserState.value
        val trimmed = folderName.trim()
        if (trimmed.isEmpty() || current.accountEmail.isBlank()) return

        viewModelScope.launch {
            _browserState.value = _browserState.value.copy(isCreatingFolder = true)
            try {
                val created = repository.createDriveFolder(
                    accountEmail = current.accountEmail,
                    parentId = current.currentFolder.id,
                    name = trimmed
                )
                _messages.tryEmit("Carpeta '${created.name}' creada en Drive")
                loadDriveFolders(current.accountEmail, current.currentFolder.id)
            } catch (e: Exception) {
                _messages.tryEmit("No se pudo crear la carpeta: ${e.localizedMessage ?: "error de Drive"}")
            } finally {
                _browserState.value = _browserState.value.copy(isCreatingFolder = false)
            }
        }
    }

    private fun loadDriveFolders(accountEmail: String, parentId: String) {
        viewModelScope.launch {
            try {
                val folders = repository.listDriveFolders(accountEmail, parentId)
                _browserState.value = _browserState.value.copy(
                    status = DriveBrowserStatus.Loaded(folders)
                )
            } catch (e: Exception) {
                _browserState.value = _browserState.value.copy(
                    status = DriveBrowserStatus.Error(
                        e.localizedMessage ?: "No se pudo conectar con Google Drive."
                    )
                )
            }
        }
    }
}

class DriveSyncViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(DriveSyncViewModel::class.java)) {
            return DriveSyncViewModel(
                repository = container.syncRepository,
                authManager = container.authManager,
                syncEngine = container.syncEngine
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
