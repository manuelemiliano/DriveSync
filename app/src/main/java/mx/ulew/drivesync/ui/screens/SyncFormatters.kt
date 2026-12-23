package mx.ulew.drivesync.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.DriveFolderUpload
import androidx.compose.ui.graphics.vector.ImageVector
import mx.ulew.drivesync.domain.model.ConflictPolicy
import mx.ulew.drivesync.domain.model.SyncInterval
import mx.ulew.drivesync.domain.model.SyncMode
import mx.ulew.drivesync.domain.model.SyncStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun SyncMode.displayTitle(): String = when (this) {
    SyncMode.TWO_WAY -> "Bidireccional"
    SyncMode.MIRROR_LOCAL_TO_DRIVE -> "Espejo Local → Drive"
    SyncMode.MIRROR_DRIVE_TO_LOCAL -> "Espejo Drive → Local"
    SyncMode.UPLOAD_ONLY -> "Solo subida (Respaldo)"
    SyncMode.DOWNLOAD_ONLY -> "Solo descarga"
}

fun SyncMode.displayDescription(): String = when (this) {
    SyncMode.TWO_WAY -> "Replica altas, modificaciones y eliminaciones en ambas direcciones."
    SyncMode.MIRROR_LOCAL_TO_DRIVE -> "Drive se convierte en una copia exacta de la carpeta local."
    SyncMode.MIRROR_DRIVE_TO_LOCAL -> "La carpeta local se convierte en una copia exacta de Drive."
    SyncMode.UPLOAD_ONLY -> "Sube archivos nuevos o modificados sin borrar nada en Drive."
    SyncMode.DOWNLOAD_ONLY -> "Descarga cambios desde Drive sin eliminar archivos locales."
}

fun SyncMode.icon(): ImageVector = when (this) {
    SyncMode.TWO_WAY -> Icons.AutoMirrored.Filled.CompareArrows
    SyncMode.MIRROR_LOCAL_TO_DRIVE -> Icons.Default.DriveFolderUpload
    SyncMode.MIRROR_DRIVE_TO_LOCAL -> Icons.Default.DownloadForOffline
    SyncMode.UPLOAD_ONLY -> Icons.Default.CloudUpload
    SyncMode.DOWNLOAD_ONLY -> Icons.Default.CloudDownload
}

fun SyncMode.directionArrow(): String = when (this) {
    SyncMode.TWO_WAY -> "⇄"
    SyncMode.MIRROR_LOCAL_TO_DRIVE -> "⟹"
    SyncMode.MIRROR_DRIVE_TO_LOCAL -> "⟸"
    SyncMode.UPLOAD_ONLY -> "→"
    SyncMode.DOWNLOAD_ONLY -> "←"
}

fun ConflictPolicy.displayLabel(): String = when (this) {
    ConflictPolicy.NEWEST_WINS -> "El más reciente gana"
    ConflictPolicy.RENAME_CONFLICT_COPY -> "Conservar ambos (renombrar conflicto)"
    ConflictPolicy.LOCAL_WINS -> "Priorizar versión local"
    ConflictPolicy.REMOTE_WINS -> "Priorizar versión de Drive"
}

fun SyncInterval.displayLabel(): String = when (this) {
    SyncInterval.MANUAL -> "Manual"
    SyncInterval.MINUTES_15 -> "15 min"
    SyncInterval.HOURS_1 -> "1 hora"
    SyncInterval.HOURS_6 -> "6 horas"
    SyncInterval.HOURS_12 -> "12 horas"
    SyncInterval.HOURS_24 -> "24 horas"
}

fun SyncStatus.displayLabel(): String = when (this) {
    SyncStatus.RUNNING -> "En progreso"
    SyncStatus.SUCCESS -> "Completada"
    SyncStatus.PARTIAL -> "Con advertencias"
    SyncStatus.ERROR -> "Error"
}

fun formatTimestamp(millis: Long?): String {
    if (millis == null || millis <= 0L) return "Nunca sincronizado"
    val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
    return sdf.format(Date(millis))
}

fun formatDuration(startMillis: Long, endMillis: Long): String {
    val diffSec = ((endMillis - startMillis).coerceAtLeast(0L)) / 1000L
    return when {
        diffSec < 1L -> "< 1 s"
        diffSec < 60L -> "${diffSec} s"
        else -> "${diffSec / 60}m ${diffSec % 60}s"
    }
}
