package com.chessarrow

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import kotlin.math.abs

class Sq(val occ: Boolean, val mask: BooleanArray, val luma: Float)

object PieceReader {
    private const val N = 16
    private val samples = ArrayList<Pair<Int, BooleanArray>>()
    private var lumaThr = 130f

    fun ready() = samples.isNotEmpty()

    fun load(ctx: Context) {
        val s = ctx.getSharedPreferences("pieces", Context.MODE_PRIVATE).getString("t", null) ?: return
        try {
            val parts = s.split("|")
            lumaThr = parts[0].toFloat()
            samples.clear()
            for (i in 1 until parts.size) {
                val (t, bits) = parts[i].split(",")
                samples.add(t.toInt() to BooleanArray(N * N) { bits[it] == '1' })
            }
        } catch (_: Exception) { samples.clear() }
    }

    fun save(ctx: Context) {
        val sb = StringBuilder(lumaThr.toString())
        for ((t, m) in samples) {
            sb.append('|').append(t).append(',')
            for (x in m) sb.append(if (x) '1' else '0')
        }
        ctx.getSharedPreferences("pieces", Context.MODE_PRIVATE).edit().putString("t", sb.toString()).apply()
    }

    /** Index = screenRow*8 + screenCol (row 0 = top). */
    fun features(bmp: Bitmap, r: Rect): Array<Sq> {
        val cw = r.width() / 8f
        val ch = r.height() / 8f
        val mx = bmp.width - 1
        val my = bmp.height - 1
        return Array(64) { i ->
            val x0 = r.left + (i % 8) * cw
            val y0 = r.top + (i / 8) * ch
            fun px(u: Float, v: Float): Int =
                bmp.getPixel((x0 + u * cw).toInt().coerceIn(0, mx), (y0 + v * ch).toInt().coerceIn(0, my))

            val cnt = HashMap<Int, Int>()
            val first = HashMap<Int, Int>()
            for (k in 0 until 20) {
                val t = 0.06f + 0.88f * k / 19f
                for (e in 0 until 4) {
                    val c = when (e) {
                        0 -> px(t, 0.05f); 1 -> px(t, 0.95f); 2 -> px(0.05f, t); else -> px(0.95f, t)
                    }
                    val key = (((c shr 20) and 15) shl 8) or (((c shr 12) and 15) shl 4) or ((c shr 4) and 15)
                    cnt[key] = (cnt[key] ?: 0) + 1
                    if (!first.containsKey(key)) first[key] = c
                }
            }
            val bg = first[cnt.maxByOrNull { it.value }!!.key]!!
            val br = (bg shr 16) and 255; val bgg = (bg shr 8) and 255; val bb = bg and 255
            val mask = BooleanArray(N * N)
            var on = 0
            var lsum = 0f
            for (j in 0 until N) for (k in 0 until N) {
                val c = px(0.04f + 0.92f * (k + 0.5f) / N, 0.04f + 0.92f * (j + 0.5f) / N)
                val rr = (c shr 16) and 255; val gg = (c shr 8) and 255; val b2 = c and 255
                if (abs(rr - br) + abs(gg - bgg) + abs(b2 - bb) > 60) {
                    mask[j * N + k] = true
                    on++
                    lsum += 0.299f * rr + 0.587f * gg + 0.114f * b2
                }
            }
            Sq(on > 24, mask, if (on > 0) lsum / on else 0f)
        }
    }

    private fun ham(a: BooleanArray, b: BooleanArray): Int {
        var d = 0
        for (k in a.indices) if (a[k] != b[k]) d++
        return d
    }

    /** Learns piece shapes when the starting position is on screen. 0 = no, 1 = white at bottom, 2 = black at bottom. */
    fun tryCalibrate(f: Array<Sq>): Int {
        for (r in 0..7) for (c in 0..7) {
            val shouldOcc = r <= 1 || r >= 6
            if (f[r * 8 + c].occ != shouldOcc) return 0
        }
        var top = 0f; var bot = 0f
        for (r in 0..1) for (c in 0..7) top += f[r * 8 + c].luma
        for (r in 6..7) for (c in 0..7) bot += f[r * 8 + c].luma
        top /= 16f; bot /= 16f
        if (abs(top - bot) < 40f) return 0
        val whiteBottom = bot > top
        val mid = (top + bot) / 2f
        for (r in 0..7) for (c in 0..7) {
            if (r in 2..5) continue
            val shouldBeBright = if (whiteBottom) r >= 6 else r <= 1
            if ((f[r * 8 + c].luma > mid) != shouldBeBright) return 0
        }
        for (row in intArrayOf(1, 6)) for (c in 1..7) {
            if (ham(f[row * 8].mask, f[row * 8 + c].mask) > 60) return 0
        }
        val back = if (whiteBottom) "RNBQKBNR" else "RNBKQBNR"
        samples.clear()
        lumaThr = mid
        for (r in 0..7) for (c in 0..7) {
            if (r in 2..5) continue
            val type = if (r == 0 || r == 7) "PNBRQK".indexOf(back[c]) + 1 else 1
            samples.add(type to f[r * 8 + c].mask.copyOf())
        }
        return if (whiteBottom) 1 else 2
    }

    private fun classify(s: Sq): Int {
        if (!s.occ) return 0
        var best = 999; var bt = 0
        for ((t, m) in samples) {
            val d = ham(m, s.mask)
            if (d < best) { best = d; bt = t }
        }
        if (best > 80) return 99
        return if (s.luma > lumaThr) bt else -bt
    }

    /** Board as rank*8+file (a1 = 0) or null if unreadable. */
    fun readBoard(f: Array<Sq>, whiteBottom: Boolean): IntArray? {
        val b = IntArray(64)
        var wk = 0; var bk = 0
        for (r in 0..7) for (c in 0..7) {
            val v = classify(f[r * 8 + c])
            if (v == 99) return null
            val file = if (whiteBottom) c else 7 - c
            val rank = if (whiteBottom) 7 - r else r
            b[rank * 8 + file] = v
            if (v == 6) wk++
            if (v == -6) bk++
        }
        if (wk != 1 || bk != 1) return null
        return b
    }

    fun guessWhiteBottom(f: Array<Sq>): Boolean {
        var ws = 0f; var wn = 0; var bs = 0f; var bn = 0
        for (i in 0..63) if (f[i].occ) {
            val row = i / 8
            if (f[i].luma > lumaThr) { ws += row; wn++ } else { bs += row; bn++ }
        }
        if (wn == 0 || bn == 0) return true
        return ws / wn > bs / bn
    }
}

class GameTracker {
    var pos: Pos? = null
    var whiteBottom = true
    var started = false
    private val start = Chess.startPos()

    fun reset(wb: Boolean) { whiteBottom = wb; pos = Chess.startPos(); started = true }

    fun update(b: IntArray): Pos {
        if (b.contentEquals(start.b)) { val p = Chess.startPos(); pos = p; started = true; return p }
        val cur = pos
        if (cur != null) {
            if (b.contentEquals(cur.b)) return cur
            val l1 = Chess.legal(cur)
            for (m in l1) {
                val q = Chess.make(cur, m)
                if (b.contentEquals(q.b)) { pos = q; return q }
            }
            for (m in l1) {
                val q = Chess.make(cur, m)
                for (m2 in Chess.legal(q)) {
                    val q2 = Chess.make(q, m2)
                    if (b.contentEquals(q2.b)) { pos = q2; return q2 }
                }
            }
        }
        val g = Chess.guess(b, whiteBottom) // unknown jump: assume it's your turn
        pos = g; started = true
        return g
    }
}
