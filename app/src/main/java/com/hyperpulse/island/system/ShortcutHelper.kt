package com.hyperpulse.island.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class ShortcutAppInfo(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?
)

object ShortcutHelper {

    private val iconCache = ConcurrentHashMap<String, ImageBitmap?>()

    @Volatile
    private var cachedInstalledApps: List<ShortcutAppInfo>? = null

    private val DEFAULT_CANDIDATE_PACKAGES = listOf(
        "com.whatsapp",
        "com.google.android.youtube",
        "com.android.chrome",
        "com.android.camera",
        "com.miui.gallery",
        "com.android.settings"
    )

    fun pickDefaultInstalledPackages(context: Context): List<String> {
        val pm = context.packageManager
        return DEFAULT_CANDIDATE_PACKAGES.filter { pkg ->
            runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        }.take(4)
    }

    suspend fun getLaunchableApps(context: Context, forceRefresh: Boolean = false): List<ShortcutAppInfo> {
        cachedInstalledApps?.let { existing ->
            if (!forceRefresh) return existing
        }
        return withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolved = runCatching {
                pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
            }.getOrElse {
                runCatching { pm.queryIntentActivities(mainIntent, 0) }.getOrDefault(emptyList())
            }

            val seen = HashSet<String>()
            val apps = ArrayList<ShortcutAppInfo>()
            val selfPackage = context.packageName

            for (ri in resolved) {
                val ai = ri.activityInfo ?: continue
                val pkg = ai.packageName ?: continue
                if (pkg == selfPackage || !seen.add(pkg)) continue

                val label = runCatching { ri.loadLabel(pm)?.toString()?.trim() }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() } ?: pkg

                val icon = loadCachedIcon(pm, pkg) {
                    runCatching { ri.loadIcon(pm) }.getOrNull()
                }
                apps.add(ShortcutAppInfo(packageName = pkg, label = label, icon = icon))
            }

            apps.sortBy { it.label.lowercase() }
            cachedInstalledApps = apps
            apps
        }
    }

    suspend fun resolveShortcuts(context: Context, packages: List<String>): List<ShortcutAppInfo> {
        if (packages.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            val pm = context.packageManager
            packages.distinct().mapNotNull { pkg ->
                runCatching {
                    val appInfo = pm.getApplicationInfo(pkg, 0)
                    val label = pm.getApplicationLabel(appInfo)?.toString()?.trim()
                        ?.takeIf { it.isNotEmpty() } ?: pkg
                    val icon = loadCachedIcon(pm, pkg) {
                        runCatching { pm.getApplicationIcon(appInfo) }.getOrNull()
                    }
                    ShortcutAppInfo(packageName = pkg, label = label, icon = icon)
                }.getOrNull()
            }
        }
    }

    fun openShortcutPackage(context: Context, packageName: String): Boolean {
        val popupAllowed = PermissionHelper.isMiuiBackgroundPopupAllowed(context)
        if (!popupAllowed) {
            PermissionHelper.notifyBackgroundPopupBlocked(context)
        }
        val launched = PermissionHelper.launchPackage(context, packageName)
        return launched && popupAllowed
    }

    private fun loadCachedIcon(
        pm: PackageManager,
        packageName: String,
        loader: () -> Drawable?
    ): ImageBitmap? {
        if (iconCache.containsKey(packageName)) {
            return iconCache[packageName]
        }
        val drawable = loader() ?: runCatching { pm.getApplicationIcon(packageName) }.getOrNull()
        val img = drawable?.let { drawableToImageBitmap(it, 96) }
        iconCache[packageName] = img
        return img
    }

    private fun drawableToImageBitmap(drawable: Drawable, targetPx: Int): ImageBitmap? {
        return runCatching {
            if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
                val bmp = drawable.bitmap
                if (bmp.width <= targetPx * 2 && bmp.height <= targetPx * 2) {
                    return bmp.asImageBitmap()
                }
                val scaled = Bitmap.createScaledBitmap(bmp, targetPx, targetPx, true)
                return scaled.asImageBitmap()
            }
            val bitmap = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bitmap.asImageBitmap()
        }.getOrNull()
    }
}
