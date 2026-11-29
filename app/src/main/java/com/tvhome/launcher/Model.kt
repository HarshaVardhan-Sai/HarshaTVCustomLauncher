package com.tvhome.launcher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Item(var pkg: String, var label: String? = null, var iconPath: String? = null)

class Row(var id: String, var name: String, val items: MutableList<Item> = mutableListOf())

class Cfg {
    var layout = "rows"            // rows | grid
    var columns = 6                // grid mode
    var tileW = 92                // dp, rows mode
    var tileH = 54                // dp
    var radius = 12                // dp
    var spacing = 10               // dp
    var showLabels = true
    var textSize = 10              // sp
    var font = "sans"              // sans | serif | mono | condensed | casual
    var textColor = "#FFFFFF"
    var accent = "#E53935"
    var tileColor = "#40FFFFFF"
    var bgType = "slideshow"       // color | gradient | image | slideshow
    var bg1 = "#0B1020"
    var bg2 = "#1E3A5F"
    var bgImage: String? = null
    var showClock = true
    var clock24 = true
    var showDate = true
    var showWeather = false
    var city = ""
    var lat = 0.0
    var lon = 0.0
    var fahrenheit = false
    var bannerImage: String? = null
    var allAppsIcon: String? = null
    var accentAuto = true          // accent follows the current wallpaper
    var settingsIcon: String? = null
    var bannerH = 220
    var bannerMode = "single"      // single | slideshow
    var slideDir: String? = Slideshow.TVWALL   // null = all photos on the TV
    var slideSec = 10
    var slideShuffle = true
    var slideFit = "auto"          // auto (portrait photos shown whole) | fill | fit
    val hidden = mutableSetOf<String>()
    val rows = mutableListOf<Row>()

    fun toJson(): JSONObject = JSONObject().apply {
        put("layout", layout); put("columns", columns); put("tileW", tileW); put("tileH", tileH)
        put("radius", radius); put("spacing", spacing); put("showLabels", showLabels)
        put("textSize", textSize); put("font", font); put("textColor", textColor)
        put("accent", accent); put("tileColor", tileColor); put("bgType", bgType)
        put("bg1", bg1); put("bg2", bg2); put("bgImage", bgImage ?: JSONObject.NULL)
        put("showClock", showClock); put("clock24", clock24); put("showDate", showDate)
        put("showWeather", showWeather); put("city", city); put("lat", lat); put("lon", lon)
        put("fahrenheit", fahrenheit); put("bannerImage", bannerImage ?: JSONObject.NULL); put("allAppsIcon", allAppsIcon ?: JSONObject.NULL); put("accentAuto", accentAuto); put("settingsIcon", settingsIcon ?: JSONObject.NULL); put("bannerH", bannerH)
        put("bannerMode", bannerMode); put("slideDir", slideDir ?: JSONObject.NULL); put("slideSec", slideSec); put("slideShuffle", slideShuffle); put("slideFit", slideFit)
        put("hidden", JSONArray(hidden.toList()))
        put("rows", JSONArray().apply {
            rows.forEach { r ->
                put(JSONObject().put("id", r.id).put("name", r.name).put("items", JSONArray().apply {
                    r.items.forEach { i ->
                        put(JSONObject().put("pkg", i.pkg)
                            .put("label", i.label ?: JSONObject.NULL)
                            .put("icon", i.iconPath ?: JSONObject.NULL))
                    }
                }))
            }
        })
    }

