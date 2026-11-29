package com.tvhome.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.io.File
import java.net.URL
import java.util.concurrent.Executors

object Perms {
    const val CODE = 77
    var pending: ((Boolean) -> Unit)? = null

    // Activities forward onRequestPermissionsResult here.
    fun onResult(code: Int, results: IntArray) {
        if (code != CODE) return
        val cb = pending; pending = null
        cb?.invoke(results.isNotEmpty() && results[0] == PackageManager.PERMISSION_GRANTED)
    }
}

private val ui = Handler(Looper.getMainLooper())
private val pool = Executors.newFixedThreadPool(3)
private val thumbs = LruCache<String, Bitmap>(80)

fun Activity.withStorage(cb: (Boolean) -> Unit) {
    val perm = android.Manifest.permission.READ_EXTERNAL_STORAGE
    if (Build.VERSION.SDK_INT < 23 || checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) cb(true)
    else { Perms.pending = cb; requestPermissions(arrayOf(perm), Perms.CODE) }
}

// Gallery-style picker: images from the app folder and from anywhere on the TV, plus download from URL.
fun Activity.chooseImage(title: String, onPick: (String?) -> Unit) = withStorage { granted -> showImagePicker(title, granted, onPick) }

private fun Activity.collectImages(granted: Boolean): List<String> {
    val own = ConfigStore.imagesDir(this).listFiles { f -> f.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp") }
        ?.sortedByDescending { it.lastModified() }?.map { it.absolutePath } ?: emptyList()
    val shared = ArrayList<String>()
    if (granted) try {
        contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media.DATA),
            null, null, MediaStore.Images.Media.DATE_ADDED + " DESC")?.use { c ->
            while (c.moveToNext() && shared.size < 400) c.getString(0)?.let { if (File(it).length() > 2048) shared.add(it) }
        }
    } catch (e: Exception) { }
    return (own + shared).distinct()
}

private fun Activity.showImagePicker(title: String, granted: Boolean, onPick: (String?) -> Unit) {
    val images = collectImages(granted)
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), 0) }
    lateinit var dialog: AlertDialog

    fun finish(path: String) {
        Toast.makeText(this, "Importing...", Toast.LENGTH_SHORT).show()
        pool.execute {
            val dir = ConfigStore.imagesDir(this)
            val result = try {
                if (File(path).parentFile == dir) path else {
                    val dest = File(dir, "img_${System.currentTimeMillis()}.${File(path).extension.ifBlank { "jpg" }}")
                    File(path).copyTo(dest, true); dest.absolutePath
                }
            } catch (e: Exception) { null }
            ui.post { if (result != null) onPick(result) else Toast.makeText(this, "Could not read image", Toast.LENGTH_SHORT).show() }
        }
    }

    val hint = if (!granted) "Storage permission denied - only the app's own images folder is shown."
        else if (images.isEmpty()) "No images found on this TV. Use Download from URL, or put images in:\n${ConfigStore.imagesDir(this).absolutePath}"
        else "${images.size} images"
    box.addView(TextView(this).apply { text = hint; setTextColor(Color.LTGRAY); textSize = 13f; setPadding(0, 0, 0, dp(8)) })

    val grid = GridView(this).apply {
        numColumns = 4; horizontalSpacing = dp(8); verticalSpacing = dp(8)
        adapter = object : BaseAdapter() {
            override fun getCount() = images.size
            override fun getItem(p: Int) = images[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, v: View?, parent: ViewGroup): View {
                val path = images[p]
                val iv = (v as? ImageView) ?: ImageView(this@showImagePicker).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.parseColor("#22FFFFFF"))
                    layoutParams = AbsListView.LayoutParams(-1, dp(110))
                }
                iv.tag = path
                val cached = thumbs.get(path)
                if (cached != null) iv.setImageBitmap(cached) else {
                    iv.setImageBitmap(null)
                    pool.execute {
                        val bmp = decodeSampled(path, 360)
                        if (bmp != null) { thumbs.put(path, bmp); ui.post { if (iv.tag == path) iv.setImageBitmap(bmp) } }
                    }
                }
                return iv
            }
        }
        setOnItemClickListener { _, _, p, _ -> dialog.dismiss(); finish(images[p]) }
    }
    box.addView(grid, LinearLayout.LayoutParams(-1, dp(360)))

    dialog = AlertDialog.Builder(this).setTitle(title).setView(box)
        .setNeutralButton("Download from URL") { _, _ -> downloadFromUrl(onPick) }
        .setNegativeButton("Cancel", null).create()
    dialog.show()
    dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.8).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
}

private fun Activity.downloadFromUrl(onPick: (String?) -> Unit) = askText("Image URL (https://...)", "https://") { url ->
    Toast.makeText(this, "Downloading...", Toast.LENGTH_SHORT).show()
    pool.execute {
        val result = try {
            val dest = File(ConfigStore.imagesDir(this), "dl_${System.currentTimeMillis()}.jpg")
            URL(url).openStream().use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(dest.absolutePath, bounds)
            if (bounds.outWidth <= 0) { dest.delete(); null } else dest.absolutePath
        } catch (e: Exception) { null }
        ui.post { if (result != null) onPick(result) else Toast.makeText(this, "Download failed", Toast.LENGTH_SHORT).show() }
    }
}
