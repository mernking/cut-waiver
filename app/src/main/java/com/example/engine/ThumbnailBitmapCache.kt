package com.example.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import kotlin.math.max

/**
 * Shared memory-capped LRU bitmap cache with `inSampleSize` downsampling so timeline clips,
 * media bin rows, and project cards never stall the UI thread by repeatedly decoding full-res images.
 */
object ThumbnailBitmapCache {
    private val maxCacheKb: Int = (Runtime.getRuntime().maxMemory() / 1024L / 10L)
        .toInt()
        .coerceIn(8 * 1024, 32 * 1024)

    private val cache = object : LruCache<String, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    fun getCached(path: String?, maxDimensionPx: Int = 256): Bitmap? {
        if (path.isNullOrBlank()) return null
        val key = "$path@$maxDimensionPx"
        return cache.get(key)?.takeIf { !it.isRecycled }
    }

    fun getOrDecode(path: String?, maxDimensionPx: Int = 256): Bitmap? {
        if (path.isNullOrBlank()) return null
        val key = "$path@$maxDimensionPx"
        cache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
            cache.remove(key)
        }
        val file = File(path)
        if (!file.exists() || file.length() == 0L) return null

        val bmp = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) return@runCatching null

            var sample = 1
            val longest = max(srcW, srcH)
            while (longest / (sample * 2) >= maxDimensionPx) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(path, opts)
        }.getOrNull()

        if (bmp != null) {
            cache.put(key, bmp)
        }
        return bmp
    }

    fun evictAll() {
        cache.evictAll()
    }
}
