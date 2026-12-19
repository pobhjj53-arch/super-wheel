package com.superwheel.app.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnPreDraw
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
import com.superwheel.app.wheel.launchSlot
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal val Corner = RoundedCornerShape(26.dp)

private val lightInk = Color(0xFF172542)
private val lightAccent = Color(0xFF2455B1)
private val lightMint = Color(0xFFE6EEFF)
private val lightScheme = lightColorScheme(
    primary = lightAccent, onPrimary = Color.White, primaryContainer = lightMint, onPrimaryContainer = lightInk,
    secondary = lightAccent, onSecondary = Color.White, secondaryContainer = lightMint, onSecondaryContainer = lightInk,
    background = Color(0xFFF1F6F5), onBackground = lightInk, surface = Color(0xFFFFFFFF), onSurface = lightInk,
    surfaceVariant = Color(0x19547C8A), onSurfaceVariant = Color(0xFF394C66),
    surfaceContainerHighest = Color(0xFFDCE8E3), outline = Color(0xFF82968E),
    outlineVariant = Color(0x22527585), error = Color(0xFFAA3C30)
)
private val darkInk = Color(0xFFE7F2EE)
private val darkAccent = Color(0xFF9DC7FF)
private val darkOnAccent = Color(0xFF062820)
private val darkMint = Color(0xFF193831)
private val darkPaper = Color(0xFF0C1717)
private val darkScheme = darkColorScheme(
    primary = darkAccent, onPrimary = darkOnAccent, primaryContainer = darkMint, onPrimaryContainer = darkInk,
    secondary = darkAccent, onSecondary = darkOnAccent, secondaryContainer = darkMint, onSecondaryContainer = darkInk,
    background = darkPaper, onBackground = darkInk, surface = Color(0xFF162524), onSurface = darkInk,
    surfaceVariant = Color(0xFF203330), onSurfaceVariant = Color(0xFF9EB5AD),
    surfaceContainerLowest = darkPaper, surfaceContainerLow = Color(0xFF131E1B),
    surfaceContainer = Color(0xFF182622), surfaceContainerHigh = Color(0xFF1D2E29),
    surfaceContainerHighest = Color(0xFF273C35), outline = Color(0xFF6E8C81),
    outlineVariant = Color(0xFF293D3B), error = Color(0xFFF28B82), onError = Color(0xFF4E1511)
)

private data class WheelThemeExtras(val selection: Color, val inactiveTrack: Color, val scrim: Color)

