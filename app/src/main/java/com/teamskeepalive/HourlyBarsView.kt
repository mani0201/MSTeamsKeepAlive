package com.teamskeepalive

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import com.google.android.material.color.MaterialColors

/** 24 bars: Teams messages per hour today; the current hour is drawn in the accent colour. */
class HourlyBarsView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    var values: IntArray = IntArray(24)
        set(v) { field = v; invalidate() }
    var currentHour: Int = -1
        set(v) { field = v; invalidate() }

    private val dp = resources.displayMetrics.density
    private val accent = MaterialColors.getColor(context, com.google.android.material.R.attr.colorPrimary, 0xFF5B5FC7.toInt())
    private val muted = MaterialColors.getColor(context, com.google.android.material.R.attr.colorPrimaryContainer, 0xFFDDDDFF.toInt())
    private val ink = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF555555.toInt())
    private val grid = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutlineVariant, 0xFFCCCCCC.toInt())

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = grid; strokeWidth = dp }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = 11 * dp }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val labelH = 16 * dp
        val topPad = 14 * dp
        val chartBottom = height - labelH
        val chartH = chartBottom - topPad
        val slot = width / 24f
        val barW = slot * 0.62f
        val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)

        canvas.drawLine(0f, chartBottom, width.toFloat(), chartBottom, gridPaint)
        canvas.drawText("max $max", 0f, 11 * dp, textPaint)

        for (h in 0 until 24) {
            val v = values.getOrElse(h) { 0 }
            val left = h * slot + (slot - barW) / 2
            if (v > 0) {
                val barH = (v.toFloat() / max * chartH).coerceAtLeast(3 * dp)
                rect.set(left, chartBottom - barH, left + barW, chartBottom)
                barPaint.color = if (h == currentHour) accent else muted
                canvas.drawRoundRect(rect, 2 * dp, 2 * dp, barPaint)
            } else if (h == currentHour) {
                rect.set(left, chartBottom - 2 * dp, left + barW, chartBottom)
                barPaint.color = accent
                canvas.drawRect(rect, barPaint)
            }
            if (h % 6 == 0) canvas.drawText("${h}h", h * slot, height - 3 * dp, textPaint)
        }
    }
}
