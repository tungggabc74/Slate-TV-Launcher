package com.slatetv.launcher.data

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

data class TileArtwork(
    val bitmap: Bitmap,
    val isBanner: Boolean,
    val tintColor: Int
)

class TileArtworkCache(context: Context) {

    private val appContext: Context = context.applicationContext
    private val pm: PackageManager = appContext.packageManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val inFlightCallbacks = HashMap<String, MutableList<(TileArtwork?) -> Unit>>()

    // Scale decoded artwork dimensions & cache ceiling smoothly across 720p, 1080p, and 4K TVs
    // while keeping strict 6 MiB memory discipline on 1 GB RAM boxes.
    private val maxBannerW: Int
    private val maxBannerH: Int
    private val iconSize: Int
    private val maxCacheBytes: Int

    init {
        val widthPx = appContext.resources.displayMetrics.widthPixels.coerceAtLeast(1280)
        maxBannerW = (widthPx / 5).coerceIn(MIN_BANNER_W, MAX_BANNER_W)
        maxBannerH = (maxBannerW * 9) / 16
        iconSize = (widthPx / 12).coerceIn(MIN_ICON_SIZE, MAX_ICON_SIZE)

        val totalMemBytes = try {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem
        } catch (_: Exception) {
            0L
        }
        maxCacheBytes = if (totalMemBytes > HIGH_RAM_THRESHOLD_BYTES) HIGH_RAM_CACHE_BYTES else LOW_RAM_CACHE_BYTES
    }

    @Volatile
    private var isShutDown = false

    private val executor = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "slate-art-loader").apply {
            priority = Thread.NORM_PRIORITY - 1
            isDaemon = true
        }
    }

    private val cache = object : LruCache<String, TileArtwork>(maxCacheBytes) {
        override fun sizeOf(key: String, value: TileArtwork): Int {
            val bmp = value.bitmap
            if (bmp.isRecycled) return 1
            return bmp.allocationByteCount.coerceAtLeast(1)
        }
    }

    fun getCached(packageName: String): TileArtwork? {
        val art = cache.get(packageName) ?: return null
        return if (art.bitmap.isRecycled) {
            cache.remove(packageName)
            null
        } else {
            art
        }
    }

    fun load(app: AppEntry, onLoaded: (TileArtwork?) -> Unit) {
        if (isShutDown) return

        val cached = getCached(app.packageName)
        if (cached != null) {
            onLoaded(cached)
            return
        }

        // Coalesce duplicate concurrent loads for the same package (called on main thread)
        val existing = inFlightCallbacks[app.packageName]
        if (existing != null) {
            existing.add(onLoaded)
            return
        }
        inFlightCallbacks[app.packageName] = mutableListOf(onLoaded)

        try {
            executor.execute {
                if (isShutDown) return@execute
                val loaded = decodeArtwork(app)
                if (loaded != null && !isShutDown) {
                    cache.put(app.packageName, loaded)
                }
                mainHandler.post {
                    val callbacks = inFlightCallbacks.remove(app.packageName) ?: return@post
                    if (isShutDown) return@post
                    for (cb in callbacks) {
                        cb(loaded)
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            inFlightCallbacks.remove(app.packageName)
        }
    }

    fun evict(packageName: String) {
        cache.remove(packageName)
    }

    @Suppress("DEPRECATION")
    fun trimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                cache.evictAll()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                cache.trimToSize(maxCacheBytes / 2)
            }
        }
    }

    fun shutdown() {
        isShutDown = true
        mainHandler.removeCallbacksAndMessages(null)
        inFlightCallbacks.clear()
        executor.shutdownNow()
        cache.evictAll()
    }

    private fun decodeArtwork(app: AppEntry): TileArtwork? {
        return try {
            val banner: Drawable? = try {
                pm.getActivityBanner(app.componentName)
                    ?: pm.getApplicationBanner(app.packageName)
            } catch (_: Exception) {
                null
            }

            if (banner != null) {
                val bmp = drawableToSoftwareBitmap(banner, maxBannerW, maxBannerH)
                TileArtwork(
                    bitmap = bmp,
                    isBanner = true,
                    tintColor = DEFAULT_TINT
                )
            } else {
                val icon: Drawable = try {
                    pm.getActivityIcon(app.componentName)
                } catch (_: Exception) {
                    pm.getApplicationIcon(app.packageName)
                }
                val bmp = drawableToSoftwareBitmap(icon, iconSize, iconSize)
                TileArtwork(
                    bitmap = bmp,
                    isBanner = false,
                    tintColor = extractSoftBackdropColor(bmp)
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun drawableToSoftwareBitmap(drawable: Drawable, maxW: Int, maxH: Int): Bitmap {
        if (drawable is BitmapDrawable) {
            val src = drawable.bitmap
            if (src != null &&
                !src.isRecycled &&
                !isHardwareBitmap(src) &&
                src.width in 1..maxW &&
                src.height in 1..maxH
            ) {
                return src
            }
        }

        val intrinsicW = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxW
        val intrinsicH = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxH
        val scale = minOf(
            maxW.toFloat() / intrinsicW.toFloat(),
            maxH.toFloat() / intrinsicH.toFloat(),
            1f
        )
        val w = (intrinsicW * scale).toInt().coerceIn(1, maxW)
        val h = (intrinsicH * scale).toInt().coerceIn(1, maxH)

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(canvas)
        return out
    }

    private fun isHardwareBitmap(bitmap: Bitmap): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            bitmap.config == Bitmap.Config.HARDWARE
    }

    private fun extractSoftBackdropColor(bitmap: Bitmap): Int {
        if (bitmap.isRecycled || isHardwareBitmap(bitmap)) return DEFAULT_TINT

        val sample = Bitmap.createScaledBitmap(bitmap, 8, 8, true)
        if (isHardwareBitmap(sample)) {
            if (sample !== bitmap) sample.recycle()
            return DEFAULT_TINT
        }

        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L

        for (y in 0 until sample.height) {
            for (x in 0 until sample.width) {
                val px = sample.getPixel(x, y)
                if (Color.alpha(px) < 120) continue
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                // Ignore near-pure white or near-pure black pixels if possible
                if (r > 240 && g > 240 && b > 240) continue
                if (r < 18 && g < 18 && b < 18) continue
                rSum += r
                gSum += g
                bSum += b
                count++
            }
        }
        if (sample !== bitmap) {
            sample.recycle()
        }

        if (count == 0L) return DEFAULT_TINT

        val hsv = FloatArray(3)
        Color.RGBToHSV(
            (rSum / count).toInt(),
            (gSum / count).toInt(),
            (bSum / count).toInt(),
            hsv
        )
        // Subtle, refined tvOS card tint: moderate saturation, calm luminance
        hsv[1] = hsv[1].coerceIn(0.18f, 0.45f)
        hsv[2] = hsv[2].coerceIn(0.22f, 0.36f)
        return Color.HSVToColor(hsv)
    }

    companion object {
        private const val LOW_RAM_CACHE_BYTES = 6 * 1024 * 1024
        private const val HIGH_RAM_CACHE_BYTES = 12 * 1024 * 1024
        private const val HIGH_RAM_THRESHOLD_BYTES = 1600L * 1024L * 1024L
        private const val MIN_BANNER_W = 320
        private const val MAX_BANNER_W = 640
        private const val MIN_ICON_SIZE = 128
        private const val MAX_ICON_SIZE = 256
        private const val DEFAULT_TINT = 0xFF282D3A.toInt()
    }
}
