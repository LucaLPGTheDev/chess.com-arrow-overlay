package com.chessarrow

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class ArrowView(context: Context) : View(context) {
    var fx = 0f; var fy = 0f; var tx = 0f; var ty = 0f
    var show = false
    var label = ""

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 0, 180, 60); strokeWidth = 22f
        strokeCap = Paint.Cap.ROUND
    }
    private val head = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 0, 180, 60); style = Paint.Style.FILL
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 36f; setShadowLayer(6f, 0f, 0f, Color.BLACK)
    }

    override fun onDraw(c: Canvas) {
        c.drawText(label, 24f, 80f, text)
        if (!show) return
        val a = atan2(ty - fy, tx - fx)
        val hl = 70f
        val bx = tx - hl * 0.8f * cos(a)
        val by = ty - hl * 0.8f * sin(a)
        c.drawLine(fx, fy, bx, by, line)
        val p = Path().apply {
            moveTo(tx, ty)
            lineTo(tx - hl * cos(a - 0.5f), ty - hl * sin(a - 0.5f))
            lineTo(tx - hl * cos(a + 0.5f), ty - hl * sin(a + 0.5f))
            close()
        }
        c.drawPath(p, head)
    }
}
