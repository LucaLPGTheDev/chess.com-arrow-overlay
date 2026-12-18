package com.chessarrow

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max

class Pos(
    val b: IntArray = IntArray(64),
    var white: Boolean = true,
    var castle: Int = 15,
    var ep: Int = -1
) {
    fun copy() = Pos(b.copyOf(), white, castle, ep)
}

// Board index = rank*8 + file (a1 = 0, h8 = 63). White pieces > 0, black < 0.
// 1=P 2=N 3=B 4=R 5=Q 6=K. Move = from | to<<6 | promo<<12
object Chess {
    private val KN = arrayOf(
        intArrayOf(1, 2), intArrayOf(2, 1), intArrayOf(2, -1), intArrayOf(1, -2),
        intArrayOf(-1, -2), intArrayOf(-2, -1), intArrayOf(-2, 1), intArrayOf(-1, 2)
    )
    private val DIAG = arrayOf(intArrayOf(1, 1), intArrayOf(1, -1), intArrayOf(-1, 1), intArrayOf(-1, -1))
    private val STR = arrayOf(intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1))
    private val ALL = DIAG + STR

    fun startPos(): Pos {
        val p = Pos()
        val back = intArrayOf(4, 2, 3, 5, 6, 3, 2, 4)
        for (f in 0..7) {
            p.b[f] = back[f]; p.b[8 + f] = 1
            p.b[48 + f] = -1; p.b[56 + f] = -back[f]
        }
        return p
    }

    fun guess(b: IntArray, whiteToMove: Boolean): Pos {
        var c = 0
        if (b[4] == 6) { if (b[7] == 4) c = c or 1; if (b[0] == 4) c = c or 2 }
        if (b[60] == -6) { if (b[63] == -4) c = c or 4; if (b[56] == -4) c = c or 8 }
        return Pos(b.copyOf(), whiteToMove, c, -1)
    }

    fun attacked(b: IntArray, sq: Int, byWhite: Boolean): Boolean {
        val f = sq and 7; val r = sq shr 3
        val s = if (byWhite) 1 else -1
        val pr = r - s
        if (pr in 0..7) {
            for (df in intArrayOf(-1, 1)) {
                val pf = f + df
                if (pf in 0..7 && b[pr * 8 + pf] == s) return true
            }
        }
        for (d in KN) {
            val nf = f + d[0]; val nr = r + d[1]
            if (nf in 0..7 && nr in 0..7 && b[nr * 8 + nf] == s * 2) return true
        }
        for (df in -1..1) for (dr in -1..1) {
            if (df == 0 && dr == 0) continue
            val nf = f + df; val nr = r + dr
            if (nf in 0..7 && nr in 0..7 && b[nr * 8 + nf] == s * 6) return true
        }
        for (d in DIAG) {
            var nf = f + d[0]; var nr = r + d[1]
            while (nf in 0..7 && nr in 0..7) {
                val v = b[nr * 8 + nf]
                if (v != 0) { if (v == s * 3 || v == s * 5) return true; break }
                nf += d[0]; nr += d[1]
            }
        }
        for (d in STR) {
            var nf = f + d[0]; var nr = r + d[1]
            while (nf in 0..7 && nr in 0..7) {
                val v = b[nr * 8 + nf]
                if (v != 0) { if (v == s * 4 || v == s * 5) return true; break }
                nf += d[0]; nr += d[1]
            }
        }
        return false
    }

    private fun addPawn(out: ArrayList<Int>, from: Int, to: Int, nr: Int) {
        if (nr == 0 || nr == 7) {
            for (pr in 5 downTo 2) { out.add(from or (to shl 6) or (pr shl 12)) }
        } else {
            out.add(from or (to shl 6))
        }
    }

    private fun pseudo(p: Pos): ArrayList<Int> {
        val out = ArrayList<Int>()
        val s = if (p.white) 1 else -1
        for (sq in 0..63) {
            val v = p.b[sq] * s
            if (v <= 0) continue
            val f = sq and 7; val r = sq shr 3
            when (v) {
                1 -> {
                    val nr = r + s
                    if (nr in 0..7) {
                        val one = nr * 8 + f
                        if (p.b[one] == 0) {
                            addPawn(out, sq, one, nr)
                            val start = if (s == 1) 1 else 6
                            val two = (r + 2 * s) * 8 + f
                            if (r == start && p.b[two] == 0) out.add(sq or (two shl 6))
                        }
                        for (df in intArrayOf(-1, 1)) {
                            val nf = f + df
                            if (nf !in 0..7) continue
                            val t = nr * 8 + nf
                            if (p.b[t] * s < 0) addPawn(out, sq, t, nr)
                            else if (t == p.ep) out.add(sq or (t shl 6))
                        }
                    }
                }
                2 -> {
                    for (d in KN) {
                        val nf = f + d[0]; val nr = r + d[1]
                        if (nf !in 0..7 || nr !in 0..7) continue
                        if (p.b[nr * 8 + nf] * s > 0) continue
                        out.add(sq or ((nr * 8 + nf) shl 6))
                    }
                }
                6 -> {
                    for (df in -1..1) for (dr in -1..1) {
                        if (df == 0 && dr == 0) continue
                        val nf = f + df; val nr = r + dr
                        if (nf !in 0..7 || nr !in 0..7) continue
                        if (p.b[nr * 8 + nf] * s > 0) continue
                        out.add(sq or ((nr * 8 + nf) shl 6))
                    }
                    val base = if (s == 1) 0 else 56
                    val kb = if (s == 1) 1 else 4
                    val qb = if (s == 1) 2 else 8
                    if (sq == base + 4) {
                        val opp = !p.white
                        if ((p.castle and kb) != 0 && p.b[base + 5] == 0 && p.b[base + 6] == 0 &&
                            p.b[base + 7] == s * 4 &&
                            !attacked(p.b, base + 4, opp) && !attacked(p.b, base + 5, opp) &&
                            !attacked(p.b, base + 6, opp)
                        ) out.add(sq or ((base + 6) shl 6))
                        if ((p.castle and qb) != 0 && p.b[base + 1] == 0 && p.b[base + 2] == 0 &&
                            p.b[base + 3] == 0 && p.b[base] == s * 4 &&
                            !attacked(p.b, base + 4, opp) && !attacked(p.b, base + 3, opp) &&
                            !attacked(p.b, base + 2, opp)
                        ) out.add(sq or ((base + 2) shl 6))
                    }
                }
                else -> {
                    val dirs = when (v) { 3 -> DIAG; 4 -> STR; else -> ALL }
                    for (d in dirs) {
                        var nf = f + d[0]; var nr = r + d[1]
                        while (nf in 0..7 && nr in 0..7) {
                            val t = p.b[nr * 8 + nf]
                            if (t * s > 0) break
                            out.add(sq or ((nr * 8 + nf) shl 6))
                            if (t != 0) break
                            nf += d[0]; nr += d[1]
                        }
                    }
                }
            }
        }
        return out
    }

    fun make(p: Pos, m: Int): Pos {
        val q = p.copy()
        val from = m and 63; val to = (m shr 6) and 63; val promo = (m shr 12) and 7
        val v = q.b[from]; val s = if (p.white) 1 else -1; val t = abs(v)
        if (t == 1 && to == p.ep && (from and 7) != (to and 7) && q.b[to] == 0) q.b[to - 8 * s] = 0
        q.b[to] = if (promo != 0) promo * s else v
        q.b[from] = 0
        if (t == 6 && abs((to and 7) - (from and 7)) == 2) {
            if (to > from) { q.b[to - 1] = q.b[to + 1]; q.b[to + 1] = 0 }
            else { q.b[to + 1] = q.b[to - 2]; q.b[to - 2] = 0 }
        }
        for (x in intArrayOf(from, to)) {
            when (x) {
                0 -> q.castle = q.castle and 2.inv()
                7 -> q.castle = q.castle and 1.inv()
                56 -> q.castle = q.castle and 8.inv()
                63 -> q.castle = q.castle and 4.inv()
                4 -> q.castle = q.castle and 3.inv()
                60 -> q.castle = q.castle and 12.inv()
            }
        }
        q.ep = if (t == 1 && abs(to - from) == 16) (from + to) / 2 else -1
        q.white = !p.white
        return q
    }

    fun legal(p: Pos): List<Int> {
        val res = ArrayList<Int>()
        val s = if (p.white) 1 else -1
        for (m in pseudo(p)) {
            val q = make(p, m)
            var k = -1
            for (i in 0..63) if (q.b[i] == s * 6) { k = i; break }
            if (k >= 0 && !attacked(q.b, k, !p.white)) res.add(m)
        }
        return res
    }

    fun inCheck(p: Pos): Boolean {
        val s = if (p.white) 1 else -1
        for (i in 0..63) if (p.b[i] == s * 6) return attacked(p.b, i, !p.white)
        return false
    }
}

