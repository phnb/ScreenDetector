package com.example.screendetector

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var overlay: OverlayView
    private lateinit var status: TextView

    private val launcher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { r ->
        if (r.resultCode == Activity.RESULT_OK && r.data != null) {
            ContextCompat.startForegroundService(
                this,
                Intent(this, CaptureService::class.java).apply {
                    putExtra(CaptureService.EXTRA_CODE, r.resultCode)
                    putExtra(CaptureService.EXTRA_DATA, r.data)
                }
            )
            status.text = "捕获中…"
        } else {
            status.text = "已取消"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        overlay = findViewById(R.id.overlay)
        status = findViewById(R.id.status)

        CaptureService.onFrame = { b -> runOnUiThread { overlay.setFrame(b) } }
        CaptureService.onDets = { d ->
            runOnUiThread {
                overlay.setDetections(d)
                status.text = "框数 ${d.size}"
            }
        }

        findViewById<Button>(R.id.btnStart).setOnClickListener {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    this, Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1
                )
            }
            val mgr = getSystemService(MediaProjectionManager::class.java)
            launcher.launch(mgr.createScreenCaptureIntent())
        }
    }
}
