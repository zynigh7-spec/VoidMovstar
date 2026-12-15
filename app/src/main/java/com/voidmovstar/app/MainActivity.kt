package com.voidmovstar.app

import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var store: ModuleStore
    private lateinit var prefs: android.content.SharedPreferences

    private lateinit var tabMenu: TextView
    private lateinit var tabSettings: TextView
    private lateinit var pageMenu: View
    private lateinit var pageSettings: View
    private lateinit var moduleContainer: LinearLayout
    private lateinit var tvCount: TextView
    private lateinit var logCard: View
    private lateinit var tvLog: TextView
    private lateinit var bannerImage: ImageView
    private lateinit var settingsList: LinearLayout
    private lateinit var tvAccess: TextView
    private lateinit var tvModuleCount: TextView

    private val logBuf = StringBuilder()

    private val pickZip = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { startPreview(it) }
    }

    private val pickBanner = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { saveBanner(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = ModuleStore(this)
        prefs = getSharedPreferences("settings", MODE_PRIVATE)
        bindViews()

        findViewById<Button>(R.id.btnAdd).setOnClickListener {
            pickZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
        }
        findViewById<Button>(R.id.btnBanner).setOnClickListener {
            pickBanner.launch("image/*")
        }
        tabMenu.setOnClickListener { showTab(true) }
        tabSettings.setOnClickListener { showTab(false) }

        showTab(true)
        loadBanner()
        buildSettings()
        refreshModules()
    }

    private fun bindViews() {
        tabMenu = findViewById(R.id.tabMenu)
        tabSettings = findViewById(R.id.tabSettings)
        pageMenu = findViewById(R.id.pageMenu)
        pageSettings = findViewById(R.id.pageSettings)
        moduleContainer = findViewById(R.id.moduleContainer)
        tvCount = findViewById(R.id.tvCount)
        logCard = findViewById(R.id.logCard)
        tvLog = findViewById(R.id.tvLog)
        bannerImage = findViewById(R.id.bannerImage)
        settingsList = findViewById(R.id.settingsList)
    }

    private fun showTab(menu: Boolean) {
        pageMenu.visibility = if (menu) View.VISIBLE else View.GONE
        pageSettings.visibility = if (menu) View.GONE else View.VISIBLE
        tabMenu.setTextColor(if (menu) Color.WHITE else GREY)
        tabSettings.setTextColor(if (menu) GREY else Color.WHITE)
        tabMenu.setBackgroundColor(if (menu) SEL_BG else Color.TRANSPARENT)
        tabSettings.setBackgroundColor(if (menu) Color.TRANSPARENT else SEL_BG)
    }

    // ---------- MODULE ----------

    private fun refreshModules() {
        val mods = store.list()
        if (::tvModuleCount.isInitialized) tvModuleCount.text = "${mods.size}"
        tvCount.text = "${mods.size} module terpasang"
        moduleContainer.removeAllViews()

        if (mods.isEmpty()) {
            moduleContainer.addView(TextView(this).apply {
                text = "Belum ada module. Tekan Tambah module."
                setTextColor(GREY)
                textSize = 13f
                setPadding(0, dp(8), 0, 0)
            })
            return
        }

        mods.forEach { m ->
            val v = layoutInflater.inflate(R.layout.item_module, moduleContainer, false)
            v.findViewById<TextView>(R.id.tvName).text = m.name
            v.findViewById<TextView>(R.id.tvMeta).text = "v${m.version} · oleh ${m.author}"
            v.findViewById<TextView>(R.id.tvDesc).text = m.desc
            val sw = v.findViewById<SwitchCompat>(R.id.toggle)
            sw.isChecked = m.enabled
            sw.setOnCheckedChangeListener { _, on -> toggleModule(m, on) }
            v.setOnLongClickListener {
                confirmRemove(m)
                true
            }
            moduleContainer.addView(v)
        }
    }

    private fun toggleModule(m: Module, on: Boolean) {
        store.setEnabled(m.id, on)
        m.enabled = on

        val script = File(m.dir, if (on) "apply.sh" else "revert.sh")
        if (!script.exists()) {
            appendLog("> ${m.name}: ${if (on) "aktif" else "nonaktif"} (tanpa skrip)")
            return
        }
        Thread {
            val msg = if (!SystemInfo.hasRoot()) {
                "> ${m.name}: status disimpan. skrip butuh root, belum dijalankan"
            } else {
                val (ok, out) = SystemInfo.runScript(script)
                "> ${m.name}: ${if (ok) "ok" else "gagal"} ${out.trim()}"
            }
            runOnUiThread { appendLog(msg) }
        }.start()
    }

    private fun confirmRemove(m: Module) {
        AlertDialog.Builder(this)
            .setTitle("Hapus ${m.name}?")
            .setMessage("Module dan statusnya akan dihapus dari aplikasi.")
            .setPositiveButton("Hapus") { _, _ ->
                store.remove(m)
                appendLog("> dihapus: ${m.id}")
                refreshModules()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun startPreview(uri: Uri) {
        clearLog()
        Thread {
            try {
                val p = store.preview(uri) { line -> runOnUiThread { appendLog(line) } }
                runOnUiThread { confirmInstall(p) }
            } catch (e: Exception) {
                runOnUiThread { appendLog("x gagal: ${e.message}") }
            }
        }.start()
    }

    private fun confirmInstall(p: Preview) {
        AlertDialog.Builder(this)
            .setTitle(p.name)
            .setMessage("v${p.version} · oleh ${p.author}\n\n${p.desc}\n\nPasang module ini?")
            .setPositiveButton("Pasang") { _, _ -> installAsync(p) }
            .setNegativeButton("Batal") { _, _ ->
                p.zip.delete()
                appendLog("> dibatalkan")
            }
            .setOnCancelListener { p.zip.delete() }
            .show()
    }

    private fun installAsync(p: Preview) {
        Thread {
            try {
                val m = store.install(p) { line -> runOnUiThread { appendLog(line) } }
                runOnUiThread {
                    appendLog("✓ ${m.name} terpasang")
                    refreshModules()
                }
            } catch (e: Exception) {
                p.zip.delete()
                runOnUiThread { appendLog("x gagal pasang: ${e.message}") }
            }
        }.start()
    }

    private fun appendLog(line: String) {
        logCard.visibility = View.VISIBLE
        logBuf.append(line).append('\n')
        tvLog.text = logBuf.toString()
    }

    private fun clearLog() {
        logBuf.setLength(0)
        tvLog.text = ""
    }

    // ---------- PENGATURAN ----------

    private fun buildSettings() {
        settingsList.removeAllViews()
        val deviceName = prefs.getString("device_name", null)?.takeIf { it.isNotBlank() } ?: Build.MODEL

        addRow("Nama perangkat", deviceName) { renameDevice() }
        addRow("Versi aplikasi", appVersion())
        addRow("Model", "${Build.MANUFACTURER} ${Build.MODEL}")
        addRow("CPU", SystemInfo.cpuName())
        addRow("RAM", SystemInfo.ramText(this))
        tvAccess = addRow("Akses", "memeriksa...")
        tvModuleCount = addRow("Module terpasang", "${store.list().size}")

        Thread {
            val level = SystemInfo.accessLevel(this)
            runOnUiThread { if (::tvAccess.isInitialized) tvAccess.text = level }
        }.start()
    }

    private fun addRow(label: String, value: String, onClick: (() -> Unit)? = null): TextView {
        val row = layoutInflater.inflate(R.layout.item_row, settingsList, false)
        row.findViewById<TextView>(R.id.rowLabel).text = label
        val tv = row.findViewById<TextView>(R.id.rowValue)
        tv.text = value
        if (onClick != null) row.setOnClickListener { onClick() }
        settingsList.addView(row)
        return tv
    }

    private fun renameDevice() {
        val input = EditText(this).apply {
            setText(prefs.getString("device_name", Build.MODEL))
            inputType = InputType.TYPE_CLASS_TEXT
            setTextColor(Color.WHITE)
        }
        AlertDialog.Builder(this)
            .setTitle("Nama perangkat")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                prefs.edit().putString("device_name", input.text.toString().trim()).apply()
                buildSettings()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun appVersion(): String =
        try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        } catch (e: Exception) {
            "?"
        }

    private fun saveBanner(uri: Uri) {
        try {
            contentResolver.openInputStream(uri)?.use { src ->
                File(filesDir, "banner.jpg").outputStream().use { src.copyTo(it) }
            }
            loadBanner()
        } catch (e: Exception) {
            Toast.makeText(this, "Banner gagal dimuat", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadBanner() {
        val f = File(filesDir, "banner.jpg")
        if (!f.exists()) return
        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
        BitmapFactory.decodeFile(f.absolutePath, opts)?.let { bannerImage.setImageBitmap(it) }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    companion object {
        private val GREY = Color.parseColor("#8A8A8A")
        private val SEL_BG = Color.parseColor("#1C1C1C")
    }
}
