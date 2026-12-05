package com.example.screendetector

import android.app.*
import android.content.*
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import androidx.core.app.NotificationCompat
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class CaptureService : Service() {

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        var onFrame: ((Bitmap) -> Unit)? = null
        var onDets: ((List<Detection>) -> Unit)? = null
        private const val CH = "cap"
        private const val NID = 1
        private const val INFER_MS = 100L
    }

    private var projection: MediaProjection? = null
    private var vd: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var detector: Detector? = null

    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    private var lastT = 0L
    private var running = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (running) return START_NOT_STICKY
        running = true
        startForeground(NID, noti())

        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>(EXTRA_DATA)
        if (data == null) { stopSelf(); return START_NOT_STICKY }

        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val proj = try {
            mgr.getMediaProjection(code, data)
        } catch (t: Throwable) {
            stopSelf()
            return START_NOT_STICKY
        }
        projection = proj

        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { release(); stopSelf() }
        }, main)

        val dm = resources.displayMetrics
        val scale = 640f / maxOf(dm.widthPixels, dm.heightPixels)
        val w = (dm.widthPixels * scale).toInt().coerceAtLeast(1)
        val h = (dm.heightPixels * scale).toInt().coerceAtLeast(1)

        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        vd = proj.createVirtualDisplay(
            "cap", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader!!.surface, null, null
        )

        detector = Detector(applicationContext)

        thread = HandlerThread("worker").also { it.start() }
        reader!!.setOnImageAvailableListener({ r ->
            val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            val bmp = try { toBitmap(img) } finally { img.close() }
                ?: return@setOnImageAvailableListener

            main.post { onFrame?.invoke(bmp) }

            val now = System.currentTimeMillis()
            if (now - lastT >= INFER_MS && busy.compareAndSet(false, true)) {
                lastT = now
                val d = detector
                exec.execute {
                    try {
                        val res = d?.detect(bmp) ?: emptyList()
                        main.post { onDets?.invoke(res) }
                    } catch (t: Throwable) {
                        main.post { onDets?.invoke(emptyList()) }
                    } finally {
                        busy.set(false)
                    }
                }
            }
        }, Handler(thread!!.looper))

        return START_NOT_STICKY
    }

    private fun toBitmap(image: Image): Bitmap? {
        val p = image.planes.firstOrNull() ?: return null
        val pad = p.rowStride - p.pixelStride * image.width
        if (pad < 0) return null
        val pw = image.width + pad / p.pixelStride
        val padded = Bitmap.createBitmap(pw, image.height, Bitmap.Config.ARGB_8888)
        p.buffer.rewind()
        padded.copyPixelsFromBuffer(p.buffer)
        return if (pw == image.width) padded else
            Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
                .also { padded.recycle() }
    }

    private fun release() {
        vd?.release(); vd = null
        reader?.close(); reader = null
        thread?.quitSafely(); thread = null
        projection?.stop(); projection = null
        detector?.close(); detector = null
    }

    override fun onDestroy() {
        release()
        exec.shutdownNow()
        running = false
        onFrame = null
        onDets = null
        super.onDestroy()
    }

    override fun onBind(i: Intent?): IBinder? = null

    private fun noti(): Notification {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(Notificatio
