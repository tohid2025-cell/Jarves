package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.MemoryScopeFilter

@Entity(tableName = "memory_notes")
data class MemoryNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val content: String,
    val source: String = "voice",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val ownerPersona: String = MemoryScopeFilter.OWNER_SHARED
)
