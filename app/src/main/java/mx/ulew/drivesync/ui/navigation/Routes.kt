package mx.ulew.drivesync.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object PairsRoute

@Serializable
data object LogsRoute

@Serializable
data object AccountsRoute

@Serializable
data class PairEditorRoute(val pairId: Long = 0L)