private val lightExtras = WheelThemeExtras(Color(0xFFC8F1E6), Color(0xFFD6E7E1), Color(0x610B1915))
private val darkExtras = WheelThemeExtras(Color(0xFF203E35), Color(0xFF314B42), Color(0xA6000B08))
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
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
internal fun WheelSettingsScreen(
    config: WheelConfig,
    apps: AppCatalog,
    pickerCatalog: AppCatalog,
    pickerVisible: Boolean,
    preferences: WheelPreferences,
    anchorStatus: AnchorStatus,
    updateState: UpdateUiState,
    onOpenAccessibility: () -> Unit,
    tryingWheel: Boolean,
    onTry: () -> Unit,
    onEndTry: () -> Unit,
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
    val localOpacity = remember(config.opacity) { mutableIntStateOf(config.opacity) }
    val localSize = remember(config.size) { mutableIntStateOf(config.size) }
    val active = chosen.coerceIn(0, config.count - 1)
    val currentApp = config.packages.getOrNull(active)?.let(apps.byPackage::get)
    LaunchedEffect(config.count) { chosen = active }

    var panel by rememberSaveable { mutableIntStateOf(0) }
    val locked = config.wheelLocked || anchorStatus.locked
    var confirmLock by rememberSaveable { mutableStateOf(false) }
    val connected = anchorStatus.serviceConnected
    val unlock = { save { preferences.unlockDesktopWheel() } }
    val actionLabel = when {
        locked -> "解锁"
        !connected -> "去授权"
        !config.enabled -> "开启"
        else -> "锁定"
    }
    if (confirmLock && !locked) {
        AlertDialog(
            onDismissRequest = { confirmLock = false },
            title = { Text("锁定轮盘？") },
            text = { Text("锁定后，长按桌面图标会移动图标。点首页右下角的「解锁」可恢复轮盘。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLock = false
                    save { preferences.setWheelLocked(true) }
                }) { Text("锁定轮盘") }
            },
            dismissButton = { TextButton(onClick = { confirmLock = false }) { Text("取消") } }
        )
    }
    Surface(modifier = Modifier.fillMaxSize(), color = Paper) {
        FlowBackground()
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            val viewport = maxHeight
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth()
                    .then(if (tryingWheel) Modifier.clearAndSetSemantics {}.graphicsLayer { alpha = 0f } else Modifier)
                    .verticalScroll(rememberScrollState()).heightIn(min = viewport)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    GlassButton(Mark.TUNE, "设置与更新", { panel = 4 })
                    Text("超级轮盘", fontWeight = FontWeight.Bold, fontSize = 21.sp,
                        modifier = Modifier.semantics { heading() })
                    GlassButton(Mark.EXPAND, "全屏体验", onTry)
                }
                WheelPreview(config, apps, active, localSize, localOpacity, onTry) {
                    if (it == active) onOpenPicker() else chosen = it
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    SlotAction(active, currentApp, onOpenPicker)
                    Spacer(Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).glassPanel().padding(horizontal = 6.dp, vertical = 4.dp)) {
                            listOf("布局" to Mark.GRID, "外观" to Mark.STYLE, "手势" to Mark.TOUCH)
                                .forEachIndexed { index, (label, mark) ->
                                    Column(Modifier.weight(1f).heightIn(min = 56.dp).clip(CircleShape)
                                        .clickable(role = Role.Button) { panel = index + 1 },
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center) {
                                        Glyph(mark, Ink, Modifier.size(22.dp))
                                        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(
                            Modifier.width(76.dp).heightIn(min = 64.dp).clip(RoundedCornerShape(26.dp))
                                .background(if (locked) Color(0xFFFFE8AF) else Sheet)
                                .border(1.dp, Color.White.copy(alpha = .65f), RoundedCornerShape(26.dp))
                                .clickable(role = Role.Button) {
                                    when {
                                        locked -> unlock()
                                        !connected -> onOpenAccessibility()
                                        !config.enabled -> save { preferences.setEnabled(true) }
                                        else -> confirmLock = true
                                    }
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            val color = if (locked) Color(0xFF603900) else Accent
                            Glyph(if (locked) Mark.UNLOCK else Mark.LOCK, color, Modifier.size(22.dp))
                            Text(actionLabel, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = color)
                        }
                    }
                    val hint = when {
                        locked -> "轮盘已锁定 · 解锁后可长按展开"
                        !connected -> "请开启超级轮盘无障碍服务"
                        !config.enabled -> "桌面手势已关闭 · 点右侧开启"
                        updateState.availableRelease != null -> "发现新版本 · 点此查看"
                        else -> "长按桌面图标展开 · 滑向应用后松手"
                    }
                    val updateLink = !locked && connected && config.enabled && updateState.availableRelease != null
                    Text(hint, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            .then(if (updateLink) Modifier.clickable(role = Role.Button, onClick = onOpenUpdateDialog) else Modifier)
                            .padding(horizontal = 8.dp, vertical = 14.dp))
                }
            }
            if (tryingWheel) WheelDemo(config, apps, onEndTry)
        }
    }
    if (panel != 0) {
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { panel = 0 }, containerColor = Paper, contentColor = Ink,
            sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, bottom = 24.dp)) {
                if (panel == 1) {
                    SectionHeader("轮盘布局", Mark.GRID)
                    SettingsCard {
                        CountRow(config.count) { save { preferences.setCount(it) } }
                        Rule()
                        SliderRow("轮盘尺寸", localSize, 60f..100f) { save { preferences.setSize(it) } }
                        Rule()
                        SettingSwitch("显示应用名称", null, config.labels) { save { preferences.setLabels(it) } }
                    }
                }
                if (panel == 2) {
                    SectionHeader("轮盘外观", Mark.STYLE)
                    SettingsCard {
                        StyleRow(config.style) { save { preferences.setStyle(it) } }
                        Rule()
                        SliderRow("轮盘透明度", localOpacity, 30f..95f) { save { preferences.setOpacity(it) } }
                    }
                }
                if (panel == 3 || panel == 4) {
                    DesktopStatusCard(
                        config = config,
                        status = anchorStatus,
                        onOpenAccessibility = onOpenAccessibility,
                        onEnable = { save { preferences.setEnabled(it) } },
                        onUnlock = unlock
                    )
                }
                if (panel == 3) {
                    SectionHeader("交互设置", Mark.TOUCH)
                    SettingsCard {
                        HoldDurationRow(config.holdMs) { duration ->
                            save { preferences.setHoldMs(duration) }
                        }
                        Rule()
                        SettingSwitch("触觉反馈", "展开、滑选及确认时振动", config.haptics) {
                            save { preferences.setHaptics(it) }
                        }
                        Rule()
                        Column(Modifier.padding(vertical = 10.dp)) {
                            Label("其他启动方式")
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "添加桌面微件或快捷设置磁贴，无需开启无障碍服务。锁定轮盘或关闭手势后，长按桌面图标也能打开快捷菜单。",
                                color = MutedInk,
                                style = MaterialTheme.typography.bodySmall,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
                if (panel == 4) {
                    SectionHeader("关于与在线更新", Mark.INFO)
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
    }

    if (pickerVisible) {
        AppPickerSheet(
            catalog = pickerCatalog,
            slot = active + 1,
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
private fun WheelPreview(
    config: WheelConfig,
    apps: AppCatalog,
    active: Int,
    size: MutableIntState,
    opacity: MutableIntState,
    onTry: () -> Unit,
    select: (Int) -> Unit
) {
    // Scale the preview and its touch coordinates without moving the controls below it.
    Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { WheelOverlayView(it, preview = true) },
            modifier = Modifier.fillMaxSize()
                .graphicsLayer {
                    val zoom = 1.025f + (size.intValue - 60) * .0028f
                    scaleX = zoom
                    scaleY = zoom
                },
            update = { wheel ->
                val value = opacity.intValue
                wheel.bind(if (value == config.opacity) config else config.copy(opacity = value), apps)
                wheel.aim(active)
                wheel.onSector = select
            }
        )
        Column(Modifier.fillMaxWidth(.28f).aspectRatio(1f).clip(CircleShape)
            .clickable(role = Role.Button, onClick = onTry),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            val ink = if (config.style.resolve(isSystemInDarkTheme()) == WheelStyle.LIGHT) lightInk else darkInk
            Glyph(Mark.PLAY, ink, Modifier.size(20.dp))
            Text("体验轮盘", color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun WheelDemo(config: WheelConfig, apps: AppCatalog, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val wheel = remember(context) {
        WheelOverlayView(context).apply {
            drawScrim = false
            touchEnabled = false
            doOnPreDraw { playEnterAnimation() }
        }
    }
    BackHandler { wheel.dismissAnimated() }
    val dark = isSystemInDarkTheme()
    val paper = Paper
    AndroidView(
        factory = { wheel },
        modifier = Modifier.fillMaxSize().drawWithCache {
            val glow = Brush.radialGradient(
                colors = if (dark) listOf(Color(0xFF2E625B), Color(0xFF183432), paper)
                else listOf(Color(0xFF8DCAC3), Color(0xFFBDE3DC), paper),
                radius = size.height * .50f
            )
            onDrawBehind { drawRect(glow) }
        }.semantics { paneTitle = "体验轮盘" },
        update = {
            it.bind(config, apps)
            it.onDismiss = onDismiss
            it.onTopAction = { it.dismissAnimated() }
            it.onSector = { index ->
                it.launchSlot(index)
                onDismiss()
            }
        }
    )
}

@Composable
private fun GlassButton(mark: Mark, label: String, action: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).background(Sheet.copy(alpha = .52f))
        .border(1.dp, Color.White.copy(alpha = .72f), CircleShape)
        .clickable(role = Role.Button, onClick = action).semantics { contentDescription = label },
        contentAlignment = Alignment.Center) {
        Glyph(mark, Ink, Modifier.size(22.dp))
    }
}

@Composable
private fun FlowBackground() {
    val dark = isSystemInDarkTheme()
    Box(Modifier.fillMaxSize().drawWithCache {
        val w = size.width
        val h = size.height
        val sky = Brush.linearGradient(if (dark) listOf(Color(0xff14213c), Color(0xff593950), Color(0xff13284c))
            else listOf(Color(0xff92a6d4), Color(0xffffdfd5), Color(0xffb3d1ff)),
            Offset(0f, 0f), Offset(.4f*w, .72f*h))
        val sun = Brush.radialGradient(listOf(if (dark) Color(0x555397db) else Color(0xffffefbf), Color.Transparent),
            Offset(.98f*w, .29f*h), w*.78f)
        val wave = Path().apply {
            moveTo(0f, .67f*h)
            cubicTo(.44f*w, .49f*h, .81f*w, .54f*h, w, .37f*h)
            lineTo(w,h); lineTo(0f,h); close()
        }
        val ocean = Brush.linearGradient(listOf(Color(0xffdefaff), Color(0xff89c1fc), Color(0xff3266c0)),
            Offset(.62f*w,.42f*h), Offset(w,.78f*h))
        val crest = Brush.radialGradient(
            .42f to Color(0xff15397b), .79f to Color(0xff578ad8), .96f to Color(0xff94caff),
            .995f to Color(0xffdcfaff), 1f to Color.Transparent,
            center = Offset(-.59f*w, 1.16f*h), radius = kotlin.math.hypot(w*.59f,h*.84f)
        )
        val shade = Brush.verticalGradient(listOf(Color.Transparent,
            if (dark) Color(0xc4081329) else Color(0x88315aa7)), .50f*h, h)
        onDrawBehind {
            drawRect(sky); drawRect(sun); drawPath(wave, ocean); drawRect(crest)
            if (dark) drawRect(Color(0x65061835))
            drawRect(shade)
        }
    })
}

@Composable
private fun SectionHeader(title: String, mark: Mark) {
    Row(
        Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Glyph(mark, Accent, Modifier.size(19.dp))
        Spacer(Modifier.width(7.dp))
        Text(
            title, Modifier.semantics { heading() },
            color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun Modifier.glassPanel(): Modifier {
    val dark = isSystemInDarkTheme()
    val shade = if (dark) Color(0xFF02131E) else Color(0xFF47869B)
    val edge = if (dark) Color(0x60C5F6FF) else Color.White
    val base = if (dark) Color(0xFF172A34) else Color.White
    return shadow(9.dp, Corner, ambientColor = shade, spotColor = shade.copy(alpha = .55f))
        .clip(Corner)
        .background(Brush.linearGradient(listOf(
            base.copy(alpha = .83f), base.copy(alpha = if (dark) .70f else .48f), base.copy(alpha = .72f)
        )))
        .border(1.dp, Brush.linearGradient(listOf(edge, edge.copy(alpha = .12f), edge)), Corner)
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().glassPanel()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { content() }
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
    val missing = status.onHome && !status.iconFound
    val title = when {
        locked -> "轮盘已锁定"
        !connected -> "开启桌面手势"
        !config.enabled -> "桌面手势已关闭"
        missing -> "未找到桌面图标"
        else -> "桌面手势已开启"
    }
    val detail = when {
        locked -> "长按可移动图标，解锁后恢复手势"
        !connected -> "启用无障碍服务后，按住桌面图标即可展开"
        !config.enabled -> "打开开关即可恢复长按手势"
        missing -> "请将「超级轮盘」图标拖到桌面"
        else -> "按住桌面图标，滑向应用后松手"
    }
    val control = if (connected && !locked) {
        Modifier.toggleable(config.enabled, role = Role.Switch, onValueChange = onEnable)
    } else Modifier.clickable(role = Role.Button, onClick = if (locked) onUnlock else onOpenAccessibility)
    Row(
        Modifier.fillMaxWidth().glassPanel().then(control)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val ready = connected && config.enabled && !locked && !missing
                Box(Modifier.size(8.dp).background(if (ready) Accent else MutedInk, CircleShape))
                Spacer(Modifier.width(7.dp))
                Text(
                    title, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(detail, color = MutedInk, fontSize = 12.sp, lineHeight = 18.sp)
        }
        if (connected && !locked) Switch(config.enabled, onCheckedChange = null)
        else {
            Text(if (locked) "解锁" else "去开启", color = Accent, fontWeight = FontWeight.SemiBold)
            Glyph(Mark.CHEVRON, Accent, Modifier.size(18.dp))
        }
    }
}

@Composable
private fun HoldDurationRow(holdMs: Int, onChange: (Int) -> Unit) {
    Column(Modifier.padding(top = 12.dp, bottom = 8.dp)) {
        Label("长按触发时间")
        Spacer(Modifier.height(8.dp))
        Segments(holdDurations, holdMs, " ms", onChange)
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
            updateState.checking -> Text("检查中", color = Accent, style = MaterialTheme.typography.labelMedium)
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
private fun SlotAction(index: Int, app: InstalledApp?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().glassPanel()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (app == null) {
            Box(Modifier.size(38.dp).background(Mint, CircleShape), contentAlignment = Alignment.Center) {
                Glyph(Mark.PLUS, Accent, Modifier.size(22.dp))
            }
        } else AppIcon(app, 38.dp)
        Spacer(Modifier.width(12.dp))
        AnimatedContent(
            targetState = index to app?.label,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            transitionSpec = {
                (fadeIn(tween(120, delayMillis = 35)) + slideInVertically(tween(160)) { it / 5 })
                    .togetherWith(fadeOut(tween(65)))
            },
            label = "slotLabel"
        ) { (slot, label) ->
            Column {
                Text("第 ${slot + 1} 格", color = MutedInk, style = MaterialTheme.typography.bodySmall)
                Text(
                    label ?: "未绑定应用", fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier.background(Mint, CircleShape).border(1.dp, Sheet, CircleShape).padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Glyph(if (app == null) Mark.PLUS else Mark.PENCIL, Accent, Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (app == null) "绑定应用" else "更换应用", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Accent)
        }
    }
}

@Composable
private fun CountRow(count: Int, change: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        if (maxWidth < 324.dp || LocalDensity.current.fontScale > 1.05f) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label("轮盘格数")
                Segments(slotCounts, count, "", change)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("轮盘格数", Modifier.width(82.dp))
                Segments(slotCounts, count, "", change)
            }
        }
    }
}

@Composable
private fun Segments(values: List<Int>, current: Int, suffix: String, change: (Int) -> Unit) {
    val thumb = Sheet
    val position by animateFloatAsState(
        values.indexOf(current).toFloat(), tween(190), label = "segment"
    )
    val shape = CircleShape
    Row(
        Modifier.fillMaxWidth().selectableGroup().clip(shape).background(Well)
            .drawBehind {
                val cell = size.width / values.size
                val inset = 4.dp.toPx()
                val x = if (layoutDirection == LayoutDirection.Rtl)
                    values.lastIndex - position else position
                drawRoundRect(
                    thumb, Offset(cell * x + inset, inset),
                    Size(cell - 2 * inset, size.height - 2 * inset), CornerRadius(size.height / 2)
                )
            }
    ) {
        values.forEach { value ->
            val selected = current == value
            val ink by animateColorAsState(if (selected) Accent else MutedInk, tween(150), label = "segmentText")
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(selected, role = Role.RadioButton) { if (!selected) change(value) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "$value$suffix", color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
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
    Column(Modifier.padding(top = 10.dp, bottom = 12.dp)) {
        Label("轮盘风格")
        Spacer(Modifier.height(6.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
            val columns = if (maxWidth < 290.dp || LocalDensity.current.fontScale > 1.23f) 2 else 4
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                styleChoices.chunked(columns).forEach { choices ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        choices.forEach { (style, name) ->
                            val selected = current == style
                            val shape = RoundedCornerShape(18.dp)
                            val surface by animateColorAsState(if (selected) Mint else Well, tween(160), label = "style")
                            Column(
                                Modifier.weight(1f).clip(shape).background(surface)
                                    .then(if (selected) Modifier.border(1.dp, Accent, shape) else Modifier)
                                    .selectable(selected, role = Role.RadioButton) { if (!selected) change(style) }
                                    .padding(vertical = 9.dp, horizontal = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                StyleSample(style)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    name, color = if (selected) Accent else Ink, fontSize = 12.sp,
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
private fun StyleSample(style: WheelStyle) {
    val brush = remember(style) {
        val colors = when (style) {
            WheelStyle.LIGHT -> listOf(Color.White, Color(0xFF8ED1C7))
            WheelStyle.DARK -> listOf(Color(0xFF607C80), Color(0xFF12212B))
            WheelStyle.NEON -> listOf(Color(0xFF0B2436), Color(0xFF0D4147))
            WheelStyle.AUTO -> listOf(Color.White, Color(0xFFADDED7))
        }
        Brush.linearGradient(colors)
    }
    Canvas(Modifier.size(29.dp)) {
        val r = size.minDimension / 2
        val rim = if (style == WheelStyle.NEON) Color(0xFF22EBD3) else Color(0x44709896)
        drawCircle(brush)
        if (style == WheelStyle.AUTO) drawArc(Color(0xFF223F43), -72f, 180f, true)
        drawArc(if (style == WheelStyle.NEON) rim else Color(0xFF15A891), -66f, 45f, true)
        drawCircle(rim, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        drawCircle(Color.White, r * .23f)
    }
}

@Composable
private fun SliderRow(label: String, state: MutableIntState, range: ClosedFloatingPointRange<Float>, save: (Int) -> Unit) {
    val value = state.intValue
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.width(82.dp))
        Slider(
            value = value.toFloat(),
            onValueChange = { state.intValue = it.roundToInt() },
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp).semantics { contentDescription = label },
            onValueChangeFinished = { save(state.intValue) },
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Accent, activeTrackColor = Accent,
                inactiveTrackColor = LocalWheelExtras.current.inactiveTrack
            )
        )
        Text(
            "$value%", Modifier.width((48 * LocalDensity.current.fontScale).dp),
            textAlign = TextAlign.End, color = Accent, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodyMedium, maxLines = 1
        )
    }
}

@Composable
internal fun SettingSwitch(title: String, detail: String?, enabled: Boolean, toggle: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(enabled, role = Role.Switch, onValueChange = toggle).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Label(title)
            if (detail != null) Text(detail, color = MutedInk, style = MaterialTheme.typography.bodySmall)
        }
        Switch(enabled, onCheckedChange = null)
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
    else Box(Modifier.size(size).background(Well, CircleShape))
}

internal enum class Mark { LOCK, UNLOCK, GRID, EXPAND, STYLE, SEARCH, PLUS, PENCIL, CHEVRON, CHECK, PLAY, CLOSE, TUNE, INFO, TOUCH }

@Composable
internal fun Glyph(mark: Mark, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = size.minDimension
        fun p(x: Float, y: Float) = Offset(x * s, y * s)
        fun line(x: Float, y: Float, toX: Float, toY: Float) =
            drawLine(color, p(x, y), p(toX, toY), s * .085f, StrokeCap.Round)
        when (mark) {
            Mark.LOCK, Mark.UNLOCK -> {
                val outline = androidx.compose.ui.graphics.drawscope.Stroke(.078f*s, cap = StrokeCap.Round)
                drawRoundRect(color, p(.17f,.43f), Size(.66f*s,.48f*s), CornerRadius(.095f*s), style = outline)
                val left = if (mark == Mark.UNLOCK) .34f else .28f
                drawArc(color, 180f, 180f, false, p(left,.07f), Size(.44f*s,.44f*s), style = outline)
                line(left,.29f,left,.43f)
                if (mark == Mark.LOCK) line(.72f,.29f,.72f,.43f)
                line(.5f,.62f,.5f,.72f)
            }
            Mark.GRID -> for (x in listOf(.08f,.57f)) for (y in listOf(.08f,.57f)) {
                drawRoundRect(color, p(x,y), Size(s*.35f,s*.35f), CornerRadius(.07f*s),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(.075f*s))
            }
            Mark.EXPAND -> for (x in listOf(.1f,.9f)) for (y in listOf(.1f,.9f)) {
                line(x,y,if (x < .5f) .34f else .66f,y)
                line(x,y,x,if (y < .5f) .34f else .66f)
            }
            Mark.STYLE -> {
                drawCircle(color, s*.41f, style = androidx.compose.ui.graphics.drawscope.Stroke(.075f*s))
                drawCircle(color, s*.07f, p(.30f,.51f))
                drawCircle(color, s*.07f, p(.46f,.31f))
                drawCircle(color, s*.07f, p(.69f,.42f))
                drawCircle(color, s*.115f, p(.62f,.70f))
            }
            Mark.PLAY -> drawPath(Path().apply {
                moveTo(s * .23f, s * .10f)
                lineTo(s * .91f, s * .5f)
                lineTo(s * .23f, s * .90f)
                close()
            }, color)
            Mark.CLOSE -> {
                line(.24f, .24f, .76f, .76f)
                line(.24f, .76f, .76f, .24f)
            }
            Mark.TUNE -> {
                line(.08f, .28f, .92f, .28f)
                line(.08f, .72f, .92f, .72f)
                drawCircle(color, s * .135f, p(.68f, .28f))
                drawCircle(color, s * .135f, p(.32f, .72f))
            }
            Mark.TOUCH -> {
                drawArc(color, 152f, 236f, false, p(.10f, .08f), Size(s * .65f, s * .65f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(s * .08f, cap = StrokeCap.Round))
                line(.42f, .39f, .42f, .75f)
                line(.42f, .53f, .86f, .65f)
                line(.86f, .65f, .82f, .92f)
                line(.82f, .92f, .44f, .92f)
                line(.44f, .92f, .23f, .70f)
            }
            Mark.INFO -> {
                drawCircle(color, s * .41f, style = androidx.compose.ui.graphics.drawscope.Stroke(s * .08f))
                line(.5f, .48f, .5f, .71f)
                drawCircle(color, s * .05f, p(.5f, .30f))
            }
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
