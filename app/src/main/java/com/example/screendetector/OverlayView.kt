package com.example.screendetector

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View

class OverlayView @JvmOverloads constructor(
    ctx: Context, attrs: AttributeSet? = null
) : View(ctx, attrs) {

    private var frame: Bitmap? = null
    private var detections: List<Detection> = emptyList()

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.GREEN
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GREEN
        textSize = 28f
    }

    fun setFrame(b: Bitmap) { frame = b; invalidate() }
    fun setDetections(d: List<Detection>) { detections = d; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = frame ?: return
        val vw = width.toFloat()
        val vh = height.toFloat()
        val scale = minOf(vw / bmp.width, vh / bmp.height)
        val dw = bmp.width * scale
        val dh = bmp.height * scale
        val ox = (vw - dw) / 2f
        val oy = (vh - dh) / 2f

        canvas.drawBitmap(bmp, null, RectF(ox, oy, ox + dw, oy + dh), null)

        for (d in detections) {
            val l = ox + d.left * dw
            val t = oy + d.top * dh
            val r = ox + d.right * dw
            val b = oy + d.bottom * dh
            canvas.drawRect(l, t, r, b, boxPaint)
            canvas.drawText(
                "${d.label} ${"%.2f".format(d.score)}",
                l, (t - 8f).coerceAtLeast(28f), textPaint
            )
        }
    }
}
