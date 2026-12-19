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
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class MainActivity : android.app.Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        makeChannel()
        askNotificationPermission()
        scheduleDailyCleanup()

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 36, 28, 28)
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
        page.addView(makeButton("จัดการแคชแอปอื่นใน Android") { openStorageSettings() })
        page.addView(makeButton("จัดการแคช Chrome") { openAppDetails("com.android.chrome") })
        page.addView(makeButton("จัดการแคช Samsung Internet") { openAppDetails("com.sec.android.app.sbrowser") })
        page.addView(makeButton("จัดการแคช Firefox") { openAppDetails("org.mozilla.firefox") })
        page.addView(makeButton("ตั้งเวลาทำความสะอาดรายวัน: เปิดใช้งาน") {
            scheduleDailyCleanup()
            Toast.makeText(this, "ตั้งงานรายวันแล้ว (ระบบอาจเลื่อนเวลาได้)", Toast.LENGTH_LONG).show()
        })

        val scroll = ScrollView(this).apply { addView(page) }
        setContentView(scroll)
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

    private fun scanOwnCache() {
        val bytes = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        status.text = "พบแคชของแอปนี้ ${formatBytes(bytes)}\nไม่รวมแคชของแอปอื่นและเบราว์เซอร์"
    }

    private fun cleanOwnCache() {
        val before = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        val after = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val freed = (before - after).coerceAtLeast(0)
        status.text = "ล้างแคชของแอปนี้แล้ว\nคืนพื้นที่ประมาณ ${formatBytes(freed)}\nแนะนำให้รีสตาร์ตเครื่องเมื่อสะดวก"
        Toast.makeText(this, "ทำความสะอาดเสร็จแล้ว", Toast.LENGTH_SHORT).show()
        showCleanupDialog(freed)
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

    private fun scheduleDailyCleanup() {
        val request = PeriodicWorkRequestBuilder<DailyCacheWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "cacheclean_daily", ExistingPeriodicWorkPolicy.KEEP, request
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
        val cache = applicationContext.cacheDir
        cache.listFiles()?.forEach { it.deleteRecursively() }
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(applicationContext, "cacheclean")
            .setSmallIcon(android.R.drawable.ic_menu_delete)
            .setContentTitle("CacheClean Pro")
            .setContentText("ล้างแคชของ CacheClean Pro ตามกำหนดรายวันแล้ว")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        manager.notify(2001, notification)
        return Result.success()
    }
}
