package com.tvhome.launcher

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.text.SpannableString
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Screensaver: the wallpaper slideshow with a large 24h clock (hour "1" in red).
class TvScreensaver : DreamService() {
    private val h = Handler(Looper.getMainLooper())
    private var slides: SlideshowView? = null
    private var tick: Runnable? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        val cfg = ConfigStore.get(this)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        slides = SlideshowView(this, cfg, 1920).also { root.addView(it, FrameLayout.LayoutParams(-1, -1)); it.start() }

        val red = Color.parseColor("#EB0028")
        val clock = TextView(this).apply {
            textSize = 96f; includeFontPadding = false; setShadowLayer(18f, 0f, 4f, Color.BLACK)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            letterSpacing = 0.04f
        }
        val date = TextView(this).apply {
            textSize = 22f; setTextColor(Color.WHITE); setShadowLayer(12f, 0f, 3f, Color.BLACK)
        }
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL; gravity = Gravity.END
            addView(clock); addView(date)
        }
        root.addView(box, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(56), dp(48)) })

        val t = object : Runnable {
            override fun run() {
                val now = Date()
                val s = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
                val sp = SpannableString(s)
                sp.setSpan(android.text.style.ForegroundColorSpan(Color.WHITE), 0, s.length, 0)
                s.forEachIndexed { i, c -> if (i < 2 && c == '1') sp.setSpan(android.text.style.ForegroundColorSpan(red), i, i + 1, 0) }
                clock.text = sp
                date.text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now)
                h.postDelayed(this, 1000)
            }
        }
        tick = t; t.run()
        setContentView(root)
    }

    override fun onDetachedFromWindow() {
        tick?.let { h.removeCallbacks(it) }
        slides?.stop()
        super.onDetachedFromWindow()
    }
}
