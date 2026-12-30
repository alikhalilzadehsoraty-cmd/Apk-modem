package com.example.modemmode

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var tvPing: TextView
    private lateinit var tvData: TextView
    private lateinit var tvTemp: TextView
    private lateinit var notificationManager: NotificationManager

    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = true
    private var startRxBytes = 0L
    private var startTxBytes = 0L
    private var previousDndFilter = NotificationManager.INTERRUPTION_FILTER_ALL

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // تمام صفحه کردن
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        )

        tvPing = findViewById(R.id.tvPing)
        tvData = findViewById(R.id.tvData)
        tvTemp = findViewById(R.id.tvTemp)

        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        enableDndIfAllowed()

        // ثبت مصرف اولیه
        startRxBytes = TrafficStats.getMobileRxBytes()
        startTxBytes = TrafficStats.getMobileTxBytes()

        findViewById<Button>(R.id.btnHotspot).setOnClickListener {
            openHotspotSettings()
        }

        findViewById<Button>(R.id.btnExit).setOnClickListener {
            exitModemMode()
        }

        startMonitoring()
    }

    private fun enableDndIfAllowed() {
        if (!notificationManager.isNotificationPolicyAccessGranted) {
            Toast.makeText(this, "لطفاً دسترسی «مزاحم نشوید» را به برنامه بدهید", Toast.LENGTH_LONG).show()
            val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            startActivity(intent)
        } else {
            previousDndFilter = notificationManager.currentInterruptionFilter
            notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
        }
    }

    private fun restoreDnd() {
        if (notificationManager.isNotificationPolicyAccessGranted) {
            notificationManager.setInterruptionFilter(previousDndFilter)
        }
    }

    private fun openHotspotSettings() {
        try {
            val intent = Intent()
            intent.setClassName("com.android.settings", "com.android.settings.TetherSettings")
            startActivity(intent)
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
        }
    }

    private fun startMonitoring() {
        // آپدیت دما و دیتا هر ۲ ثانیه
        handler.post(object : Runnable {
            override fun run() {
                if (!isRunning) return
                updateDataUsage()
                updateBatteryTemp()
                handler.postDelayed(this, 2000)
            }
        })

        // آپدیت پینگ در ترد جداگانه هر ۳ ثانیه
        thread {
            while (isRunning) {
                val pingResult = measurePing("8.8.8.8")
                runOnUiThread {
                    tvPing.text = "پینگ (8.8.8.8): $pingResult"
                }
                Thread.sleep(3000)
            }
        }
    }

    private fun updateDataUsage() {
        val currentRx = TrafficStats.getMobileRxBytes()
        val currentTx = TrafficStats.getMobileTxBytes()
        if (currentRx != TrafficStats.UNSUPPORTED.toLong() && startRxBytes != TrafficStats.UNSUPPORTED.toLong()) {
            val totalBytes = (currentRx - startRxBytes) + (currentTx - startTxBytes)
            val totalMb = totalBytes / (1024.0 * 1024.0)
            tvData.text = String.format("مصرف دیتا در این نشست: %.1f MB", totalMb)
        } else {
            tvData.text = "مصرف دیتا: نامشخص"
        }
    }

    private fun updateBatteryTemp() {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempCelsius = tempTenths / 10.0
        tvTemp.text = "دمای باتری: $tempCelsius °C"
    }

    private fun measurePing(host: String): String {
        return try {
            val process = Runtime.getRuntime().exec("ping -c 1 -W 2 $host")
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                if (line!!.contains("time=")) {
                    val timePart = line!!.substringAfter("time=").substringBefore(" ms")
                    return "$timePart ms"
                }
            }
            "ناموفق / تایم‌اوت"
        } catch (e: Exception) {
            "خطا"
        }
    }

    private fun exitModemMode() {
        isRunning = false
        restoreDnd()
        finish()
    }

    override fun onDestroy() {
        isRunning = false
        restoreDnd()
        super.onDestroy()
    }
}
