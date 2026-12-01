package com.lanline.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.lanline.app.BuildConfig
import com.lanline.app.domain.billing.ThemePackDistribution
import com.lanline.app.domain.billing.ThemePackEntitlementState
import com.lanline.app.domain.model.BuiltInThemes
import com.lanline.app.domain.model.LanlineThemeColors
import com.lanline.app.domain.model.LanlineThemePack
import com.lanline.app.domain.model.ThemeChromeStyle
import com.lanline.app.domain.model.ThemeFontStyle
import com.lanline.app.domain.model.ThemePackCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemePickerSheet(
    activeThemeId: String?,
    useDynamicColor: Boolean,
    win98ThemeUnlocked: Boolean,
    customThemes: List<LanlineThemePack>,
    entitlement: ThemePackEntitlementState,
    onRefreshEntitlement: () -> Unit,
    onPurchaseThemePack: (Activity) -> Unit,
    onRestoreThemePack: () -> Unit,
    onClearEntitlementStatus: () -> Unit,
    onSelectTheme: (String?) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onImportThemeJson: (String) -> Unit,
    onSaveCustomTheme: (LanlineThemePack) -> Unit,
    onDuplicateTheme: (LanlineThemePack) -> Unit,
    onDeleteCustomTheme: (String) -> Unit,
    onInsertAiThemePrompt: () -> Unit,
    onNotice: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var showPasteDialog by remember { mutableStateOf(false) }
    var studioEditingPack by remember { mutableStateOf<LanlineThemePack?>(null) }
    var showStudio by remember { mutableStateOf(false) }

    LaunchedEffect(entitlement.distribution) {
        if (entitlement.distribution == ThemePackDistribution.PLAY) {
            onRefreshEntitlement()
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val rawResult = withContext(Dispatchers.IO) {
                    ThemeFileHelper.readThemeJsonFromUri(context, uri)
                }
                rawResult.onSuccess { jsonText ->
                    onImportThemeJson(jsonText)
                }.onFailure { err ->
                    onNotice(err.message ?: "Could not read that theme file.")
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            onClearEntitlementStatus()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        ThemePickerSheetContent(
            activeThemeId = activeThemeId,
            useDynamicColor = useDynamicColor,
            showDynamicColorToggle = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
            win98ThemeUnlocked = win98ThemeUnlocked,
            customThemes = customThemes,
            entitlement = entitlement,
            onSelectTheme = onSelectTheme,
            onToggleDynamicColor = onToggleDynamicColor,
            onPurchaseThemePack = {
                val activity = context.findActivity()
                if (activity != null) {
                    onPurchaseThemePack(activity)
                } else {
                    onNotice("Could not launch Google Play checkout from this screen.")
                }
            },
            onRestoreThemePack = onRestoreThemePack,
            onImportFromFile = {
                val launched = runCatching {
                    importFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }.isSuccess
                if (!launched) {
                    onNotice("Could not open the file picker.")
                }
            },
            onOpenPasteJson = { showPasteDialog = true },
            onOpenCreateStudio = {
                studioEditingPack = null
                showStudio = true
            },
            onInsertAiPrompt = {
                onInsertAiThemePrompt()
                onDismiss()
            },
            onCopyAiPrompt = {
                clipboard.setText(AnnotatedString(ThemePackCodec.buildAiThemeBuilderPrompt()))
                onNotice("Copied AI theme prompt! Paste it into any chat and add your theme idea.")
            },
            onEditCustomTheme = { pack ->
                studioEditingPack = pack
                showStudio = true
            },
            onDuplicateTheme = onDuplicateTheme,
            onShareTheme = { pack ->
                scope.launch {
                    val intentRes = withContext(Dispatchers.IO) {
                        ThemeFileHelper.buildShareThemeIntent(context, pack)
                    }
                    intentRes.onSuccess { chooser ->
                        runCatching { context.startActivity(chooser) }
                            .onFailure { onNotice("No app available to share this theme.") }
                    }.onFailure { err ->
                        onNotice(err.message ?: "Could not export theme JSON.")
                    }
                }
            },
            onDeleteCustomTheme = onDeleteCustomTheme,
        )
    }

    if (showPasteDialog && entitlement.isUnlocked) {
        PasteThemeJsonDialog(
            onImport = { pasted ->
                showPasteDialog = false
                onImportThemeJson(pasted)
            },
            onDismiss = { showPasteDialog = false },
        )
    }

    if (showStudio && entitlement.isUnlocked) {
        ThemeStudioDialog(
            initialPack = studioEditingPack,
            onSave = { pack ->
                showStudio = false
                studioEditingPack = null
                onSaveCustomTheme(pack)
            },
            onDismiss = {
                showStudio = false
                studioEditingPack = null
            },
        )
    }
}

@Composable
fun ThemePickerSheetContent(
    activeThemeId: String?,
    useDynamicColor: Boolean,
    showDynamicColorToggle: Boolean,
    win98ThemeUnlocked: Boolean,
    customThemes: List<LanlineThemePack>,
    entitlement: ThemePackEntitlementState,
    onSelectTheme: (String?) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onPurchaseThemePack: () -> Unit = {},
    onRestoreThemePack: () -> Unit = {},
    onImportFromFile: () -> Unit,
    onOpenPasteJson: () -> Unit,
    onOpenCreateStudio: () -> Unit,
    onInsertAiPrompt: () -> Unit,
    onCopyAiPrompt: () -> Unit,
    onEditCustomTheme: (LanlineThemePack) -> Unit,
    onDuplicateTheme: (LanlineThemePack) -> Unit,
    onShareTheme: (LanlineThemePack) -> Unit,
    onDeleteCustomTheme: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LocalLanlineThemeStyle.current
    val cardRadius = if (style.isCustomTheme) style.cornerRadius.coerceAtMost(14.dp) else 14.dp
    val customThemesUnlocked = entitlement.isUnlocked
    val builtIns = remember(win98ThemeUnlocked, customThemesUnlocked) {
        buildList {
            if (customThemesUnlocked) {
                add(BuiltInThemes.CastleKeep)
            }
            if (win98ThemeUnlocked) {
                add(BuiltInThemes.Lanline98)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                text = "Appearance & Themes",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = when {
                    customThemesUnlocked -> "Pick a theme, install a .json theme pack, or create your own"
                    entitlement.distribution == ThemePackDistribution.PLAY ->
                        "Pick a theme or unlock the Supporter Theme Pack"
                    else -> "Customize colors or switch between unlocked themes"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Play Billing status banner (e.g. thank-you confirmation, pending notice, restore result)
        entitlement.statusMessage?.let { statusMsg ->
            Surface(
                shape = RoundedCornerShape(cardRadius),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = statusMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }

        if (customThemesUnlocked) {
            if (entitlement.distribution == ThemePackDistribution.PLAY) {
                Surface(
                    shape = RoundedCornerShape(cardRadius),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Supporter Theme Pack active — thank you for supporting LANline!",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            // Quick actions: Import File / Paste JSON / Create
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilledTonalButton(
                    onClick = onImportFromFile,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(cardRadius),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Import",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onOpenPasteJson,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(cardRadius),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Paste",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onOpenCreateStudio,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(cardRadius),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Create",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // AI Theme Builder prompt helper
            Surface(
                shape = RoundedCornerShape(cardRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .lanlinePanelChrome(style, MaterialTheme.colorScheme.outlineVariant, defaultRadius = 14.dp),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Generate a theme with your AI",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = "Drop a ready-made prompt into chat, describe any vibe (like \"D&D tavern\" or \"retro CRT\"), then paste its JSON reply right back here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onInsertAiPrompt,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(cardRadius),
                        ) {
                            Text("Drop Prompt in Chat", style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(
                            onClick = onCopyAiPrompt,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Copy", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // System Default
        Text(
            text = "Default",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        val isDefaultSelected = activeThemeId == null
        Surface(
            shape = RoundedCornerShape(cardRadius),
            color = if (isDefaultSelected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(cardRadius))
                .lanlinePanelChrome(
                    style = style,
                    fallbackBorderColor = if (isDefaultSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                    defaultRadius = 14.dp,
                )
                .clickable { onSelectTheme(null) },
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = if (isDefaultSelected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "System Default",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = if (isDefaultSelected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                        Text(
                            text = "Clean Gemini-style light & dark theme",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isDefaultSelected) {
                                MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    if (isDefaultSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Active",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                if (showDynamicColorToggle && isDefaultSelected) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleDynamicColor(!useDynamicColor) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Match Android wallpaper colors",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = useDynamicColor,
                            onCheckedChange = onToggleDynamicColor,
                        )
                    }
                }
            }
        }

        // Built-In Themes (Castle Keep when unlocked + always-free LANline 98 easter egg once discovered)
        if (builtIns.isNotEmpty()) {
            Text(
                text = if (customThemesUnlocked) "Built-In Themes" else "Unlocked Themes",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            builtIns.forEach { pack ->
                ThemePackRow(
                    pack = pack,
                    isSelected = activeThemeId == pack.id,
                    badgeLabel = if (pack.isWin98EasterEgg) "Easter Egg" else "Built-in",
                    onSelect = { onSelectTheme(pack.id) },
                    onEdit = null,
                    onDuplicate = if (customThemesUnlocked) {
                        { onDuplicateTheme(pack) }
                    } else {
                        null
                    },
                    onShare = if (customThemesUnlocked) {
                        { onShareTheme(pack) }
                    } else {
                        null
                    },
                    onDelete = null,
                )
            }
        }

        // User-Installed Custom Themes (when unlocked)
        if (customThemesUnlocked && customThemes.isNotEmpty()) {
            Text(
                text = "Your Custom Themes (${customThemes.size})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            customThemes.forEach { pack ->
                ThemePackRow(
                    pack = pack,
                    isSelected = activeThemeId == pack.id,
                    badgeLabel = null,
                    onSelect = { onSelectTheme(pack.id) },
                    onEdit = { onEditCustomTheme(pack) },
                    onDuplicate = null,
                    onShare = { onShareTheme(pack) },
                    onDelete = { onDeleteCustomTheme(pack.id) },
                )
            }
        }

        // Locked State: Play Store Supporter Theme Pack card OR low-key OSS info card
        if (!customThemesUnlocked) {
            if (entitlement.distribution == ThemePackDistribution.PLAY) {
                PlayThemePackSupporterCard(
                    entitlement = entitlement,
                    cardRadius = cardRadius,
                    onPurchaseClick = onPurchaseThemePack,
                    onRestoreClick = onRestoreThemePack,
                )
            } else {
                OssThemePackInfoCard(cardRadius = cardRadius)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayThemePackSupporterCard(
    entitlement: ThemePackEntitlementState,
    cardRadius: androidx.compose.ui.unit.Dp,
    onPurchaseClick: () -> Unit,
    onRestoreClick: () -> Unit,
) {
    val style = LocalLanlineThemeStyle.current
    val castleResolved = remember { ThemePackCodec.resolveColors(BuiltInThemes.CastleKeep) }
    val busy = entitlement.isPurchasing || entitlement.isCheckingStore

    Surface(
        shape = RoundedCornerShape(cardRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .lanlinePanelChrome(style, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), defaultRadius = 14.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ThemeMiniSwatch(
                    topBarStart = Color(castleResolved.topBarStart.toInt()),
                    topBarEnd = Color(castleResolved.topBarEnd.toInt()),
                    canvas = Color(castleResolved.chatCanvas.toInt()),
                    bubble = Color(castleResolved.userBubble.toInt()),
                    accent = Color(castleResolved.primary.toInt()),
                    chromeStyle = BuiltInThemes.CastleKeep.chromeStyle,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Supporter Theme Pack",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Surface(
                            shape = RoundedCornerShape(if (style.isWin98) 0.dp else 8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = "${entitlement.displayPrice} \u00B7 One-time",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = "An optional thank-you add-on — all core features stay free forever.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ThemeFeatureBullet("Castle Keep built-in D&D stone, parchment & gold theme")
                ThemeFeatureBullet("Theme Studio to design, edit & share custom .json themes")
                ThemeFeatureBullet("AI Theme Generator — describe any vibe and import its JSON")
                ThemeFeatureBullet("One-time purchase, zero subscriptions, works offline")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onPurchaseClick,
                    enabled = !busy,
                    shape = RoundedCornerShape(cardRadius),
                    modifier = Modifier.weight(1f),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Connecting\u2026", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Unlock \u2014 ${entitlement.displayPrice}",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }
                }

                TextButton(
                    onClick = onRestoreClick,
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Restore", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun OssThemePackInfoCard(
    cardRadius: androidx.compose.ui.unit.Dp,
) {
    val style = LocalLanlineThemeStyle.current
    val castleResolved = remember { ThemePackCodec.resolveColors(BuiltInThemes.CastleKeep) }

    Surface(
        shape = RoundedCornerShape(cardRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .lanlinePanelChrome(style, MaterialTheme.colorScheme.outlineVariant, defaultRadius = 14.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ThemeMiniSwatch(
                    topBarStart = Color(castleResolved.topBarStart.toInt()),
                    topBarEnd = Color(castleResolved.topBarEnd.toInt()),
                    canvas = Color(castleResolved.chatCanvas.toInt()),
                    bubble = Color(castleResolved.userBubble.toInt()),
                    accent = Color(castleResolved.primary.toInt()),
                    chromeStyle = BuiltInThemes.CastleKeep.chromeStyle,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Custom Themes (Supporter Pack)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Open-source GitHub edition",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = "Every core LANline feature — plus the hidden retro Easter Egg — is 100% free and open source. Custom Themes, Castle Keep & Theme Studio are offered as a small thank-you pack on Google Play.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Code,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "DIY builder? Compile with -PunlockThemes=true from GitHub.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ThemeFeatureBullet(text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "\u2022",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun ThemePackRow(
    pack: LanlineThemePack,
    isSelected: Boolean,
    badgeLabel: String?,
    onSelect: () -> Unit,
    onEdit: (() -> Unit)?,
    onDuplicate: (() -> Unit)?,
    onShare: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    val style = LocalLanlineThemeStyle.current
    val resolved = remember(pack) { ThemePackCodec.resolveColors(pack) }
    val radius = if (style.isCustomTheme) style.cornerRadius.coerceAtMost(14.dp) else 14.dp
    val shape = RoundedCornerShape(radius)

    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val fg = if (isSelected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val subFg = if (isSelected) {
        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.82f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = shape,
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .lanlinePanelChrome(
                style = style,
                fallbackBorderColor = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                defaultRadius = 14.dp,
            )
            .clickable(onClick = onSelect),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Mini live palette swatch strip
                ThemeMiniSwatch(
                    topBarStart = Color(resolved.topBarStart.toInt()),
                    topBarEnd = Color(resolved.topBarEnd.toInt()),
                    canvas = Color(resolved.chatCanvas.toInt()),
                    bubble = Color(resolved.userBubble.toInt()),
                    accent = Color(resolved.primary.toInt()),
                    chromeStyle = pack.chromeStyle,
                )

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = pack.name,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (badgeLabel != null) {
                            Surface(
                                shape = RoundedCornerShape(if (style.isWin98) 0.dp else 8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            ) {
                                Text(
                                    text = badgeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = "${pack.chromeStyle.displayName} \u00B7 ${pack.fontStyle.displayName} \u00B7 ${pack.cornerRadiusDp}dp",
                        style = MaterialTheme.typography.labelSmall,
                        color = subFg,
                        maxLines = 1,
                    )
                }

                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Active theme",
                        tint = fg,
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .size(18.dp),
                    )
                }

                if (onEdit != null) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit ${pack.name}",
                            modifier = Modifier.size(17.dp),
                            tint = subFg,
                        )
                    }
                } else if (onDuplicate != null) {
                    IconButton(onClick = onDuplicate, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Customize copy of ${pack.name}",
                            modifier = Modifier.size(17.dp),
                            tint = subFg,
                        )
                    }
                }

                if (onShare != null) {
                    IconButton(onClick = onShare, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share ${pack.name}",
                            modifier = Modifier.size(17.dp),
                            tint = subFg,
                        )
                    }
                }

                if (onDelete != null) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete ${pack.name}",
                            modifier = Modifier.size(17.dp),
                            tint = subFg,
                        )
                    }
                }
            }

            if (pack.description.isNotBlank()) {
                Text(
                    text = pack.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = subFg,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun ThemeMiniSwatch(
    topBarStart: Color,
    topBarEnd: Color,
    canvas: Color,
    bubble: Color,
    accent: Color,
    chromeStyle: ThemeChromeStyle,
) {
    val corner = when (chromeStyle) {
        ThemeChromeStyle.BEVEL_98 -> 0.dp
        ThemeChromeStyle.ORNATE_FRAME, ThemeChromeStyle.TERMINAL -> 3.dp
        ThemeChromeStyle.MODERN -> 8.dp
    }
    val shape = RoundedCornerShape(corner)
    Column(
        modifier = Modifier
            .size(width = 44.dp, height = 38.dp)
            .clip(shape)
            .background(canvas)
            .then(
                when (chromeStyle) {
                    ThemeChromeStyle.BEVEL_98 -> Modifier.win98Bevel(raised = true)
                    ThemeChromeStyle.ORNATE_FRAME -> Modifier.border(1.5.dp, accent, shape)
                    ThemeChromeStyle.TERMINAL -> Modifier.border(1.dp, accent, shape)
                    ThemeChromeStyle.MODERN -> Modifier.border(1.dp, accent.copy(alpha = 0.55f), shape)
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .background(Brush.horizontalGradient(listOf(topBarStart, topBarEnd))),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.End)
                    .size(width = 20.dp, height = 6.dp)
                    .background(bubble, RoundedCornerShape(corner)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Start)
                    .size(width = 26.dp, height = 5.dp)
                    .background(accent.copy(alpha = 0.7f), RoundedCornerShape(corner)),
            )
        }
    }
}

@Composable
private fun PasteThemeJsonDialog(
    onImport: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var rawText by remember { mutableStateOf("") }
    val previewParse = remember(rawText) {
        if (rawText.isBlank()) null else ThemePackCodec.decodeImported(rawText)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 18.dp, vertical = 24.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Paste Theme JSON",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Paste a LANline theme JSON file \u2014 or paste an AI's full reply containing a ```json block.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        placeholder = { Text("""{"name": "My Theme", "colors": { ... }}""") },
                        minLines = 6,
                        maxLines = 10,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    previewParse?.fold(
                        onSuccess = { pack ->
                            Text(
                                text = "Ready to install: \"${pack.name}\" (${pack.chromeStyle.displayName}, ${pack.fontStyle.displayName})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        },
                        onFailure = { err ->
                            Text(
                                text = err.message ?: "Invalid theme JSON",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onImport(rawText) },
                        enabled = previewParse?.isSuccess == true,
                    ) {
                        Text("Install & Apply")
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeStudioDialog(
    initialPack: LanlineThemePack?,
    onSave: (LanlineThemePack) -> Unit,
    onDismiss: () -> Unit,
) {
    val seedResolved = remember(initialPack) {
        ThemePackCodec.resolveColors(initialPack ?: BuiltInThemes.CastleKeep)
    }

    var name by remember(initialPack) {
        mutableStateOf(initialPack?.name ?: "My Custom Theme")
    }
    var description by remember(initialPack) {
        mutableStateOf(initialPack?.description ?: "")
    }
    var isDark by remember(initialPack) {
        mutableStateOf(initialPack?.isDark ?: true)
    }
    var chromeStyle by remember(initialPack) {
        mutableStateOf(initialPack?.chromeStyle ?: ThemeChromeStyle.ORNATE_FRAME)
    }
    var fontStyle by remember(initialPack) {
        mutableStateOf(initialPack?.fontStyle ?: ThemeFontStyle.SERIF)
    }
    var cornerSlider by remember(initialPack) {
        mutableFloatStateOf((initialPack?.cornerRadiusDp ?: 8).toFloat())
    }

    var bgHex by remember(initialPack) { mutableStateOf(ThemePackCodec.formatHexColor(seedResolved.background)) }
    var topBarHex by remember(initialPack) { mutableStateOf(ThemePackCodec.formatHexColor(seedResolved.topBarStart)) }
    var primaryHex by remember(initialPack) { mutableStateOf(ThemePackCodec.formatHexColor(seedResolved.primary)) }
    var bubbleHex by remember(initialPack) { mutableStateOf(ThemePackCodec.formatHexColor(seedResolved.userBubble)) }
    var canvasHex by remember(initialPack) { mutableStateOf(ThemePackCodec.formatHexColor(seedResolved.chatCanvas)) }
    var codeHex by remember(initialPack) { mutableStateOf(ThemePackCodec.formatHexColor(seedResolved.codeBlockBackground)) }

    val draftPack = remember(
        initialPack, name, description, isDark, chromeStyle, fontStyle, cornerSlider,
        bgHex, topBarHex, primaryHex, bubbleHex, canvasHex, codeHex,
    ) {
        val baseColors = initialPack?.colors ?: LanlineThemeColors()
        LanlineThemePack(
            id = initialPack?.id.orEmpty(),
            name = name.ifBlank { "Custom Theme" },
            author = initialPack?.author?.ifBlank { "Custom" } ?: "Custom",
            description = description,
            isDark = isDark,
            chromeStyle = chromeStyle,
            fontStyle = fontStyle,
            cornerRadiusDp = cornerSlider.roundToInt().coerceIn(0, 28),
            colors = baseColors.copy(
                background = bgHex.takeIf { ThemePackCodec.parseHexColor(it) != null },
                surface = bgHex.takeIf { ThemePackCodec.parseHexColor(it) != null },
                topBarStart = topBarHex.takeIf { ThemePackCodec.parseHexColor(it) != null },
                topBarEnd = bgHex.takeIf { ThemePackCodec.parseHexColor(it) != null },
                primary = primaryHex.takeIf { ThemePackCodec.parseHexColor(it) != null },
                accentTrim = primaryHex.takeIf { ThemePackCodec.parseHexColor(it) != null },
                userBubble = bubbleHex.takeIf { ThemePackCodec.parseHexColor(it) != null },
                chatCanvas = canvasHex.takeIf { ThemePackCodec.parseHexColor(it) != null },
                welcomeBackdrop = bgHex.takeIf { ThemePackCodec.parseHexColor(it) != null },
                codeBlockBackground = codeHex.takeIf { ThemePackCodec.parseHexColor(it) != null },
            ),
        )
    }

    val previewResolved = remember(draftPack) { ThemePackCodec.resolveColors(draftPack) }
    val previewStyle = remember(draftPack) { LanlineThemeEngine.buildStyle(draftPack).second }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 20.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (initialPack != null) "Edit Theme" else "Theme Studio",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Live mini chat preview
                    ThemeStudioLivePreview(
                        pack = draftPack,
                        resolved = previewResolved,
                        style = previewStyle,
                    )

                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= LanlineThemePack.MAX_THEME_NAME_LENGTH) name = it },
                        label = { Text("Theme name") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = { if (it.length <= LanlineThemePack.MAX_DESCRIPTION_LENGTH) description = it },
                        label = { Text("Short description (optional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Dark theme base", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = isDark, onCheckedChange = { isDark = it })
                    }

                    // Frame Style selector
                    Text("Frame style", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ThemeChromeStyle.entries.forEach { option ->
                            val selected = option == chromeStyle
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        chromeStyle = option
                                        if (option == ThemeChromeStyle.BEVEL_98) cornerSlider = 0f
                                    },
                            ) {
                                Text(
                                    text = option.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    // Font selector
                    Text("Font mood", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ThemeFontStyle.entries.forEach { option ->
                            val selected = option == fontStyle
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { fontStyle = option },
                            ) {
                                Text(
                                    text = option.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    // Corner roundness slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Corner roundness", style = MaterialTheme.typography.labelMedium)
                        Text("${cornerSlider.roundToInt()} dp", style = MaterialTheme.typography.labelMedium)
                    }
                    Slider(
                        value = cornerSlider,
                        onValueChange = { cornerSlider = it },
                        valueRange = 0f..24f,
                        steps = 11,
                    )

                    ColorSwatchPickerRow(
                        label = "Background",
                        value = bgHex,
                        onValueChange = { bgHex = it },
                        presets = listOf("#1B1713", "#0D1117", "#141026", "#0A1A14", "#C0C0C0", "#F6F0E4"),
                    )
                    ColorSwatchPickerRow(
                        label = "Top Bar",
                        value = topBarHex,
                        onValueChange = { topBarHex = it },
                        presets = listOf("#3A1D19", "#000080", "#1E293B", "#2D1441", "#0F3D2E", "#5C3A21"),
                    )
                    ColorSwatchPickerRow(
                        label = "Accent / Trim",
                        value = primaryHex,
                        onValueChange = { primaryHex = it },
                        presets = listOf("#D9A84E", "#00FF88", "#A8C7FA", "#FF6B9D", "#F97316", "#008080"),
                    )
                    ColorSwatchPickerRow(
                        label = "Chat Canvas",
                        value = canvasHex,
                        onValueChange = { canvasHex = it },
                        presets = listOf("#1F1A15", "#0B0F14", "#1A152E", "#0C1712", "#FFFFFF", "#FBF6EC"),
                    )
                    ColorSwatchPickerRow(
                        label = "User Bubble",
                        value = bubbleHex,
                        onValueChange = { bubbleHex = it },
                        presets = listOf("#33281D", "#1E2A3A", "#331F4A", "#19382B", "#FFFFE1", "#E7DBC6"),
                    )
                    ColorSwatchPickerRow(
                        label = "Code Block",
                        value = codeHex,
                        onValueChange = { codeHex = it },
                        presets = listOf("#14110E", "#000000", "#161B22", "#1B122B", "#07140E", "#2C241D"),
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onSave(draftPack) },
                        enabled = name.trim().isNotEmpty(),
                    ) {
                        Text("Save & Apply")
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeStudioLivePreview(
    pack: LanlineThemePack,
    resolved: com.lanline.app.domain.model.ResolvedThemeColors,
    style: LanlineThemeStyle,
) {
    val corner = style.cornerRadius.coerceAtMost(14.dp)
    val fontFamily = when (pack.fontStyle) {
        ThemeFontStyle.SANS -> FontFamily.SansSerif
        ThemeFontStyle.SERIF -> FontFamily.Serif
        ThemeFontStyle.MONOSPACE -> FontFamily.Monospace
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(corner))
            .background(Color(resolved.chatCanvas.toInt()))
            .lanlinePanelChrome(style, Color(resolved.outline.toInt()), defaultRadius = 12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(style.topBarStart, style.topBarEnd)))
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(
                text = pack.name.ifBlank { "Preview" },
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = fontFamily,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = style.onTopBar,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.End)
                    .clip(RoundedCornerShape(corner))
                    .background(style.userBubble)
                    .lanlinePanelChrome(style, Color(resolved.outlineVariant.toInt()), defaultRadius = 10.dp)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                Text(
                    text = "Roll for initiative!",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = fontFamily),
                    color = style.onUserBubble,
                )
            }
            Text(
                text = "You rolled a natural 20 in the torchlit hall.",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = fontFamily),
                color = Color(resolved.onSurface.toInt()),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(corner))
                    .background(style.codeBlockBackground)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "d20 + 4 => 24",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = style.onCodeBlock,
                )
            }
        }
    }
}

@Composable
private fun ColorSwatchPickerRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    presets: List<String>,
) {
    val parsedColor = ThemePackCodec.parseHexColor(value)?.let { Color(it.toInt()) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(parsedColor ?: Color.Gray)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = value,
                onValueChange = { if (it.length <= 9) onValueChange(it.uppercase()) },
                singleLine = true,
                textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                isError = value.isNotBlank() && parsedColor == null,
                modifier = Modifier.width(110.dp),
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            presets.forEach { preset ->
                val c = ThemePackCodec.parseHexColor(preset)?.let { Color(it.toInt()) } ?: Color.Gray
                val isMatch = value.equals(preset, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(c)
                        .border(
                            width = if (isMatch) 2.5.dp else 1.dp,
                            color = if (isMatch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = CircleShape,
                        )
                        .clickable { onValueChange(preset) },
                )
            }
        }
    }
}

object ThemeFileHelper {
    private const val MAX_THEME_FILE_BYTES = 256 * 1024

    fun readThemeJsonFromUri(context: Context, uri: Uri): Result<String> = runCatching {
        val stream = context.contentResolver.openInputStream(uri)
            ?: error("Could not open that file.")
        stream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8_192)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > MAX_THEME_FILE_BYTES) {
                    error("Theme file is too large (max 256 KB).")
                }
                out.write(buf, 0, read)
            }
            String(out.toByteArray(), StandardCharsets.UTF_8)
        }
    }

    fun buildShareThemeIntent(context: Context, pack: LanlineThemePack): Result<Intent> = runCatching {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val fileName = ThemePackCodec.suggestThemeFilename(pack.name)
        val outFile = File(exportsDir, fileName)
        outFile.writeText(ThemePackCodec.encode(pack), StandardCharsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            outFile,
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_SUBJECT, "LANline Theme: ${pack.name}")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(sendIntent, "Share ${pack.name} Theme")
    }
}

@Preview(name = "Themes Sheet - Unlocked (Dark)", showBackground = true, widthDp = 390, heightDp = 760)
@Composable
fun ThemePickerSheetPreviewDark() {
    val sampleCustom = LanlineThemePack(
        id = "custom-cyber",
        name = "Phosphor Terminal",
        author = "User",
        description = "Retro green monochrome terminal glow.",
        isDark = true,
        chromeStyle = ThemeChromeStyle.TERMINAL,
        fontStyle = ThemeFontStyle.MONOSPACE,
        cornerRadiusDp = 0,
        colors = LanlineThemeColors(
            background = "#07120B",
            chatCanvas = "#050D08",
            topBarStart = "#0B2415",
            topBarEnd = "#07170D",
            primary = "#39FF88",
            userBubble = "#0F291A",
            codeBlockBackground = "#020704",
        ),
    )
    LanlineTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            ThemePickerSheetContent(
                activeThemeId = BuiltInThemes.ID_CASTLE_KEEP,
                useDynamicColor = false,
                showDynamicColorToggle = true,
                win98ThemeUnlocked = true,
                customThemes = listOf(sampleCustom),
                entitlement = ThemePackEntitlementState(
                    distribution = ThemePackDistribution.PLAY,
                    isUnlocked = true,
                ),
                onSelectTheme = {},
                onToggleDynamicColor = {},
                onImportFromFile = {},
                onOpenPasteJson = {},
                onOpenCreateStudio = {},
                onInsertAiPrompt = {},
                onCopyAiPrompt = {},
                onEditCustomTheme = {},
                onDuplicateTheme = {},
                onShareTheme = {},
                onDeleteCustomTheme = {},
            )
        }
    }
}

@Preview(name = "Themes Sheet - Play Locked", showBackground = true, widthDp = 390, heightDp = 720)
@Composable
fun ThemePickerSheetPlayLockedPreview() {
    LanlineTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            ThemePickerSheetContent(
                activeThemeId = null,
                useDynamicColor = false,
                showDynamicColorToggle = true,
                win98ThemeUnlocked = true,
                customThemes = emptyList(),
                entitlement = ThemePackEntitlementState(
                    distribution = ThemePackDistribution.PLAY,
                    isUnlocked = false,
                    formattedPrice = "\$2.99",
                    storeReady = true,
                ),
                onSelectTheme = {},
                onToggleDynamicColor = {},
                onImportFromFile = {},
                onOpenPasteJson = {},
                onOpenCreateStudio = {},
                onInsertAiPrompt = {},
                onCopyAiPrompt = {},
                onEditCustomTheme = {},
                onDuplicateTheme = {},
                onShareTheme = {},
                onDeleteCustomTheme = {},
            )
        }
    }
}

@Preview(name = "Themes Sheet - OSS Default", showBackground = true, widthDp = 390, heightDp = 660)
@Composable
fun ThemePickerSheetOssDefaultPreview() {
    LanlineTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            ThemePickerSheetContent(
                activeThemeId = BuiltInThemes.ID_LANLINE_98,
                useDynamicColor = false,
                showDynamicColorToggle = true,
                win98ThemeUnlocked = true,
                customThemes = emptyList(),
                entitlement = ThemePackEntitlementState(
                    distribution = ThemePackDistribution.OSS,
                    isUnlocked = false,
                ),
                onSelectTheme = {},
                onToggleDynamicColor = {},
                onImportFromFile = {},
                onOpenPasteJson = {},
                onOpenCreateStudio = {},
                onInsertAiPrompt = {},
                onCopyAiPrompt = {},
                onEditCustomTheme = {},
                onDuplicateTheme = {},
                onShareTheme = {},
                onDeleteCustomTheme = {},
            )
        }
    }
}
