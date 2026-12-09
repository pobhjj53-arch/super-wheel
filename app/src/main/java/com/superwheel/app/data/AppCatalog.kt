package com.superwheel.app.data

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

data class InstalledApp(
    val packageName: String,
    val label: String,
    val component: ComponentName,
    val icon: Bitmap?
)

data class AppCatalog(
    val installed: List<InstalledApp>,
    val favourites: List<InstalledApp>,
    val isFullLoaded: Boolean = false
) {
    val byPackage = installed.associateBy(InstalledApp::packageName)

    fun mergePinned(pinned: List<InstalledApp>): AppCatalog {
        if (pinned.isEmpty()) return this
        val merged = LinkedHashMap<String, InstalledApp>(installed.size + pinned.size)
        for (app in installed) merged[app.packageName] = app
        for (app in pinned) merged[app.packageName] = app
        return copy(installed = merged.values.toList())
    }

    companion object {
        val Empty = AppCatalog(emptyList(), emptyList(), isFullLoaded = false)
        private const val MAX_CACHE_KB = 12 * 1024

        private val iconCache = object : LruCache<String, Bitmap>(MAX_CACHE_KB) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                (value.allocationByteCount / 1024).coerceAtLeast(1)
        }

        fun evictIcon(packageName: String?) {
            if (!packageName.isNullOrBlank()) {
                iconCache.remove(packageName)
            }
        }

        private fun resolveIconSize(context: Context): Int =
            (48 * context.resources.displayMetrics.density).toInt().coerceIn(64, 96)

        private fun cachedOrDecode(packageName: String, iconPx: Int, loader: () -> android.graphics.drawable.Drawable?): Bitmap? {
            iconCache.get(packageName)?.let { cached ->
                if (!cached.isRecycled) return cached
            }
            val bitmap = runCatching { loader()?.toBitmap(iconPx, iconPx) }.getOrNull() ?: return null
            iconCache.put(packageName, bitmap)
            return bitmap
        }

        private fun resolveLauncherActivity(manager: PackageManager, intent: Intent): ResolveInfo? =
            if (Build.VERSION.SDK_INT >= 33) {
                manager.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                manager.resolveActivity(intent, 0)
            }

        private fun loadSingleApp(manager: PackageManager, packageName: String, iconPx: Int): InstalledApp? {
            val launchIntent = manager.getLaunchIntentForPackage(packageName)
            val resolved = launchIntent?.let { resolveLauncherActivity(manager, it) }
            if (resolved != null && resolved.activityInfo != null) {
                val activity = resolved.activityInfo
                val component = ComponentName(activity.packageName, activity.name)
                val label = resolved.loadLabel(manager).toString().trim().ifEmpty { packageName }
                val icon = cachedOrDecode(packageName, iconPx) { resolved.loadIcon(manager) }
                return InstalledApp(packageName, label, component, icon)
            }
            val appInfo = runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    manager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    manager.getApplicationInfo(packageName, 0)
                }
            }.getOrNull() ?: return null
            val component = launchIntent?.component ?: ComponentName(packageName, "")
            val label = manager.getApplicationLabel(appInfo).toString().trim().ifEmpty { packageName }
            val icon = cachedOrDecode(packageName, iconPx) { manager.getApplicationIcon(appInfo) }
            return InstalledApp(packageName, label, component, icon)
        }

        /**
         * Fast path (<50ms): loads only the currently bound wheel packages in parallel with compact 96px icons.
         */
        suspend fun loadPinned(context: Context, packages: List<String?>): List<InstalledApp> =
            withContext(Dispatchers.IO) {
                val targets = packages.filterNotNull().distinct()
                if (targets.isEmpty()) return@withContext emptyList()
                val manager = context.packageManager
                val iconPx = resolveIconSize(context)
                coroutineScope {
                    targets.map { pkg ->
                        async { loadSingleApp(manager, pkg, iconPx) }
                    }.awaitAll().filterNotNull()
                }
            }

        /**
         * Full catalog path: runs only when the user opens settings / app picker, cached via LruCache (<= 96px).
         */
        suspend fun loadFull(context: Context): AppCatalog = withContext(Dispatchers.IO) {
            val manager = context.packageManager
            val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val launcher = if (Build.VERSION.SDK_INT >= 33) {
                manager.queryIntentActivities(query, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                manager.queryIntentActivities(query, 0)
            }
            val iconPx = resolveIconSize(context)
            val collator = Collator.getInstance(Locale.getDefault())
            val candidates = launcher.asSequence()
                .filter { it.activityInfo.exported }
                .map { info ->
                    val activity = info.activityInfo
                    val component = ComponentName(activity.packageName, activity.name)
                    val name = info.loadLabel(manager).toString().trim().ifEmpty { activity.packageName }
                    Triple(info, component, name)
                }
                .sortedWith { a, b -> collator.compare(a.third, b.third) }
                .distinctBy { it.second.packageName }
                .toList()

            val installed = candidates.map { (info, component, name) ->
                val icon = cachedOrDecode(component.packageName, iconPx) { info.loadIcon(manager) }
                InstalledApp(component.packageName, name, component, icon)
            }
            val byPackage = installed.associateBy(InstalledApp::packageName)
            val preferred = linkedSetOf<InstalledApp>()
            fun group(packages: List<String>, terms: List<String>, intent: Intent? = null) {
                val exact = packages.firstNotNullOfOrNull(byPackage::get)
                val handler = intent?.resolveActivity(manager)?.packageName?.let(byPackage::get)
                val named = installed.firstOrNull { app -> terms.any { app.label.equals(it, ignoreCase = true) } }
                (exact ?: handler ?: named)?.let(preferred::add)
            }
            group(listOf("com.tencent.mm"), listOf("微信", "WeChat"))
            group(listOf("com.eg.android.AlipayGphone"), listOf("支付宝", "Alipay"))
            group(listOf("com.android.camera", "com.google.android.GoogleCamera", "com.android.camera2"), listOf("相机", "Camera"))
            group(listOf("com.miui.gallery", "com.google.android.apps.photos", "com.android.gallery3d"), listOf("相册", "图库", "Photos", "Gallery"))
            group(
                listOf("com.android.chrome", "com.android.browser", "com.mi.globalbrowser"),
                listOf("浏览器", "Browser"),
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
            )
            group(listOf("com.android.settings"), listOf("设置", "Settings"), Intent(Settings.ACTION_SETTINGS))
            group(
                listOf("com.google.android.dialer", "com.android.dialer", "com.android.contacts"),
                listOf("电话", "Phone"),
                Intent(Intent.ACTION_DIAL)
            )
            group(listOf("com.google.android.apps.messaging", "com.android.mms", "com.android.messaging"), listOf("信息", "短信", "Messages"))
            group(listOf("com.android.deskclock", "com.google.android.deskclock"), listOf("时钟", "Clock"))
            group(listOf("com.miui.calculator", "com.google.android.calculator", "com.android.calculator2"), listOf("计算器", "Calculator"))
            preferred.addAll(installed.filterNot { it.packageName == context.packageName })
            AppCatalog(installed, preferred.take(8), isFullLoaded = true)
        }
    }
}

object AppLauncher {
    fun launch(context: Context, app: InstalledApp): Boolean =
        launch(context, app.packageName, app.component)

    fun launch(context: Context, packageName: String): Boolean = launch(context, packageName, null)

    private fun launch(context: Context, packageName: String, component: ComponentName?): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: component?.takeIf { it.className.isNotEmpty() }?.let(Intent::makeMainActivity)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
