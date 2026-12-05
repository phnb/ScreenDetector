package com.example.screendetector

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Detector(context: Context) {

    private companion object {
        const val MODEL = "yolov8n.tflite"
        const val SIZE = 640
        const val SCORE_TH = 0.35f
        const val IOU_TH = 0.45f
    }

    private var itp: Interpreter? = null
    private var channelsFirst = true
    private var anchors = 0
    private var classes = 0

    init {
        itp = try {
            val bytes = context.assets.open(MODEL).use { it.readBytes() }
            val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
            buf.put(bytes).rewind()
            Interpreter(buf, Interpreter.Options().setNumThreads(4)).also { i ->
                val s = i.getOutputTensor(0).shape()
                channelsFirst = s[1] < s[2]
                classes = (if (channelsFirst) s[1] else s[2]) - 4
                anchors = if (channelsFirst) s[2] else s[1]
            }
        } catch (t: Throwable) {
            null
        }
    }

    fun detect(src: Bitmap): List<Detection> {
        val i = itp
        if (i == null || classes <= 0) return demos()

        val resized = Bitmap.createScaledBitmap(src, SIZE, SIZE, true)
        val buf = ByteBuffer.allocateDirect(SIZE * SIZE * 3 * 4)
            .order(ByteOrder.nativeOrder())
        val fb = buf.asFloatBuffer()
        val pixels = IntArray(SIZE * SIZE)
        resized.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        for (p in pixels) {
            fb.put(((p shr 16) and 0xFF) / 255f)
            fb.put(((p shr 8) and 0xFF) / 255f)
            fb.put((p and 0xFF) / 255f)
        }
        buf.rewind()
        if (resized !== src) resized.recycle()

        val out = FloatArray(anchors * (classes + 4))
        i.run(buf, out)

        fun at(c: Int, a: Int): Float =
            if (channelsFirst) out[c * anchors + a] else out[a * (classes + 4) + c]

        val raw = ArrayList<Detection>()
        for (a in 0 until anchors) {
            var best = 0f
            var cls = -1
            for (c in 0 until classes) {
                val s = at(4 + c, a)
                if (s > best) { best = s; cls = c }
            }
            if (best < SCORE_TH || cls < 0) continue
            val cx = at(0, a) / SIZE
            val cy = at(1, a) / SIZE
            val w = at(2, a) / SIZE
            val h = at(3, a) / SIZE
            raw.add(
                Detection(
                    (cx - w / 2).coerceIn(0f, 1f),
                    (cy - h / 2).coerceIn(0f, 1f),
                    (cx + w / 2).coerceIn(0f, 1f),
                    (cy + h / 2).coerceIn(0f, 1f),
                    best, "cls$cls"
                )
            )
        }
        return nms(raw)
    }

    private fun demos(): List<Detection> = listOf(
        Detection(0.30f, 0.25f, 0.70f, 0.85f, 1f, "DEMO无模型")
    )

    private fun nms(boxes: List<Detection>): List<Detection> {
        val sorted = boxes.sortedByDescending { it.score }
        val kept = ArrayList<Detection>(sorted.size)
        for (b in sorted) if (kept.none { iou(it, b) > IOU_TH }) kept.add(b)
        return kept
    }

    private fun iou(a: Detection, b: Detection): Float {
        val x1 = maxOf(a.left, b.left)
        val y1 = maxOf(a.top, b.top)
        val x2 = minOf(a.right, b.right)
        val y2 = minOf(a.bottom, b.bottom)
        val inter = maxOf(0f, x2 - x1) * maxOf(0f, y2 - y1)
        val union = (a.right - a.left) * (a.bottom - a.top) +
                (b.right - b.left) * (b.bottom - b.top) - inter
        return if (union <= 0f) 0f else inter / union
    }

    fun close() { itp?.close(); itp = null }
}
