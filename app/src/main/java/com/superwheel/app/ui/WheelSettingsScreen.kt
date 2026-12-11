package com.superwheel.app.ui

import android.graphics.Bitmap
import android.widget.Toast

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.superwheel.app.BuildConfig
import com.superwheel.app.R
import com.superwheel.app.data.AppCatalog
import com.superwheel.app.data.InstalledApp
import com.superwheel.app.data.WheelConfig
import com.superwheel.app.data.WheelPreferences
import com.superwheel.app.data.WheelStyle
import com.superwheel.app.data.holdDurations
import com.superwheel.app.data.slotCounts
import com.superwheel.app.data.update.UpdateManager
import com.superwheel.app.trigger.AnchorStatus
import com.superwheel.app.wheel.WheelOverlayView
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.math.roundToInt

internal val Corner = RoundedCornerShape(16.dp)

private val lightInk = Color(0xFF112823)
private val lightAccent = Color(0xFF007965)
private val lightMint = Color(0xFFDEF2EC)
private val lightScheme = lightColorScheme(
    primary = lightAccent, onPrimary = Color.White, primaryContainer = lightMint, onPrimaryContainer = lightInk,
    secondary = lightAccent, onSecondary = Color.White, secondaryContainer = lightMint, onSecondaryContainer = lightInk,
    background = Color(0xFFF5F8F6), onBackground = lightInk, surface = Color(0xFFFCFDFB), onSurface = lightInk,
    surfaceVariant = Color(0xFFEBF0ED), onSurfaceVariant = Color(0xFF465B54),
    surfaceContainerHighest = Color(0xFFDCE8E3), outline = Color(0xFF82968E),
    outlineVariant = Color(0xFFD6E1DC), error = Color(0xFFAA3C30)
)
private val darkInk = Color(0xFFE7F2EE)
private val darkAccent = Color(0xFF4DD6B5)
private val darkOnAccent = Color(0xFF062820)
private val darkMint = Color(0xFF193831)
private val darkPaper = Color(0xFF0D1513)
private val darkScheme = darkColorScheme(
    primary = darkAccent, onPrimary = darkOnAccent, primaryContainer = darkMint, onPrimaryContainer = darkInk,
    secondary = darkAccent, onSecondary = darkOnAccent, secondaryContainer = darkMint, onSecondaryContainer = darkInk,
    background = darkPaper, onBackground = darkInk, surface = Color(0xFF15211E), onSurface = darkInk,
    surfaceVariant = Color(0xFF192823), onSurfaceVariant = Color(0xFF9EB5AD),
    surfaceContainerLowest = darkPaper, surfaceContainerLow = Color(0xFF131E1B),
    surfaceContainer = Color(0xFF182622), surfaceContainerHigh = Color(0xFF1D2E29),
    surfaceContainerHighest = Color(0xFF273C35), outline = Color(0xFF6E8C81),
    outlineVariant = Color(0xFF243631), error = Color(0xFFF28B82), onError = Color(0xFF4E1511)
)

private data class WheelThemeExtras(val selection: Color, val slotDivider: Color, val inactiveTrack: Color, val scrim: Color)

private val lightExtras = WheelThemeExtras(Color(0xFFC6EEDD), Color(0xFF99B9AD), Color(0xFFD6E7E1), Color(0x610B1915))
private val darkExtras = WheelThemeExtras(Color(0xFF203E35), Color(0xFF3D6256), Color(0xFF314B42), Color(0xA6000B08))
private val LocalWheelExtras = staticCompositionLocalOf { lightExtras }

private val Paper: Color @Composable get() = MaterialTheme.colorScheme.background
internal val Sheet: Color @Composable get() = MaterialTheme.colorScheme.surface
internal val Ink: Color @Composable get() = MaterialTheme.colorScheme.onSurface
internal val MutedInk: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
internal val Mint: Color @Composable get() = MaterialTheme.colorScheme.primaryContainer
internal val Accent: Color @Composable get() = MaterialTheme.colorScheme.primary
internal val OnAccent: Color @Composable get() = MaterialTheme.colorScheme.onPrimary
internal val Divider: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant
internal val Well: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant
internal val ErrorInk: Color @Composable get() = MaterialTheme.colorScheme.error
internal val MintSelection: Color @Composable get() = LocalWheelExtras.current.selection
internal val ModalScrim: Color @Composable get() = LocalWheelExtras.current.scrim