object Engine {
    private val VAL = intArrayOf(0, 100, 320, 330, 500, 900, 0)
    private val rnd = java.util.Random()

    private fun eval(p: Pos): Int {
        var sc = 0
        for (sq in 0..63) {
            val v = p.b[sq]; if (v == 0) continue
            val t = abs(v); val f = sq and 7; val r = sq shr 3
            val rr = if (v > 0) r else 7 - r
            var x = VAL[t]
            val dist = (abs(2 * f - 7) + abs(2 * r - 7)) / 2
            when (t) {
                1 -> { x += rr * 6; if (f == 3 || f == 4) x += rr * 3 }
                2, 3 -> x += (7 - dist) * 4
                5 -> x += (7 - dist)
            }
            sc += if (v > 0) x else -x
        }
        return if (p.white) sc else -sc
    }

    private fun isCapture(p: Pos, m: Int): Boolean {
        val from = m and 63; val to = (m shr 6) and 63
        return p.b[to] != 0 || (abs(p.b[from]) == 1 && to == p.ep)
    }

    private fun order(p: Pos, ms: List<Int>): List<Int> = ms.sortedByDescending { m ->
        val from = m and 63; val to = (m shr 6) and 63
        var s = 0
        val cap = abs(p.b[to])
        if (cap != 0) s += 10 * VAL[cap] - VAL[abs(p.b[from])]
        if (((m shr 12) and 7) != 0) s += 800
        s
    }

