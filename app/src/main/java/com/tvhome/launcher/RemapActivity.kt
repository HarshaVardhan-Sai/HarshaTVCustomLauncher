package com.tvhome.launcher

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.widget.*

class RemapActivity : Activity() {

    private lateinit var prompt: TextView
    private lateinit var list: ListView
    private var keys: List<Int> = emptyList()
    private var apps: List<AppInfo> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#101418"))
            setPadding(64, 48, 64, 32)
        }
        prompt = TextView(this).apply { setTextColor(Color.WHITE); textSize = 22f }
        val hint = TextView(this).apply {
            setTextColor(Color.LTGRAY)
            text = "Press any remote button to map it. Select an existing mapping below to delete it.\n" +
                "D-pad, OK and Back cannot be remapped."
        }
        list = ListView(this).apply {
            setOnItemClickListener { _, _, pos, _ ->
                Store.setMapping(this@RemapActivity, keys[pos], null); refreshList()
            }
        }
        root.addView(prompt); root.addView(hint); root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        apps = Launcher.installedApps(this)
    }

    override fun onResume() {
        super.onResume()
        prompt.text = "Waiting for a button press..."
        // Service sees keys the activity never receives (media keys, app shortcut buttons).
        KeyService.learnListener = { code -> runOnUiThread { onKeyCaptured(code) } }
        refreshList()
    }

    override fun onPause() {
        super.onPause()
        KeyService.learnListener = null
    }

    // Fallback when the accessibility service is off: only keys delivered to the app are seen.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (KeyService.running || keyCode in protectedKeys || keyCode == KeyEvent.KEYCODE_HOME) {
            return super.onKeyDown(keyCode, event)
        }
        onKeyCaptured(keyCode)
        return true
    }

    private fun onKeyCaptured(code: Int) {
        if (isFinishing) return
        KeyService.learnListener = null
        val name = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
        AlertDialog.Builder(this).setTitle("Button: $name ($code) - open which app?")
            .setItems(apps.map { it.label }.toTypedArray()) { _, i ->
                Store.setMapping(this, code, apps[i].pkg); refreshList(); rearm()
            }
            .setOnCancelListener { rearm() }
            .show()
    }

    private fun rearm() {
        KeyService.learnListener = { code -> runOnUiThread { onKeyCaptured(code) } }
    }

    private fun refreshList() {
        val m = Store.mappings(this)
        keys = m.keys.toList()
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, keys.map {
            KeyEvent.keyCodeToString(it).removePrefix("KEYCODE_") + "  ->  " + Launcher.label(this, m[it]!!)
        })
        if (!KeyService.running) prompt.text = "Key service is OFF - only some buttons can be detected"
    }
}
