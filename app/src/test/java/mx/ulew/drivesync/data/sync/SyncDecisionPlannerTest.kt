package mx.ulew.drivesync.data.sync

import mx.ulew.drivesync.domain.model.ConflictPolicy
import mx.ulew.drivesync.domain.model.SyncMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncDecisionPlannerTest {

    @Test
    fun twoWay_uploadsNewLocal_downloadsNewRemote_andPropagatesDeletions() {
        val local = mapOf(
            "new_local.txt" to FileSnapshotMeta("new_local.txt", 10_000L, 100L, "aaa"),
            "deleted_remotely.txt" to FileSnapshotMeta("deleted_remotely.txt", 5_000L, 50L, "bbb")
        )
        val remote = mapOf(
            "new_remote.txt" to FileSnapshotMeta("new_remote.txt", 12_000L, 200L, "ccc", "id_new_remote"),
            "deleted_locally.txt" to FileSnapshotMeta("deleted_locally.txt", 6_000L, 60L, "ddd", "id_del_local")
        )
        val baselines = mapOf(
            "deleted_remotely.txt" to BaselineSnapshotMeta("deleted_remotely.txt", "id_del_rem", 5_000L, 5_000L, "bbb", 50L),
            "deleted_locally.txt" to BaselineSnapshotMeta("deleted_locally.txt", "id_del_local", 6_000L, 6_000L, "ddd", 60L)
        )

        val ops = SyncDecisionPlanner.plan(
            mode = SyncMode.TWO_WAY,
            conflictPolicy = ConflictPolicy.NEWEST_WINS,
            localFiles = local,
            remoteFiles = remote,
            baselines = baselines
        )

        assertTrue(ops.contains(SyncOperation.UploadNew("new_local.txt")))
        assertTrue(ops.contains(SyncOperation.DownloadNew("new_remote.txt", "id_new_remote")))
        assertTrue(ops.contains(SyncOperation.DeleteLocal("deleted_remotely.txt")))
        assertTrue(ops.contains(SyncOperation.DeleteRemote("deleted_locally.txt", "id_del_local")))
    }

    @Test
    fun twoWay_conflictNewestWins_andRenameCopy() {
        val local = mapOf(
            "doc.md" to FileSnapshotMeta("doc.md", 20_000L, 120L, "md5_local_v2")
        )
        val remote = mapOf(
            "doc.md" to FileSnapshotMeta("doc.md", 30_000L, 140L, "md5_remote_v2", "id_doc")
        )
        val baselines = mapOf(
            "doc.md" to BaselineSnapshotMeta("doc.md", "id_doc", 10_000L, 10_000L, "md5_v1", 100L)
        )

        val newestOps = SyncDecisionPlanner.plan(
            mode = SyncMode.TWO_WAY,
            conflictPolicy = ConflictPolicy.NEWEST_WINS,
            localFiles = local,
            remoteFiles = remote,
            baselines = baselines
        )
        assertEquals(
            listOf(SyncOperation.DownloadUpdate("doc.md", "id_doc", isConflict = true)),
            newestOps
        )

        val renameOps = SyncDecisionPlanner.plan(
            mode = SyncMode.TWO_WAY,
            conflictPolicy = ConflictPolicy.RENAME_CONFLICT_COPY,
            localFiles = local,
            remoteFiles = remote,
            baselines = baselines
        )
        assertEquals(
            listOf(SyncOperation.ResolveConflictRenameAndDownload("doc.md", "id_doc")),
            renameOps
        )
    }

    @Test
    fun mirrorLocalToDrive_deletesOrphanRemoteAndOverwritesDiffs() {
        val local = mapOf(
            "keep.jpg" to FileSnapshotMeta("keep.jpg", 10_000L, 500L, "same_md5"),
            "changed.jpg" to FileSnapshotMeta("changed.jpg", 15_000L, 600L, "local_md5")
        )
        val remote = mapOf(
            "keep.jpg" to FileSnapshotMeta("keep.jpg", 10_000L, 500L, "same_md5", "id_keep"),
            "changed.jpg" to FileSnapshotMeta("changed.jpg", 20_000L, 650L, "remote_md5", "id_changed"),
            "extra_remote.jpg" to FileSnapshotMeta("extra_remote.jpg", 12_000L, 100L, "extra_md5", "id_extra")
        )

        val ops = SyncDecisionPlanner.plan(
            mode = SyncMode.MIRROR_LOCAL_TO_DRIVE,
            conflictPolicy = ConflictPolicy.LOCAL_WINS,
            localFiles = local,
            remoteFiles = remote,
            baselines = emptyMap()
        )

        assertTrue(ops.contains(SyncOperation.RecordUnchangedBaseline("keep.jpg", "id_keep")))
        assertTrue(ops.contains(SyncOperation.UploadUpdate("changed.jpg", "id_changed")))
        assertTrue(ops.contains(SyncOperation.DeleteRemote("extra_remote.jpg", "id_extra")))
    }

    @Test
    fun mirrorDriveToLocal_deletesOrphanLocalAndDownloadsRemote() {
        val local = mapOf(
            "orphan_local.txt" to FileSnapshotMeta("orphan_local.txt", 10_000L, 100L, "x")
        )
        val remote = mapOf(
            "from_drive.txt" to FileSnapshotMeta("from_drive.txt", 12_000L, 200L, "y", "id_drive")
        )

        val ops = SyncDecisionPlanner.plan(
            mode = SyncMode.MIRROR_DRIVE_TO_LOCAL,
            conflictPolicy = ConflictPolicy.REMOTE_WINS,
            localFiles = local,
            remoteFiles = remote,
            baselines = emptyMap()
        )

        assertTrue(ops.contains(SyncOperation.DeleteLocal("orphan_local.txt")))
        assertTrue(ops.contains(SyncOperation.DownloadNew("from_drive.txt", "id_drive")))
    }

    @Test
    fun uploadOnly_neverDeletesRemoteFiles() {
        val local = mapOf(
            "photo1.png" to FileSnapshotMeta("photo1.png", 10_000L, 100L, "p1")
        )
        val remote = mapOf(
            "old_backup.png" to FileSnapshotMeta("old_backup.png", 5_000L, 100L, "old", "id_old")
        )

        val ops = SyncDecisionPlanner.plan(
            mode = SyncMode.UPLOAD_ONLY,
            conflictPolicy = ConflictPolicy.NEWEST_WINS,
            localFiles = local,
            remoteFiles = remote,
            baselines = emptyMap()
        )

        assertEquals(listOf(SyncOperation.UploadNew("photo1.png")), ops)
    }

    @Test
    fun downloadOnly_neverDeletesLocalFiles() {
        val local = mapOf(
            "local_note.txt" to FileSnapshotMeta("local_note.txt", 10_000L, 100L, "ln")
        )
        val remote = mapOf(
            "cloud_note.txt" to FileSnapshotMeta("cloud_note.txt", 15_000L, 120L, "cn", "id_cn")
        )

        val ops = SyncDecisionPlanner.plan(
            mode = SyncMode.DOWNLOAD_ONLY,
            conflictPolicy = ConflictPolicy.NEWEST_WINS,
            localFiles = local,
            remoteFiles = remote,
            baselines = emptyMap()
        )

        assertEquals(listOf(SyncOperation.DownloadNew("cloud_note.txt", "id_cn")), ops)
    }
}
