package com.yesmin.ai.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity data class MemoryItem(@PrimaryKey(autoGenerate = true) val id: Long = 0, val text: String, val createdAt: Long = System.currentTimeMillis())
@Entity data class ChatMessage(@PrimaryKey(autoGenerate = true) val id: Long = 0, val mode: String, val role: String, val text: String, val time: Long = System.currentTimeMillis())
@Entity data class Note(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val body: String, val time: Long = System.currentTimeMillis())
@Entity data class Reminder(@PrimaryKey(autoGenerate = true) val id: Long = 0, val text: String, val triggerAt: Long)
@Entity data class CustomCommand(@PrimaryKey(autoGenerate = true) val id: Long = 0, val phrase: String, val target: String)

@Dao interface MemoryDao {
    @Query("SELECT * FROM MemoryItem ORDER BY createdAt DESC") fun observe(): Flow<List<MemoryItem>>
    @Query("SELECT * FROM MemoryItem ORDER BY createdAt DESC") suspend fun all(): List<MemoryItem>
    @Insert suspend fun insert(m: MemoryItem): Long
    @Update suspend fun update(m: MemoryItem)
    @Delete suspend fun delete(m: MemoryItem)
    @Query("DELETE FROM MemoryItem") suspend fun clear()
}
@Dao interface ChatDao {
    @Query("SELECT * FROM ChatMessage WHERE mode=:mode ORDER BY id") fun observe(mode: String): Flow<List<ChatMessage>>
    @Query("SELECT * FROM ChatMessage WHERE mode=:mode ORDER BY id DESC LIMIT :n") suspend fun last(mode: String, n: Int): List<ChatMessage>
    @Insert suspend fun insert(m: ChatMessage): Long
    @Query("DELETE FROM ChatMessage WHERE mode=:mode") suspend fun clearMode(mode: String)
    @Query("DELETE FROM ChatMessage") suspend fun clear()
}
@Dao interface NoteDao {
    @Query("SELECT * FROM Note ORDER BY time DESC") fun observe(): Flow<List<Note>>
    @Query("SELECT * FROM Note ORDER BY time DESC") suspend fun all(): List<Note>
    @Insert suspend fun insert(n: Note): Long
    @Update suspend fun update(n: Note)
    @Delete suspend fun delete(n: Note)
}
@Dao interface ReminderDao {
    @Query("SELECT * FROM Reminder ORDER BY triggerAt") fun observe(): Flow<List<Reminder>>
    @Query("SELECT * FROM Reminder WHERE triggerAt > :now ORDER BY triggerAt") suspend fun upcoming(now: Long): List<Reminder>
    @Insert suspend fun insert(r: Reminder): Long
    @Delete suspend fun delete(r: Reminder)
}
@Dao interface CommandDao {
    @Query("SELECT * FROM CustomCommand") fun observe(): Flow<List<CustomCommand>>
    @Query("SELECT * FROM CustomCommand") suspend fun all(): List<CustomCommand>
    @Insert suspend fun insert(c: CustomCommand): Long
    @Delete suspend fun delete(c: CustomCommand)
}

@Database(entities = [MemoryItem::class, ChatMessage::class, Note::class, Reminder::class, CustomCommand::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun memory(): MemoryDao
    abstract fun chat(): ChatDao
    abstract fun notes(): NoteDao
    abstract fun reminders(): ReminderDao
    abstract fun commands(): CommandDao
    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(c: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, AppDb::class.java, "yesmin.db")
                .fallbackToDestructiveMigration().build().also { inst = it }
        }
    }
}
