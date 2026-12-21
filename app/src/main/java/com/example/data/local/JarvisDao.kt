package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface JarvisDao {
    @Query("SELECT * FROM memory_notes ORDER BY updatedAt DESC")
    fun observeAllNotes(): Flow<List<MemoryNoteEntity>>

    @Query("SELECT * FROM memory_notes ORDER BY updatedAt DESC")
    suspend fun getAllNotesSnapshot(): List<MemoryNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: MemoryNoteEntity): Long

    @Update
    suspend fun updateNote(note: MemoryNoteEntity)

    @Query("DELETE FROM memory_notes WHERE id = :id")
    suspend fun deleteNoteById(id: Long)

    @Query("SELECT * FROM chat_messages ORDER BY createdAt ASC, id ASC")
    fun observeAllMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM (SELECT * FROM chat_messages ORDER BY createdAt DESC, id DESC LIMIT :limit) ORDER BY createdAt ASC, id ASC")
    suspend fun getRecentMessages(limit: Int): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearAllMessages()

    @Query("SELECT * FROM personal_memory_items ORDER BY dateAdded DESC, id DESC")
    fun observeAllPersonalMemoryItems(): Flow<List<PersonalMemoryEntity>>

    @Query("SELECT * FROM personal_memory_items WHERE listName = :listName ORDER BY dateAdded DESC, id DESC")
    suspend fun getPersonalMemoryByList(listName: String): List<PersonalMemoryEntity>

    @Query("SELECT * FROM personal_memory_items ORDER BY dateAdded DESC, id DESC")
    suspend fun getAllPersonalMemorySnapshot(): List<PersonalMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPersonalMemoryItem(item: PersonalMemoryEntity): Long

    @Update
    suspend fun updatePersonalMemoryItem(item: PersonalMemoryEntity)

    @Query("DELETE FROM personal_memory_items WHERE id = :id")
    suspend fun deletePersonalMemoryItemById(id: Long)
}
