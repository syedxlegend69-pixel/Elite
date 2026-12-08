package com.ffbooster
import android.content.Context

object P { fun sp(c: Context) = c.getSharedPreferences("p", 0) }

object Booster {
    val FF = listOf("com.dts.freefireth", "com.dts.freefiremax")
    @Volatile var boosted = false
    private val KEYS = listOf(
        "global:window_animation_scale", "global:transition_animation_scale", "global:animator_duration_scale",
        "global:low_power", "global:adaptive_battery_management_enabled",
        "system:min_refresh_rate", "system:peak_refresh_rate", "global:zen_mode")

    // Which Free Fire build is on screen right now.
    fun foreground(): String? {
        val o = Sh.run("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'")
        return FF.firstOrNull { o.contains(it) }
    }

    // level: 0 Balanced, 1 Performance, 2 Extreme
    fun apply(c: Context, pkg: String, level: Int, killBg: Boolean) {
        if (!boosted) {   // remember exact original values so Restore is lossless
            val e = P.sp(c).edit()
            KEYS.forEach { val (ns, k) = it.split(":"); e.putString("o_$k", Sh.run("settings get $ns $k").trim()) }
            e.apply()
        }
        val a = if (level >= 2) "0" else "0.5"
        val cmds = mutableListOf(
            "cmd game mode performance $pkg",
            "settings put global low_power 0",
            "dumpsys deviceidle whitelist +$pkg",
            "am set-standby-bucket $pkg active",
            "device_config put activity_manager max_phantom_processes 2147483647")
        if (level >= 1) cmds += listOf(
            "settings put global window_animation_scale $a", "settings put global transition_animation_scale $a",
            "settings put global animator_duration_scale $a",
            "cmd notification set_dnd priority",
            "settings put global adaptive_battery_management_enabled 0",
            "cmd power set-fixed-performance-mode-enabled true",
            "cmd wifi force-low-latency-mode enabled", "cmd wifi force-hi-perf-mode enabled",
            "am kill-all")
        cmds.forEach { Sh.run(it) }
        if (level >= 2) refresh(c, true)
        if (level >= 1 && killBg) killBackground(c)
        boosted = true
    }

    fun refresh(c: Context, lock: Boolean) {
        if (lock) {
            val hz = Sh.run("dumpsys display | grep -o 'fps=[0-9]*' | cut -d= -f2 | sort -n | tail -1").trim()
            if (hz.toIntOrNull() != null) { Sh.run("settings put system peak_refresh_rate $hz"); Sh.run("settings put system min_refresh_rate $hz") }
        } else listOf("system:min_refresh_rate", "system:peak_refresh_rate").forEach { putBack(c, it) }
    }

    private fun putBack(c: Context, spec: String) {
        val (ns, k) = spec.split(":"); val v = P.sp(c).getString("o_$k", "") ?: ""
        Sh.run(if (v.isBlank() || v == "null") "settings delete $ns $k" else "settings put $ns $k $v")
    }

    fun restore(c: Context) {
        KEYS.filter { !it.endsWith("zen_mode") }.forEach { putBack(c, it) }
        if ((P.sp(c).getString("o_zen_mode", "0") ?: "0") == "0") Sh.run("cmd notification set_dnd off")
        Sh.run("cmd power set-fixed-performance-mode-enabled false")
        Sh.run("cmd wifi force-low-latency-mode disabled"); Sh.run("cmd wifi force-hi-perf-mode disabled")
        FF.forEach { Sh.run("cmd game mode standard $it"); Sh.run("dumpsys deviceidle whitelist -$it") }
        boosted = false
    }

    // Stops third-party apps eating RAM/CPU, but keeps keyboard, launcher, dialer, SMS, Shizuku and this app.
    private fun killBackground(c: Context) {
        val ime = Sh.run("settings get secure default_input_method").trim().substringBefore("/")
        val home = Sh.run("cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN")
            .lines().lastOrNull { it.contains("/") }?.trim()?.substringBefore("/") ?: ""
        val sms = Sh.run("settings get secure sms_default_application").trim()
        val dial = Sh.run("settings get secure dialer_default_application").trim()
        val keep = setOf(c.packageName, "moe.shizuku.privileged.api", ime, home, sms, dial) + FF
        Sh.run("pm list packages -3").lines().map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() && it !in keep }.forEach { Sh.run("am force-stop $it") }
    }

    // Real FPS: presented-frame timestamps from SurfaceFlinger for the game's layer.
    fun fps(pkg: String): Int {
        val layers = Sh.run("dumpsys SurfaceFlinger --list").lines()
        val layer = layers.firstOrNull { it.contains(pkg) && it.contains("SurfaceView") } ?: layers.firstOrNull { it.contains(pkg) } ?: return -1
        val ts = Sh.run("dumpsys SurfaceFlinger --latency '${layer.trim()}'").lines().drop(1)
            .mapNotNull { it.trim().split(Regex("\\s+")).getOrNull(1)?.toLongOrNull() }
            .filter { it > 0 && it < Long.MAX_VALUE / 2 }
        if (ts.isEmpty()) return -1
        val last = ts.max()
        return ts.count { it > last - 1_000_000_000L }
    }
}
