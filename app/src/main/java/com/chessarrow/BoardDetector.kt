package com.chessarrow

import android.graphics.Bitmap
import android.graphics.Rect
import kotlin.math.abs

object BoardDetector {
    private const val W = 360

    /** Board rectangle in full-size pixels, or null if no board is on screen. */
    fun detect(src: Bitmap): Rect? {
        val scale = src.width / W.toFloat()
        val h = (src.height / scale).toInt()
        val bmp = Bitmap.createScaledBitmap(src, W, h, true)
        val px = IntArray(W * h)
        bmp.getPixels(px, 0, W, 0, 0, W, h)
        bmp.recycle()

        // 1) find the 8 alternating squares along rows, vote on (x0, size)
        val votes = HashMap<Long, Triple<Int, Int, Int>>() // key -> count, x0, s
        for (y in 0 until h step 2) {
            val line = IntArray(W) { px[y * W + it] }
            val c = chain(line) ?: continue
            val key = (c.first / 3).toLong() * 1000 + c.second / 2
            val old = votes[key]
            votes[key] = Triple((old?.first ?: 0) + 1, c.first, c.second)
        }
        val best = votes.values.maxByOrNull { it.first } ?: return null
        if (best.first < 3) return null
        val x0 = best.second
        val s = best.third

        // 2) find the same 8 squares down a column (near left edge of a file)
        var y0 = -1
        for (k in 0 until 8) {
            val x = x0 + k * s + 3
            if (x >= W) break
            val col = IntArray(h) { px[it * W + x] }
            val c = chain(col) ?: continue
            if (abs(c.second - s) <= s / 8 + 1) { y0 = c.first; break }
        }
        if (y0 < 0) return null

        return Rect(
            (x0 * scale).toInt(), (y0 * scale).toInt(),
            ((x0 + 8 * s) * scale).toInt(), ((y0 + 8 * s) * scale).toInt()
        )
    }

    private fun near(a: Int, b: Int, t: Int): Boolean =
        abs(((a shr 16) and 255) - ((b shr 16) and 255)) +
        abs(((a shr 8) and 255) - ((b shr 8) and 255)) +
        abs((a and 255) - (b and 255)) <= t

    /** Finds 8 touching, equal-size runs of alternating colour. Returns (start, size). */
    private fun chain(line: IntArray): Pair<Int, Int>? {
        val st = ArrayList<Int>(); val ln = ArrayList<Int>(); val co = ArrayList<Int>()
        var i = 0
        while (i < line.size) {
            var j = i + 1
            while (j < line.size && near(line[j], line[i], 30)) j++
            if (j - i >= 12) { st.add(i); ln.add(j - i); co.add(line[i]) }
            i = j
        }
        for (a in 0..st.size - 8) {
            val s = ln[a]
            var ok = true
            for (k in 0 until 8) {
                if (abs(ln[a + k] - s) > s / 8 + 1) { ok = false; break }
                if (k > 0) {
                    if (abs(st[a + k - 1] + ln[a + k - 1] - st[a + k]) > 3) { ok = false; break }
                    if (near(co[a + k], co[a + k - 1], 20)) { ok = false; break }
                }
            }
            if (ok) return Pair(st[a], s)
        }
        return null
    }
}
