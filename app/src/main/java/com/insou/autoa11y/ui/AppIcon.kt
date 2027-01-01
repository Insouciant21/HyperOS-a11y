package com.insou.autoa11y.ui

import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Process-wide downsampled bitmap cache: offloads PackageManager IPC and drawable rasterization to IO. */
private val iconCache = object : LruCache<String, ImageBitmap>(256) {}

// Bound PackageManager and raster work during the first list layout.
private val iconDispatcher = Dispatchers.IO.limitedParallelism(2)

@Composable
internal fun AppIcon(packageName: String) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { 30.dp.roundToPx().coerceAtLeast(1) }
    val cacheKey = "$packageName@$px"
    val img by produceState<ImageBitmap?>(initialValue = iconCache.get(cacheKey), key1 = cacheKey) {
        if (value == null) {
            value = withContext(iconDispatcher) {
                iconCache.get(cacheKey) ?: runCatching {
                    context.packageManager.getApplicationIcon(packageName)
                        .toBitmap(width = px, height = px)
                        .also { it.prepareToDraw() }
                        .asImageBitmap()
                }.getOrNull()?.also { iconCache.put(cacheKey, it) }
            }
        }
    }
    img?.let { bitmap ->
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = Modifier.size(30.dp),
        )
    } ?: Spacer(modifier = Modifier.size(30.dp))
}
