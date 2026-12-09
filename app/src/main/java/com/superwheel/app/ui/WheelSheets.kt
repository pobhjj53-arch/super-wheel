package com.superwheel.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.superwheel.app.data.AppCatalog
import com.superwheel.app.data.InstalledApp
import com.superwheel.app.data.update.ReleaseInfo
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppPickerSheet(
    catalog: AppCatalog,
    selected: String?,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val installed = remember(catalog, query) {
        val term = query.trim()
        if (term.isEmpty()) catalog.installed else catalog.installed.filter {
            it.label.contains(term, ignoreCase = true) || it.packageName.contains(term, ignoreCase = true)
        }
    }
    val favourites = if (query.isBlank()) catalog.favourites.take(4) else emptyList()
    val gridHeight = (LocalConfiguration.current.screenHeightDp * .51f).dp
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Sheet,
        contentColor = Ink,
        scrimColor = Color(0x610B1915)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "选择扇区应用",
                    Modifier.weight(1f).semantics { heading() },
                    fontWeight = FontWeight.Bold,
                    fontSize = 23.sp
                )
                TextButton(
                    onClick = { onPick(null) },
                    enabled = selected != null,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("清空该格", color = if (selected != null) ErrorInk else MutedInk)
                }
            }
            Spacer(Modifier.height(8.dp))
            TextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("搜索应用") },
                singleLine = true,
                leadingIcon = { Glyph(Mark.SEARCH, MutedInk, Modifier.size(22.dp)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = Corner,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Mint,
                    unfocusedContainerColor = Well,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                )
            )
            Spacer(Modifier.height(12.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.fillMaxWidth().heightIn(max = gridHeight),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (favourites.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { PickerHeading("常用应用") }
                    items(favourites, key = { "fav:" + it.packageName }) { app ->
                        AppCell(app, app.packageName == selected) { onPick(app.packageName) }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { PickerHeading("已安装应用") }
                items(installed, key = { it.packageName }) { app ->
                    AppCell(app, app.packageName == selected) { onPick(app.packageName) }
                }
                if (installed.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            if (query.isBlank() && !catalog.isFullLoaded) "正在读取可启动应用…" else "找不到匹配的应用",
                            Modifier.padding(12.dp),
                            color = MutedInk
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PickerHeading(title: String) {
    Text(
        title,
        Modifier.padding(top = 6.dp, bottom = 2.dp).semantics { heading() },
        color = Ink,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun AppCell(app: InstalledApp, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(if (selected) MintSelection else Color.Transparent)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AppIcon(app, 43.dp)
            Spacer(Modifier.height(4.dp))
            Text(
                app.label,
                color = Ink,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Accent),
                contentAlignment = Alignment.Center
            ) {
                Glyph(Mark.CHECK, Color.White, Modifier.size(15.dp))
            }
        }
    }
}

@Composable
internal fun UpdateDialog(
    release: ReleaseInfo,
    updateState: UpdateUiState,
    onDismiss: () -> Unit,
    onUpdateNow: () -> Unit,
    onCancelDownload: () -> Unit,
    onGrantPermission: () -> Unit,
    onOpenGithub: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sheet,
        titleContentColor = Ink,
        textContentColor = Ink,
        shape = Corner,
        title = {
            Column {
                Text(
                    "发现新版本 ${release.tagName}",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
                if (release.name.isNotBlank() && release.name != release.tagName) {
                    Text(
                        release.name,
                        color = MutedInk,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                if (release.apkSizeBytes > 0L) {
                    Surface(
                        color = Mint,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Divider)
                    ) {
                        Text(
                            "安装包大小：${formatSize(release.apkSizeBytes)}",
                            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            color = Accent,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
                val notes = release.body.ifBlank { "包含体验优化与稳定性提升。" }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        notes,
                        color = MutedInk,
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 20.sp
                    )
                }
                if (updateState.downloading) {
                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(
                        progress = { updateState.downloadProgress / 100f },
                        modifier = Modifier.fillMaxWidth().clip(CircleShape),
                        color = Accent,
                        trackColor = Well
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "正在下载更新包… ${updateState.downloadProgress}%",
                        color = Accent,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (updateState.needsInstallPermission) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        color = Mint,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Accent)
                    ) {
                        Text(
                            "请允许「超级轮盘」安装未知来源应用，授权返回后将自动调起安装。",
                            Modifier.padding(10.dp),
                            color = Ink,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (updateState.downloadError != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        updateState.downloadError,
                        color = ErrorInk,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            when {
                updateState.needsInstallPermission -> {
                    Button(
                        onClick = onGrantPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) {
                        Text("去授权并安装")
                    }
                }
                updateState.downloading -> {
                    TextButton(onClick = onCancelDownload) {
                        Text("取消下载", color = ErrorInk)
                    }
                }
                release.apkUrl != null -> {
                    Button(
                        onClick = onUpdateNow,
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) {
                        Text("立即更新")
                    }
                }
                else -> {
                    Button(
                        onClick = onOpenGithub,
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) {
                        Text("前往 GitHub 查看")
                    }
                }
            }
        },
        dismissButton = {
            if (!updateState.downloading) {
                Row {
                    if (release.apkUrl != null) {
                        TextButton(onClick = onOpenGithub) {
                            Text("GitHub", color = MutedInk)
                        }
                    }
                    TextButton(onClick = onDismiss) {
                        Text("稍后", color = MutedInk)
                    }
                }
            }
        }
    )
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}
