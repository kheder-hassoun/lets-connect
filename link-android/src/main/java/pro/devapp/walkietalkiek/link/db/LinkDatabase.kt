package pro.devapp.walkietalkiek.link.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Messages and push-to-talk history, kept per paired device so history survives restarts. */

@Entity(
    tableName = "messages",
    indices = [Index(value = ["peerKey", "timestampMs"])]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    /** Hex of the paired device's identity key; history never mixes between devices. */
    val peerKey: String,
    /** The protocol's message id, used to match delivery receipts. */
    val messageId: Long,
    val text: String,
    val incoming: Boolean,
    val timestampMs: Long,
    /** [pro.devapp.walkietalkiek.link.ChatMessage.Status] ordinal. */
    val status: Int,
    /** [pro.devapp.walkietalkiek.link.ChatMessage.Kind] ordinal: 0 = a normal text message. */
    @ColumnInfo(defaultValue = "0") val kind: Int = 0
)

@Entity(
    tableName = "transmissions",
    indices = [Index(value = ["peerKey", "startedAtMs"])]
)
data class TransmissionEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val peerKey: String,
    /** true = this phone talked, false = the other device did. */
    val outgoing: Boolean,
    val startedAtMs: Long,
    val durationMs: Long,
    /** The contact's name when this was recorded, for contacts that were removed since. */
    @ColumnInfo(defaultValue = "''") val peerName: String = "",
    /** Name of the saved voice recording in the recordings folder, or null when none was kept. */
    val audioFile: String? = null
)

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE peerKey = :peerKey ORDER BY timestampMs, rowId LIMIT :limit")
    fun observe(peerKey: String, limit: Int): Flow<List<MessageEntity>>

    /** Newest first, across all contacts: drives the conversation list and the unread badge. */
    @Query("SELECT * FROM messages ORDER BY timestampMs DESC, rowId DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<MessageEntity>>

    @Insert
    suspend fun insert(message: MessageEntity)

    @Query("UPDATE messages SET status = :status WHERE peerKey = :peerKey AND incoming = 0 AND messageId = :messageId")
    suspend fun setOutgoingStatus(peerKey: String, messageId: Long, status: Int)

    @Query("SELECT messageId FROM messages WHERE peerKey = :peerKey AND incoming = 1 AND kind = 0 AND status = :unread")
    suspend fun unreadIds(peerKey: String, unread: Int): List<Long>

    @Query("UPDATE messages SET status = :read WHERE peerKey = :peerKey AND incoming = 1 AND status = :unread")
    suspend fun markIncomingRead(peerKey: String, unread: Int, read: Int)

    /** A message still "sending" cannot complete once the link or the app is gone. */
    @Query("UPDATE messages SET status = :failed WHERE status = :sending")
    suspend fun failAllSending(sending: Int, failed: Int)

    @Query("DELETE FROM messages WHERE peerKey = :peerKey")
    suspend fun clear(peerKey: String)
}

@Dao
interface TransmissionDao {
    @Query("SELECT * FROM transmissions WHERE peerKey = :peerKey ORDER BY startedAtMs DESC LIMIT :limit")
    fun observe(peerKey: String, limit: Int): Flow<List<TransmissionEntity>>

    @Query("SELECT * FROM transmissions ORDER BY startedAtMs DESC LIMIT :limit")
    fun observeAll(limit: Int): Flow<List<TransmissionEntity>>

    /** Talks with this contact that have saved audio, oldest first: they appear in the chat. */
    @Query("SELECT * FROM transmissions WHERE peerKey = :peerKey AND audioFile IS NOT NULL ORDER BY startedAtMs, rowId LIMIT :limit")
    fun observeWithAudio(peerKey: String, limit: Int): Flow<List<TransmissionEntity>>

    @Query("SELECT audioFile FROM transmissions WHERE audioFile IS NOT NULL")
    suspend fun audioFiles(): List<String>

    @Insert
    suspend fun insert(transmission: TransmissionEntity)

    @Query("DELETE FROM transmissions")
    suspend fun clearAll()

    @Query("DELETE FROM transmissions WHERE peerKey = :peerKey")
    suspend fun clear(peerKey: String)
}

@Database(entities = [MessageEntity::class, TransmissionEntity::class], version = 3, exportSchema = true)
abstract class LinkDatabase : RoomDatabase() {
    abstract fun messages(): MessageDao
    abstract fun transmissions(): TransmissionDao

    companion object {
        const val NAME = "link.db"

        /** Chat entries have a kind (text, audio key sent, audio key received). */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN kind INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Talk records remember the contact's name and the saved audio. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transmissions ADD COLUMN peerName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE transmissions ADD COLUMN audioFile TEXT")
            }
        }
    }
}
