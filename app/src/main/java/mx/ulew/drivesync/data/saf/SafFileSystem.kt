package mx.ulew.drivesync.data.saf

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LocalFileEntry(
    val relativePath: String,
    val name: String,
    val uri: Uri,
    val mimeType: String,
    val lastModifiedMillis: Long,
    val sizeBytes: Long,
    val md5Checksum: String?
)

/**
 * Scoped-Storage compliant filesystem abstraction powered by Storage Access Framework
 * (`DocumentFile` + `ContentResolver`) with persistent tree URI permissions and streaming MD5 hashing.
 */
class SafFileSystem(private val context: Context) {

    fun isTreeUriAccessible(treeUriString: String): Boolean {
        val uri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return false
        val root = DocumentFile.fromTreeUri(context, uri) ?: return false
        return root.exists() && root.canRead()
    }

    fun resolveDisplayName(treeUri: Uri): String {
        val doc = DocumentFile.fromTreeUri(context, treeUri)
        val docName = doc?.name?.takeIf { it.isNotBlank() }
        val decodedLastSegment = treeUri.lastPathSegment
            ?.substringAfter(":", "")
            ?.takeIf { it.isNotBlank() }
        return decodedLastSegment ?: docName ?: "Carpeta local"
    }

    fun scanTree(
        treeUriString: String,
        includeSubfolders: Boolean,
        computeMd5: Boolean = true
    ): Map<String, LocalFileEntry> {
        val root = requireRootDocument(treeUriString)
        val results = mutableMapOf<String, LocalFileEntry>()

        fun walk(dir: DocumentFile, prefix: String) {
            val children = dir.listFiles()
            for (child in children) {
                val rawName = child.name ?: continue
                if (!isSafeSegment(rawName)) continue
                val relPath = if (prefix.isEmpty()) rawName else "$prefix/$rawName"
                if (child.isDirectory) {
                    if (includeSubfolders) {
                        walk(child, relPath)
                    }
                } else if (child.isFile) {
                    val mime = child.type ?: guessMimeType(rawName)
                    val md5 = if (computeMd5) computeMd5(child.uri) else null
                    results[relPath] = LocalFileEntry(
                        relativePath = relPath,
                        name = rawName,
                        uri = child.uri,
                        mimeType = mime,
                        lastModifiedMillis = child.lastModified(),
                        sizeBytes = child.length(),
                        md5Checksum = md5
                    )
                }
            }
        }

        walk(root, "")
        return results
    }

    fun openInputStream(fileUri: Uri): InputStream {
        return context.contentResolver.openInputStream(fileUri)
            ?: throw IOException("No se pudo abrir el archivo local para lectura: $fileUri")
    }

    fun writeFile(
        treeUriString: String,
        relativePath: String,
        mimeType: String,
        inputStream: InputStream
    ): LocalFileEntry {
        val normalized = normalizeRelativePath(relativePath)
        val root = requireRootDocument(treeUriString)
        val segments = normalized.split("/")
        val fileName = segments.last()
        val parentSegments = segments.dropLast(1)

        var currentDir = root
        for (dirName in parentSegments) {
            val existing = currentDir.findFile(dirName)
            currentDir = when {
                existing != null && existing.isDirectory -> existing
                else -> currentDir.createDirectory(dirName)
                    ?: throw IOException("No se pudo crear la subcarpeta local '$dirName'.")
            }
        }

        val existingFile = currentDir.findFile(fileName)
        val targetFile = when {
            existingFile != null && existingFile.isFile -> existingFile
            else -> currentDir.createFile(mimeType.ifBlank { guessMimeType(fileName) }, fileName)
                ?: throw IOException("No se pudo crear el archivo local '$fileName'.")
        }

        context.contentResolver.openOutputStream(targetFile.uri, "wt")?.use { out ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = inputStream.read(buffer)
                if (read <= 0) break
                out.write(buffer, 0, read)
            }
            out.flush()
        } ?: throw IOException("No se pudo abrir el flujo de escritura para '$fileName'.")

        val md5 = computeMd5(targetFile.uri)
        return LocalFileEntry(
            relativePath = normalized,
            name = targetFile.name ?: fileName,
            uri = targetFile.uri,
            mimeType = targetFile.type ?: mimeType,
            lastModifiedMillis = targetFile.lastModified(),
            sizeBytes = targetFile.length(),
            md5Checksum = md5
        )
    }

    fun deleteFile(treeUriString: String, relativePath: String): Boolean {
        val normalized = normalizeRelativePath(relativePath)
        val root = requireRootDocument(treeUriString)
        val doc = findDocumentByRelativePath(root, normalized) ?: return false
        return doc.delete()
    }

    fun renameConflictCopy(treeUriString: String, relativePath: String): LocalFileEntry? {
        val normalized = normalizeRelativePath(relativePath)
        val root = requireRootDocument(treeUriString)
        val doc = findDocumentByRelativePath(root, normalized) ?: return null
        val conflictName = buildConflictFileName(doc.name ?: normalized.substringAfterLast("/"))
        val renamed = doc.renameTo(conflictName)
        if (!renamed) return null
        val parentPrefix = normalized.substringBeforeLast("/", "")
        val newRelPath = if (parentPrefix.isEmpty()) conflictName else "$parentPrefix/$conflictName"
        return LocalFileEntry(
            relativePath = newRelPath,
            name = conflictName,
            uri = doc.uri,
            mimeType = doc.type ?: guessMimeType(conflictName),
            lastModifiedMillis = doc.lastModified(),
            sizeBytes = doc.length(),
            md5Checksum = computeMd5(doc.uri)
        )
    }

    fun computeMd5(uri: Uri): String? {
        return try {
            val md = MessageDigest.getInstance("MD5")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    md.update(buffer, 0, read)
                }
            } ?: return null
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun requireRootDocument(treeUriString: String): DocumentFile {
        val uri = Uri.parse(treeUriString)
        val root = DocumentFile.fromTreeUri(context, uri)
            ?: throw IOException("URI SAF inválido o permiso revocado.")
        if (!root.exists() || !root.isDirectory) {
            throw IOException("La carpeta local ya no existe o perdió los permisos de acceso.")
        }
        return root
    }

    private fun findDocumentByRelativePath(root: DocumentFile, relativePath: String): DocumentFile? {
        var current: DocumentFile? = root
        for (segment in relativePath.split("/").filter { it.isNotBlank() }) {
            current = current?.findFile(segment) ?: return null
        }
        return current
    }

    private fun normalizeRelativePath(raw: String): String {
        val segments = raw.replace("\\", "/")
            .split("/")
            .filter { it.isNotBlank() }
        require(segments.isNotEmpty() && segments.all { isSafeSegment(it) }) {
            "Ruta relativa inválida: $raw"
        }
        return segments.joinToString("/")
    }

    private fun isSafeSegment(segment: String): Boolean =
        segment.isNotBlank() &&
            segment != "." &&
            segment != ".." &&
            !segment.contains('\u0000') &&
            !segment.contains('/') &&
            !segment.contains('\\')

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isEmpty()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
    }

    companion object {
        fun buildConflictFileName(originalName: String, nowMillis: Long = System.currentTimeMillis()): String {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMillis))
            val dotIndex = originalName.lastIndexOf('.')
            return if (dotIndex > 0) {
                val base = originalName.substring(0, dotIndex)
                val ext = originalName.substring(dotIndex)
                "$base (conflicto $stamp)$ext"
            } else {
                "$originalName (conflicto $stamp)"
            }
        }
    }
}
