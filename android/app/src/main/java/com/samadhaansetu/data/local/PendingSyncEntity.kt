package com.samadhaansetu.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pending_sync")
data class PendingSyncEntity(
    @PrimaryKey
    val client_request_id: String, // UUID generated locally
    val title: String,
    val category: String,
    val description: String,
    val lat: Double,
    val lon: Double,
    val mediaPath: String,
    val upload_url: String? = null,
    val challenge_id: String? = null,
    val status: String = "pending", // "pending" | "syncing" | "synced" | "failed"
    val retryCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)
