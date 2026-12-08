package com.ffbooster
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.io.*

// One persistent shell (ADB privileges via Shizuku): no process spawn per command = low overhead.
object Sh {
    fun ready() = try { Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED } catch (e: Throwable) { false }

    private fun spawn(a: Array<String>): Process {
        val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
        m.isAccessible = true
        return m.invoke(null, a, null, null) as Process
    }

    private var p: Process? = null
    private var w: BufferedWriter? = null
    private var r: BufferedReader? = null

    @Synchronized fun run(cmd: String): String = try {
        if (p?.isAlive != true) { val q = spawn(arrayOf("sh")); p = q; w = q.outputStream.bufferedWriter(); r = q.inputStream.bufferedReader() }
        w!!.write("( $cmd ) 2>&1; echo __END__\n"); w!!.flush()
        val sb = StringBuilder()
        while (true) { val l = r!!.readLine() ?: break; if (l == "__END__") break; sb.append(l).append('\n') }
        sb.toString()
    } catch (e: Throwable) { p?.destroy(); p = null; "ERR" }

    // Separate process for long jobs (AOT compile) so the live loop is never blocked.
    fun once(cmd: String): String = try {
        val q = spawn(arrayOf("sh", "-c", "$cmd 2>&1")); val o = q.inputStream.bufferedReader().readText(); q.waitFor(); o
    } catch (e: Throwable) { "ERR" }
}
