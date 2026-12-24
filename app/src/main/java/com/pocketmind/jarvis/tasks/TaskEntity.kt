package com.pocketmind.jarvis.tasks

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val category: String,
    val dueAtMillis: Long?,
    val createdAtMillis: Long,
    val completed: Boolean = false
)
