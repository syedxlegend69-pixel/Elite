package com.ffbooster
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.*
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private lateinit var status: TextView
    private val seg = mutableListOf<TextView>()
    private fun dp(i: Int) = (i * resources.displayMetrics.density).toInt()
    private fun round(c: String, r: Int) = GradientDrawable().apply { setColor(Color.parseColor(c)); cornerRadius = dp(r).toFloat() }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun sp() = P.sp(this)

    private fun label(t: String, size: Float, c: String, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(Color.parseColor(c)); if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun button(t: String, primary: Boolean, a: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; stateListAnimator = null; setTextColor(Color.WHITE); textSize = 14f
        background = round(if (primary) "#FF5A1F" else "#2A2D3A", 12); setOnClickListener { a(); refresh() }
    }
    private fun card(vararg v: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)); background = round("#171921", 16)
        v.forEach { addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }) }
    }
    private fun toggle(t: String, key: String, def: Boolean) = Switch(this).apply {
        text = t; setTextColor(Color.WHITE); isChecked = sp().getBoolean(key, def)
        setOnCheckedChangeListener { _, b -> sp().edit().putBoolean(key, b).apply() }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = Color.parseColor("#0E0F13")
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(40), dp(18), dp(30)) }
        fun add(v: View) = col.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        add(label("FF BOOSTER", 26f, "#FFFFFF", true))
        status = label("", 13f, "#8A8FA3"); add(card(status))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Balanced", "Performance", "Extreme").forEachIndexed { i, t ->
            val v = TextView(this).apply {
                text = t; gravity = android.view.Gravity.CENTER; textSize = 13f; setPadding(0, dp(12), 0, dp(12))
                setOnClickListener { sp().edit().putInt("level", i).apply(); paint() }
            }
            seg.add(v); row.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        }
        add(card(label("Profile", 13f, "#8A8FA3"), row)); paint()
        add(card(toggle("Auto-boost when Free Fire opens", "auto", true), toggle("Stop background apps (Extreme/Perf.)", "kill", true), toggle("Show live FPS counter", "counter", true)))
        add(button("Start FF Booster", true) {
            if (!Sh.ready()) toast("Grant Shizuku first") else if (!Settings.canDrawOverlays(this)) toast("Allow overlay first")
            else startForegroundService(Intent(this, OverlayService::class.java))
        })
        add(button("Stop", false) { stopService(Intent(this, OverlayService::class.java)) })
        add(card(label("Setup", 13f, "#8A8FA3"),
            button("Grant Shizuku permission", false) { try { if (Shizuku.pingBinder()) Shizuku.requestPermission(0) else toast("Start Shizuku first") } catch (e: Throwable) { toast("Install and start Shizuku") } },
            button("Allow overlay permission", false) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) },
            button("AOT-compile game (faster, smoother)", false) {
                toast("Compiling in background, may take minutes")
                Thread {
                    Booster.FF.filter { try { packageManager.getPackageInfo(it, 0); true } catch (e: Exception) { false } }
                        .forEach { Sh.once("cmd package compile -m speed -f $it") }
                    runOnUiThread { toast("Compile finished") }
                }.start()
            }))
        add(card(label("Launch", 13f, "#8A8FA3"),
            button("Free Fire", false) { launch("com.dts.freefireth") }, button("Free Fire MAX", false) { launch("com.dts.freefiremax") }))
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0E0F13")); addView(col) })
    }

    private fun launch(p: String) { packageManager.getLaunchIntentForPackage(p)?.let { startActivity(it) } ?: toast("Not installed") }

    private fun paint() {
        val l = sp().getInt("level", 1)
        seg.forEachIndexed { i, v -> v.background = round(if (i == l) "#FF5A1F" else "#2A2D3A", 12); v.setTextColor(Color.WHITE) }
    }

    override fun onResume() { super.onResume(); refresh() }
    private fun refresh() {
        status.text = "Shizuku: ${if (Sh.ready()) "ready" else "not ready"}   •   Overlay: ${if (Settings.canDrawOverlays(this)) "allowed" else "not allowed"}   •   Service: ${if (OverlayService.running) "running" else "stopped"}"
    }
}
