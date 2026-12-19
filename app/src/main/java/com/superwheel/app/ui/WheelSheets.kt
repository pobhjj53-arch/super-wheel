package com.superwheel.app.ui

import android.graphics.Bitmap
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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
    slot: Int,
    selected: String?,
    loadIcon: suspend (InstalledApp) -> Bitmap?,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val term = query.trim()
    val favourites = remember(catalog, term.isEmpty()) {
        if (term.isEmpty()) catalog.favourites.take(4) else emptyList()
    }
    val installed = remember(catalog, term) {
        if (term.isEmpty()) catalog.installed.filterNot { it in favourites }
        else catalog.installed.filter {
            it.label.contains(term, ignoreCase = true) || it.packageName.contains(term, ignoreCase = true)
        }
    }
    val focus = LocalFocusManager.current
    val grid = rememberLazyGridState()
    LaunchedEffect(term) { grid.scrollToItem(0) }
    val gridHeight = (LocalConfiguration.current.screenHeightDp * .54f).dp
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Sheet.copy(alpha = .965f),
        shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
        contentColor = Ink,
        scrimColor = ModalScrim
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "为第 ${slot} 格选择应用",
                    Modifier.weight(1f).semantics { heading() },
                    fontWeight = FontWeight.Bold,
                    fontSize = 21.sp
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
                placeholder = { Text("搜索应用名称或包名") },
                trailingIcon = if (query.isEmpty()) null else {
                    { IconButton(onClick = { query = "" }, modifier = Modifier.semantics {
                        contentDescription = "清除搜索"
                    }) { Glyph(Mark.CLOSE, MutedInk, Modifier.size(20.dp)) } }
                },
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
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
                columns = GridCells.Adaptive(69.dp),
                state = grid,
                modifier = Modifier.fillMaxWidth().height(gridHeight),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (favourites.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { PickerHeading("常用应用") }
                    items(favourites, key = { "fav:" + it.packageName }) { app ->
                        AppCell(app, app.packageName == selected, loadIcon, catalog.revision) { onPick(app.packageName) }
                    }
                }
                if (installed.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        PickerHeading(if (term.isEmpty()) "其他应用" else "搜索结果 · ${installed.size}")
                    }
                }
                items(installed, key = { it.packageName }) { app ->
                    AppCell(app, app.packageName == selected, loadIcon, catalog.revision) { onPick(app.packageName) }
                }
                if (installed.isEmpty() && favourites.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Glyph(Mark.SEARCH, MutedInk, Modifier.size(32.dp))
                            Spacer(Modifier.height(12.dp))
                            Text(
                                when {
                                    !catalog.isFullLoaded -> "正在读取应用…"
                                    term.isEmpty() -> "暂无可启动的应用"
                                    else -> "没有找到匹配的应用"
                                },
                                color = MutedInk
                            )
                            if (term.isNotEmpty()) TextButton(onClick = { query = "" }) { Text("查看全部应用") }
                        }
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
private fun AppCell(
    app: InstalledApp,
    selected: Boolean,
    loadIcon: suspend (InstalledApp) -> Bitmap?,
    revision: Long,
    onClick: () -> Unit
) {
    val icon by produceState<Bitmap?>(null, app, revision) {
        value = loadIcon(app)
    }
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) MintSelection else Color.Transparent)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AppIcon(icon, 43.dp)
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
                Glyph(Mark.CHECK, OnAccent, Modifier.size(15.dp))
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

@Composable
internal fun InstallPermissionDialog(installing: Boolean, onGrant: () -> Unit, onLater: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!installing) onLater() },
        containerColor = Sheet,
        titleContentColor = Ink,
        textContentColor = Ink,
        shape = Corner,
        title = { Text("允许安装更新") },
        text = { Text("请允许「超级轮盘」安装未知来源应用，授权返回后将自动调起安装。") },
        confirmButton = { Button(onClick = onGrant, enabled = !installing) { Text("去授权并安装") } },
        dismissButton = { TextButton(onClick = onLater, enabled = !installing) { Text("稍后") } }
    )
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}
