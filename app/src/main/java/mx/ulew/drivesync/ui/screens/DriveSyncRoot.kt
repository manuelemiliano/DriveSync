package mx.ulew.drivesync.ui.screens

import android.accounts.AccountManager
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import mx.ulew.drivesync.R
import mx.ulew.drivesync.ui.navigation.AccountsRoute
import mx.ulew.drivesync.ui.navigation.LogsRoute
import mx.ulew.drivesync.ui.navigation.PairEditorRoute
import mx.ulew.drivesync.ui.navigation.PairsRoute
import mx.ulew.drivesync.ui.viewmodel.DriveSyncViewModel
import com.google.android.gms.common.AccountPicker

private data class TopLevelDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any,
    val testTag: String
)

@Composable
fun DriveSyncRoot(viewModel: DriveSyncViewModel) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val pairs by viewModel.pairs.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val preferredScope by viewModel.preferredScope.collectAsStateWithLifecycle()
    val syncProgress by viewModel.syncProgress.collectAsStateWithLifecycle()
    val lastSummary by viewModel.lastSummary.collectAsStateWithLifecycle()
    val isAuthLoading by viewModel.isAuthLoading.collectAsStateWithLifecycle()
    val authFeedback by viewModel.authFeedback.collectAsStateWithLifecycle()
    val browserState by viewModel.browserState.collectAsStateWithLifecycle()

    val accountPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val email = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            if (!email.isNullOrBlank()) {
                viewModel.onSystemGoogleAccountSelected(email)
            } else {
                viewModel.reportAuthError("No se recibió el correo de la cuenta seleccionada.")
            }
        }
    }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onDriveAuthorizationActivityResult(
            resultCode = result.resultCode,
            intentData = result.data
        )
    }

    LaunchedEffect(Unit) {
        viewModel.driveResolutionEvents.collect { resolution ->
            try {
                val request = IntentSenderRequest.Builder(resolution.pendingIntent.intentSender).build()
                driveAuthLauncher.launch(request)
            } catch (e: Exception) {
                viewModel.reportAuthError(
                    "No se pudo abrir la pantalla de consentimiento de Google Drive: ${e.localizedMessage ?: e.javaClass.simpleName}"
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val destinations = remember {
        listOf(
            TopLevelDestination(
                labelRes = R.string.nav_pairs,
                selectedIcon = Icons.Filled.FolderCopy,
                unselectedIcon = Icons.Outlined.FolderCopy,
                route = PairsRoute,
                testTag = "nav_pairs"
            ),
            TopLevelDestination(
                labelRes = R.string.nav_logs,
                selectedIcon = Icons.Filled.History,
                unselectedIcon = Icons.Outlined.History,
                route = LogsRoute,
                testTag = "nav_logs"
            ),
            TopLevelDestination(
                labelRes = R.string.nav_accounts,
                selectedIcon = Icons.Filled.AccountCircle,
                unselectedIcon = Icons.Outlined.AccountCircle,
                route = AccountsRoute,
                testTag = "nav_accounts"
            )
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val showTopLevelNav = currentDestination?.hasRoute<PairEditorRoute>() != true

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showTopLevelNav && !useNavigationRail) {
                    NavigationBar {
                        destinations.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useNavigationRail) {
                    NavigationRail {
                        destinations.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = PairsRoute,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<PairsRoute> {
                        PairsScreen(
                            pairs = pairs,
                            accounts = accounts,
                            syncProgress = syncProgress,
                            lastSummary = lastSummary,
                            onSyncAll = { viewModel.syncAllNow() },
                            onSyncPair = { pairId -> viewModel.syncPairNow(pairId) },
                            onAddPair = { navController.navigate(PairEditorRoute(pairId = 0L)) },
                            onEditPair = { pairId -> navController.navigate(PairEditorRoute(pairId = pairId)) },
                            onTogglePair = { pair, enabled -> viewModel.togglePairEnabled(pair, enabled) },
                            onDeletePair = { pair -> viewModel.deletePair(pair) },
                            onDismissSummary = { viewModel.dismissSummaryBanner() },
                            onOpenAccounts = { navigateTopLevel(AccountsRoute) }
                        )
                    }

                    composable<LogsRoute> {
                        LogsScreen(
                            logs = logs,
                            onClearLogs = { viewModel.clearLogs() }
                        )
                    }

                    composable<AccountsRoute> {
                        AccountsScreen(
                            accounts = accounts,
                            preferredScope = preferredScope,
                            isAuthLoading = isAuthLoading,
                            authFeedback = authFeedback,
                            appPackageName = viewModel.appPackageName,
                            signingSha1 = viewModel.signingSha1,
                            onDismissFeedback = { viewModel.dismissAuthFeedback() },
                            onAddAccount = {
                                val intent = AccountPicker.newChooseAccountIntent(
                                    AccountPicker.AccountChooserOptions.Builder()
                                        .setAllowableAccountsTypes(listOf("com.google"))
                                        .setAlwaysShowAccountPicker(true)
                                        .build()
                                )
                                accountPickerLauncher.launch(intent)
                            },
                            onSetActiveAccount = { email -> viewModel.setActiveAccount(email) },
                            onAuthorizeDrive = { email, scope ->
                                viewModel.authorizeDriveForAccount(email, scope)
                            },
                            onSignOutAccount = { email -> viewModel.signOutAccount(email) },
                            onSelectScope = { scope -> viewModel.setPreferredScope(scope) }
                        )
                    }

                    composable<PairEditorRoute> { backStackEntry ->
                        val args = backStackEntry.toRoute<PairEditorRoute>()
                        val existingPair = remember(pairs, args.pairId) {
                            pairs.firstOrNull { it.id == args.pairId }
                        }
                        PairEditorScreen(
                            existingPair = existingPair,
                            accounts = accounts,
                            browserState = browserState,
                            onResolveLocalDisplayPath = { uri ->
                                viewModel.resolveLocalFolderDisplayPath(uri)
                            },
                            onOpenDriveBrowser = { email -> viewModel.openDriveBrowser(email) },
                            onCloseDriveBrowser = { viewModel.closeDriveBrowser() },
                            onNavigateIntoDriveFolder = { node -> viewModel.navigateIntoDriveFolder(node) },
                            onNavigateUpDriveFolder = { viewModel.navigateUpDriveFolder() },
                            onRefreshDriveBrowser = { viewModel.reloadCurrentDriveFolder() },
                            onCreateDriveFolder = { name -> viewModel.createDriveFolderInCurrent(name) },
                            onSave = { pair ->
                                viewModel.savePair(pair) {
                                    navController.popBackStack()
                                }
                            },
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