@Composable
internal fun SuperWheelTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalWheelExtras provides if (dark) darkExtras else lightExtras) {
        MaterialTheme(colorScheme = if (dark) darkScheme else lightScheme, content = content)
    }
}

@Composable
internal fun WheelSettingsScreen(
    config: WheelConfig,
    apps: AppCatalog,
    pickerCatalog: AppCatalog,
    pickerVisible: Boolean,
    preferences: WheelPreferences,
    anchorStatus: AnchorStatus,
    updateState: UpdateUiState,
    onOpenAccessibility: () -> Unit,
    onTry: () -> Unit,
    onOpenPicker: () -> Unit,
    onClosePicker: () -> Unit,
    loadPickerIcon: suspend (InstalledApp) -> Bitmap?,
    onCheckUpdate: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onDismissUpdateDialog: () -> Unit,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    fun save(change: suspend () -> Unit) {
        scope.launch {
            try {
                change()
            } catch (_: IOException) {
                Toast.makeText(context, R.string.wheel_settings_save_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
    var chosen by rememberSaveable { mutableIntStateOf(1) }
    var localOpacity by remember(config.opacity) { mutableFloatStateOf(config.opacity.toFloat()) }
    var localSize by remember(config.size) { mutableFloatStateOf(config.size.toFloat()) }
    val active = chosen.coerceIn(0, config.count - 1)
    val currentApp = config.packages.getOrNull(active)?.let(apps.byPackage::get)
    LaunchedEffect(config.count) { chosen = active }

    Surface(modifier = Modifier.fillMaxSize(), color = Paper) {
        Box(contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 580.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 14.dp, bottom = 28.dp)
            ) {
                TopHeader(
                    hasUpdate = updateState.availableRelease != null,
                    onTry = onTry,
                    onVersionClick = onOpenUpdateDialog
                )

                Spacer(Modifier.height(12.dp))
                DesktopStatusCard(
                    config = config,
                    status = anchorStatus,
                    onOpenAccessibility = onOpenAccessibility,
                    onEnable = { save { preferences.setEnabled(it) } },
                    onUnlock = { save { preferences.setWheelLocked(false) } }
                )

                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        "轮盘预览",
                        Modifier.semantics { heading() },
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    )
                    Text(
                        "${config.count} 格 · ${config.style.title}",
                        color = MutedInk,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                BoxWithConstraints(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val available = maxWidth.coerceAtMost(350.dp)
                    val targetDiameter = available * (.79f + (localSize - 60f) * .00525f)
                    val animatedDiameter by animateDpAsState(
                        targetValue = targetDiameter,
                        animationSpec = tween(durationMillis = 160),
                        label = "wheelPreviewDiameter"
                    )
                    AndroidView(
                        factory = { WheelOverlayView(it, preview = true) },
                        modifier = Modifier.width(animatedDiameter).aspectRatio(1f),
                        update = { wheel ->
                            wheel.bind(
                                config.copy(
                                    opacity = localOpacity.roundToInt(),
                                    size = localSize.roundToInt()
                                ),
                                apps
                            )
                            wheel.aim(active)
                            wheel.onSector = {
                                if (it == active) {
                                    onOpenPicker()
                                } else {
                                    chosen = it
                                }
                            }
                        }
                    )
                }

                SlotAction(currentApp, onOpenPicker)

                Spacer(Modifier.height(18.dp))
                SectionHeader("外观与布局")
                SettingsCard {
                    CountRow(config.count) { save { preferences.setCount(it) } }
                    Rule()
                    StyleRow(config.style) { save { preferences.setStyle(it) } }
                    Rule()
                    SliderRow("轮盘透明度", localOpacity, 30f..95f, { localOpacity = it }) {
                        save { preferences.setOpacity(localOpacity.roundToInt()) }
                    }
                    Rule()
                    SliderRow("轮盘尺寸", localSize, 60f..100f, { localSize = it }) {
                        save { preferences.setSize(localSize.roundToInt()) }
                    }
                    Rule()
                    SettingSwitch("显示应用名称", null, config.labels) {
                        save { preferences.setLabels(it) }
                    }
                }

                Spacer(Modifier.height(16.dp))
                SectionHeader("交互设置")
                SettingsCard {
                    HoldDurationRow(config.holdMs) { duration ->
                        save { preferences.setHoldMs(duration) }
                    }
                    Rule()
                    SettingSwitch("触觉反馈", "展开、滑选及确认时振动", config.haptics) {
                        save { preferences.setHaptics(it) }
                    }
                    Rule()
                    SettingSwitch("锁定轮盘", "开启后可在桌面原生拖动图标", config.wheelLocked) {
                        save { preferences.setWheelLocked(it) }
                    }
                    Rule()
                    Column(Modifier.padding(vertical = 10.dp)) {
                        Label("免权限原生快捷入口")
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "可以添加 1×1 桌面微件或控制中心磁贴。锁定轮盘或关闭桌面手势后，也可从图标的系统长按菜单选择「启动轮盘」或「轮盘设置」。",
                            color = MutedInk,
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 18.sp
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                SectionHeader("关于与在线更新")
                SettingsCard {
                    InfoRow("当前版本", "v${BuildConfig.VERSION_NAME}")
                    Rule()
                    LinkRow(
                        title = "GitHub 开源仓库",
                        detail = "${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}",
                        onClick = { onOpenUrl(UpdateManager.REPOSITORY_URL) }
                    )
                    Rule()
                    UpdateCheckRow(
                        updateState = updateState,
                        onClick = {
                            if (updateState.availableRelease != null) onOpenUpdateDialog() else onCheckUpdate()
                        }
                    )
                }
            }
        }
    }

    if (pickerVisible) {
        AppPickerSheet(
            catalog = pickerCatalog,
            selected = config.packages.getOrNull(active),
            loadIcon = loadPickerIcon,
            onDismiss = onClosePicker,
            onPick = { pkg ->
                save { preferences.setSlot(active, pkg) }
                onClosePicker()
            }
        )
    }

    val release = updateState.availableRelease
    if (updateState.showDialog && release != null) {
        UpdateDialog(
            release = release,
            updateState = updateState,
            onDismiss = onDismissUpdateDialog,
            onUpdateNow = onStartDownload,
            onCancelDownload = onCancelDownload,
            onOpenGithub = { onOpenUrl(release.htmlUrl.ifBlank { UpdateManager.REPOSITORY_URL }) }
        )
    }
}

@Composable
private fun TopHeader(
    hasUpdate: Boolean,
    onTry: () -> Unit,
    onVersionClick: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_brand), null, Modifier.size(44.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "超级轮盘",
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = if (hasUpdate) MintSelection else Well,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, if (hasUpdate) Accent else Divider),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onVersionClick)
                ) {
                    Row(
                        Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasUpdate) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Accent)
                            )
                            Spacer(Modifier.width(5.dp))
                        }
                        Text(
                            if (hasUpdate) "v${BuildConfig.VERSION_NAME} · 有新版" else "v${BuildConfig.VERSION_NAME}",
                            color = if (hasUpdate) Accent else MutedInk,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        TextButton(onClick = onTry, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("体验轮盘", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        Modifier
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .semantics { heading() },
        color = MutedInk,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(color = Sheet, shape = Corner, border = BorderStroke(1.dp, Divider)) {
        Column(Modifier.padding(horizontal = 14.dp)) {
            content()
        }
    }
}

@Composable
private fun DesktopStatusCard(
    config: WheelConfig,
    status: AnchorStatus,
    onOpenAccessibility: () -> Unit,
    onEnable: (Boolean) -> Unit,
    onUnlock: () -> Unit
) {
    val locked = config.wheelLocked || status.locked
    val connected = status.serviceConnected
    val title = when {
        locked -> "轮盘已锁定（原生移动模式）"
        !connected -> "开启桌面按住展开轮盘"
        !config.enabled -> "桌面按住轮盘已停用"
        status.onHome && !status.iconFound -> "当前桌面页未识别到图标"
        else -> "桌面按住轮盘已就绪"
    }
    val detail = when {
        locked -> "长按桌面图标即可由系统拖动，移动完成后点下方按钮解锁。"
        !connected -> "只需开启一次无障碍服务，即可按住桌面图标滑出轮盘。无需悬浮窗权限或常驻通知。"
        !config.enabled -> "打开开关即可恢复桌面手势。"
        status.onHome && !status.iconFound -> "请把「超级轮盘」图标从应用抽屉拖到桌面。"
        else -> "按住桌面「超级轮盘」图标后滑向应用。保持按住，用另一根手指点「锁定」可移动图标。"
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (connected || locked) Mint else Sheet,
        shape = Corner,
        border = BorderStroke(1.dp, Divider)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (locked) {
                    Image(painterResource(R.drawable.ic_lock), null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    title,
                    Modifier.weight(1f).semantics { heading(); liveRegion = LiveRegionMode.Polite },
                    color = Ink,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
                if (connected && !locked) {
                    Spacer(Modifier.width(8.dp))
                    Switch(config.enabled, onEnable, Modifier.semantics { contentDescription = "开启桌面按住轮盘" })
                }
            }
            Text(detail, color = MutedInk, style = MaterialTheme.typography.bodyMedium)
            if (locked || !connected) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = if (locked) onUnlock else onOpenAccessibility,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (locked) "取消锁定" else "前往开启")
                }
            }
        }
    }
}

