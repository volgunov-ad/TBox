package vad.dashing.a10camprobe

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Environment
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var button: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(36, 28, 36, 28)
        }
        root.addView(TextView(this).apply {
            text = "Проба камер A10"
            textSize = 28f
            setTextColor(Color.BLACK)
        })
        root.addView(TextView(this).apply {
            text = "Машина стоит, зажигание включено. Нажмите кнопку. " +
                "Штатный AVM на короткое время закроется и откроется снова. " +
                "Когда появится путь к файлу, пришлите этот файл и картинки из той же папки."
            textSize = 18f
            setTextColor(Color.DKGRAY)
            setPadding(0, 16, 0, 16)
        })
        button = Button(this).apply {
            text = "Снять отчёт"
            textSize = 22f
            setOnClickListener { startProbe() }
        }
        status = TextView(this).apply {
            text = "Отчёт ещё не снимался."
            textSize = 18f
            setTextColor(Color.BLACK)
            setPadding(0, 16, 0, 0)
        }
        root.addView(button)
        val scroll = ScrollView(this)
        scroll.addView(status)
        root.addView(scroll)
        setContentView(root)
    }

    private fun startProbe() {
        button.isEnabled = false
        status.text = "Идёт проба. Не выключайте зажигание."
        worker.execute {
            val text = runCatching { runProbe() }.getOrElse { error ->
                "Проба не выполнена: ${error.javaClass.simpleName}: ${error.message}"
            }
            runOnUiThread {
                status.text = text
                button.isEnabled = true
            }
        }
    }

    private fun runProbe(): String {
        val probe = File(filesDir, "a10_cam_probe")
        assets.open("a10_cam_probe").use { input ->
            probe.outputStream().use { output -> input.copyTo(output) }
        }
        probe.setExecutable(true, false)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "a10-cam-probe-$stamp")
        val report = File(dir, "report.txt")
        val cmd = "mkdir -p ${dir.absolutePath} && chmod 755 ${probe.absolutePath} && " +
            "${probe.absolutePath} ${report.absolutePath} ${dir.absolutePath} && " +
            "chmod -R 666 ${dir.absolutePath} && chmod 777 ${dir.absolutePath}"
        if (!RootShell.portOpen()) {
            return "На ГУ не включён локальный ADB. Отчёт снять нельзя."
        }
        val output = RootShell.open(File(filesDir, "adb-keys")).use { shell ->
            shell.root(cmd)
        }
        val body = if (report.isFile) report.readText() else output.ifBlank { "файл отчёта не создан" }
        return if (report.isFile) {
            "Готово. Пришлите папку:\n${dir.absolutePath}\n\n$body"
        } else {
            "Проба не создала отчёт.\n${dir.absolutePath}\n\n$body"
        }
    }
}
