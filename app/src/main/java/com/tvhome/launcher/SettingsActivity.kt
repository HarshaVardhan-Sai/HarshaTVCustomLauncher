package com.tvhome.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.*

class SettingsActivity : Activity() {

    private class Entry(val title: String, val value: () -> String, val action: () -> Unit)

    private lateinit var cfg: Cfg
    private lateinit var list: ListView
    private var entries: List<Entry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = ConfigStore.get(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#101418")); setPadding(dp(48), dp(24), dp(48), dp(16))
        }
        root.addView(TextView(this).apply { text = "Home screen settings"; textSize = 26f; setTextColor(Color.WHITE) })
        list = ListView(this).apply {
            divider = null
            setOnItemClickListener { _, _, pos, _ -> entries[pos].action() }
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        entries = buildEntries()
        render()
    }

    private fun commit() { ConfigStore.save(this); clearBitmapCache(); render() }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results); Perms.onResult(code, results)
    }

    private fun render() {
        list.adapter = object : BaseAdapter() {
            override fun getCount() = entries.size
            override fun getItem(p: Int) = entries[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, v: View?, parent: ViewGroup): View {
                val e = entries[p]
                val row = LinearLayout(this@SettingsActivity).apply { setPadding(dp(16), dp(12), dp(16), dp(12)) }
                row.addView(TextView(this@SettingsActivity).apply { text = e.title; textSize = 18f; setTextColor(Color.WHITE) },
                    LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(TextView(this@SettingsActivity).apply { text = e.value(); textSize = 16f; setTextColor(Color.parseColor("#4FC3F7")) })
                return row
            }
        }
    }

    private fun onOff(b: Boolean) = if (b) "On" else "Off"

    private fun homeLabel() = when {
        !Store.interceptHome(this) -> "Amazon home (default)"
        Store.homeApp(this) != null -> Launcher.label(this, Store.homeApp(this)!!)
        else -> "This launcher"
    }

    private fun chooseSlideFolder() = withStorage { granted ->
        Thread {
            val folders = if (granted) Slideshow.folders(this) else emptyList()
            val own = ConfigStore.imagesDir(this).absolutePath
            runOnUiThread {
                val paths = listOf<String?>(Slideshow.TVWALL, null) + folders.map { it.first }.filter { it != Slideshow.TVWALL } + own
                val names = listOf("TVWall folder (Pictures/TVWall)", "All photos on this TV") +
                    folders.map { it.first }.filter { it != Slideshow.TVWALL }.map { f -> "${java.io.File(f).name} (${folders.first { it.first == f }.second})" } + "App images folder"
                AlertDialog.Builder(this).setTitle("Slideshow photos from")
                    .setItems(names.toTypedArray()) { _, i -> cfg.slideDir = paths[i]; commit() }.show()
            }
        }.start()
    }

    private fun chooseHome() {
        val opts = listOf("This launcher", "An app (e.g. JioTV+)...", "Amazon home (default)")
        pick("Home button opens", opts) {
            when (it) {
                0 -> { Store.setInterceptHome(this, true); Store.setHomeApp(this, null) }
                1 -> chooseApp("Home opens app", null) { pkg ->
                    if (pkg != null) { Store.setInterceptHome(this, true); Store.setHomeApp(this, pkg); render() }
                }
                else -> Store.setInterceptHome(this, false)
            }
        }
    }

    private fun chooseApp(title: String, noneLabel: String?, onPick: (String?) -> Unit) {
        val list = Launcher.installedApps(this)
        val names = (if (noneLabel != null) listOf(noneLabel) else emptyList()) + list.map { it.label }
        AlertDialog.Builder(this).setTitle(title).setItems(names.toTypedArray()) { _, i ->
            val idx = if (noneLabel != null) i - 1 else i
            onPick(if (idx < 0) null else list[idx].pkg)
        }.show()
    }

    private fun buildEntries(): List<Entry> = listOf(
        Entry("Home button opens", { homeLabel() }) { chooseHome() },
        Entry("Launch on boot", { Store.bootApp(this)?.let { Launcher.label(this, it) } ?: "Nothing" }) { chooseApp("Launch on boot", "Nothing") { Store.setBootApp(this, it); render() } },
        Entry("Layout style", { if (cfg.layout == "rows") "Horizontal rows" else "Grid" }) {
            pick("Layout style", listOf("Horizontal rows", "Grid")) { cfg.layout = if (it == 0) "rows" else "grid" }
        },
        Entry("Grid columns", { "${cfg.columns}" }) { number("Grid columns", listOf(3, 4, 5, 6, 7, 8, 10), "") { cfg.columns = it } },
        Entry("Tile width (rows mode)", { "${cfg.tileW} dp" }) { number("Tile width", listOf(100, 120, 150, 180, 220, 280, 340), " dp") { cfg.tileW = it } },
        Entry("Tile height", { "${cfg.tileH} dp" }) { number("Tile height", listOf(80, 100, 120, 150, 180, 220), " dp") { cfg.tileH = it } },
        Entry("Corner radius (0 = square)", { "${cfg.radius} dp" }) { number("Corner radius", listOf(0, 8, 16, 24, 32, 60), " dp") { cfg.radius = it } },
        Entry("Spacing", { "${cfg.spacing} dp" }) { number("Spacing", listOf(0, 6, 12, 18, 24, 32), " dp") { cfg.spacing = it } },
        Entry("Show app names", { onOff(cfg.showLabels) }) { cfg.showLabels = !cfg.showLabels; commit() },
        Entry("Text size", { "${cfg.textSize} sp" }) { number("Text size", listOf(10, 12, 14, 16, 18, 22, 26), " sp") { cfg.textSize = it } },
        Entry("Font", { cfg.font }) {
            val fonts = listOf("sans", "serif", "mono", "condensed", "casual")
            pick("Font", fonts) { cfg.font = fonts[it] }
        },
        Entry("Text color", { cfg.textColor }) { color("Text color") { cfg.textColor = it } },
        Entry("Accent follows wallpaper", { onOff(cfg.accentAuto) }) { cfg.accentAuto = !cfg.accentAuto; commit() },
        Entry("Accent / focus color", { cfg.accent }) { color("Accent color") { cfg.accent = it } },
        Entry("Tile color", { cfg.tileColor }) { color("Tile color") { cfg.tileColor = it } },
        Entry("Wallpaper type", { cfg.bgType }) {
            val t = listOf("color", "gradient", "image", "slideshow")
            pick("Wallpaper type", listOf("Solid color", "Gradient", "Image", "Slideshow of photos")) { cfg.bgType = t[it] }
        },
        Entry("Wallpaper color 1", { cfg.bg1 }) { color("Wallpaper color 1") { cfg.bg1 = it } },
        Entry("Wallpaper color 2 (gradient)", { cfg.bg2 }) { color("Wallpaper color 2") { cfg.bg2 = it } },
        Entry("Wallpaper image", { cfg.bgImage?.substringAfterLast('\\')?.substringAfterLast('/') ?: "none" }) {
            chooseImage("Wallpaper image") { cfg.bgImage = it; cfg.bgType = "image"; commit() }
        },
        Entry("Clock", { onOff(cfg.showClock) }) { cfg.showClock = !cfg.showClock; commit() },
        Entry("24-hour clock", { onOff(cfg.clock24) }) { cfg.clock24 = !cfg.clock24; commit() },
        Entry("Date", { onOff(cfg.showDate) }) { cfg.showDate = !cfg.showDate; commit() },
        Entry("Weather", { onOff(cfg.showWeather) }) { cfg.showWeather = !cfg.showWeather; commit() },
        Entry("Weather city", { cfg.city.ifBlank { "not set" } }) { setCity() },
        Entry("Temperature unit", { if (cfg.fahrenheit) "Fahrenheit" else "Celsius" }) { cfg.fahrenheit = !cfg.fahrenheit; commit() },
        Entry("Slideshow photos from", { cfg.slideDir?.let { if (it == Slideshow.TVWALL) "Pictures/TVWall" else java.io.File(it).name } ?: "All photos on TV" }) { chooseSlideFolder() },
        Entry("Slideshow interval", { "${cfg.slideSec} s" }) { number("Change photo every", listOf(5, 8, 10, 15, 30, 60), " s") { cfg.slideSec = it } },
        Entry("Photo fit", { when (cfg.slideFit) { "fill" -> "Always fill screen"; "fit" -> "Always show whole photo"; else -> "Auto (whole photo if portrait)" } }) {
            val v = listOf("auto", "fill", "fit")
            pick("Photo fit", listOf("Auto (whole photo if portrait)", "Always fill screen", "Always show whole photo")) { cfg.slideFit = v[it] }
        },
        Entry("Slideshow shuffle", { onOff(cfg.slideShuffle) }) { cfg.slideShuffle = !cfg.slideShuffle; commit() },
        Entry("Hidden apps", { "${cfg.hidden.size}" }) { manageHidden() },
        Entry("Backup layout to file", { "" }) {
            val f = ConfigStore.backup(this)
            Toast.makeText(this, "Saved: ${f.absolutePath}", Toast.LENGTH_LONG).show()
        },
        Entry("Restore layout from backup", { "" }) {
            val ok = ConfigStore.restore(this)
            if (ok) { cfg = ConfigStore.get(this); clearBitmapCache(); render() }
            Toast.makeText(this, if (ok) "Restored" else "No valid backup found", Toast.LENGTH_SHORT).show()
        },
        Entry("Reset everything to defaults", { "" }) {
            AlertDialog.Builder(this).setTitle("Reset all customizations?")
                .setPositiveButton("Reset") { _, _ -> ConfigStore.reset(this); cfg = ConfigStore.get(this); render() }
                .setNegativeButton("Cancel", null).show()
        },
        Entry("Accessibility settings (key service)", { if (KeyService.running) "Running" else "Off" }) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    )

    private fun pick(title: String, options: List<String>, apply: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setItems(options.toTypedArray()) { _, i -> apply(i); commit() }.show()
    }

    private fun number(title: String, opts: List<Int>, suffix: String, apply: (Int) -> Unit) =
        chooseNumber(title, opts, suffix) { apply(it); commit() }

    private fun color(title: String, apply: (String) -> Unit) = chooseColor(title) { apply(it); commit() }

    private fun setCity() = askText("City for weather", cfg.city) { name ->
        if (name.isBlank()) { cfg.city = ""; commit(); return@askText }
        Thread {
            val g = Weather.geocode(name)
            runOnUiThread {
                if (g == null) Toast.makeText(this, "City not found (or no internet)", Toast.LENGTH_SHORT).show()
                else { cfg.city = g.first; cfg.lat = g.second; cfg.lon = g.third; cfg.showWeather = true; commit() }
            }
        }.start()
    }

    private fun manageHidden() {
        val pkgs = cfg.hidden.toList()
        if (pkgs.isEmpty()) { Toast.makeText(this, "No hidden apps", Toast.LENGTH_SHORT).show(); return }
        val checked = BooleanArray(pkgs.size) { true }
        AlertDialog.Builder(this).setTitle("Checked = hidden; uncheck to restore")
            .setMultiChoiceItems(pkgs.map { Launcher.label(this, it) }.toTypedArray(), checked) { _, i, c -> checked[i] = c }
            .setPositiveButton("Apply") { _, _ ->
                pkgs.forEachIndexed { i, p -> if (!checked[i]) cfg.hidden.remove(p) }
                commit()
            }.setNegativeButton("Cancel", null).show()
    }
}
