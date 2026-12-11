package pro.devapp.walkietalkiek.link.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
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
    val status: Int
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
    val durationMs: Long
)

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE peerKey = :peerKey ORDER BY timestampMs, rowId LIMIT :limit")
    fun observe(peerKey: String, limit: Int): Flow<List<MessageEntity>>

    @Insert
    suspend fun insert(message: MessageEntity)

    @Query("UPDATE messages SET status = :status WHERE peerKey = :peerKey AND incoming = 0 AND messageId = :messageId")
    suspend fun setOutgoingStatus(peerKey: String, messageId: Long, status: Int)

    @Query("SELECT messageId FROM messages WHERE peerKey = :peerKey AND incoming = 1 AND status = :unread")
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

    @Insert
    suspend fun insert(transmission: TransmissionEntity)

    @Query("DELETE FROM transmissions WHERE peerKey = :peerKey")
    suspend fun clear(peerKey: String)
}

@Database(entities = [MessageEntity::class, TransmissionEntity::class], version = 1, exportSchema = true)
abstract class LinkDatabase : RoomDatabase() {
    abstract fun messages(): MessageDao
    abstract fun transmissions(): TransmissionDao

    companion object {
        const val NAME = "link.db"
    }
}
