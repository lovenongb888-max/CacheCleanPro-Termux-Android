package com.chujai888.cachecleanpro

import android.Manifest
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.provider.DocumentsContract
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.TimePicker
import android.app.TimePickerDialog
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import kotlin.concurrent.thread
import java.util.concurrent.TimeUnit
import java.util.Calendar

private object CleanupHistory {
    private const val PREFS = "cleanup_history"
    private const val KEY = "events"
    private const val MAX_EVENTS = 100
    fun add(context: Context, source: String, status: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = try { org.json.JSONArray(prefs.getString(KEY, "[]") ?: "[]") } catch (_: Exception) { org.json.JSONArray() }
        val next = org.json.JSONArray()
        next.put(org.json.JSONObject().put("time", System.currentTimeMillis()).put("source", source).put("status", status))
        for (i in 0 until minOf(old.length(), MAX_EVENTS - 1)) old.optJSONObject(i)?.let { next.put(it) }
        prefs.edit().putString(KEY, next.toString()).apply()
    }
    fun entries(context: Context): List<String> {
        val array = try { org.json.JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]") } catch (_: Exception) { org.json.JSONArray() }
        return (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            val time = item.optLong("time", 0L)
            if (time <= 0L) null else {
                val date = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm:ss", java.util.Locale("th", "TH")).format(java.util.Date(time))
                date + "\nประเภท: " + item.optString("source", "ไม่ทราบ") + "\nสถานะ: " + item.optString("status", "ไม่ทราบ")
            }
        }
    }
}

