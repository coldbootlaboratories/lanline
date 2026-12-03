package com.lanline.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.lanline.app.domain.model.RoutingMode

@Entity(tableName = "server_nodes")
data class ServerNodeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val baseUrl: String,
    val localWifiUrl: String? = null,
    val routingMode: String = RoutingMode.AUTO.name,
    val defaultSystemPrompt: String? = null,
    val defaultTemperature: Double? = null,
    val defaultMaxTokens: Int? = null,
    val wakeMacAddress: String? = null,
    val wakeWebhookUrl: String? = null,
    val cachedModelsJson: String,
    val lastCheckedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
)