    companion object {
        fun fromJson(o: JSONObject): Cfg = Cfg().apply {
            layout = o.optString("layout", layout); columns = o.optInt("columns", columns)
            tileW = o.optInt("tileW", tileW); tileH = o.optInt("tileH", tileH)
            radius = o.optInt("radius", radius); spacing = o.optInt("spacing", spacing)
            showLabels = o.optBoolean("showLabels", showLabels); textSize = o.optInt("textSize", textSize)
            font = o.optString("font", font); textColor = o.optString("textColor", textColor)
            accent = o.optString("accent", accent); tileColor = o.optString("tileColor", tileColor)
            bgType = o.optString("bgType", bgType); bg1 = o.optString("bg1", bg1); bg2 = o.optString("bg2", bg2)
            bgImage = if (o.isNull("bgImage")) null else o.optString("bgImage")
            showClock = o.optBoolean("showClock", showClock); clock24 = o.optBoolean("clock24", clock24)
            showDate = o.optBoolean("showDate", showDate); showWeather = o.optBoolean("showWeather", showWeather)
            city = o.optString("city", city); lat = o.optDouble("lat", lat); lon = o.optDouble("lon", lon)
            fahrenheit = o.optBoolean("fahrenheit", fahrenheit); bannerH = o.optInt("bannerH", bannerH)
            bannerMode = o.optString("bannerMode", bannerMode); slideSec = o.optInt("slideSec", slideSec)
            slideShuffle = o.optBoolean("slideShuffle", slideShuffle); slideFit = o.optString("slideFit", slideFit)
            if (o.has("slideDir")) slideDir = if (o.isNull("slideDir")) null else o.optString("slideDir")
            bannerImage = if (o.isNull("bannerImage")) null else o.optString("bannerImage")
            allAppsIcon = if (o.isNull("allAppsIcon")) null else o.optString("allAppsIcon")
            accentAuto = o.optBoolean("accentAuto", true)
            settingsIcon = if (o.isNull("settingsIcon")) null else o.optString("settingsIcon")
            o.optJSONArray("hidden")?.let { a -> for (i in 0 until a.length()) hidden.add(a.getString(i)) }
            o.optJSONArray("rows")?.let { a ->
                for (i in 0 until a.length()) {
                    val r = a.getJSONObject(i)
                    val row = Row(r.getString("id"), r.getString("name"))
                    val its = r.optJSONArray("items")
                    if (its != null) for (j in 0 until its.length()) {
                        val it = its.getJSONObject(j)
                        row.items.add(Item(it.getString("pkg"),
                            if (it.isNull("label")) null else it.getString("label"),
                            if (it.isNull("icon")) null else it.getString("icon")))
                    }
                    rows.add(row)
                }
            }
        }
    }
}

object ConfigStore {
    private var cache: Cfg? = null

    private fun file(c: Context) = File(c.filesDir, "config.json")
    fun backupFile(c: Context) = File(c.getExternalFilesDir(null), "backup.json")
    fun imagesDir(c: Context) = (c.getExternalFilesDir("images") ?: File(c.filesDir, "images")).also { it.mkdirs() }

    // Shared copy that survives uninstall/reinstall (needs all-files access; silently skipped otherwise).
    val SHARED = File(android.os.Environment.getExternalStorageDirectory(), "TVLauncher/config.json")

    fun get(c: Context): Cfg {
        cache?.let { return it }
        val cfg = try { Cfg.fromJson(JSONObject(file(c).readText())) } catch (e: Exception) {
            try { Cfg.fromJson(JSONObject(SHARED.readText())) } catch (e2: Exception) { defaults() }
        }
        cache = cfg
        if (!SHARED.exists()) save(c)
        return cfg
    }

    fun save(c: Context) {
        val cfg = cache ?: return
        val json = cfg.toJson().toString(2)
        file(c).writeText(json)
        try { SHARED.parentFile?.mkdirs(); SHARED.writeText(json) } catch (e: Exception) { }
    }

    fun replace(c: Context, cfg: Cfg) { cache = cfg; save(c) }

    fun backup(c: Context): File = backupFile(c).also { it.writeText(get(c).toJson().toString(2)) }

    fun restore(c: Context): Boolean = try {
        replace(c, Cfg.fromJson(JSONObject(backupFile(c).readText()))); true
    } catch (e: Exception) { false }

    fun reset(c: Context) = replace(c, defaults())

    fun defaults() = Cfg().apply { rows.add(Row("fav", "Favorites")) }

    fun newRowId() = "r" + System.currentTimeMillis()
}
