package com.lanline.app.ui.nodes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.GenerationSettings
import com.lanline.app.domain.model.RoutingMode
import com.lanline.app.domain.model.ServerPreset
import com.lanline.app.domain.model.ServerPresets
import com.lanline.app.domain.model.TailscalePeer
import com.lanline.app.ui.theme.LanlineTheme
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun NodeEditorDialog(
    state: NodeEditorState,
    isTailscaleConnected: Boolean,
    tailscalePeers: List<TailscalePeer>,
    isLoadingPeers: Boolean,
    peersError: String?,
    onNameChange: (String) -> Unit,
    onTailscaleUrlChange: (String) -> Unit,
    onLocalWifiUrlChange: (String) -> Unit,
    onRoutingModeChange: (RoutingMode) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onToggleClearExistingApiKey: (Boolean) -> Unit,
    onDefaultSystemPromptChange: (String) -> Unit = {},
    onToggleDefaultTemperature: (Boolean) -> Unit = {},
    onDefaultTemperatureChange: (Double) -> Unit = {},
    onDefaultMaxTokensChange: (String) -> Unit = {},
    onWakeMacAddressChange: (String) -> Unit = {},
    onWakeWebhookUrlChange: (String) -> Unit = {},
    onApplyPreset: (ServerPreset) -> Unit = {},
    onOpenPeerPicker: () -> Unit,
    onDismissPeerPicker: () -> Unit,
    onRefreshPeers: () -> Unit,
    onPickPeer: (peer: TailscalePeer, port: Int, presetSuffix: String?) -> Unit,
    onTestConnection: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showDiscardConfirm by remember(state.editingNodeId) { mutableStateOf(false) }
    val requestDismiss = {
        if (state.hasUnsavedChanges && !state.isSaving) {
            showDiscardConfirm = true
        } else {
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = requestDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        NodeEditorDialogContent(
            state = state,
            isTailscaleConnected = isTailscaleConnected,
            onNameChange = onNameChange,
            onTailscaleUrlChange = onTailscaleUrlChange,
            onLocalWifiUrlChange = onLocalWifiUrlChange,
            onRoutingModeChange = onRoutingModeChange,
            onApiKeyChange = onApiKeyChange,
            onToggleClearExistingApiKey = onToggleClearExistingApiKey,
            onDefaultSystemPromptChange = onDefaultSystemPromptChange,
            onToggleDefaultTemperature = onToggleDefaultTemperature,
            onDefaultTemperatureChange = onDefaultTemperatureChange,
            onDefaultMaxTokensChange = onDefaultMaxTokensChange,
            onWakeMacAddressChange = onWakeMacAddressChange,
            onWakeWebhookUrlChange = onWakeWebhookUrlChange,
            onApplyPreset = onApplyPreset,
            onOpenPeerPicker = onOpenPeerPicker,
            onTestConnection = onTestConnection,
            onSave = onSave,
            onDismiss = requestDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 24.dp),
        )
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("Discard unsaved changes?") },
            text = {
                Text("Your edits to this server haven't been saved yet.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardConfirm = false
                        onDismiss()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("Discard")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text("Keep Editing")
                }
            },
        )
    }

    if (state.showPeerPicker) {
        TailscalePeerPickerDialog(
            peers = tailscalePeers,
            isLoading = isLoadingPeers,
            errorMessage = peersError,
            onRefresh = onRefreshPeers,
            onSelectPeer = onPickPeer,
            onDismiss = onDismissPeerPicker,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun NodeEditorDialogContent(
    state: NodeEditorState,
    isTailscaleConnected: Boolean,
    onNameChange: (String) -> Unit,
    onTailscaleUrlChange: (String) -> Unit,
    onLocalWifiUrlChange: (String) -> Unit,
    onRoutingModeChange: (RoutingMode) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onToggleClearExistingApiKey: (Boolean) -> Unit,
    onDefaultSystemPromptChange: (String) -> Unit = {},
    onToggleDefaultTemperature: (Boolean) -> Unit = {},
    onDefaultTemperatureChange: (Double) -> Unit = {},
    onDefaultMaxTokensChange: (String) -> Unit = {},
    onWakeMacAddressChange: (String) -> Unit = {},
    onWakeWebhookUrlChange: (String) -> Unit = {},
    onApplyPreset: (ServerPreset) -> Unit = {},
    onOpenPeerPicker: () -> Unit,
    onTestConnection: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var apiKeyVisible by remember { mutableStateOf(false) }
    var tuningExpanded by remember(state.editingNodeId) {
        mutableStateOf(state.hasAnyDefaultTuning)
    }
    var wakeExpanded by remember(state.editingNodeId) {
        mutableStateOf(state.hasAnyWakeConfig)
    }
    val scrollState = rememberScrollState()

    // Automatically reveal the connection test result banner inside the scrollable body.
    LaunchedEffect(state.testResult) {
        if (state.testResult != null) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Pinned dialog header
            Text(
                text = if (state.isEditing) "Edit Server Node" else "Add Server Node",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 12.dp),
            )

            // Scrollable form body — shrinks cleanly so the footer stays permanently reachable
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(weight = 1f, fill = false)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 22.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {

            // One-tap Local & Cloud Gateway presets (shown when adding a new server)
            if (!state.isEditing) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Quick Presets (Local & Cloud)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ServerPresets.all.forEach { preset ->
                            FilterChip(
                                selected = state.selectedPresetId == preset.id,
                                onClick = { onApplyPreset(preset) },
                                label = {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                    )
                                },
                            )
                        }
                    }
                    state.presetHint?.let { hint ->
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }

            // Quick Tailnet Peer Picker shortcut when Tailscale is connected
            if (isTailscaleConnected) {
                OutlinedButton(
                    onClick = onOpenPeerPicker,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Devices,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pick from Tailnet Devices")
                }
            }

            // Display Name
            OutlinedTextField(
                value = state.name,
                onValueChange = onNameChange,
                label = { Text("Display Name") },
                placeholder = { Text("e.g. 5090 Desktop or Mac Mini Hermes") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            // Tailscale Address (Primary)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = state.tailscaleUrlInput,
                    onValueChange = onTailscaleUrlChange,
                    label = { Text("Tailscale Address (Primary)") },
                    placeholder = { Text("100.x.x.x:1234 or desktop.ts.net:8642") },
                    singleLine = true,
                    isError = state.tailscaleUrlValidationError != null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                val tsError = state.tailscaleUrlValidationError
                if (tsError != null) {
                    Text(
                        text = tsError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                } else if (state.normalizedTailscalePreview.isNotEmpty()) {
                    Text(
                        text = "Tailscale: ${state.normalizedTailscalePreview}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                } else {
                    Text(
                        text = "Used anywhere outside your home. LM Studio :1234 · Hermes :8642",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            val isDirectCloudUrl = state.tailscaleUrlInput.isBlank() &&
                state.localWifiUrlInput.trim().startsWith("https://", ignoreCase = true)

            // Home Wi-Fi / Direct Address (Optional — auto-used at home when paired with Tailscale)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = state.localWifiUrlInput,
                    onValueChange = onLocalWifiUrlChange,
                    label = {
                        Text(
                            when {
                                isDirectCloudUrl -> "Direct / Cloud API URL"
                                state.tailscaleUrlInput.isNotBlank() -> "Home Wi-Fi Address (Optional)"
                                else -> "Home Wi-Fi / Direct Address"
                            },
                        )
                    },
                    placeholder = { Text("192.168.1.50:1234 or https://openrouter.ai/api/v1") },
                    singleLine = true,
                    isError = state.wifiUrlValidationError != null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                val wifiError = state.wifiUrlValidationError
                if (wifiError != null) {
                    Text(
                        text = wifiError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                } else if (state.normalizedWifiPreview.isNotEmpty()) {
                    Text(
                        text = if (isDirectCloudUrl) {
                            "Direct: ${state.normalizedWifiPreview}"
                        } else {
                            "Home Wi-Fi: ${state.normalizedWifiPreview}"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                } else {
                    Text(
                        text = "Optional home LAN IP for direct Wi-Fi when Tailscale is off, or when Prefer Home Wi-Fi is enabled in Server Nodes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            // Connection Route Selector (Auto / Direct Wi-Fi / Tailscale)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Connection Route",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                val modes = listOf(
                    RoutingMode.AUTO to "Auto",
                    RoutingMode.DIRECT_LAN to if (isDirectCloudUrl) "Direct" else "Wi-Fi",
                    RoutingMode.TAILSCALE to "Tailscale",
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = state.routingMode == mode,
                            onClick = { onRoutingModeChange(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = modes.size,
                            ),
                        ) {
                            Text(
                                text = label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                val routeHelperText = when (state.routingMode) {
                    RoutingMode.AUTO -> when {
                        state.isDualPaired ->
                            "Smart Auto: uses encrypted Tailscale while connected, or direct Home Wi-Fi when Tailscale is off (enable Prefer Home Wi-Fi in Server Nodes to use Wi-Fi first)."

                        !state.hasAnyAddress ->
                            "Enter a Tailscale address, a Home Wi-Fi address, or pair both for automatic switching."

                        state.willUseTailscale ->
                            "Tailscale-only: will always route through LANline's embedded Tailscale tunnel."

                        isDirectCloudUrl ->
                            "Direct HTTPS: connects over Wi-Fi or mobile data without Tailscale."

                        else ->
                            "Wi-Fi-only: will connect directly over local Wi-Fi. Add a Tailscale address above for remote access."
                    }

                    RoutingMode.DIRECT_LAN -> if (isDirectCloudUrl) {
                        "Connects directly over Wi-Fi or mobile data without Tailscale."
                    } else {
                        "Always connects directly over your local Home Wi-Fi without Tailscale."
                    }

                    RoutingMode.TAILSCALE ->
                        "Always routes through LANline's embedded Tailscale tunnel (even while at home on Wi-Fi)."
                }
                Text(
                    text = routeHelperText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            // Optional API Key (encrypted via Android Keystore)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = state.apiKeyInput,
                    onValueChange = onApiKeyChange,
                    label = {
                        Text(
                            when {
                                state.hasExistingApiKey && !state.clearExistingApiKey ->
                                    "API Key (Saved — leave blank to keep)"
                                isDirectCloudUrl -> "API Key"
                                else -> "API Key (Optional)"
                            },
                        )
                    },
                    placeholder = {
                        Text(
                            if (isDirectCloudUrl) {
                                "Paste your provider API key (e.g. sk-…)"
                            } else {
                                "Required for Hermes on LAN; optional for LM Studio"
                            },
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (apiKeyVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                            Icon(
                                imageVector = if (apiKeyVisible) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = if (apiKeyVisible) "Hide API key" else "Show API key",
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (state.hasExistingApiKey && state.apiKeyInput.isBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (state.clearExistingApiKey) {
                                "Saved API key will be removed on Save."
                            } else {
                                "Encrypted key stored in Android Keystore."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { onToggleClearExistingApiKey(!state.clearExistingApiKey) },
                        ) {
                            Text(if (state.clearExistingApiKey) "Keep key" else "Remove key")
                        }
                    }
                }
            }

            // Collapsible optional server-level defaults (System Prompt, Temperature, Max Tokens)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { tuningExpanded = !tuningExpanded }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Default Instructions & Tuning (Optional)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (state.hasAnyDefaultTuning) {
                                    "Custom defaults configured for this server"
                                } else {
                                    "Leave blank to keep server/Hermes defaults"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = if (tuningExpanded) {
                                Icons.Rounded.KeyboardArrowUp
                            } else {
                                Icons.Rounded.KeyboardArrowDown
                            },
                            contentDescription = if (tuningExpanded) "Collapse defaults" else "Expand defaults",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    AnimatedVisibility(visible = tuningExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = state.defaultSystemPromptInput,
                                onValueChange = onDefaultSystemPromptChange,
                                label = { Text("Default System Prompt") },
                                placeholder = { Text("e.g. Be concise and direct.") },
                                minLines = 2,
                                maxLines = 4,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Default Temperature",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = if (state.useDefaultTemperature) {
                                            String.format(
                                                Locale.US,
                                                "%.1f \u00B7 %s",
                                                state.defaultTemperatureInput,
                                                GenerationSettings.describeTemperature(state.defaultTemperatureInput),
                                            )
                                        } else {
                                            "Use model/server default"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = state.useDefaultTemperature,
                                    onCheckedChange = onToggleDefaultTemperature,
                                )
                            }

                            if (state.useDefaultTemperature) {
                                Slider(
                                    value = state.defaultTemperatureInput.toFloat(),
                                    onValueChange = { raw ->
                                        val stepped = (raw * 10f).roundToInt() / 10.0
                                        onDefaultTemperatureChange(stepped)
                                    },
                                    valueRange = 0f..2f,
                                    steps = 19,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            OutlinedTextField(
                                value = state.defaultMaxTokensInput,
                                onValueChange = onDefaultMaxTokensChange,
                                label = { Text("Default Max Tokens (Optional)") },
                                placeholder = { Text("Leave blank for server default") },
                                singleLine = true,
                                isError = state.defaultMaxTokensValidationError != null,
                                supportingText = state.defaultMaxTokensValidationError?.let { err ->
                                    { Text(err) }
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // Collapsible optional Wake-on-LAN & Remote Wake Webhook section
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { wakeExpanded = !wakeExpanded }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Wake Server (Optional)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (state.hasAnyWakeConfig) {
                                    "Wake-on-LAN / webhook configured"
                                } else {
                                    "Wake a sleeping PC from LANline before chatting"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = if (wakeExpanded) {
                                Icons.Rounded.KeyboardArrowUp
                            } else {
                                Icons.Rounded.KeyboardArrowDown
                            },
                            contentDescription = if (wakeExpanded) "Collapse wake settings" else "Expand wake settings",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    AnimatedVisibility(visible = wakeExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = state.wakeMacAddressInput,
                                onValueChange = onWakeMacAddressChange,
                                label = { Text("MAC Address (Home Wi-Fi)") },
                                placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                                singleLine = true,
                                isError = state.wakeMacValidationError != null,
                                supportingText = {
                                    Text(
                                        state.wakeMacValidationError
                                            ?: "Wakes a sleeping PC on your Home Wi-Fi using Wake-on-LAN.",
                                    )
                                },
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Characters,
                                    autoCorrectEnabled = false,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )

                            OutlinedTextField(
                                value = state.wakeWebhookUrlInput,
                                onValueChange = onWakeWebhookUrlChange,
                                label = { Text("Remote Wake Webhook URL (Optional)") },
                                placeholder = { Text("http://pi.ts.net:9000/wake") },
                                singleLine = true,
                                isError = state.wakeWebhookValidationError != null,
                                supportingText = {
                                    Text(
                                        state.wakeWebhookValidationError
                                            ?: "Optional: wakes this PC over Tailscale via a Raspberry Pi, NAS, or Home Assistant webhook (sends HTTP POST).",
                                    )
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    autoCorrectEnabled = false,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // Test Connection & Fetch Models button
            FilledTonalButton(
                onClick = onTestConnection,
                enabled = state.canTest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.isTesting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Testing connection\u2026")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.NetworkCheck,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Test Connection & Fetch Models",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Connection test status banner
            when (val result = state.testResult) {
                is ConnectionTestResult.Success -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircleOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = result.routeSummary ?: when (result.models.size) {
                                        0 -> "Connected — no models loaded yet"
                                        1 -> "Connected — 1 model available"
                                        else -> "Connected — ${result.models.size} models available"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }

                            if (result.models.isNotEmpty()) {
                                val previewCap = 4
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    result.models.take(previewCap).forEach { model ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.25f),
                                        ) {
                                            Text(
                                                text = model,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(
                                                    horizontal = 8.dp,
                                                    vertical = 4.dp,
                                                ),
                                            )
                                        }
                                    }
                                    if (result.models.size > previewCap) {
                                        Text(
                                            text = "+${result.models.size - previewCap} more",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                is ConnectionTestResult.Failure -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = result.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                null -> Unit
            }

            Spacer(modifier = Modifier.height(6.dp))
            }

            // Pinned footer buttons — always visible and tappable even after long test results
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onSave,
                    enabled = state.canSave,
                ) {
                    Text(if (state.isEditing) "Save Changes" else "Save Server")
                }
            }
        }
    }
}

@Composable
private fun TailscalePeerPickerDialog(
    peers: List<TailscalePeer>,
    isLoading: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onSelectPeer: (peer: TailscalePeer, port: Int, presetSuffix: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        TailscalePeerPickerDialogContent(
            peers = peers,
            isLoading = isLoading,
            errorMessage = errorMessage,
            onRefresh = onRefresh,
            onSelectPeer = onSelectPeer,
            onDismiss = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 24.dp),
        )
    }
}

@Composable
internal fun TailscalePeerPickerDialogContent(
    peers: List<TailscalePeer>,
    isLoading: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onSelectPeer: (peer: TailscalePeer, port: Int, presetSuffix: String?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 6.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Pinned header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 10.dp, top = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Tailnet Devices",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onRefresh,
                        enabled = !isLoading,
                        modifier = Modifier.size(40.dp),
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh Tailnet devices",
                            )
                        }
                    }
                }
                Text(
                    text = "Tap a preset to pre-fill this server's Tailscale address.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 10.dp),
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Scrollable device list
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (errorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                when {
                    isLoading && peers.isEmpty() -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Scanning your tailnet\u2026",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    peers.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Devices,
                                contentDescription = null,
                                modifier = Modifier.size(28.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "No other devices found on your tailnet yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Make sure Tailscale is running on your home PC or Mac, then tap Refresh.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    else -> {
                        peers.forEach { peer ->
                            TailnetPeerCard(
                                peer = peer,
                                onSelectPreset = { port, suffix ->
                                    onSelectPeer(peer, port, suffix)
                                },
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Pinned footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    }
}

@Composable
private fun TailnetPeerCard(
    peer: TailscalePeer,
    onSelectPreset: (port: Int, presetSuffix: String) -> Unit,
) {
    val formattedOs = remember(peer.os) { formatPeerOsLabel(peer.os) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Hostname + live dot + OS badge
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(
                                if (peer.online) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                            ),
                    )
                    Text(
                        text = peer.hostName,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (formattedOs.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        ) {
                            Text(
                                text = formattedOs,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(start = 17.dp),
                ) {
                    Text(
                        text = peer.tailscaleIp,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "\u00B7",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                    Text(
                        text = if (peer.online) "Online" else "Offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (peer.online) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // Equal-width two-line preset buttons so labels never wrap mid-word on narrow phones
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TailnetPresetButton(
                    title = "LM Studio",
                    portLabel = ":1234",
                    onClick = { onSelectPreset(1234, "LM Studio") },
                    modifier = Modifier.weight(1f),
                )
                TailnetPresetButton(
                    title = "Hermes",
                    portLabel = ":8642",
                    onClick = { onSelectPreset(8642, "Hermes") },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TailnetPresetButton(
    title: String,
    portLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        ),
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = portLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private fun formatPeerOsLabel(rawOs: String): String = when (rawOs.trim().lowercase(Locale.US)) {
    "" -> ""
    "windows" -> "Windows"
    "macos", "darwin" -> "macOS"
    "linux" -> "Linux"
    "android" -> "Android"
    "ios" -> "iOS"
    else -> rawOs.trim().replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
    }
}

@Preview(name = "Tailnet Devices - Narrow 360dp (Dark)", showBackground = true, widthDp = 360)
@Composable
fun TailscalePeerPickerPreviewNarrow() {
    LanlineTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            TailscalePeerPickerDialogContent(
                peers = listOf(
                    TailscalePeer(
                        hostName = "WORKSTATION-GPU",
                        dnsName = "workstation-gpu.tail.ts.net",
                        tailscaleIp = "100.64.0.12",
                        os = "windows",
                        online = true,
                    ),
                    TailscalePeer(
                        hostName = "mac-mini-home-server",
                        dnsName = "mac-mini-home-server.tail.ts.net",
                        tailscaleIp = "100.64.0.28",
                        os = "macos",
                        online = false,
                    ),
                ),
                isLoading = false,
                errorMessage = null,
                onRefresh = {},
                onSelectPeer = { _, _, _ -> },
                onDismiss = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            )
        }
    }
}

@Preview(name = "Node Editor - Dual Wi-Fi + Tailscale (Dark)", showBackground = true, widthDp = 390)
@Composable
fun NodeEditorDialogPreview() {
    LanlineTheme(darkTheme = true) {
        NodeEditorDialogContent(
            state = NodeEditorState(
                name = "5090 Desktop",
                tailscaleUrlInput = "100.64.1.20:1234",
                localWifiUrlInput = "192.168.1.50:1234",
                routingMode = RoutingMode.AUTO,
                testResult = ConnectionTestResult.Success(
                    models = listOf("qwen2.5-32b-instruct", "deepseek-r1-distill-32b", "llama-3.3-70b"),
                    activeRoute = ActiveRoute.DIRECT_WIFI,
                    routeSummary = "Home Wi-Fi \u2713 \u00B7 Tailscale \u2713 \u2014 3 models available",
                ),
            ),
            isTailscaleConnected = true,
            onNameChange = {},
            onTailscaleUrlChange = {},
            onLocalWifiUrlChange = {},
            onRoutingModeChange = {},
            onApiKeyChange = {},
            onToggleClearExistingApiKey = {},
            onOpenPeerPicker = {},
            onTestConnection = {},
            onSave = {},
            onDismiss = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "Node Editor - Quick Presets (Dark)", showBackground = true, widthDp = 390, heightDp = 780)
@Composable
fun NodeEditorPresetsPreview() {
    LanlineTheme(darkTheme = true) {
        NodeEditorDialogContent(
            state = NodesViewModel.applyPresetToState(
                current = NodeEditorState(),
                preset = ServerPresets.all.first { it.id == "openrouter" },
            ),
            isTailscaleConnected = true,
            onNameChange = {},
            onTailscaleUrlChange = {},
            onLocalWifiUrlChange = {},
            onRoutingModeChange = {},
            onApiKeyChange = {},
            onToggleClearExistingApiKey = {},
            onApplyPreset = {},
            onOpenPeerPicker = {},
            onTestConnection = {},
            onSave = {},
            onDismiss = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