@Composable
private fun HoldDurationRow(holdMs: Int, onChange: (Int) -> Unit) {
    Column(Modifier.padding(top = 10.dp, bottom = 10.dp)) {
        Label("长按触发时间")
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .background(Well)
                .border(1.dp, Divider, CircleShape)
                .selectableGroup()
        ) {
            holdDurations.forEach { value ->
                val selected = holdMs == value
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .background(if (selected) Accent else Color.Transparent)
                        .selectable(selected, role = Role.RadioButton) { onChange(value) }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${value}ms",
                        color = if (selected) OnAccent else Ink,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateCheckRow(updateState: UpdateUiState, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = !updateState.checking, role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Label("检查更新")
            val subtitle = when {
                updateState.checking -> "正在连接 GitHub Releases…"
                updateState.availableRelease != null -> "发现新版本 ${updateState.availableRelease.tagName}，点击查看详情"
                updateState.statusNotice != null -> updateState.statusNotice
                else -> "从 GitHub Releases 检查最新版本"
            }
            Text(
                subtitle,
                color = if (updateState.availableRelease != null) Accent else MutedInk,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        when {
            updateState.checking -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.2.dp,
                    color = Accent
                )
            }
            updateState.availableRelease != null -> {
                Surface(color = MintSelection, shape = CircleShape, border = BorderStroke(1.dp, Accent)) {
                    Text(
                        "去更新",
                        Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        color = Accent,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            else -> {
                Glyph(Mark.CHEVRON, Ink, Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Label(title, Modifier.weight(1f))
        Text(value, color = MutedInk, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SlotAction(app: InstalledApp?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(Corner)
            .background(Mint)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (app == null) Glyph(Mark.PLUS, Accent, Modifier.size(25.dp)) else AppIcon(app, 28.dp)
        Spacer(Modifier.width(9.dp))
        Text(
            app?.label ?: "空槽位",
            Modifier.weight(1f, fill = false),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(10.dp))
        Spacer(Modifier.height(16.dp).width(1.dp).background(LocalWheelExtras.current.slotDivider))
        Spacer(Modifier.width(10.dp))
        Text(
            if (app == null) "点击绑定应用" else "点击更换应用",
            Modifier.weight(1.55f),
            color = MutedInk,
            style = MaterialTheme.typography.bodySmall
        )
        Glyph(Mark.PENCIL, Accent, Modifier.size(20.dp))
    }
}

@Composable
private fun CountRow(count: Int, change: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        if (maxWidth < 312.dp) {
            Column {
                Label("轮盘格数")
                CountSegments(count, change, Modifier.fillMaxWidth())
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("轮盘格数", Modifier.width(88.dp))
                CountSegments(count, change, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CountSegments(count: Int, change: (Int) -> Unit, modifier: Modifier) {
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(Well)
            .border(1.dp, Divider, CircleShape)
            .selectableGroup()
    ) {
        slotCounts.forEach { value ->
            val selected = count == value
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .background(if (selected) Accent else Color.Transparent)
                    .selectable(selected, role = Role.RadioButton) { change(value) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    value.toString(),
                    color = if (selected) OnAccent else Ink,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

private val styleChoices = listOf(
    WheelStyle.AUTO to WheelStyle.AUTO.title,
    WheelStyle.LIGHT to "浅色玻璃",
    WheelStyle.DARK to "深色磨砂",
    WheelStyle.NEON to "霓虹微光"
)

@Composable
private fun StyleRow(current: WheelStyle, change: (WheelStyle) -> Unit) {
    Column(Modifier.padding(top = 8.dp, bottom = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("轮盘风格", Modifier.weight(1f))
            Text(current.title, color = Accent, style = MaterialTheme.typography.labelLarge)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
            val columns = if (maxWidth < 316.dp || LocalDensity.current.fontScale > 1.2f) 2 else 4
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                styleChoices.chunked(columns).forEach { choices ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        choices.forEach { (style, name) ->
                            val selected = current == style
                            Box(
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) Mint else Color.Transparent)
                                    .selectable(selected, role = Role.RadioButton) { change(style) }
                                    .padding(horizontal = 3.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    name,
                                    color = if (selected) Accent else MutedInk,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    change: (Float) -> Unit,
    done: () -> Unit
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.width(88.dp))
        Slider(
            value = value,
            onValueChange = change,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
                .semantics { contentDescription = label },
            onValueChangeFinished = done,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Accent,
                activeTrackColor = Accent,
                inactiveTrackColor = LocalWheelExtras.current.inactiveTrack
            )
        )
        Text(
            value.roundToInt().toString() + "%",
            Modifier.padding(start = 5.dp),
            color = Ink,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1
        )
    }
}

@Composable
internal fun SettingSwitch(title: String, detail: String?, enabled: Boolean, toggle: (Boolean) -> Unit) {
    val label = Modifier.semantics { contentDescription = title }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Label(title)
            if (detail != null) Text(detail, color = MutedInk, style = MaterialTheme.typography.bodySmall)
        }
        Switch(enabled, toggle, modifier = label)
    }
}

@Composable
internal fun LinkRow(title: String, detail: String?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Label(title, Modifier.weight(1f))
        if (detail != null) {
            Text(
                detail,
                color = MutedInk,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Glyph(Mark.CHEVRON, Ink, Modifier.size(18.dp))
    }
}

@Composable
internal fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Ink, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun Rule() = HorizontalDivider(color = Divider)

@Composable
internal fun AppIcon(app: InstalledApp, size: Dp) {
    AppIcon(app.icon, size)
}

@Composable
internal fun AppIcon(bitmap: Bitmap?, size: Dp) {
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    if (image != null) Image(image, null, Modifier.size(size))
    else Image(painterResource(R.drawable.ic_brand), null, Modifier.size(size))
}

internal enum class Mark { SEARCH, PLUS, PENCIL, CHEVRON, CHECK }

@Composable
internal fun Glyph(mark: Mark, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = size.minDimension
        fun p(x: Float, y: Float) = Offset(x * s, y * s)
        fun line(x: Float, y: Float, toX: Float, toY: Float) =
            drawLine(color, p(x, y), p(toX, toY), s * .085f, StrokeCap.Round)
        when (mark) {
            Mark.SEARCH -> {
                drawCircle(color, s * .24f, p(.42f, .42f), style = androidx.compose.ui.graphics.drawscope.Stroke(s * .08f))
                line(.61f, .61f, .87f, .87f)
            }
            Mark.PLUS -> {
                line(.5f, .23f, .5f, .77f)
                line(.23f, .5f, .77f, .5f)
            }
            Mark.PENCIL -> {
                drawPath(Path().apply {
                    moveTo(s * .15f, s * .70f)
                    lineTo(s * .70f, s * .15f)
                    lineTo(s * .86f, s * .31f)
                    lineTo(s * .31f, s * .86f)
                    lineTo(s * .12f, s * .89f)
                    close()
                }, color)
            }
            Mark.CHEVRON -> {
                line(.39f, .25f, .65f, .5f)
                line(.65f, .5f, .39f, .75f)
            }
            Mark.CHECK -> {
                line(.22f, .51f, .43f, .70f)
                line(.43f, .70f, .79f, .32f)
            }
        }
    }
}
