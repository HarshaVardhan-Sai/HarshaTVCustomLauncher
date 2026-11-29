package com.tvhome.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {

    private lateinit var cfg: Cfg
    private lateinit var root: FrameLayout
    private val handler = Handler(Looper.getMainLooper())
    private var apps: Map<String, AppInfo> = emptyMap()
    private var editMode = false
    private var allAppsBtn: View? = null
    private var gearBtn: View? = null
    private var accentInt = Color.RED
    private val accentFills = mutableListOf<GradientDrawable>()
    private val accentTexts = mutableListOf<TextView>()
    private var clockTick: Runnable? = null
    private var headerActions: View? = null
    private var rowsScroll: View? = null
    private var hero: View? = null
    private var focusL: android.view.ViewTreeObserver.OnGlobalFocusChangeListener? = null
    private var focusKey: String? = null
    private var weatherText = ""
    private val tiles = HashMap<String, View>()
    private val slides = mutableListOf<SlideshowView>()

    private fun slideshow(maxDim: Int) = SlideshowView(this, cfg, maxDim).also { sv ->
        slides.add(sv); sv.onBitmap = { bmp -> if (cfg.accentAuto) retint(pickAccent(bmp)) }; sv.start()
    }

    // Most saturated, reasonably bright colour of the photo, boosted so it glows on dark scrims.
    private fun pickAccent(bmp: android.graphics.Bitmap): Int {
        val s = android.graphics.Bitmap.createScaledBitmap(bmp, 32, 18, true)
        var best = parseColor(cfg.accent); var bestScore = 0f
        val hsv = FloatArray(3)
        for (x in 0 until s.width) for (y in 0 until s.height) {
            Color.colorToHSV(s.getPixel(x, y), hsv)
            val score = hsv[1] * hsv[2]
            if (hsv[2] > 0.35f && score > bestScore) { bestScore = score; best = s.getPixel(x, y) }
        }
        Color.colorToHSV(best, hsv); hsv[1] = hsv[1].coerceAtLeast(0.65f); hsv[2] = 0.95f
        return Color.HSVToColor(hsv)
    }

    private fun retint(target: Int) {
        val from = accentInt
        android.animation.ValueAnimator.ofObject(android.animation.ArgbEvaluator(), from, target).apply {
            duration = 1200
            addUpdateListener { v ->
                accentInt = v.animatedValue as Int
                accentFills.forEach { it.setColor(accentInt) }
                accentTexts.forEach { it.setTextColor(accentInt) }
            }
        }.start()
    }

    private val weatherTick = object : Runnable {
        override fun run() { refreshWeather(); handler.postDelayed(this, 30 * 60 * 1000L) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        cfg = ConfigStore.get(this)
        apps = Launcher.installedApps(this).associateBy { it.pkg }
        build()
        handler.removeCallbacks(weatherTick)
        handler.post(weatherTick)
    }

    override fun onPause() {
        super.onPause()
        clockTick?.let { handler.removeCallbacks(it) }
        slides.forEach { it.stop() }
        handler.removeCallbacks(weatherTick)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        editMode = false
        build()
    }

    override fun onBackPressed() {
        if (editMode) { editMode = false; build() }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results); Perms.onResult(code, results)
    }

    private fun save() { ConfigStore.save(this); build() }

    // ---------- build UI ----------

    private fun build() {
        slides.forEach { it.stop() }; slides.clear()
        accentFills.clear(); accentTexts.clear(); accentInt = parseColor(cfg.accent)
        root.removeAllViews(); tiles.clear()
        applyBackground()

        val pad = dp(40)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, dp(24), pad, 0); clipChildren = false; clipToPadding = false }
        col.addView(header())
        if (editMode) col.addView(editBar())

        val rowsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.BOTTOM
            clipChildren = false; clipToPadding = false
            setPadding(0, dp(8), 0, dp(16))
        }
        cfg.rows.forEach { r -> addRow(rowsBox, r.name, r, r.items) }
        val scroll = ScrollView(this).apply {
            clipChildren = false; clipToPadding = false; isFillViewport = true
            addView(rowsBox, FrameLayout.LayoutParams(-1, -1))
        }
        // Focusable photo zone between the top bar and the rows: focusing it shows the image only.
        val heroView = View(this).apply { isFocusable = true; tag = "hero" }
        hero = heroView; rowsScroll = scroll
        col.addView(heroView, LinearLayout.LayoutParams(-1, 0, 1f))
        col.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        focusL?.let { root.viewTreeObserver.removeOnGlobalFocusChangeListener(it) }
        focusL = android.view.ViewTreeObserver.OnGlobalFocusChangeListener { _, now ->
            val img = now === heroView
            val a = if (img) 0f else 1f
            headerActions?.animate()?.alpha(a)?.setDuration(250)?.start()
            rowsScroll?.animate()?.alpha(a)?.setDuration(250)?.start()
        }
        root.viewTreeObserver.addOnGlobalFocusChangeListener(focusL)
        root.addView(col, FrameLayout.LayoutParams(-1, -1))

        wireFocus()
        handler.post {
            val target = focusKey?.let { tiles[it] } ?: allAppsBtn ?: tiles.values.firstOrNull()
            target?.requestFocus()
        }
    }

    // Explicit D-pad order: top bar (All apps, gear) <-> image zone <-> rows. Left/right never leave the bar.
    private fun wireFocus() {
        val all = allAppsBtn ?: return; val gear = gearBtn ?: return; val img = hero ?: return
        listOf(all, gear, img).forEach { if (it.id == View.NO_ID) it.id = View.generateViewId() }
        all.nextFocusRightId = gear.id; all.nextFocusLeftId = all.id; all.nextFocusDownId = img.id; all.nextFocusUpId = all.id
        gear.nextFocusLeftId = all.id; gear.nextFocusRightId = gear.id; gear.nextFocusDownId = img.id; gear.nextFocusUpId = gear.id
        img.nextFocusUpId = all.id; img.nextFocusLeftId = img.id; img.nextFocusRightId = img.id
        val first = cfg.rows.firstOrNull()?.id ?: return
        tiles["h|$first"]?.let { h -> if (h.id == View.NO_ID) h.id = View.generateViewId(); img.nextFocusDownId = h.id }
        tiles.filterKeys { it == "h|$first" || it.endsWith("|$first") }.values.forEach { it.nextFocusUpId = img.id }
    }

    private fun scrims() {
        val h = resources.displayMetrics.heightPixels
        root.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#55100428"), Color.TRANSPARENT))
        }, FrameLayout.LayoutParams(-1, (h * 0.22).toInt(), Gravity.TOP))
        root.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(Color.parseColor("#CC0C0524"), Color.TRANSPARENT))
        }, FrameLayout.LayoutParams(-1, (h * 0.40).toInt(), Gravity.BOTTOM))
    }

    private fun applyBackground() {
        root.background = null
        when (cfg.bgType) {
            "slideshow" -> {
                root.setBackgroundColor(Color.BLACK)
                root.addView(slideshow(1920), FrameLayout.LayoutParams(-1, -1))
                scrims()
            }
            "image" -> {
                val bmp = cfg.bgImage?.let { loadBitmap(it, 1920) }
                if (bmp != null) {
                    root.addView(ImageView(this).apply { setImageBitmap(bmp); scaleType = ImageView.ScaleType.CENTER_CROP },
                        FrameLayout.LayoutParams(-1, -1))
                    scrims()
                } else root.setBackgroundColor(parseColor(cfg.bg1))
            }
            "gradient" -> root.background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(parseColor(cfg.bg1), parseColor(cfg.bg2)))
            else -> root.setBackgroundColor(parseColor(cfg.bg1))
        }
    }

    private fun header(): View {
        val tf = typefaceFor(cfg.font)
        val tc = parseColor(cfg.textColor)
        val bar = LinearLayout(this).apply { gravity = Gravity.TOP; clipChildren = false }

        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END; setPadding(0, 0, dp(8), 0) }
        if (cfg.showClock) info.addView(clockView(tc))
        if (cfg.showDate) info.addView(TextClock(this).apply {
            format12Hour = "EEEE, d MMM"; format24Hour = "EEEE, d MMM"
            setTextColor(tc); textSize = 15f; letterSpacing = 0.06f; typeface = tf; setShadowLayer(10f, 0f, 2f, Color.BLACK)
        })
        info.addView(View(this).apply { tag = "accent"; background = GradientDrawable().apply { cornerRadius = dp(2).toFloat(); setColor(accentInt); accentFills.add(this) } },
            LinearLayout.LayoutParams(dp(44), dp(4)).apply { topMargin = dp(8) })
        if (cfg.showWeather && cfg.city.isNotBlank()) info.addView(TextView(this).apply {
            text = (if (weatherText.isNotEmpty()) "$weatherText · " else "") + cfg.city
            setTextColor(tc); textSize = 17f; typeface = tf; tag = "weather"; setShadowLayer(10f, 0f, 2f, Color.BLACK)
        })

        for (i in 0 until info.childCount) info.getChildAt(i).let { if (it.tag != "accent") (it.layoutParams as LinearLayout.LayoutParams).width = -2 }
        val actions = LinearLayout(this).apply { tag = "actions"; gravity = Gravity.CENTER_VERTICAL; clipChildren = false }
        val openAll = { startActivity(Intent(this, AllAppsActivity::class.java)) }
        actions.addView(iconButton(cfg.allAppsIcon, R.drawable.ic_apps, 38, true, openAll).also { allAppsBtn = it })
        actions.addView(iconButton(cfg.settingsIcon, R.drawable.ic_gear, 38, false) { gearMenu() }.also { gearBtn = it })
        bar.addView(actions, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(info)
        headerActions = actions
        return bar
    }

    // Round glass button; a custom image (if set) replaces the stock glyph.
    private fun iconButton(path: String?, res: Int, size: Int, accent: Boolean, onClick: () -> Unit): View {
        val rest = { if (accent) accentInt else Color.parseColor("#55FFFFFF") }
        val bg = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(rest()); if (accent) accentFills.add(this) }
        val custom = path?.let { loadBitmap(it, 200) }
        return ImageView(this).apply {
            if (custom != null) { setImageBitmap(custom); scaleType = ImageView.ScaleType.CENTER_CROP; setPadding(dp(3), dp(3), dp(3), dp(3)) }
            else { setImageResource(res); setColorFilter(Color.WHITE); setPadding(dp(9), dp(9), dp(9), dp(9)) }
            isFocusable = true; background = bg
            if (custom != null) { clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND }
            setOnFocusChangeListener { v, f ->
                bg.setColor(if (f) Color.WHITE else rest())
                if (custom == null) (v as ImageView).setColorFilter(if (f) Color.BLACK else Color.WHITE)
                v.animate().scaleX(if (f) 1.12f else 1f).scaleY(if (f) 1.12f else 1f).setDuration(140).start()
            }
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)).apply { rightMargin = dp(10) }
        }
    }

    private fun editBar(): View {
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(4)) }
        bar.addView(TextView(this).apply { text = "Editing  "; setTextColor(parseColor(cfg.accent)); textSize = 16f })
        bar.addView(barButton("Done") { editMode = false; build() })
        bar.addView(barButton("+ New row") { newRow() })
        return bar
    }

    // 24h clock where every digit 1 is red and the rest white.
    private fun clockView(tc: Int): View {
        val red = Color.parseColor("#EB0028")
        val tv = TextView(this).apply {
            textSize = 56f; includeFontPadding = false; setShadowLayer(14f, 0f, 3f, Color.BLACK)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            letterSpacing = 0.04f
        }
        clockTick?.let { handler.removeCallbacks(it) }
        val tick = object : Runnable {
            override fun run() {
                val t = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                val sp = android.text.SpannableString(t)
                sp.setSpan(android.text.style.ForegroundColorSpan(tc), 0, t.length, 0)
                t.forEachIndexed { i, ch -> if (i < 2 && ch == '1') sp.setSpan(android.text.style.ForegroundColorSpan(red), i, i + 1, 0) }
                tv.text = sp
                handler.postDelayed(this, 1000)
            }
        }
        clockTick = tick; tick.run()
        return tv
    }

    private fun gearMenu() {
        val e = mutableListOf<Pair<String, () -> Unit>>()
        e += (if (editMode) "Finish editing" else "Edit rows and apps") to { editMode = !editMode; build() }
        e += "Settings (look, wallpaper, home button, boot)" to { startActivity(Intent(this, SettingsActivity::class.java)) }
        e += "All apps button icon..." to { chooseImage("Pick All apps icon") { p -> cfg.allAppsIcon = p; clearBitmapCache(); save() } }
        e += "Settings button icon..." to { chooseImage("Pick Settings icon") { p -> cfg.settingsIcon = p; clearBitmapCache(); save() } }
        if (cfg.allAppsIcon != null || cfg.settingsIcon != null) e += "Reset button icons" to { cfg.allAppsIcon = null; cfg.settingsIcon = null; clearBitmapCache(); save() }
        e += "Remap remote buttons" to { startActivity(Intent(this, RemapActivity::class.java)) }
        if (!KeyService.running) e += "Enable key service" to {
            startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        menu("Menu", e)
    }

    private fun barButton(label: String, primary: Boolean = false, onClick: () -> Unit): View {
        val rest = if (primary) parseColor(cfg.accent) else Color.parseColor("#44FFFFFF")
        val bg = GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(rest); setStroke(dp(2), Color.parseColor("#33FFFFFF")) }
        return TextView(this).apply {
            text = label; textSize = 14f; setTextColor(Color.WHITE); typeface = typefaceFor(cfg.font)
            setPadding(dp(20), dp(9), dp(20), dp(9)); isFocusable = true; background = bg
            setOnFocusChangeListener { v, f -> bg.setColor(if (f) Color.WHITE else rest); (v as TextView).setTextColor(if (f) Color.BLACK else Color.WHITE); v.animate().scaleX(if (f) 1.08f else 1f).scaleY(if (f) 1.08f else 1f).setDuration(140).start() }
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) }
        }
    }

    private fun addRow(parent: LinearLayout, title: String, row: Row?, items: List<Item>) {
        val rowKey = row?.id ?: "__all"
        val tc = parseColor(cfg.textColor)
        val header = TextView(this).apply {
            text = title + if (editMode && row != null) "  ✎" else ""
            textSize = (cfg.textSize + 3).toFloat(); setTextColor(tc); letterSpacing = 0.08f; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL); setShadowLayer(8f, 0f, 2f, Color.BLACK)
            setPadding(dp(12), dp(6), dp(8), dp(0))
            tag = "h|$rowKey"
            if (row != null) {
                isFocusable = true
                setOnFocusChangeListener { v, f -> (v as TextView).setTextColor(if (f) parseColor(cfg.accent) else tc); if (f) focusKey = "h|$rowKey" }
                setOnClickListener { rowMenu(row) }
            }
        }
        if (row != null) tiles["h|$rowKey"] = header
        parent.addView(header)

        val visible = items.filter { apps.containsKey(it.pkg) }
        val sp = dp(cfg.spacing)
        if (cfg.layout == "grid") {
            val cols = cfg.columns.coerceIn(2, 12)
            val avail = resources.displayMetrics.widthPixels - dp(80)
            val w = (avail - sp * (cols - 1)) / cols
            val grid = GridLayout(this).apply { columnCount = cols; clipChildren = false; clipToPadding = false; setPadding(0, dp(8), 0, dp(8)) }
            visible.forEach { grid.addView(tile(it, row, rowKey, w, dp(cfg.tileH)).also { v ->
                (v.layoutParams as GridLayout.LayoutParams).setMargins(0, 0, sp, sp) }) }
            parent.addView(grid)
        } else {
            val strip = LinearLayout(this).apply { clipChildren = false; setPadding(dp(20), dp(16), dp(20), dp(16)) }
            visible.forEach { strip.addView(tile(it, row, rowKey, dp(cfg.tileW), dp(cfg.tileH)).also { v ->
                (v.layoutParams as LinearLayout.LayoutParams).rightMargin = sp }) }
            if (visible.isEmpty()) strip.addView(TextView(this).apply {
                text = "Empty - select the row title to add apps"; setTextColor(Color.LTGRAY); textSize = 14f
            })
            parent.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false; clipChildren = false; clipToPadding = false; addView(strip)
            })
        }
    }

    private fun tile(item: Item, row: Row?, rowKey: String, w: Int, h: Int): View {
        val key = "${item.pkg}|$rowKey"
        val r = dp(cfg.radius).toFloat()
        val base = parseColor(cfg.tileColor)
        val bg = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(base, (base and 0x00FFFFFF) or ((base ushr 24) * 4 / 10 shl 24))).apply { cornerRadius = r }
        val box = FrameLayout(this).apply { isFocusable = true; tag = key }
        val inner = FrameLayout(this).apply { background = bg
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, r) }
            }
            clipToOutline = true }
        box.addView(inner, FrameLayout.LayoutParams(-1, -1))
        val label = item.label ?: apps[item.pkg]?.label ?: item.pkg
        val custom = item.iconPath?.let { loadBitmap(it, 600) }
        val banner = if (custom == null) try { packageManager.getApplicationBanner(item.pkg) } catch (e: Exception) { null } else null
        if (custom != null || banner != null) {
            // wide art fills the whole card
            inner.addView(ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                if (custom != null) setImageBitmap(custom) else setImageDrawable(banner)
            }, FrameLayout.LayoutParams(-1, -1))
            if (cfg.showLabels) {
                inner.addView(View(this).apply { background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                    intArrayOf(Color.parseColor("#CC000000"), Color.TRANSPARENT)) }, FrameLayout.LayoutParams(-1, dp(44), Gravity.BOTTOM))
                inner.addView(labelView(label), FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(6) })
            }
        } else {
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(8), dp(8), dp(8), dp(8)) }
            val iconSize = if (cfg.showLabels) (h * 0.52).toInt() else (h * 0.75).toInt()
            col.addView(ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(packageManager.getApplicationIcon(item.pkg))
            }, LinearLayout.LayoutParams(iconSize, iconSize))
            if (cfg.showLabels) col.addView(labelView(label).apply { setPadding(0, dp(6), 0, 0) })
            inner.addView(col, FrameLayout.LayoutParams(-1, -1))
        }
        inner.addView(View(this).apply { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#44FFFFFF"), Color.parseColor("#00FFFFFF"))) }, FrameLayout.LayoutParams(-1, (h * 0.5).toInt(), Gravity.TOP))
        inner.foreground = GradientDrawable().apply { cornerRadius = r; setColor(Color.TRANSPARENT); setStroke(dp(1), Color.parseColor("#55FFFFFF")) }
        val ring = View(this).apply { background = GradientDrawable().apply {
            cornerRadius = r; setColor(Color.TRANSPARENT); setStroke(dp(4), Color.WHITE) }; alpha = 0f }
        box.addView(ring, FrameLayout.LayoutParams(-1, -1))
        box.setOnFocusChangeListener { v, f ->
            ring.animate().alpha(if (f) 1f else 0f).setDuration(140).start()
            v.animate().scaleX(if (f) 1.1f else 1f).scaleY(if (f) 1.1f else 1f).setDuration(160).start()
            if (f) { focusKey = key; v.elevation = dp(24).toFloat(); v.setOutlineAmbientShadowColor(accentInt); v.setOutlineSpotShadowColor(accentInt) } else v.elevation = 0f
        }
        box.setOnClickListener { if (editMode) itemMenu(item, row) else Launcher.launch(this, item.pkg) }
        box.setOnLongClickListener { itemMenu(item, row); true }
        tiles[key] = box
        box.layoutParams = if (cfg.layout == "grid") GridLayout.LayoutParams().apply { width = w; height = h }
            else LinearLayout.LayoutParams(w, h)
        return box
    }

    private fun labelView(text: String) = TextView(this).apply {
        this.text = text
        setTextColor(parseColor(cfg.textColor)); textSize = cfg.textSize.toFloat(); typeface = typefaceFor(cfg.font)
        maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; gravity = Gravity.CENTER
        setShadowLayer(6f, 0f, 1f, Color.BLACK)
    }
    // ---------- menus ----------

    private fun menu(title: String, entries: List<Pair<String, () -> Unit>>) {
        AlertDialog.Builder(this).setTitle(title)
            .setItems(entries.map { it.first }.toTypedArray()) { _, i -> entries[i].second() }.show()
    }

    private fun itemMenu(item: Item, row: Row?) {
        val label = item.label ?: apps[item.pkg]?.label ?: item.pkg
        val e = mutableListOf<Pair<String, () -> Unit>>()
        e += "Open" to { Launcher.launch(this, item.pkg); Unit }
        if (row != null) {
            val idx = row.items.indexOf(item)
            if (idx > 0) e += "Move left" to { row.items.removeAt(idx); row.items.add(idx - 1, item); save() }
            if (idx < row.items.size - 1) e += "Move right" to { row.items.removeAt(idx); row.items.add(idx + 1, item); save() }
            if (cfg.rows.size > 1) e += "Move to another row..." to { chooseRow("Move to row", row) { target ->
                row.items.remove(item); target.items.add(item); save() } }
            e += "Remove from row" to { row.items.remove(item); save() }
        } else {
            e += "Add to row..." to { chooseRow("Add to row", null) { target -> target.items.add(item); save() } }
        }
        e += "Rename..." to { askText("Label", label) { v -> applyToAll(item.pkg) { it.label = v.ifBlank { null } } } }
        e += "Custom icon image..." to { chooseImage("Pick icon") { p -> applyToAll(item.pkg) { it.iconPath = p } } }
        if (item.iconPath != null || item.label != null) e += "Reset icon and name" to { applyToAll(item.pkg) { it.iconPath = null; it.label = null } }
        e += "Hide app" to { cfg.hidden.add(item.pkg); cfg.rows.forEach { r -> r.items.removeAll { it.pkg == item.pkg } }; save() }
        e += "Set as boot app" to { Store.setBootApp(this, item.pkg); build() }
        menu(label, e)
    }

    // Custom label/icon apply to the app everywhere it appears; all-apps tiles are transient Items.
    private fun applyToAll(pkg: String, change: (Item) -> Unit) {
        var found = false
        cfg.rows.forEach { r -> r.items.filter { it.pkg == pkg }.forEach { change(it); found = true } }
        if (!found) {
            val fav = cfg.rows.firstOrNull() ?: Row(ConfigStore.newRowId(), "Favorites").also { cfg.rows.add(it) }
            fav.items.add(Item(pkg).also(change))
        }
        clearBitmapCache(); save()
    }

    private fun chooseRow(title: String, exclude: Row?, onPick: (Row) -> Unit) {
        val opts = cfg.rows.filter { it !== exclude }
        if (opts.isEmpty()) { Toast.makeText(this, "Create a row first (Edit > + Row)", Toast.LENGTH_SHORT).show(); return }
        menu(title, opts.map { r -> r.name to { onPick(r) } })
    }

    private fun rowMenu(row: Row) {
        val idx = cfg.rows.indexOf(row)
        val e = mutableListOf<Pair<String, () -> Unit>>()
        e += "Add apps..." to { addAppsDialog(row) }
        e += "Rename row..." to { askText("Row name", row.name) { v -> if (v.isNotBlank()) { row.name = v; save() } } }
        if (idx > 0) e += "Move row up" to { cfg.rows.removeAt(idx); cfg.rows.add(idx - 1, row); save() }
        if (idx < cfg.rows.size - 1) e += "Move row down" to { cfg.rows.removeAt(idx); cfg.rows.add(idx + 1, row); save() }
        e += "New row..." to { newRow() }
        e += "Delete row" to { cfg.rows.remove(row); save() }
        menu(row.name, e)
    }

    private fun newRow() = askText("New row name", "") { v ->
        if (v.isNotBlank()) { cfg.rows.add(Row(ConfigStore.newRowId(), v)); save() }
    }

    private fun addAppsDialog(row: Row) {
        val candidates = apps.values.filter { a -> row.items.none { it.pkg == a.pkg } }
        val checked = BooleanArray(candidates.size)
        AlertDialog.Builder(this).setTitle("Add apps to ${row.name}")
            .setMultiChoiceItems(candidates.map { it.label }.toTypedArray(), checked) { _, i, c -> checked[i] = c }
            .setPositiveButton("Add") { _, _ ->
                candidates.forEachIndexed { i, a -> if (checked[i]) { row.items.add(Item(a.pkg)); cfg.hidden.remove(a.pkg) } }
                save()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun pickBootApp() {
        val list = apps.values.sortedBy { it.label.lowercase() }
        AlertDialog.Builder(this).setTitle("Launch on boot")
            .setItems((listOf("None") + list.map { it.label }).toTypedArray()) { _, i ->
                Store.setBootApp(this, if (i == 0) null else list[i - 1].pkg); build()
            }.show()
    }

    // ---------- weather ----------

    private fun refreshWeather() {
        if (!cfg.showWeather || cfg.city.isBlank()) return
        Thread {
            val t = Weather.current(cfg)
            if (t != null) runOnUiThread {
                weatherText = t
                root.findViewWithTag<TextView>("weather")?.text = "$t · ${cfg.city}"
            }
        }.start()
    }
}
