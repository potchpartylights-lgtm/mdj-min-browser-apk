package com.mdj.minibrowser.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "bookmark_folders",
    indices = [Index(value = ["name"], unique = true)]
)
data class BookmarkFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "bookmarks",
    indices = [
        Index(value = ["url"], unique = true),
        Index(value = ["folderId"])
    ]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis(),
    val isProtected: Boolean = false,
    val folderId: Long? = null
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "tab_sessions")
data class TabSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val url: String,
    val isHomePage: Boolean,
    val position: Int,
    val updatedAt: Long = System.currentTimeMillis(),
    val browsingModeOverride: String? = null
)

@Entity(tableName = "quick_shortcuts")
data class QuickShortcutEntity(
    @PrimaryKey val id: String,
    val title: String,
    val url: String,
    val badgeText: String,
    val accentHex: Long,
    val position: Int,
    val actionType: String = "OPEN_URL"
)

@Dao
interface BookmarkFolderDao {
    @Query("SELECT * FROM bookmark_folders ORDER BY name COLLATE NOCASE ASC, createdAt ASC")
    fun observeAll(): Flow<List<BookmarkFolderEntity>>

    @Query("SELECT * FROM bookmark_folders ORDER BY name COLLATE NOCASE ASC, createdAt ASC")
    suspend fun getAllSync(): List<BookmarkFolderEntity>

