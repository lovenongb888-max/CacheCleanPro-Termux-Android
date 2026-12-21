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
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread
import java.util.concurrent.TimeUnit
import java.util.Calendar

class MainActivity : android.app.Activity() {
    private lateinit var status: TextView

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
        page.addView(makeButton("สแกน / ล้างไฟล์ขยะในโฟลเดอร์ที่เลือก") { chooseJunkFolder() })
        page.addView(makeButton("ล้างไฟล์แคชผ่าน Termux") { cleanThroughTermux() })
        page.addView(makeButton("เชื่อมต่อ / ขอสิทธิ์ Shizuku") { connectShizuku() })
        page.addView(makeButton("ล้างแคชแอปอื่นผ่าน Shizuku") { confirmShizukuCleanup() })
        page.addView(makeButton("จัดการแคชแอปอื่นใน Android") { openStorageSettings() })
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

    private val junkExtensions = setOf("tmp", "temp", "bak", "old", "dmp", "cache")
    private val junkFolderRequest = 4408

    private fun chooseJunkFolder() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), junkFolderRequest)
    }

    @Deprecated("Use Activity Result APIs in a future update")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != junkFolderRequest || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            scanSelectedJunkFolder(uri)
        } catch (e: Exception) {
            status.text = "เข้าถึงโฟลเดอร์ไม่สำเร็จ: " + e.message
        }
    }

    private data class JunkCandidate(val uri: Uri, val name: String, val size: Long)

    private fun scanSelectedJunkFolder(treeUri: Uri) {
        status.text = "กำลังตรวจสอบไฟล์ชั่วคราวในโฟลเดอร์ที่เลือก..."
        thread(name = "JunkFolderScan") {
            val candidates = mutableListOf<JunkCandidate>()
            try {
                collectJunkCandidates(treeUri, DocumentsContract.getTreeDocumentId(treeUri), candidates, 0)
                val total = candidates.sumOf { it.size }
                runOnUiThread {
                    if (candidates.isEmpty()) {
                        AlertDialog.Builder(this).setTitle("ไม่พบไฟล์ขยะที่เข้าเกณฑ์")
                            .setMessage("ไม่พบไฟล์นามสกุลชั่วคราวที่รองรับ ไม่มีการลบไฟล์ใด ๆ")
                            .setPositiveButton("ปิด", null).show()
                    } else {
                        val preview = candidates.take(40).joinToString("\n") { "• " + it.name + " — " + formatBytes(it.size) } +
                            if (candidates.size > 40) "\n...และอีก " + (candidates.size - 40) + " ไฟล์" else ""
                        AlertDialog.Builder(this).setTitle("พบไฟล์ชั่วคราว " + candidates.size + " ไฟล์")
                            .setMessage("ขนาดรวมประมาณ " + formatBytes(total) + "\n\n" + preview + "\n\nลบเฉพาะไฟล์ .tmp, .temp, .bak, .old, .dmp และ .cache ในโฟลเดอร์ที่คุณเลือก")
                            .setNegativeButton("ยกเลิก", null)
                            .setPositiveButton("ลบไฟล์ที่พบ") { _, _ -> deleteJunkCandidates(candidates) }
                            .show()
                    }
                    status.text = "สแกนพบไฟล์ชั่วคราว " + candidates.size + " ไฟล์ รวม " + formatBytes(total)
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "สแกนโฟลเดอร์ไม่สำเร็จ: " + e.message }
            }
        }
    }

    private fun collectJunkCandidates(treeUri: Uri, parentId: String, output: MutableList<JunkCandidate>, depth: Int) {
        if (depth > 12 || output.size >= 2000) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            while (cursor.moveToNext() && output.size < 2000) {
                val id = cursor.getString(idCol) ?: continue
                val name = cursor.getString(nameCol) ?: continue
                val mime = cursor.getString(mimeCol) ?: ""
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    collectJunkCandidates(treeUri, id, output, depth + 1)
                } else {
                    val extension = name.substringAfterLast('.', "").lowercase()
                    if (extension in junkExtensions) {
                        val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                        output.add(JunkCandidate(DocumentsContract.buildDocumentUriUsingTree(treeUri, id), name, size))
                    }
                }
            }
        }
    }

    private fun deleteJunkCandidates(candidates: List<JunkCandidate>) {
        thread(name = "JunkFolderDelete") {
            var deleted = 0
            var failed = 0
            var freed = 0L
            candidates.forEach { item ->
                try {
                    if (DocumentsContract.deleteDocument(contentResolver, item.uri)) {
                        deleted++
                        freed += item.size
                    } else failed++
                } catch (_: Exception) { failed++ }
            }
            runOnUiThread {
                status.text = "ลบไฟล์ชั่วคราวสำเร็จ " + deleted + " ไฟล์ • " + formatBytes(freed)
                AlertDialog.Builder(this).setTitle("รายงานการล้างไฟล์ขยะ")
                    .setMessage("ลบสำเร็จ: " + deleted + " ไฟล์\nขนาดรวม: " + formatBytes(freed) + "\nลบไม่สำเร็จ: " + failed + " ไฟล์\n\nลบเฉพาะรายการที่แสดงก่อนยืนยันเท่านั้น")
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
        showCleanupReport(before, after, "สำเร็จ")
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

    private fun showCleanupReport(before: Long? = null, after: Long? = null, result: String = "ยังไม่มีข้อมูลการล้าง") {
        val lines = mutableListOf<String>()
        val current = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        lines.add("CacheClean Pro")
        lines.add("ก่อนล้าง: " + (before?.let { formatBytes(it) } ?: "ไม่มีข้อมูล"))
        lines.add("หลังล้าง: " + (after?.let { formatBytes(it) } ?: formatBytes(current)))
        lines.add("พื้นที่ที่ประหยัดได้: " + if (before != null && after != null) formatBytes((before - after).coerceAtLeast(0)) else "ไม่มีข้อมูล")
        lines.add("สถานะ: " + result)
        lines.add("")
        lines.add("แอปอื่นในเครื่อง")
        val apps = try { packageManager.getInstalledApplications(PackageManager.GET_META_DATA).filter { (it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0 }.sortedBy { packageManager.getApplicationLabel(it).toString().lowercase() } } catch (_: Exception) { emptyList() }
        apps.forEach { appInfo ->
            val label = try { packageManager.getApplicationLabel(appInfo).toString() } catch (_: Exception) { appInfo.packageName }
            lines.add(label)
            lines.add("ก่อนล้าง: ตรวจสอบไม่ได้")
            lines.add("หลังล้าง: ตรวจสอบไม่ได้")
            lines.add("ประหยัดได้: ยืนยันไม่ได้")
            lines.add("สถานะ: Android ไม่เปิดเผยผลลัพธ์แยกรายแอป")
            lines.add("")
        }
        lines.add("หมายเหตุ: คำสั่ง pm trim-caches ให้ Android เลือกจัดการแคช จึงไม่สามารถรายงานขนาดก่อน/หลังของแต่ละแอปได้อย่างน่าเชื่อถือ")
        val view = TextView(this).apply { text = lines.joinToString(10.toChar().toString()); textSize = 14f; setPadding(24, 16, 24, 16) }
        AlertDialog.Builder(this).setTitle("รายงานการล้างแคช").setView(ScrollView(this).apply { addView(view) }).setPositiveButton("ปิด", null).show()
    }
    private fun connectShizuku() {
        try {
            if (!Shizuku.pingBinder()) {
                status.text = "ยังไม่พบ Shizuku ที่กำลังทำงาน กรุณาเปิด Shizuku และเริ่มบริการผ่าน Wireless Debugging"
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/")))
                return
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                status.text = "เชื่อมต่อ Shizuku แล้ว และได้รับอนุญาต"
            } else {
                Shizuku.requestPermission(2026)
                status.text = "กำลังขออนุญาต Shizuku กรุณากดยอมรับในหน้าต่างที่แสดง"
            }
        } catch (e: Exception) {
            status.text = "เชื่อมต่อ Shizuku ไม่สำเร็จ: ${e.message}"
        }
    }

    private fun confirmShizukuCleanup() {
        try {
            if (!Shizuku.pingBinder()) {
                AlertDialog.Builder(this)
                    .setTitle("ยังไม่ได้เปิด Shizuku")
                    .setMessage("เปิด Shizuku และเริ่มบริการผ่าน Wireless Debugging ก่อน จากนั้นกลับมากดเชื่อมต่อ / ขอสิทธิ์")
                    .setPositiveButton("ไปที่ Shizuku") { _, _ ->
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/")))
                    }
                    .setNegativeButton("ปิด", null).show()
                return
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                connectShizuku()
                return
            }
            AlertDialog.Builder(this)
                .setTitle("ล้างแคชแอปอื่นด้วย Shizuku")
                .setMessage("จะขอให้ Android จัดการลดขนาดแคชของแอปต่าง ๆ ผ่านคำสั่งระบบ pm trim-caches โดยใช้สิทธิ์ Shell จาก Shizuku\n\nระบบเป็นผู้เลือกแคชที่ลบได้ ไม่รับประกันว่าจะลบได้ทุกแอปหรือได้พื้นที่ตามต้องการ และอาจแตกต่างตาม Android / Samsung One UI\n\nไม่ใช้คำสั่งลบข้อมูลแอป (clear data) และไม่แตะรูปภาพหรือเอกสาร")
                .setNegativeButton("ยกเลิก", null)
                .setPositiveButton("ยืนยันล้างแคช") { _, _ -> runShizukuTrim() }
                .show()
        } catch (e: Exception) {
            status.text = "ตรวจสอบ Shizuku ไม่สำเร็จ: ${e.message}"
        }
    }

    private fun runShizukuTrim() {
        status.text = "กำลังส่งคำสั่งให้ Android จัดการแคช กรุณารอสักครู่..."
        thread(name = "ShizukuCacheTrim") {
            try {
                val process = Shizuku.newProcess(arrayOf("sh", "-c", "pm trim-caches 1G"), null, null)
                val output = process.inputStream.bufferedReader().use { it.readText() }
                val error = process.errorStream.bufferedReader().use { it.readText() }
                val code = process.waitFor()
                process.destroy()
                runOnUiThread {
                    status.text = if (code == 0) {
                        "ส่งคำสั่งจัดการแคชสำเร็จ\n${output.ifBlank { "Android ประมวลผลคำสั่งแล้ว" }}\nตรวจสอบพื้นที่จัดเก็บอีกครั้งเพื่อดูผล"
                    } else {
                        "Android ปฏิเสธหรือไม่รองรับคำสั่งนี้ (รหัส $code)\n${error.ifBlank { output }}"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "สั่งล้างแคชผ่าน Shizuku ไม่สำเร็จ: ${e.message}\nตรวจสอบว่า Shizuku ยังทำงานและได้รับอนุญาต"
                }
            }
        }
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
            .setMessage("ระบบจะสั่ง Termux ล้างเฉพาะไฟล์ชั่วคราวและแคชแพ็กเกจภายในพื้นที่ของ Termux ไม่แตะรูปภาพ เอกสาร หรือไฟล์ส่วนตัว\n\nต้องเปิด Termux และอนุญาตให้แอปภายนอกเรียกคำสั่ง (Allow external apps) ก่อนใช้งาน")
            .setNegativeButton("ยกเลิก", null)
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

        app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        var shizukuResult = "ไม่ได้ล้างแคชแอปอื่น: Shizuku ไม่พร้อมหรือยังไม่ได้รับอนุญาต"
        try {
            if (Shizuku.pingBinder() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            ) {
                val process = Shizuku.newProcess(arrayOf("sh", "-c", "pm trim-caches 1G"), null, null)
                val output = process.inputStream.bufferedReader().use { it.readText() }
                val error = process.errorStream.bufferedReader().use { it.readText() }
                val code = process.waitFor()
                process.destroy()
                shizukuResult = if (code == 0) "ส่งคำสั่ง Android จัดการแคชแอปอื่นแล้ว" else
                    "Android ปฏิเสธคำสั่งจัดการแคช (รหัส $code): ${error.ifBlank { output }}"
            }
        } catch (e: Exception) {
            shizukuResult = "จัดการแคชแอปอื่นไม่สำเร็จ: ${e.message}"
        }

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
