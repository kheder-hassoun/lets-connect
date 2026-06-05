package pro.devapp.walkietalkiek.feature.ptt.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

internal class TransmissionHistoryRepository(
    context: Context
) {
    private val dbHelper = TransmissionHistoryDbHelper(context.applicationContext)
    private val _recentTransmissions = MutableStateFlow<List<TransmissionHistoryItem>>(emptyList())
    val recentTransmissions: StateFlow<List<TransmissionHistoryItem>> = _recentTransmissions.asStateFlow()

    init {
        refresh()
    }

    suspend fun logTransmission(
        sessionType: TransmissionSessionType,
        timestamp: Long,
        durationSeconds: Int
    ) {
        withContext(Dispatchers.IO) {
            val values = ContentValues().apply {
                put(COLUMN_SESSION_TYPE, sessionType.storageValue)
                put(COLUMN_TIMESTAMP, timestamp)
                put(COLUMN_DURATION_SECONDS, durationSeconds.coerceAtLeast(1))
            }
            dbHelper.writableDatabase.insert(TABLE_TRANSMISSION_HISTORY, null, values)
            trimHistory()
            _recentTransmissions.value = queryRecent()
        }
    }

    private fun refresh() {
        _recentTransmissions.value = queryRecent()
    }

    private fun queryRecent(limit: Int = DEFAULT_RECENT_LIMIT): List<TransmissionHistoryItem> {
        return dbHelper.readableDatabase.query(
            TABLE_TRANSMISSION_HISTORY,
            arrayOf(COLUMN_ID, COLUMN_SESSION_TYPE, COLUMN_TIMESTAMP, COLUMN_DURATION_SECONDS),
            null,
            null,
            null,
            null,
            "$COLUMN_TIMESTAMP DESC",
            limit.toString()
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        TransmissionHistoryItem(
                            id = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_ID)),
                            sessionType = TransmissionSessionType.fromStorageValue(
                                cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_SESSION_TYPE))
                            ),
                            timestamp = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_TIMESTAMP)),
                            durationSeconds = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_DURATION_SECONDS))
                        )
                    )
                }
            }.asReversed()
        }
    }

    private fun trimHistory(maxRows: Int = MAX_HISTORY_ROWS) {
        dbHelper.writableDatabase.execSQL(
            """
            DELETE FROM $TABLE_TRANSMISSION_HISTORY
            WHERE $COLUMN_ID NOT IN (
                SELECT $COLUMN_ID FROM $TABLE_TRANSMISSION_HISTORY
                ORDER BY $COLUMN_TIMESTAMP DESC
                LIMIT $maxRows
            )
            """.trimIndent()
        )
    }
}

internal data class TransmissionHistoryItem(
    val id: Long,
    val sessionType: TransmissionSessionType,
    val timestamp: Long,
    val durationSeconds: Int
)

internal enum class TransmissionSessionType(val storageValue: String) {
    Incoming("Incoming"),
    Outgoing("Outgoing"),
    Failed("Failed");

    companion object {
        fun fromStorageValue(value: String): TransmissionSessionType {
            return entries.firstOrNull { it.storageValue == value } ?: Incoming
        }
    }
}

private class TransmissionHistoryDbHelper(
    context: Context
) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_TRANSMISSION_HISTORY (
                $COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_SESSION_TYPE TEXT NOT NULL,
                $COLUMN_TIMESTAMP INTEGER NOT NULL,
                $COLUMN_DURATION_SECONDS INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_transmission_history_timestamp " +
                "ON $TABLE_TRANSMISSION_HISTORY($COLUMN_TIMESTAMP DESC)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_TRANSMISSION_HISTORY")
        onCreate(db)
    }
}

private const val DATABASE_NAME = "ptt_transmission_history.db"
private const val DATABASE_VERSION = 1
private const val TABLE_TRANSMISSION_HISTORY = "transmission_history"
private const val COLUMN_ID = "id"
private const val COLUMN_SESSION_TYPE = "session_type"
private const val COLUMN_TIMESTAMP = "timestamp"
private const val COLUMN_DURATION_SECONDS = "duration_seconds"
private const val DEFAULT_RECENT_LIMIT = 28
private const val MAX_HISTORY_ROWS = 120
