package com.insou.autoa11y.ui

import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Process-wide downsampled bitmap cache: offloads PackageManager IPC and drawable rasterization to IO. */
private val iconCache = object : LruCache<String, ImageBitmap>(256) {}

// Bound PackageManager and raster work during the first list layout.
private val iconDispatcher = Dispatchers.IO.limitedParallelism(2)

@Composable
fun AppIcon(packageName: String, size: Dp = 30.dp) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(1) }
    val cacheKey = "$packageName@$px"
    val cached = remember(cacheKey) { iconCache.get(cacheKey) }
    val img = cached ?: key(cacheKey) {
        val bitmap by produceState<ImageBitmap?>(initialValue = null) {
            value = withContext(iconDispatcher) {
                iconCache.get(cacheKey) ?: runCatching {
                    context.packageManager.getApplicationIcon(packageName)
                        .toBitmap(width = px, height = px)
                        .also { it.prepareToDraw() }
                        .asImageBitmap()
                }.getOrNull()?.also { iconCache.put(cacheKey, it) }
            }
        }
        bitmap
    }
    if (img != null) {
        Image(
            bitmap = img,
            contentDescription = null,
            modifier = Modifier.size(size),
        )
    } else {
        Spacer(modifier = Modifier.size(size))
    }
}