    @Query("SELECT * FROM bookmark_folders WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): BookmarkFolderEntity?

    @Query("SELECT * FROM bookmark_folders WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): BookmarkFolderEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(folder: BookmarkFolderEntity): Long

    @Query("UPDATE bookmark_folders SET name = :newName WHERE id = :id")
    suspend fun rename(id: Long, newName: String)

    @Query("DELETE FROM bookmark_folders WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE url = :url LIMIT 1")
    suspend fun findByUrl(url: String): BookmarkEntity?

    @Query("SELECT * FROM bookmarks WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookmark: BookmarkEntity)

    @Query("UPDATE bookmarks SET isProtected = :isProtected WHERE id = :id")
    suspend fun setProtected(id: Long, isProtected: Boolean)

    @Query("UPDATE bookmarks SET folderId = :folderId WHERE id = :id")
    suspend fun moveToFolder(id: Long, folderId: Long?)

    @Query("UPDATE bookmarks SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearFolderAssignments(folderId: Long)

    @Query("DELETE FROM bookmarks WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT 500")
    fun observeRecent(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT 1")
    suspend fun getLatestEntry(): HistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: HistoryEntity)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM history")
    suspend fun clearAll()
}

@Dao
interface TabSessionDao {
    @Query("SELECT * FROM tab_sessions ORDER BY position ASC")
    suspend fun getAllSync(): List<TabSessionEntity>

    @Query("DELETE FROM tab_sessions")
    suspend fun clearAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tabs: List<TabSessionEntity>)

    @Transaction
    suspend fun replaceAll(tabs: List<TabSessionEntity>) {
        clearAll()
        insertAll(tabs)
    }
}

@Dao
interface QuickShortcutDao {
    @Query("SELECT * FROM quick_shortcuts ORDER BY position ASC")
    fun observeAll(): Flow<List<QuickShortcutEntity>>

    @Query("SELECT * FROM quick_shortcuts ORDER BY position ASC")
    suspend fun getAllSync(): List<QuickShortcutEntity>

    @Query("SELECT COUNT(*) FROM quick_shortcuts")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(shortcut: QuickShortcutEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(shortcuts: List<QuickShortcutEntity>)

    @Query("DELETE FROM quick_shortcuts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM quick_shortcuts")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(shortcuts: List<QuickShortcutEntity>) {
        clearAll()
        insertAll(shortcuts)
    }
}

@Entity(
    tableName = "saved_credentials",
    indices = [
        Index(value = ["host", "username"], unique = true),
        Index(value = ["registrableDomain"])
    ]
)
data class SavedCredentialEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val host: String,
    val registrableDomain: String,
    val originUrl: String,
    val username: String,
    val encryptedPassword: String,
    val iv: String,
    val isHttps: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastUsedAt: Long = 0L
)

@Dao
interface SavedCredentialDao {
    @Query("SELECT * FROM saved_credentials ORDER BY lastUsedAt DESC, updatedAt DESC")
    fun observeAll(): Flow<List<SavedCredentialEntity>>

    @Query("SELECT * FROM saved_credentials ORDER BY lastUsedAt DESC, updatedAt DESC")
    suspend fun getAllSync(): List<SavedCredentialEntity>

    @Query("SELECT * FROM saved_credentials WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): SavedCredentialEntity?

    @Query("SELECT * FROM saved_credentials WHERE host = :host AND username = :username LIMIT 1")
    suspend fun findByHostAndUsername(host: String, username: String): SavedCredentialEntity?

    @Query(
        "SELECT * FROM saved_credentials " +
            "WHERE host = :exactHost OR registrableDomain = :registrableDomain " +
            "ORDER BY CASE WHEN host = :exactHost THEN 0 ELSE 1 END ASC, lastUsedAt DESC, updatedAt DESC"
    )
    suspend fun findCandidatesForDomain(
        exactHost: String,
        registrableDomain: String
    ): List<SavedCredentialEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(credential: SavedCredentialEntity): Long

    @androidx.room.Update
    suspend fun update(credential: SavedCredentialEntity)

    @Query("UPDATE saved_credentials SET lastUsedAt = :timestamp WHERE id = :id")
    suspend fun touchLastUsed(id: Long, timestamp: Long)

    @Query("DELETE FROM saved_credentials WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM saved_credentials")
    suspend fun clearAll()
}

@Entity(
    tableName = "downloads",
    indices = [Index(value = ["downloadedAt"])]
)
data class DownloadRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val folderLabel: String,
    val folderPath: String = "",
    val fileUriString: String,
    val sourceUrl: String = "",
    val downloadedAt: Long = System.currentTimeMillis()
)

@Dao
interface DownloadRecordDao {
    @Query("SELECT * FROM downloads ORDER BY downloadedAt DESC")
    fun observeAll(): Flow<List<DownloadRecordEntity>>

    @Query("SELECT * FROM downloads ORDER BY downloadedAt DESC")
    suspend fun getAllSync(): List<DownloadRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: DownloadRecordEntity): Long

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads")
    suspend fun clearAll()
}

@Database(
    entities = [
        BookmarkEntity::class,
        BookmarkFolderEntity::class,
        HistoryEntity::class,
        TabSessionEntity::class,
        QuickShortcutEntity::class,
        SavedCredentialEntity::class,
        DownloadRecordEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class BrowserDatabase : RoomDatabase() {
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun bookmarkFolderDao(): BookmarkFolderDao
    abstract fun historyDao(): HistoryDao
    abstract fun tabSessionDao(): TabSessionDao
    abstract fun quickShortcutDao(): QuickShortcutDao
    abstract fun savedCredentialDao(): SavedCredentialDao
    abstract fun downloadRecordDao(): DownloadRecordDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE bookmarks ADD COLUMN isProtected INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `quick_shortcuts` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `badgeText` TEXT NOT NULL,
                        `accentHex` INTEGER NOT NULL,
                        `position` INTEGER NOT NULL,
                        `actionType` TEXT NOT NULL DEFAULT 'OPEN_URL',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_credentials` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `host` TEXT NOT NULL,
                        `registrableDomain` TEXT NOT NULL,
                        `originUrl` TEXT NOT NULL,
                        `username` TEXT NOT NULL,
                        `encryptedPassword` TEXT NOT NULL,
                        `iv` TEXT NOT NULL,
                        `isHttps` INTEGER NOT NULL DEFAULT 1,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `lastUsedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_saved_credentials_host_username` " +
                        "ON `saved_credentials` (`host`, `username`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_saved_credentials_registrableDomain` " +
                        "ON `saved_credentials` (`registrableDomain`)"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `downloads` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `folderLabel` TEXT NOT NULL,
                        `folderPath` TEXT NOT NULL DEFAULT '',
                        `fileUriString` TEXT NOT NULL,
                        `sourceUrl` TEXT NOT NULL DEFAULT '',
                        `downloadedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_downloads_downloadedAt` " +
                        "ON `downloads` (`downloadedAt`)"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE tab_sessions ADD COLUMN browsingModeOverride TEXT DEFAULT NULL"
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `bookmark_folders` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_bookmark_folders_name` " +
                        "ON `bookmark_folders` (`name`)"
                )
                db.execSQL(
                    "ALTER TABLE bookmarks ADD COLUMN folderId INTEGER DEFAULT NULL"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_bookmarks_folderId` " +
                        "ON `bookmarks` (`folderId`)"
                )
            }
        }

        @Volatile
        private var instance: BrowserDatabase? = null

        fun getInstance(context: Context): BrowserDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    BrowserDatabase::class.java,
                    "mdj_mini_browser.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7
                    )
                    .build()
                    .also { instance = it }
            }
        }
    }
}