    private fun qs(p: Pos, alpha0: Int, beta: Int, d: Int): Int {
        val stand = eval(p)
        if (stand >= beta) return beta
        var alpha = max(alpha0, stand)
        if (d >= 4) return alpha
        for (m in order(p, Chess.legal(p).filter { isCapture(p, it) })) {
            val sc = -qs(Chess.make(p, m), -beta, -alpha, d + 1)
            if (sc >= beta) return beta
            if (sc > alpha) alpha = sc
        }
        return alpha
    }

    private fun search(p: Pos, depth: Int, alpha0: Int, beta: Int, ply: Int): Int {
        if (depth <= 0) return qs(p, alpha0, beta, 0)
        val moves = order(p, Chess.legal(p))
        if (moves.isEmpty()) return if (Chess.inCheck(p)) -30000 + ply else 0
        var alpha = alpha0
        for (m in moves) {
            val sc = -search(Chess.make(p, m), depth - 1, -beta, -alpha, ply + 1)
            if (sc >= beta) return beta
            if (sc > alpha) alpha = sc
        }
        return alpha
    }

    /** All legal moves with scores, best first. */
    fun rootScores(p: Pos, depth: Int): List<Pair<Int, Int>> =
        Chess.legal(p).map { m -> m to -search(Chess.make(p, m), depth - 1, -31000, 31000, 1) }
            .sortedByDescending { it.second }

    /** Picks a human-like move for the given Elo (lower Elo = more mistakes). */
    fun choose(p: Pos, elo: Int): Int? {
        val depth = if (elo < 1000) 2 else 3
        val r = rootScores(p, depth)
        if (r.isEmpty()) return null
        val temp = max(15, (2600 - elo) / 8).toDouble()
        val top = r.take(5)
        val best = top[0].second
        val w = top.map { exp(-(best - it.second) / temp) }
        var x = rnd.nextDouble() * w.sum()
        for (i in top.indices) { x -= w[i]; if (x <= 0) return top[i].first }
        return top[0].first
    }
}
