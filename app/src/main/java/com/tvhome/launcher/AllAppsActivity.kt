package com.tvhome.launcher

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*

class AllAppsActivity : Activity() {

    private lateinit var cfg: Cfg
    private lateinit var grid: GridView
    private var apps: List<AppInfo> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this)
        cfg = ConfigStore.get(this)
        root.background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(parseColor(cfg.bg1), parseColor(cfg.bg2)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(40), dp(24), dp(40), 0) }
        col.addView(TextView(this).apply {
            text = "All apps  -  press and hold an app to add it to a row, rename, or hide it"
            setTextColor(parseColor(cfg.textColor)); textSize = 18f; typeface = typefaceFor(cfg.font)
            setPadding(dp(8), 0, 0, dp(12))
        })
        grid = GridView(this).apply {
            numColumns = cfg.columns.coerceIn(3, 6)
            horizontalSpacing = dp(cfg.spacing); verticalSpacing = dp(cfg.spacing)
            clipToPadding = false; setPadding(dp(8), dp(8), dp(8), dp(24))
            selector = GradientDrawable().apply { cornerRadius = dp(cfg.radius + 4).toFloat(); setColor(Color.parseColor("#33FFFFFF")); setStroke(dp(3), parseColor(cfg.accent)) }; setDrawSelectorOnTop(true)
            setOnItemClickListener { _, _, p, _ -> Launcher.launch(this@AllAppsActivity, apps[p].pkg) }
            setOnItemLongClickListener { _, _, p, _ -> appMenu(apps[p]); true }
        }
        col.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(col, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        cfg = ConfigStore.get(this)
        apps = Launcher.installedApps(this).filter { it.pkg !in cfg.hidden }
        grid.adapter = Adapter()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results); Perms.onResult(code, results)
    }

    private fun custom(pkg: String): Item? = cfg.rows.flatMap { it.items }.firstOrNull { it.pkg == pkg && (it.label != null || it.iconPath != null) }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = apps.size
        override fun getItem(p: Int) = apps[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, convert: View?, parent: ViewGroup): View {
            val a = apps[p]
            val bg = GradientDrawable().apply { cornerRadius = dp(cfg.radius).toFloat(); setColor(parseColor(cfg.tileColor)) }
            val box = LinearLayout(this@AllAppsActivity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(dp(6), dp(6), dp(6), dp(6)); background = bg
                layoutParams = AbsListView.LayoutParams(-1, dp(cfg.tileH * 3))
            }
            val size = (dp(cfg.tileH * 3) * 0.5).toInt()
            val c = custom(a.pkg)
            val icon = ImageView(this@AllAppsActivity)
            val bmp = c?.iconPath?.let { loadBitmap(it, size) }
            if (bmp != null) icon.setImageBitmap(bmp) else icon.setImageDrawable(packageManager.getApplicationIcon(a.pkg))
            box.addView(icon, LinearLayout.LayoutParams(size, size))
            box.addView(TextView(this@AllAppsActivity).apply {
                text = c?.label ?: a.label; setTextColor(parseColor(cfg.textColor)); textSize = (cfg.textSize + 4).toFloat()
                typeface = typefaceFor(cfg.font); maxLines = 1; gravity = Gravity.CENTER
                ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, dp(4), 0, 0)
            })
            return box
        }
    }

    private fun appMenu(a: AppInfo) {
        val rows = cfg.rows
        val e = mutableListOf<Pair<String, () -> Unit>>()
        e += "Open" to { Launcher.launch(this, a.pkg); Unit }
        rows.forEach { r ->
            val has = r.items.any { it.pkg == a.pkg }
            e += (if (has) "Remove from row: ${r.name}" else "Add to row: ${r.name}") to {
                if (has) r.items.removeAll { it.pkg == a.pkg } else r.items.add(Item(a.pkg))
                ConfigStore.save(this)
                Toast.makeText(this, if (has) "Removed" else "Added", Toast.LENGTH_SHORT).show()
            }
        }
        e += "Rename..." to { askText("Label", a.label) { v -> edit(a.pkg) { it.label = v.ifBlank { null } } } }
        e += "Custom icon image..." to { chooseImage("Pick icon") { p -> edit(a.pkg) { it.iconPath = p } } }
        e += "Hide app" to {
            cfg.hidden.add(a.pkg); rows.forEach { r -> r.items.removeAll { it.pkg == a.pkg } }
            ConfigStore.save(this); onResume()
        }
        e += "Set as boot app" to { Store.setBootApp(this, a.pkg) }
        AlertDialog.Builder(this).setTitle(a.label)
            .setItems(e.map { it.first }.toTypedArray()) { _, i -> e[i].second() }.show()
    }

    // Labels/icons live on row items, so an app not yet in a row is added to the first row.
    private fun edit(pkg: String, change: (Item) -> Unit) {
        var found = false
        cfg.rows.forEach { r -> r.items.filter { it.pkg == pkg }.forEach { change(it); found = true } }
        if (!found) {
            val row = cfg.rows.firstOrNull() ?: Row(ConfigStore.newRowId(), "Favorites").also { cfg.rows.add(it) }
            row.items.add(Item(pkg).also(change))
        }
        clearBitmapCache(); ConfigStore.save(this); onResume()
    }
}
