package com.tvhome.launcher

import android.accessibilityservice.AccessibilityService
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class KeyService : AccessibilityService() {

    companion object {
        // Set by RemapActivity while it waits for a button press.
        @Volatile var learnListener: ((Int) -> Unit)? = null
        @Volatile var running = false
    }

    override fun onServiceConnected() {
        running = true
        Store.launchBootAppOnce(this)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        running = false
        return super.onUnbind(intent)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code in protectedKeys) return false

        val learn = learnListener
        if (learn != null) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) learn(code)
            return true
        }

        if (code == KeyEvent.KEYCODE_HOME && Store.mappings(this)[code] == null) {
            if (!Store.interceptHome(this)) return false
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                startActivity(android.content.Intent(this, MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            }
            return true
        }

        val pkg = Store.mappings(this)[code] ?: return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) Launcher.launch(this, pkg)
        return true
    }

    private var lastRedirect = 0L

    // Home can't be intercepted as a key on Fire OS, so bounce Amazon's launcher to ours instead.
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (event.packageName != "com.amazon.tv.launcher" || !Store.interceptHome(this)) return
        // Amazon's Settings/Quick Settings live in the same package: only bounce the real Home screen,
        // and never right after we launched something ourselves.
        if (event.className?.contains("HomeActivity") != true) return
        if (android.os.SystemClock.elapsedRealtime() - Launcher.lastLaunch < 3000) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastRedirect < 1000) return
        lastRedirect = now
        val app = Store.homeApp(this)
        if (app != null && Launcher.launch(this, app)) return
        startActivity(android.content.Intent(this, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }
    override fun onInterrupt() {}
}