class MainActivity : android.app.Activity() {
    private lateinit var status: TextView
    private var pendingUninstallPackage: String? = null
    private val uninstallRequestCode = 4410
    private val residueFolderRequest = 4411
    private var residuePackageToClean: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        makeChannel()
        askNotificationPermission()

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 24, 28, 28)
            setBackgroundColor(0xFFEAF4FF.toInt())
        }
        val heading = TextView(this).apply {
            text = "CacheClean Pro"
            textSize = 27f
            setTextColor(0xFF0D47A1.toInt())
            gravity = Gravity.CENTER
        }
        val sub = TextView(this).apply {
            text = "ระบบจัดการแคชและไฟล์ชั่วคราว • ไม่มี Root"
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 24)
        }
        status = TextView(this).apply {
            text = "พร้อมใช้งาน\nแอปนี้ล้างได้เฉพาะแคชของตัวเอง"
            textSize = 16f
            setTextColor(0xFF174A3A.toInt())
            setPadding(14, 16, 14, 16)
            setBackgroundColor(0xFFD9F3E8.toInt())
        }
        page.addView(heading)
        page.addView(sub)
        page.addView(status, matchWrap())

        page.addView(makeButton("สแกนแคชของ CacheClean Pro") { scanOwnCache() })
        page.addView(makeButton("ล้างแคชของแอปนี้") { cleanOwnCache() })
        page.addView(makeButton("ค้นหา / ลบโฟลเดอร์แคชว่างในโฟลเดอร์ที่เลือก") { chooseJunkFolder() })
        page.addView(makeButton("ล้างไฟล์แคชผ่าน Termux") { cleanThroughTermux() })
        page.addView(makeButton("จัดการแคชแอปอื่นใน Android") { openStorageSettings() })
        page.addView(makeButton("จัดการแอป / ถอนการติดตั้งแอป") { showInstalledAppsForUninstall() })
        page.addView(makeButton("จัดการแคช Chrome") { openAppDetails("com.android.chrome") })
        page.addView(makeButton("จัดการแคช Samsung Internet") { openAppDetails("com.sec.android.app.sbrowser") })
        page.addView(makeButton("จัดการแคช Firefox") { openAppDetails("org.mozilla.firefox") })
        page.addView(makeButton("รายงานการล้างแคช") { showCleanupReport() })
        page.addView(makeButton("ตั้งค่าการทำงานอัตโนมัติ") { showScheduleSettings() })

        val footer = TextView(this).apply {
            text = "Dev By Chujai-888"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(0xFF54718F.toInt())
            setPadding(0, 28, 0, 18)
        }
        page.addView(footer)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(page)
        }
        // Android 15+ may draw edge-to-edge. Keep all content below the status bar
        // and above the navigation bar so the heading is never hidden.
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        setContentView(scroll)
        ViewCompat.requestApplyInsets(scroll)
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = 12 }

    private fun makeButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
            layoutParams = matchWrap().apply { topMargin = 7 }
        }

    private val junkFolderRequest = 4408

    private fun chooseJunkFolder() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), junkFolderRequest)
    }

    @Deprecated("Use Activity Result APIs in a future update")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            junkFolderRequest -> {
                if (resultCode != RESULT_OK) return
                val uri = data?.data ?: return
                try {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    getSharedPreferences("junk_scan", Context.MODE_PRIVATE).edit().putString("tree_uri", uri.toString()).apply()
                    scanEmptyFolders(uri)
                } catch (e: Exception) {
                    status.text = "เข้าถึงโฟลเดอร์ไม่สำเร็จ: " + e.message
                }
            }
            residueFolderRequest -> {
                val targetPackage = residuePackageToClean
                residuePackageToClean = null
                val treeUri = data?.data
                if (resultCode != RESULT_OK || treeUri == null || targetPackage == null) {
                    status.text = "ยกเลิกการตรวจหาไฟล์ตกค้าง"
                    return
                }
                try {
                    contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    findAndConfirmResidueFolder(treeUri, targetPackage)
                } catch (e: Exception) {
                    status.text = "เข้าถึงโฟลเดอร์ไม่สำเร็จ: " + e.message
                }
            }
            uninstallRequestCode -> {
                val targetPackage = pendingUninstallPackage
                pendingUninstallPackage = null
                if (targetPackage == null) return
                val stillInstalled = try {
                    packageManager.getApplicationInfo(targetPackage, 0); true
                } catch (_: PackageManager.NameNotFoundException) { false }
                  catch (_: Exception) { true }
                if (!stillInstalled) {
                    status.text = "ถอนการติดตั้งสำเร็จ: $targetPackage"
                    residuePackageToClean = targetPackage
                    AlertDialog.Builder(this).setTitle("ถอนการติดตั้งเสร็จแล้ว")
                        .setMessage("Android ลบข้อมูลส่วนตัวภายในแอปให้แล้ว\n\nต้องการตรวจหาโฟลเดอร์สื่อที่แอปทิ้งไว้ใน Android/media/$targetPackage หรือไม่? ระบบจะลบเฉพาะโฟลเดอร์ที่ชื่อตรงกับ Package ID นี้ และต้องให้คุณเลือกโฟลเดอร์ Android/media ก่อน")
                        .setNegativeButton("ไว้ภายหลัง", null)
                        .setPositiveButton("ตรวจหาไฟล์ตกค้าง") { _, _ -> chooseResidueParentFolder() }
                        .show()
                } else {
                    status.text = "แอปยังอยู่ในเครื่อง อาจยกเลิกหรือถอนการติดตั้งไม่สำเร็จ"
                    Toast.makeText(this, "ยังไม่พบการถอนการติดตั้ง", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun scanEmptyFolders(treeUri: Uri) {
        status.text = "กำลังค้นหาโฟลเดอร์ว่าง..."
        thread(name = "EmptyFolderScan") {
            val emptyFolders = mutableListOf<Pair<Uri, String>>()
            try {
                collectEmptyFolders(treeUri, DocumentsContract.getTreeDocumentId(treeUri), emptyFolders, 0)
                runOnUiThread {
                    if (emptyFolders.isEmpty()) {
                        status.text = "ไม่พบโฟลเดอร์ว่าง"
                        AlertDialog.Builder(this).setTitle("ไม่พบโฟลเดอร์ว่าง")
                            .setMessage("ไม่พบโฟลเดอร์ที่ไม่มีไฟล์หรือโฟลเดอร์ย่อยในตำแหน่งที่เลือก")
                            .setPositiveButton("ปิด", null).show()
                    } else {
                        val preview = emptyFolders.take(50).joinToString("\n") { "• " + it.second } +
                            if (emptyFolders.size > 50) "\n...และอีก " + (emptyFolders.size - 50) + " โฟลเดอร์" else ""
                        AlertDialog.Builder(this).setTitle("พบโฟลเดอร์ว่าง " + emptyFolders.size + " รายการ")
                            .setMessage(preview + "\n\nจะลบเฉพาะโฟลเดอร์ที่ตรวจสอบแล้วว่าไม่มีไฟล์และไม่มีโฟลเดอร์ย่อยเท่านั้น")
                            .setNegativeButton("ยกเลิก", null)
                            .setPositiveButton("ลบโฟลเดอร์ว่าง") { _, _ -> deleteEmptyFolders(emptyFolders) }
                            .show()
                        status.text = "พบโฟลเดอร์ว่าง " + emptyFolders.size + " รายการ รอการยืนยัน"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "ค้นหาโฟลเดอร์ว่างไม่สำเร็จ: " + e.message }
            }
        }
    }

    private fun collectEmptyFolders(treeUri: Uri, parentId: String, output: MutableList<Pair<Uri, String>>, depth: Int) {
        if (depth > 12 || output.size >= 2000) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val children = mutableListOf<Triple<String, String, Boolean>>()
            while (cursor.moveToNext()) {
                val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                if (idIndex < 0 || nameIndex < 0 || mimeIndex < 0) continue
                val id = cursor.getString(idIndex) ?: continue
                val name = cursor.getString(nameIndex) ?: "(ไม่มีชื่อ)"
                val isDirectory = cursor.getString(mimeIndex) == DocumentsContract.Document.MIME_TYPE_DIR
                children.add(Triple(id, name, isDirectory))
            }
            children.filter { it.third }.forEach { child ->
                collectEmptyFolders(treeUri, child.first, output, depth + 1)
                val childUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, child.first)
                val hasChildren = contentResolver.query(childUri, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.moveToFirst() } ?: true
                if (!hasChildren) {
                    output.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, child.first) to child.second)
                }
            }
        }
    }

    private fun deleteEmptyFolders(folders: List<Pair<Uri, String>>) {
        thread(name = "EmptyFolderDelete") {
            var deleted = 0
            var failed = 0
            folders.forEach { item ->
                try {
                    if (DocumentsContract.deleteDocument(contentResolver, item.first)) deleted++ else failed++
                } catch (_: Exception) { failed++ }
            }
            runOnUiThread {
                status.text = "ลบโฟลเดอร์ว่างสำเร็จ " + deleted + " รายการ"
                AlertDialog.Builder(this).setTitle("รายงานการลบโฟลเดอร์ว่าง")
                    .setMessage("ลบสำเร็จ: " + deleted + " โฟลเดอร์\nลบไม่สำเร็จ: " + failed + " โฟลเดอร์\n\nไม่มีการลบไฟล์ภายในโฟลเดอร์")
                    .setPositiveButton("ปิด", null).show()
            }
        }
    }

    private fun scanOwnCache() {
        val bytes = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        status.text = "พบแคชของแอปนี้ ${formatBytes(bytes)}\nไม่รวมแคชของแอปอื่นและเบราว์เซอร์"
    }

    private fun cleanOwnCache() {
        val before = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        val after = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val freed = (before - after).coerceAtLeast(0)
        CleanupHistory.add(this, "ล้างโดยผู้ใช้งาน", "สำเร็จ")
        status.text = "ล้างแคชของแอปนี้แล้ว\nคืนพื้นที่ประมาณ ${formatBytes(freed)}\nแนะนำให้รีสตาร์ตเครื่องเมื่อสะดวก"
        Toast.makeText(this, "ทำความสะอาดเสร็จแล้ว", Toast.LENGTH_SHORT).show()
        showCleanupDialog(freed)
    }

    private fun showScheduleSettings() {
        val prefs = getSharedPreferences("cleanup_schedule", Context.MODE_PRIVATE)
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 8) }
        val enabled = android.widget.Switch(this).apply { text = "เปิดใช้งานทำความสะอาดอัตโนมัติ"; isChecked = prefs.getBoolean("enabled", false) }
        panel.addView(enabled)
        panel.addView(TextView(this).apply { text = "เลือกวันทำงาน"; textSize = 16f })
        val names = listOf("อาทิตย์", "จันทร์", "อังคาร", "พุธ", "พฤหัสบดี", "ศุกร์", "เสาร์")
        val checks = mutableListOf<Pair<Int, CheckBox>>()
        val selected = prefs.getStringSet("days", setOf("0","1","2","3","4","5","6")) ?: emptySet<String>()
        names.forEachIndexed { day, name ->
            val check = CheckBox(this).apply { text = name; isChecked = selected.contains(day.toString()) }
            checks.add(day to check); panel.addView(check)
        }
        val time = TextView(this).apply { text = "เวลา: %02d:%02d".format(prefs.getInt("hour", 3), prefs.getInt("minute", 0)); textSize = 16f }
        panel.addView(time)
        panel.addView(makeButton("เลือกเวลา") {
            TimePickerDialog(this, { _, h, m -> prefs.edit().putInt("hour", h).putInt("minute", m).apply(); time.text = "เวลา: %02d:%02d".format(h, m) }, prefs.getInt("hour", 3), prefs.getInt("minute", 0), true).show()
        })
        val dialog = AlertDialog.Builder(this).setTitle("ตั้งค่าการทำงานอัตโนมัติ").setView(ScrollView(this).apply { addView(panel) }).setNegativeButton("ปิด", null).setPositiveButton("บันทึก", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val days = checks.filter { it.second.isChecked }.map { it.first.toString() }.toSet()
                if (enabled.isChecked && days.isEmpty()) { Toast.makeText(this, "กรุณาเลือกอย่างน้อย 1 วัน", Toast.LENGTH_LONG).show(); return@setOnClickListener }
                prefs.edit().putStringSet("days", days).putBoolean("enabled", enabled.isChecked).apply()
                if (enabled.isChecked) { scheduleNextCleanup(this); status.text = "เปิดการทำงานอัตโนมัติแล้ว" } else { WorkManager.getInstance(this).cancelUniqueWork("cacheclean_scheduled"); status.text = "ปิดการทำงานอัตโนมัติแล้ว" }
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showCleanupReport() {
        val entries = CleanupHistory.entries(this)
        val message = if (entries.isEmpty()) "ยังไม่มีประวัติการล้างแคช" else entries.joinToString("\n\n--------------------\n\n")
        val view = TextView(this).apply {
            text = message + "\n\nหมายเหตุ: รายงานแสดงวันเวลา ประเภทการทำงาน และสถานะ ไม่แสดงขนาดแคชก่อน/หลัง เนื่องจาก Android ไม่เปิดเผยข้อมูลแคชส่วนตัวของแอปอื่น"
            textSize = 14f
            setPadding(24, 16, 24, 16)
        }
        AlertDialog.Builder(this).setTitle("ประวัติการล้างแคช").setView(ScrollView(this).apply { addView(view) }).setPositiveButton("ปิด", null).show()
    }

    private fun cleanThroughTermux() {
        val termuxPackage = "com.termux"
        if (packageManager.getLaunchIntentForPackage(termuxPackage) == null) {
            AlertDialog.Builder(this)
                .setTitle("ยังไม่พบ Termux")
                .setMessage("กรุณาติดตั้ง Termux ก่อน แล้วติดตั้งสคริปต์ CacheClean Pro ด้วยไฟล์ install.sh ในโฟลเดอร์ termux ของโปรเจกต์")
                .setPositiveButton("เข้าใจแล้ว", null)
                .show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("ล้างไฟล์แคชผ่าน Termux")
            .setMessage("ระบบจะสั่ง Termux ล้างเฉพาะไฟล์ชั่วคราวและแคชแพ็กเกจภายในพื้นที่ของ Termux ไม่แตะรูปภาพ เอกสาร หรือไฟล์ส่วนตัว\n\nหากพบ Error Code 2 ให้เปิด Termux แล้วรัน install.sh ใหม่จากโฟลเดอร์ termux ของโปรเจกต์ จากนั้นตอบ y เพื่ออนุญาต allow-external-apps\n\nหรือกำหนดเองโดยเพิ่มบรรทัดนี้ใน ~/.termux/termux.properties:\nallow-external-apps = true\n\nแล้วรัน termux-reload-settings")
            .setNegativeButton("ยกเลิก", null)
            .setNeutralButton("เปิด Termux") { _, _ ->
                try { startActivity(packageManager.getLaunchIntentForPackage("com.termux")) }
                catch (_: Exception) { status.text = "กรุณาเปิด Termux ด้วยตนเอง" }
            }
            .setPositiveButton("เริ่มล้าง") { _, _ -> runTermuxCleanup() }
            .show()
    }

    private fun runTermuxCleanup() {
        val intent = Intent("com.termux.RUN_COMMAND").apply {
            setClassName("com.termux", "com.termux.app.RunCommandService")
            putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/home/CacheCleanPro/cacheclean.sh")
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("--clean"))
            putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
            putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
        }
        try {
            startService(intent)
            CleanupHistory.add(this, "ล้างโดยผู้ใช้งาน (Termux)", "ส่งคำสั่งแล้ว — รอผลยืนยันจาก Termux")
            status.text = "ส่งคำสั่งล้างแคชไปยัง Termux แล้ว\nตรวจสอบผลการทำงานใน Termux"
            Toast.makeText(this, "ส่งคำสั่งไปยัง Termux แล้ว", Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            AlertDialog.Builder(this)
                .setTitle("เรียกใช้ Termux ไม่สำเร็จ")
                .setMessage("เปิด Termux ไปที่ Settings แล้วเปิด Allow external apps จากนั้นกลับมาลองใหม่ และตรวจสอบว่าได้รัน install.sh เพื่อติดตั้งสคริปต์แล้ว")
                .setPositiveButton("เข้าใจแล้ว", null)
                .show()
        }
    }

    private fun showCleanupDialog(freed: Long) {
        AlertDialog.Builder(this)
            .setTitle("ทำความสะอาดเสร็จแล้ว")
            .setMessage("คืนพื้นที่ได้ประมาณ ${formatBytes(freed)}\n\nแนะนำให้รีสตาร์ตโทรศัพท์เมื่อสะดวก การรีสตาร์ตต้องยืนยันและดำเนินการด้วยตนเองผ่าน Android")
            .setPositiveButton("รีสตาร์ตตอนนี้") { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle("วิธีรีสตาร์ตโทรศัพท์")
                    .setMessage("กดปุ่มเปิด/ปิดเครื่องค้างไว้ แล้วเลือก “รีสตาร์ต” จากเมนูระบบ\n\nCacheClean Pro ไม่มีสิทธิ์สั่งรีสตาร์ตเครื่องเองในโหมดไม่มี Root")
                    .setPositiveButton("เข้าใจแล้ว", null)
                    .show()
            }
            .setNegativeButton("ไว้ภายหลัง", null)
            .setCancelable(true)
            .show()
    }




    private fun showInstalledAppsForUninstall() {
        status.text = "กำลังโหลดรายชื่อแอป..."
        thread(name = "InstalledAppList") {
            val apps = try {
                val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                packageManager.queryIntentActivities(launcherIntent, 0)
                    .filter { it.activityInfo?.packageName != packageName }
                    .distinctBy { it.activityInfo?.packageName }
                    .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
            } catch (_: Exception) {
                emptyList<android.content.pm.ResolveInfo>()
            }
            runOnUiThread {
                if (apps.isEmpty()) {
                    status.text = "ไม่พบรายชื่อแอปที่เปิดใช้งานได้"
                    Toast.makeText(this, "ไม่พบแอปในรายการ", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                status.text = "พบแอปที่เปิดใช้งานได้ ${apps.size} รายการ"
                val list = android.widget.ListView(this)
                list.adapter = object : android.widget.BaseAdapter() {
                    override fun getCount() = apps.size
                    override fun getItem(position: Int) = apps[position]
                    override fun getItemId(position: Int) = position.toLong()
                    override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View {
                        val row = convertView as? LinearLayout ?: LinearLayout(this@MainActivity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(16, 10, 16, 10)
                            addView(android.widget.ImageView(this@MainActivity).apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    (48 * resources.displayMetrics.density).toInt(),
                                    (48 * resources.displayMetrics.density).toInt()
                                )
                                tag = "app_icon"
                            })
                            addView(LinearLayout(this@MainActivity).apply {
                                orientation = LinearLayout.VERTICAL
                                setPadding(14, 0, 0, 0)
                                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                                addView(TextView(this@MainActivity).apply { textSize = 16f; tag = "app_label" })
                                addView(TextView(this@MainActivity).apply { textSize = 11f; tag = "package_id" })
                            })
                        }
                        val app = apps[position]
                        row.findViewWithTag<android.widget.ImageView>("app_icon").setImageDrawable(app.loadIcon(packageManager))
                        row.findViewWithTag<TextView>("app_label").text = app.loadLabel(packageManager).toString()
                        row.findViewWithTag<TextView>("package_id").text = app.activityInfo.packageName
                        return row
                    }
                }
                list.setOnItemClickListener { _, _, which, _ ->
                    val app = apps[which]
                    confirmUninstall(app.activityInfo.packageName, app.loadLabel(packageManager).toString())
                }
                AlertDialog.Builder(this)
                    .setTitle("เลือกแอปที่ต้องการถอนการติดตั้ง")
                    .setView(list)
                    .setNegativeButton("ปิด", null)
                    .show()
            }
        }
    }


    private fun chooseResidueParentFolder() {
        AlertDialog.Builder(this)
            .setTitle("เลือกโฟลเดอร์ Android/media")
            .setMessage("ในหน้าต่างเลือกโฟลเดอร์ ให้เข้า Internal storage > Android > media แล้วกดใช้โฟลเดอร์นี้ หาก Android ไม่อนุญาตให้เลือกหรือไม่พบโฟลเดอร์ ระบบจะไม่ลบข้อมูลใด ๆ")
            .setNegativeButton("ยกเลิก", null)
            .setPositiveButton("เลือกโฟลเดอร์") { _, _ ->
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), residueFolderRequest)
            }
            .show()
    }

    private fun findAndConfirmResidueFolder(treeUri: Uri, targetPackage: String) {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootId)
        val matches = mutableListOf<Pair<Uri, String>>()
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
        contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID))
                val name = cursor.getString(cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME))
                val mime = cursor.getString(cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE))
                if (name == targetPackage && mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    matches.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, id) to name)
                }
            }
        }
        if (matches.isEmpty()) {
            status.text = "ไม่พบโฟลเดอร์ตกค้างชื่อ $targetPackage ในตำแหน่งที่เลือก"
            AlertDialog.Builder(this).setTitle("ไม่พบไฟล์ตกค้าง")
                .setMessage("ไม่พบโฟลเดอร์ที่ชื่อตรงกับ Package ID ที่ถอนการติดตั้ง จึงไม่มีการลบข้อมูล")
                .setPositiveButton("ปิด", null).show()
            return
        }
        AlertDialog.Builder(this).setTitle("ยืนยันลบไฟล์ตกค้าง")
            .setMessage("พบโฟลเดอร์ Android/media/$targetPackage\n\nระบบจะลบโฟลเดอร์นี้และเนื้อหาทั้งหมดเท่านั้น ไม่แตะโฟลเดอร์แอปอื่น รูปภาพหรือเอกสารในตำแหน่งอื่น")
            .setNegativeButton("ยกเลิก", null)
            .setPositiveButton("ลบไฟล์ตกค้าง") { _, _ ->
                thread(name = "DeleteAppResidue") {
                    var deleted = 0
                    var failed = 0
                    matches.forEach { item ->
                        try { if (DocumentsContract.deleteDocument(contentResolver, item.first)) deleted++ else failed++ }
                        catch (_: Exception) { failed++ }
                    }
                    runOnUiThread {
                        status.text = "ลบโฟลเดอร์ตกค้างสำเร็จ $deleted รายการ"
                        AlertDialog.Builder(this).setTitle("ผลการลบไฟล์ตกค้าง")
                            .setMessage("ลบสำเร็จ: $deleted\nลบไม่สำเร็จ: $failed\n\nหมายเหตุ: Android/data และ Android/obb ถูกจำกัดการเข้าถึงใน Android รุ่นใหม่ จึงไม่สามารถรับประกันว่าลบไฟล์ตกค้างทุกตำแหน่งได้")
                            .setPositiveButton("ปิด", null).show()
                    }
                }
            }.show()
    }

    private fun confirmUninstall(packageName: String, appLabel: String) {
        AlertDialog.Builder(this)
            .setTitle("ยืนยันถอนการติดตั้ง")
            .setMessage("ต้องการเปิดหน้าต่าง Android เพื่อถอนการติดตั้งแอปนี้หรือไม่?\n\n$appLabel\n$packageName\n\nAndroid จะให้ยืนยันอีกครั้งก่อนถอนจริง")
            .setNegativeButton("ยกเลิก", null)
            .setPositiveButton("ดำเนินการต่อ") { _, _ ->
                try {
                    pendingUninstallPackage = packageName
                    val uninstallIntent = Intent(Intent.ACTION_UNINSTALL_PACKAGE).apply {
                        data = Uri.parse("package:$packageName")
                        putExtra(Intent.EXTRA_RETURN_RESULT, true)
                    }
                    status.text = "กำลังเปิดหน้าต่างถอนการติดตั้งของ Android..."
                    startActivityForResult(uninstallIntent, uninstallRequestCode)
                } catch (_: Exception) {
                    pendingUninstallPackage = null
                    status.text = "เปิดหน้าต่างถอนการติดตั้งไม่สำเร็จ"
                    AlertDialog.Builder(this)
                        .setTitle("ไม่สามารถเปิดตัวถอนการติดตั้ง")
                        .setMessage("Android ปฏิเสธการเปิดหน้าต่างถอนการติดตั้ง กรุณาตรวจสอบสิทธิ์ REQUEST_DELETE_PACKAGES หรือถอนผ่าน การตั้งค่า > แอป")
                        .setPositiveButton("ตกลง", null)
                        .show()
                }
            }
            .show()
    }

    private fun openStorageSettings() {
        try {
            startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun openAppDetails(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        try { startActivity(intent) }
        catch (_: Exception) { Toast.makeText(this, "ไม่พบแอปนี้ในเครื่อง", Toast.LENGTH_SHORT).show() }
    }

    private fun scheduleNextCleanup(context: Context) {
        val prefs = context.getSharedPreferences("cleanup_schedule", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("enabled", false)) return
        val days = prefs.getStringSet("days", emptySet()) ?: emptySet()
        val hour = prefs.getInt("hour", 3)
        val minute = prefs.getInt("minute", 0)
        val now = Calendar.getInstance()
        var next: Calendar? = null
        for (offset in 0..7) {
            val candidate = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, offset)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val dayKey = (candidate.get(Calendar.DAY_OF_WEEK) - 1).toString()
            if (days.contains(dayKey) && candidate.timeInMillis > now.timeInMillis) {
                next = candidate
                break
            }
        }
        val target = next ?: return
        val request = OneTimeWorkRequestBuilder<DailyCacheWorker>()
            .setInitialDelay(target.timeInMillis - now.timeInMillis, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "cacheclean_scheduled", androidx.work.ExistingWorkPolicy.REPLACE, request
        )
    }

    private fun makeChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("cacheclean", "CacheClean Pro", NotificationManager.IMPORTANCE_DEFAULT)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
    }

    private fun formatBytes(n: Long): String = when {
        n >= 1_073_741_824 -> "%.2f GB".format(n / 1_073_741_824.0)
        n >= 1_048_576 -> "%.2f MB".format(n / 1_048_576.0)
        n >= 1024 -> "%.2f KB".format(n / 1024.0)
        else -> "$n B"
    }
}

class DailyCacheWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val app = applicationContext
        val prefs = app.getSharedPreferences("cleanup_schedule", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("enabled", false)) return Result.success()

        val cleanupStatus = try {
            app.cacheDir.listFiles()?.forEach { file ->
                if (!file.deleteRecursively()) throw IllegalStateException("ลบไฟล์แคชบางรายการไม่สำเร็จ")
            }
            "สำเร็จ"
        } catch (e: Exception) {
            "ไม่สำเร็จ: " + (e.message ?: "เกิดข้อผิดพลาด")
        }
        CleanupHistory.add(app, "ล้างแคชอัตโนมัติ", cleanupStatus)
        val shizukuResult = "ล้างแคชของแอปนี้เท่านั้น • สถานะ: " + cleanupStatus

        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(app, "cacheclean")
            .setSmallIcon(android.R.drawable.ic_menu_delete)
            .setContentTitle("CacheClean Pro")
            .setContentText("ทำงานตามตารางแล้ว • $shizukuResult")
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                "ล้างแคชของ CacheClean Pro แล้ว\n$shizukuResult"
            ))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        manager.notify(2001, notification)

        val days = prefs.getStringSet("days", emptySet()) ?: emptySet()
        val hour = prefs.getInt("hour", 3)
        val minute = prefs.getInt("minute", 0)
        val now = Calendar.getInstance()
        var next: Calendar? = null
        for (offset in 0..7) {
            val candidate = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, offset)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val dayKey = (candidate.get(Calendar.DAY_OF_WEEK) - 1).toString()
            if (days.contains(dayKey) && candidate.timeInMillis > now.timeInMillis) {
                next = candidate
                break
            }
        }
        next?.let {
            val request = OneTimeWorkRequestBuilder<DailyCacheWorker>()
                .setInitialDelay(it.timeInMillis - now.timeInMillis, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(app).enqueueUniqueWork(
                "cacheclean_scheduled", androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE, request
            )
        }
        return Result.success()
    }
}
