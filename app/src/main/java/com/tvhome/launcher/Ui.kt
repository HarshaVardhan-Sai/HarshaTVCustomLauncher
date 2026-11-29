package com.tvhome.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.view.ViewGroup
import android.widget.EditText
import android.app.AlertDialog

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun parseColor(s: String, fallback: Int = Color.WHITE): Int = try { Color.parseColor(s) } catch (e: Exception) { fallback }

fun typefaceFor(name: String): Typeface = when (name) {
    "serif" -> Typeface.SERIF
    "mono" -> Typeface.MONOSPACE
    "condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    "casual" -> Typeface.create("casual", Typeface.NORMAL)
    else -> Typeface.SANS_SERIF
}

private val bitmapCache = HashMap<String, Bitmap?>()

fun decodeSampled(path: String, maxDim: Int): Bitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
} catch (e: Exception) { null }

fun loadBitmap(path: String, maxDim: Int): Bitmap? = bitmapCache.getOrPut("$path@$maxDim") { decodeSampled(path, maxDim) }

fun clearBitmapCache() = bitmapCache.clear()

val colorPresets = linkedMapOf(
    "White" to "#FFFFFF", "Black" to "#000000", "Midnight" to "#0B1020", "Navy" to "#1E3A5F",
    "Charcoal" to "#202124", "Purple" to "#4A148C", "Teal" to "#00796B", "Crimson" to "#B71C1C",
    "Orange" to "#E65100", "Sky blue" to "#4FC3F7", "Lime" to "#C0CA33", "Pink" to "#F06292",
    "Glass (translucent)" to "#33FFFFFF", "Dark glass" to "#66000000"
)

fun Context.chooseColor(title: String, onPick: (String) -> Unit) {
    val names = colorPresets.keys.toList() + "Custom hex (#RRGGBB or #AARRGGBB)..."
    AlertDialog.Builder(this).setTitle(title).setItems(names.toTypedArray()) { _, i ->
        if (i < colorPresets.size) onPick(colorPresets.values.toList()[i])
        else askText("Hex color", "#") { v ->
            try { Color.parseColor(v); onPick(v) } catch (e: Exception) { android.widget.Toast.makeText(this, "Invalid color", android.widget.Toast.LENGTH_SHORT).show() }
        }
    }.show()
}

fun Context.askText(title: String, initial: String, onOk: (String) -> Unit) {
    val input = EditText(this).apply {
        setText(initial); setSingleLine(); setSelection(initial.length)
        layoutParams = ViewGroup.LayoutParams(-1, -2)
    }
    AlertDialog.Builder(this).setTitle(title).setView(input)
        .setPositiveButton("OK") { _, _ -> onOk(input.text.toString().trim()) }
        .setNegativeButton("Cancel", null).show()
}

fun Context.chooseNumber(title: String, options: List<Int>, suffix: String, onPick: (Int) -> Unit) {
    AlertDialog.Builder(this).setTitle(title)
        .setItems(options.map { "$it$suffix" }.toTypedArray()) { _, i -> onPick(options[i]) }.show()
}

