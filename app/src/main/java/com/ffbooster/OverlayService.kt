package com.ffbooster
import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.*
import android.widget.*

class OverlayService : Service() {
    companion object { @Volatile var running = false }
    private lateinit var wm: WindowManager
    private lateinit var root: LinearLayout
    private lateinit var counter: TextView
    private lateinit var panel: LinearLayout
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var game = ""

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        if (running) return START_STICKY
        running = true
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("ff", "FF Booster", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "ff").setContentTitle("FF Booster is active")
            .setSmallIcon(android.R.drawable.ic_media_play).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        build(); loop()
        return START_STICKY
    }

    private fun bg(c: String, r: Float) = GradientDrawable().apply { setColor(Color.parseColor(c)); cornerRadius = r }

    private fun chip(t: String, lvl: Int) = TextView(this).apply {
        text = t; textSize = 12f; setTextColor(Color.WHITE); setPadding(26, 14, 26, 14); background = bg("#2A2D3A", 40f)
        setOnClickListener {
            P.sp(this@OverlayService).edit().putInt("level", lvl).apply()
            Thread { if (game.isNotEmpty()) Booster.apply(this@OverlayService, game, lvl, P.sp(this@OverlayService).getBoolean("kill", true)) }.start()
            Toast.makeText(this@OverlayService, "$t applied", Toast.LENGTH_SHORT).show()
        }
    }

    private fun build() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(26, 14, 26, 14); background = bg("#D90E0F13", 44f); visibility = View.GONE }
        counter = TextView(this).apply { setTextColor(Color.WHITE); textSize = 15f; typeface = Typeface.DEFAULT_BOLD; text = "-- FPS" }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(0, 12, 0, 0)
            listOf("Balanced" to 0, "Performance" to 1, "Extreme" to 2).forEach { (t, l) -> addView(chip(t, l), LinearLayout.LayoutParams(-1, -2).apply { topMargin = 8 }) }
            addView(TextView(this@OverlayService).apply { text = "Close"; textSize = 12f; setTextColor(Color.parseColor("#8A8FA3")); setPadding(26, 14, 26, 6); setOnClickListener { stopSelf() } })
        }
        root.addView(counter); root.addView(panel)
        val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = 24; y = 90 }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        counter.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (Math.abs(e.rawX - sx) > 12 || Math.abs(e.rawY - sy) > 12) moved = true
                    lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt(); wm.updateViewLayout(root, lp)
                }
                MotionEvent.ACTION_UP -> if (!moved) panel.visibility = if (panel.visibility == View.GONE) View.VISIBLE else View.GONE
            }
            true
        }
        wm.addView(root, lp)
    }

    private fun temp() = (registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0

    private fun loop() = Thread {
        var guard = false
        while (running) {
            val sp = P.sp(this)
            val g = Booster.foreground()
            if (g != null) {
                game = g; val lvl = sp.getInt("level", 1)
                if (!Booster.boosted && sp.getBoolean("auto", true)) Booster.apply(this, g, lvl, sp.getBoolean("kill", true))
                val fps = Booster.fps(g); val t = temp()
                // Thermal guard: release the refresh-rate lock when hot, re-lock when cooled down.
                if (lvl == 2 && Booster.boosted) {
                    if (t >= 44 && !guard) { Booster.refresh(this, false); guard = true }
                    else if (t <= 41 && guard) { Booster.refresh(this, true); guard = false }
                }
                ui.post {
                    root.visibility = if (sp.getBoolean("counter", true)) View.VISIBLE else View.GONE
                    counter.text = if (fps >= 0) "$fps FPS" else "-- FPS"
                    counter.setTextColor(Color.parseColor(if (fps >= 55) "#3DDC84" else if (fps >= 40) "#FFC857" else "#FF5A5A"))
                }
            } else {
                game = ""
                if (Booster.boosted) { Booster.restore(this); guard = false }
                ui.post { root.visibility = View.GONE; panel.visibility = View.GONE }
            }
            Thread.sleep(if (g != null) 1000 else 2000)
        }
    }.start()

    override fun onDestroy() {
        running = false
        if (::root.isInitialized) wm.removeView(root)
        val c = applicationContext
        Thread { if (Booster.boosted) Booster.restore(c) }.start()
        super.onDestroy()
    }
}
