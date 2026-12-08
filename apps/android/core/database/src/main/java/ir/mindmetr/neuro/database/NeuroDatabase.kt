package ir.mindmetr.neuro.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity
data class CachedContent(
    @PrimaryKey val id: String, val kind: String, val parentId: String?, val title: String,
    val titleEn: String, val body: String, val version: Int, val downloaded: Boolean,
    val bodyEn: String = "", val audiences: String = "",
)

@Entity(primaryKeys = ["account", "kind", "item"])
data class LocalRecord(val account: String, val kind: String, val item: String, val value: String, val version: Int)

@Entity(indices = [Index(value = ["account", "kind", "item"], unique = true)])
data class PendingEvent(
    @PrimaryKey val id: String, val account: String, val kind: String, val item: String,
    val value: String, val baseVersion: Int,
)

@Dao
interface NeuroDao {
    @Query("SELECT * FROM CachedContent ORDER BY id")
    fun catalog(): Flow<List<CachedContent>>

    @Query("SELECT * FROM CachedContent")
    suspend fun cached(): List<CachedContent>

    @Upsert suspend fun upsertContent(entries: List<CachedContent>)

    @Query("DELETE FROM CachedContent WHERE id = :id")
    suspend fun removeContent(id: String)

    @Query("UPDATE CachedContent SET downloaded = :saved WHERE id = :id")
    suspend fun download(id: String, saved: Boolean)

    @Transaction suspend fun replaceContent(entries: List<CachedContent>) {
        val existing = cached().associateBy { it.id }
        val returned = entries.mapTo(mutableSetOf()) { it.id }
        upsertContent(entries.map { it.copy(downloaded = existing[it.id]?.downloaded ?: false) })
        (existing.keys - returned).forEach { removeContent(it) }
    }

    @Query("SELECT * FROM PendingEvent WHERE account = :account ORDER BY rowid LIMIT 100")
    suspend fun pending(account: String): List<PendingEvent>

    @Query("SELECT * FROM PendingEvent WHERE account = :account")
    fun pendingFlow(account: String): Flow<List<PendingEvent>>

    @Query("SELECT * FROM LocalRecord WHERE account = :account")
    fun records(account: String): Flow<List<LocalRecord>>

    @Query("SELECT version FROM LocalRecord WHERE account = :account AND kind = :kind AND item = :item")
    suspend fun version(account: String, kind: String, item: String): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun queue(event: PendingEvent)

    @Upsert suspend fun upsertRecords(records: List<LocalRecord>)

    @Query("DELETE FROM PendingEvent WHERE account = :account AND id IN (:ids)")
    suspend fun acknowledge(account: String, ids: List<String>)

    @Query("DELETE FROM PendingEvent WHERE account = :account")
    suspend fun clearPending(account: String)

    @Query("DELETE FROM LocalRecord WHERE account = :account")
    suspend fun clearRecords(account: String)

    @Transaction suspend fun clearAccount(account: String) {
        clearPending(account)
        clearRecords(account)
    }

    @Transaction suspend fun applySync(account: String, records: List<LocalRecord>, ids: List<String>) {
        upsertRecords(records)
        if (ids.isNotEmpty()) acknowledge(account, ids)
    }
}

@Database(entities = [CachedContent::class, LocalRecord::class, PendingEvent::class], version = 1, exportSchema = false)
abstract class NeuroDatabase : RoomDatabase() {
    abstract fun neuro(): NeuroDao
}
