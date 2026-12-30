package com.baris.screenshotvault.core.database

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import kotlinx.coroutines.flow.Flow

/** That an image is in [folder] of one of the user's own cloud accounts. Only written once the cloud has confirmed the file. */
@Entity(
    tableName = "cloud_copy",
    primaryKeys = ["screenshotId", "account", "folder"],
    foreignKeys = [
        ForeignKey(entity = ScreenshotEntity::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class CloudCopyEntity(
    val screenshotId: Long,
    /** See [com.baris.screenshotvault.data.cloud.CloudAccount.key]. */
    val account: String,
    val folder: String,
    val remoteId: String,
    val uploadedAt: Long,
)

/** An image waiting to be uploaded. [state] is WAITING, RUNNING or FAILED; what is done is a [CloudCopyEntity] instead. */
@Entity(
    tableName = "cloud_task",
    foreignKeys = [
        ForeignKey(entity = ScreenshotEntity::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["screenshotId", "account", "folder"], unique = true), Index("state")],
)
data class CloudTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val screenshotId: Long,
    val account: String,
    val folder: String,
    val state: String = WAITING,
    val attempts: Int = 0,
    /** A [com.baris.screenshotvault.data.cloud.CloudError] name. */
    val error: String? = null,
) {
    companion object {
        const val WAITING = "WAITING"
        const val RUNNING = "RUNNING"
        const val FAILED = "FAILED"
    }
}

data class CloudCounts(val waiting: Int, val failed: Int)

/** An image in one of the user's clouds, with when it got there. */
data class CloudState(val account: String, val images: Int, val latest: Long)

@Dao
interface CloudDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTask(task: CloudTaskEntity): Long

    @Query("SELECT COUNT(*) FROM cloud_copy WHERE screenshotId = :id AND account = :account AND folder = :folder")
    suspend fun copies(id: Long, account: String, folder: String): Int

    /** Queues what is not in [folder] yet. Returns how many that are. */
    @Transaction
    suspend fun enqueue(ids: List<Long>, account: String, folder: String): Int = ids.count { id ->
        copies(id, account, folder) == 0 && (insertTask(CloudTaskEntity(screenshotId = id, account = account, folder = folder)) != -1L || again(id, account, folder) > 0)
    }

    @Query("UPDATE cloud_task SET state = 'WAITING', attempts = 0, error = NULL WHERE screenshotId = :id AND account = :account AND folder = :folder AND state = 'FAILED'")
    suspend fun again(id: Long, account: String, folder: String): Int

    @Query("SELECT * FROM cloud_task WHERE state = 'WAITING' ORDER BY id LIMIT 1")
    suspend fun next(): CloudTaskEntity?

    @Query("UPDATE cloud_task SET state = 'RUNNING', attempts = attempts + 1 WHERE id = :id AND state = 'WAITING'")
    suspend fun claim(id: Long): Int

    /** After an interruption. */
    @Query("UPDATE cloud_task SET state = 'WAITING' WHERE state = 'RUNNING'")
    suspend fun recover()

    @Query("UPDATE cloud_task SET state = :state, error = :error WHERE id = :id")
    suspend fun setState(id: Long, state: String, error: String?)

    @Query("UPDATE cloud_task SET state = 'WAITING', attempts = 0, error = NULL WHERE state = 'FAILED'")
    suspend fun retryFailed()

    @Query("DELETE FROM cloud_task WHERE id = :id")
    suspend fun deleteTask(id: Long)

    @Query("DELETE FROM cloud_task WHERE account = :account")
    suspend fun deleteTasks(account: String)

    @Query("DELETE FROM cloud_task")
    suspend fun deleteAllTasks()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCopy(copy: CloudCopyEntity)

    @Transaction
    suspend fun finish(task: CloudTaskEntity, remoteId: String, now: Long) {
        insertCopy(CloudCopyEntity(task.screenshotId, task.account, task.folder, remoteId, now))
        deleteTask(task.id)
    }

    @Query("DELETE FROM cloud_copy WHERE account = :account")
    suspend fun forgetCopies(account: String)

    @Query("SELECT COALESCE(SUM(state != 'FAILED'), 0) AS waiting, COALESCE(SUM(state = 'FAILED'), 0) AS failed FROM cloud_task")
    fun observeCounts(): Flow<CloudCounts>

    @Query("SELECT error FROM cloud_task WHERE state = 'FAILED' AND error IS NOT NULL ORDER BY id DESC LIMIT 1")
    fun observeLastError(): Flow<String?>

    @Query("SELECT account, COUNT(DISTINCT screenshotId) AS images, MAX(uploadedAt) AS latest FROM cloud_copy GROUP BY account")
    fun observeStates(): Flow<List<CloudState>>

    @Query("SELECT DISTINCT screenshotId FROM cloud_copy")
    fun observeCopied(): Flow<List<Long>>

    /** Images that are in no folder of [account] and are not on their way there. */
    @Query(
        "SELECT s.id FROM screenshot s WHERE NOT EXISTS (SELECT 1 FROM cloud_copy c WHERE c.screenshotId = s.id AND c.account = :account) " +
            "AND NOT EXISTS (SELECT 1 FROM cloud_task t WHERE t.screenshotId = s.id AND t.account = :account) " +
            // Its category, which names the folder, is only known once an image has been looked at.
            "AND (s.ocrStatus = 'FAILED' OR (s.ocrStatus = 'COMPLETED' AND s.classifierVersion > 0)) ORDER BY s.id",
    )
    suspend fun missing(account: String): List<Long>

    @Query("SELECT screenshotId FROM screenshot_tag WHERE tagId = :tag AND isRemoved = 0 ORDER BY screenshotId")
    suspend fun withTag(tag: Long): List<Long>

    /** All of them, or only the favorites, or only those of one category. */
    @Query("SELECT id FROM screenshot WHERE (:onlyFavorites = 0 OR isFavorite = 1) AND (:category = 0 OR categoryId = :category) ORDER BY id")
    suspend fun ids(onlyFavorites: Boolean = false, category: Long = 0): List<Long>

    @Query("SELECT id, uri, displayName, mimeType, fileSize, categoryId, dateAdded, dateModified FROM screenshot WHERE id = :id")
    suspend fun file(id: Long): CloudFile?
}

/** What is needed of an image to upload it. */
data class CloudFile(
    val id: Long, val uri: String, val displayName: String, val mimeType: String, val fileSize: Long, val categoryId: Long?,
    val dateAdded: Long, val dateModified: Long,
)

/** v7 -> v8: what is in the user's clouds and what is on its way there. Only creates two empty tables. */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `cloud_copy` (`screenshotId` INTEGER NOT NULL, `account` TEXT NOT NULL, `folder` TEXT NOT NULL, " +
                "`remoteId` TEXT NOT NULL, `uploadedAt` INTEGER NOT NULL, PRIMARY KEY(`screenshotId`, `account`, `folder`), " +
                "FOREIGN KEY(`screenshotId`) REFERENCES `screenshot`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `cloud_task` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `screenshotId` INTEGER NOT NULL, " +
                "`account` TEXT NOT NULL, `folder` TEXT NOT NULL, `state` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `error` TEXT, " +
                "FOREIGN KEY(`screenshotId`) REFERENCES `screenshot`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        connection.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_cloud_task_screenshotId_account_folder` ON `cloud_task` (`screenshotId`, `account`, `folder`)",
        )
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_cloud_task_state` ON `cloud_task` (`state`)")
    }
}
