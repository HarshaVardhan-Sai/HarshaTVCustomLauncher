package com.tvhome.launcher

import android.animation.ObjectAnimator
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.PorterDuff
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import java.io.File

object Slideshow {
    val TVWALL: String = File(android.os.Environment.getExternalStorageDirectory(), "Pictures/TVWall").absolutePath
    @Volatile var order: List<String>? = null  // kept across rebuilds so the same photo stays on screen
    @Volatile var pos = 0
    private val exts = setOf("png", "jpg", "jpeg", "webp")

    fun hasStorage(c: Context) = c.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun mediaStorePaths(c: Context, limit: Int): List<String> {
        val out = ArrayList<String>()
        if (!hasStorage(c)) return out
        try {
            c.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media.DATA),
                null, null, MediaStore.Images.Media.DATE_ADDED + " DESC")?.use { cur ->
                while (cur.moveToNext() && out.size < limit) cur.getString(0)?.let { out.add(it) }
            }
        } catch (e: Exception) { }
        return out
    }

    // Must be called off the main thread.
    fun list(c: Context, cfg: Cfg): List<String> {
        val own = ConfigStore.imagesDir(c)
        val result = when (val dir = cfg.slideDir) {
            null -> mediaStorePaths(c, 600).filter { File(it).length() > 20_000 }
            else -> File(dir).listFiles { f -> f.extension.lowercase() in exts }?.map { it.absolutePath } ?: emptyList()
        }
        return result.ifEmpty { own.listFiles { f -> f.extension.lowercase() in exts }?.map { it.absolutePath } ?: emptyList() }
    }

    // Folder path to image count, biggest first.
    fun folders(c: Context): List<Pair<String, Int>> =
        mediaStorePaths(c, 20000).groupingBy { File(it).parent ?: "" }.eachCount()
            .filterKeys { it.isNotEmpty() }.toList().sortedByDescending { it.second }
}

// One slide: sharp photo over a blurred, dimmed copy that fills the screen behind portrait photos.
private class Slide(ctx: Context) : FrameLayout(ctx) {
    private val backdrop = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val photo = ImageView(ctx)

    init { addView(backdrop, LayoutParams(-1, -1)); addView(photo, LayoutParams(-1, -1)); alpha = 0f }

    fun set(bmp: Bitmap, fit: Boolean) {
        photo.scaleType = if (fit) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
        photo.setImageBitmap(bmp)
        if (fit) {
            val w = (bmp.width / 40).coerceAtLeast(8); val h = (bmp.height / 40).coerceAtLeast(8)
            val tiny = Bitmap.createScaledBitmap(bmp, w, h, true)
            backdrop.setImageBitmap(Bitmap.createScaledBitmap(tiny, w * 6, h * 6, true))
            backdrop.setColorFilter(0x55000000.toInt(), PorterDuff.Mode.SRC_ATOP)
            backdrop.visibility = VISIBLE
        } else backdrop.visibility = GONE
    }
}

// Crossfading slideshow with a slow zoom. Call start() when visible and stop() when not.
class SlideshowView(ctx: Context, private val cfg: Cfg, private val maxDim: Int) : FrameLayout(ctx) {
    private val a = Slide(ctx)
    private val b = Slide(ctx)
    private var front: Slide? = null
    private var paths: List<String> = emptyList()
    private var idx = 0
    private var fails = 0
    private var running = false
    private val h = Handler(Looper.getMainLooper())
    var onBitmap: ((Bitmap) -> Unit)? = null

    init { addView(a, LayoutParams(-1, -1)); addView(b, LayoutParams(-1, -1)) }

    fun start() {
        if (running) return
        running = true
        Thread {
            val list = Slideshow.list(context, cfg)
            h.post {
                if (!running) return@post
                val prev = Slideshow.order
                if (prev != null && prev.size == list.size && prev.toSet() == list.toSet()) { paths = prev; idx = Slideshow.pos }
                else { paths = if (cfg.slideShuffle) list.shuffled() else list; Slideshow.order = paths; idx = 0 }
                fails = 0
                next()
            }
        }.start()
    }

    fun stop() {
        running = false
        h.removeCallbacksAndMessages(null)
        a.animate().cancel(); b.animate().cancel()
    }

    private fun next() {
        if (!running || paths.isEmpty() || fails > paths.size) return
        val path = paths[idx % paths.size]; Slideshow.pos = idx % paths.size; idx++
        Thread {
            val bmp = decodeSampled(path, maxDim)
            h.post {
                if (!running) return@post
                if (bmp == null) { fails++; next() } else {
                    fails = 0; show(bmp)
                    if (paths.size > 1) h.postDelayed({ next() }, cfg.slideSec * 1000L)
                }
            }
        }.start()
    }

    private fun show(bmp: Bitmap) {
        val incoming = if (front === a) b else a
        val outgoing = front
        val fit = when (cfg.slideFit) {
            "fit" -> true
            "fill" -> false
            else -> bmp.width.toFloat() / bmp.height < 1.5f
        }
        incoming.set(bmp, fit); onBitmap?.invoke(bmp)
        incoming.alpha = 0f; incoming.scaleX = 1f; incoming.scaleY = 1f
        incoming.bringToFront()
        incoming.animate().alpha(1f).setDuration(1400).start()
        val zoom = cfg.slideSec * 1000L + 2500
        listOf("scaleX", "scaleY").forEach {
            ObjectAnimator.ofFloat(incoming, it, 1f, if (fit) 1.04f else 1.1f).apply { duration = zoom; interpolator = LinearInterpolator() }.start()
        }
        outgoing?.animate()?.alpha(0f)?.setDuration(1400)?.start()
        front = incoming
    }
}
