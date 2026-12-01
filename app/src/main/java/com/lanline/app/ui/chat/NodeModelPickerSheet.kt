package com.lanline.app.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.NodeHealth
import com.lanline.app.domain.model.NodeReachability
import com.lanline.app.domain.model.RoutingMode
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.util.TailscaleAddressDetector
import com.lanline.app.domain.util.UrlNormalizer
import com.lanline.app.ui.theme.LanlineTheme
import com.lanline.app.ui.theme.NodeStatusDot
import com.lanline.app.ui.theme.nodeStatusShortLabel
import com.lanline.app.ui.theme.nodeStatusTextColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodeModelPickerSheet(
    nodes: List<ServerNode>,
    activeRouteByNodeId: Map<String, ActiveRoute> = emptyMap(),
    nodeHealthByNodeId: Map<String, NodeHealth> = emptyMap(),
    selectedNodeId: String?,
    selectedModelName: String?,
    refreshingNodeIds: Set<String>,
    errorByNodeId: Map<String, String>,
    onSelectModel: (nodeId: String, modelName: String) -> Unit,
    onRefreshNode: (nodeId: String) -> Unit,
    onManageServers: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        NodeModelPickerContent(
            nodes = nodes,
            activeRouteByNodeId = activeRouteByNodeId,
            nodeHealthByNodeId = nodeHealthByNodeId,
            selectedNodeId = selectedNodeId,
            selectedModelName = selectedModelName,
            refreshingNodeIds = refreshingNodeIds,
            errorByNodeId = errorByNodeId,
            onSelectModel = { nodeId, modelName ->
                onSelectModel(nodeId, modelName)
                onDismiss()
            },
            onRefreshNode = onRefreshNode,
            onManageServers = {
                onDismiss()
                onManageServers()
            },
        )
    }
}

@Composable
fun NodeModelPickerContent(
    nodes: List<ServerNode>,
    activeRouteByNodeId: Map<String, ActiveRoute> = emptyMap(),
    nodeHealthByNodeId: Map<String, NodeHealth> = emptyMap(),
    selectedNodeId: String?,
    selectedModelName: String?,
    refreshingNodeIds: Set<String>,
    errorByNodeId: Map<String, String>,
    onSelectModel: (nodeId: String, modelName: String) -> Unit,
    onRefreshNode: (nodeId: String) -> Unit,
    onManageServers: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
    ) {
        Text(
            text = "Choose Server & Model",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )

        if (nodes.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Dns,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "No servers added yet",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Add your LM Studio or Hermes Agent machine to pick a model.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(weight = 1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                nodes.forEach { node ->
                    val isRefreshing = node.id in refreshingNodeIds
                    val errorMsg = errorByNodeId[node.id]
                    val health = nodeHealthByNodeId[node.id] ?: NodeHealth()

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                        ) {
                            // Node header + refresh models icon
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Dns,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = node.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (health.status != NodeReachability.UNKNOWN) {
                                            NodeStatusDot(
                                                status = health.status,
                                                size = 7.dp,
                                            )
                                            Text(
                                                text = nodeStatusShortLabel(health),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = nodeStatusTextColor(health.status),
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    val liveRoute = activeRouteByNodeId[node.id]
                                    val subtitle = when {
                                        node.isDualPaired && node.routingMode == RoutingMode.AUTO -> {
                                            when (liveRoute) {
                                                ActiveRoute.DIRECT_WIFI ->
                                                    "${UrlNormalizer.shortHostLabel(node.localWifiUrl.orEmpty())} \u00B7 Home Wi-Fi (Auto)"
                                                ActiveRoute.TAILSCALE ->
                                                    "${UrlNormalizer.shortHostLabel(node.baseUrl)} \u00B7 Tailscale (Auto)"
                                                null ->
                                                    "${UrlNormalizer.shortHostLabel(node.baseUrl)} \u00B7 Wi-Fi + Tailscale"
                                            }
                                        }

                                        node.routingMode == RoutingMode.TAILSCALE ->
                                            "${UrlNormalizer.shortHostLabel(node.baseUrl)} \u00B7 Tailscale"

                                        node.routingMode == RoutingMode.DIRECT_LAN -> {
                                            val wifiUrl = node.localWifiUrl ?: node.baseUrl
                                            "${UrlNormalizer.shortHostLabel(wifiUrl)} \u00B7 Home Wi-Fi"
                                        }

                                        TailscaleAddressDetector.isTailscaleAddress(node.baseUrl) ->
                                            "${UrlNormalizer.shortHostLabel(node.baseUrl)} \u00B7 Tailscale"

                                        else ->
                                            "${UrlNormalizer.shortHostLabel(node.baseUrl)} \u00B7 Wi-Fi"
                                    }
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                IconButton(
                                    onClick = { onRefreshNode(node.id) },
                                    enabled = !isRefreshing,
                                ) {
                                    if (isRefreshing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "Refresh models for ${node.name}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            if (errorMsg != null) {
                                Text(
                                    text = errorMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                                )
                            }

                            if (node.cachedModels.isEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "No cached models yet",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(
                                        onClick = { onRefreshNode(node.id) },
                                        enabled = !isRefreshing,
                                    ) {
                                        Text("Fetch models")
                                    }
                                }
                            } else {
                                Spacer(modifier = Modifier.height(4.dp))
                                node.cachedModels.forEach { model ->
                                    val isSelected = node.id == selectedNodeId && model == selectedModelName
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 6.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onSelectModel(node.id, model) }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = model,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            ),
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (isSelected) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Selected",
                                                modifier = Modifier.size(18.dp),
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(12.dp))

        FilledTonalButton(
            onClick = onManageServers,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Manage Servers")
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NodeModelPickerPreviewDark() {
    val sampleNodes = listOf(
        ServerNode(
            id = "n1",
            name = "5090 Desktop",
            baseUrl = "http://100.64.1.20:1234/v1",
            localWifiUrl = "http://192.168.1.50:1234/v1",
            cachedModels = listOf("qwen2.5-32b-instruct", "deepseek-r1-distill-32b"),
        ),
        ServerNode(
            id = "n2",
            name = "Mac Mini Hermes",
            baseUrl = "http://100.64.1.60:8642/v1",
            cachedModels = listOf("hermes-agent"),
            hasApiKey = true,
        ),
    )
    LanlineTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            NodeModelPickerContent(
                nodes = sampleNodes,
                activeRouteByNodeId = mapOf("n1" to ActiveRoute.DIRECT_WIFI),
                nodeHealthByNodeId = mapOf(
                    "n1" to NodeHealth(status = NodeReachability.OFFLINE, checkedAtMs = 1L, detail = "Offline"),
                    "n2" to NodeHealth(status = NodeReachability.ONLINE, checkedAtMs = 1L, latencyMs = 32L),
                ),
                selectedNodeId = "n1",
                selectedModelName = "qwen2.5-32b-instruct",
                refreshingNodeIds = emptySet(),
                errorByNodeId = emptyMap(),
                onSelectModel = { _, _ -> },
                onRefreshNode = {},
                onManageServers = {},
            )
        }
    }
}
