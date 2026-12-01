package com.lanline.app.ui.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.lanline.app.BuildConfig
import com.lanline.app.ui.theme.LanlineTheme
import java.io.File
import java.nio.charset.StandardCharsets

data class ExportChatTarget(
    val sessionId: String,
    val title: String,
    val messageCount: Int,
    val suggestedFilename: String,
    val hasThinkingOrActivity: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportChatSheet(
    target: ExportChatTarget,
    onShareMarkdown: (includeThinking: Boolean) -> Unit,
    onSaveMarkdownFile: (includeThinking: Boolean) -> Unit,
    onCopyMarkdown: (includeThinking: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        ExportChatSheetContent(
            target = target,
            onShareMarkdown = onShareMarkdown,
            onSaveMarkdownFile = onSaveMarkdownFile,
            onCopyMarkdown = onCopyMarkdown,
        )
    }
}

@Composable
fun ExportChatSheetContent(
    target: ExportChatTarget,
    onShareMarkdown: (includeThinking: Boolean) -> Unit,
    onSaveMarkdownFile: (includeThinking: Boolean) -> Unit,
    onCopyMarkdown: (includeThinking: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var includeThinking by rememberSaveable(target.sessionId) { mutableStateOf(true) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Export as Markdown",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${target.title} \u00B7 ${target.messageCount} ${if (target.messageCount == 1) "message" else "messages"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (target.hasThinkingOrActivity) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { includeThinking = !includeThinking }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Include thinking & tool activity",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Saved in a collapsible details section",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = includeThinking,
                        onCheckedChange = { includeThinking = it },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(8.dp))

        ExportActionRow(
            icon = Icons.Rounded.Share,
            title = "Share .md file",
            subtitle = "Send to Obsidian, Notes, Gmail, Drive, or any app",
            onClick = { onShareMarkdown(includeThinking) },
        )
        ExportActionRow(
            icon = Icons.Rounded.SaveAlt,
            title = "Save .md file",
            subtitle = target.suggestedFilename,
            onClick = { onSaveMarkdownFile(includeThinking) },
        )
        ExportActionRow(
            icon = Icons.Rounded.ContentCopy,
            title = "Copy Markdown",
            subtitle = "Copy the formatted conversation to your clipboard",
            onClick = { onCopyMarkdown(includeThinking) },
        )
    }
}

@Composable
private fun ExportActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(40.dp),
        ) {
            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Writes a Markdown chat export into LANline's FileProvider cache folder and returns a
 * share-ready Intent, or writes directly to a user-chosen SAF document URI.
 */
object ChatExportFileHelper {
    private const val EXPORTS_CACHE_DIR = "exports"
    private const val MAX_CACHED_EXPORT_FILES = 10

    fun buildShareMarkdownIntent(
        context: Context,
        filename: String,
        title: String,
        markdown: String,
    ): Result<Intent> = runCatching {
        val dir = File(context.cacheDir, EXPORTS_CACHE_DIR).apply { mkdirs() }
        pruneOldExports(dir)
        val safeName = filename.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "lanline-chat.md" }
        val file = File(dir, safeName)
        file.writeText(markdown, StandardCharsets.UTF_8)

        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            file,
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(sendIntent, "Export chat")
    }

    fun writeMarkdownToUri(
        context: Context,
        uri: Uri,
        markdown: String,
    ): Result<Unit> = runCatching {
        val stream = context.contentResolver.openOutputStream(uri)
            ?: error("Could not open that file location for writing.")
        stream.use { os ->
            os.write(markdown.toByteArray(StandardCharsets.UTF_8))
            os.flush()
        }
    }

    private fun pruneOldExports(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        files.drop(MAX_CACHED_EXPORT_FILES - 1).forEach { old ->
            runCatching { old.delete() }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun ExportChatSheetPreviewDark() {
    LanlineTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            ExportChatSheetContent(
                target = ExportChatTarget(
                    sessionId = "s1",
                    title = "Home NAS backup script in Python",
                    messageCount = 14,
                    suggestedFilename = "lanline-home-nas-backup-script-2026-11-30.md",
                    hasThinkingOrActivity = true,
                ),
                onShareMarkdown = {},
                onSaveMarkdownFile = {},
                onCopyMarkdown = {},
            )
        }
    }
}
