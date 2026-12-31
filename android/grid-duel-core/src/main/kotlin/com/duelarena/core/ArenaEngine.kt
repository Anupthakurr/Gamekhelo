package com.duelarena.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.random.Random

/**
 * Exact pure-Kotlin port of `DuelArena_Six_Games_Kit/gameplay/rules.js` and `LPATH` from `boards.js`.
 * Verified against all 72 complete matches (9,923 actions) in `shared-tests/replays.json`.
 */
object ArenaRules {
    val GAMES: List<String> = ArenaGameId.entries.map { it.id }

    val JUMPS: Map<Int, Int> = linkedMapOf(
        3 to 22, 8 to 30, 25 to 46, 40 to 59, 52 to 72, 69 to 90, 80 to 99,
        19 to 2, 36 to 17, 48 to 29, 64 to 45, 88 to 67, 97 to 75,
    )

    val LUDO_SAFE: Set<Int> = setOf(0, 8, 13, 21, 26, 34, 39, 47)

    // Exact 52-cell Ludo path from `gameplay/boards.js` LPATH
    val LUDO_PATH: List<Pair<Int, Int>> = listOf(
        1 to 6, 2 to 6, 3 to 6, 4 to 6, 5 to 6,
        6 to 5, 6 to 4, 6 to 3, 6 to 2, 6 to 1, 6 to 0,
        7 to 0,
        8 to 0, 8 to 1, 8 to 2, 8 to 3, 8 to 4, 8 to 5,
        9 to 6, 10 to 6, 11 to 6, 12 to 6, 13 to 6, 14 to 6,
        14 to 7,
        14 to 8, 13 to 8, 12 to 8, 11 to 8, 10 to 8, 9 to 8,
        8 to 9, 8 to 10, 8 to 11, 8 to 12, 8 to 13, 8 to 14,
        7 to 14,
        6 to 14, 6 to 13, 6 to 12, 6 to 11, 6 to 10, 6 to 9,
        5 to 8, 4 to 8, 3 to 8, 2 to 8, 1 to 8, 0 to 8,
        0 to 7,
        0 to 6,
    )

    private val DIRS = arrayOf(intArrayOf(1, 0), intArrayOf(0, 1), intArrayOf(1, 1), intArrayOf(1, -1))
    private val DIAG = arrayOf(intArrayOf(1, 1), intArrayOf(1, -1), intArrayOf(-1, 1), intArrayOf(-1, -1))
    private val STRAIGHT = arrayOf(intArrayOf(1, 0), intArrayOf(0, 1), intArrayOf(-1, 0), intArrayOf(0, -1))
    private val ALL_DIRS = STRAIGHT + DIAG
    private val KNIGHTS = arrayOf(
        intArrayOf(1, 2), intArrayOf(2, 1), intArrayOf(-1, 2), intArrayOf(-2, 1),
        intArrayOf(1, -2), intArrayOf(2, -1), intArrayOf(-1, -2), intArrayOf(-2, -1),
    )
    private val CHESS_MATERIAL = intArrayOf(0, 100, 310, 330, 510, 900, 20000)

    private fun xy(x: Int, y: Int, n: Int = 8): Int = if (x in 0 until n && y in 0 until n) y * n + x else -1
    private fun step(i: Int, dx: Int, dy: Int, n: Int = 8): Int = xy(i % n + dx, i / n + dy, n)
    private fun owner(v: Int): Int = when {
        v > 0 -> 0
        v < 0 -> 1
        else -> -1
    }
    private fun sign(p: Int): Int = if (p == 0) 1 else -1

    fun boxEdges(i: Int): IntArray {
        val x = i % 4
        val y = i shr 2
        return intArrayOf(i, i + 4, 20 + y * 5 + x, 21 + y * 5 + x)
    }

    fun ludoTrack(tokenIdx: Int, progress: Int): Int =
        if (progress in 0..50) (progress + if (tokenIdx < 4) 0 else 26) % 52 else -1

    private fun ludoVictims(s: ArenaState, tokenIdx: Int, to: Int): List<Int> {
        val cell = ludoTrack(tokenIdx, to)
        if (cell == -1 || cell in LUDO_SAFE) return emptyList()
        val res = mutableListOf<Int>()
        for (j in s.b.indices) {
            if ((tokenIdx < 4) != (j < 4) && ludoTrack(j, s.b[j]) == cell) {
                res.add(j)
            }
        }
        return res
    }

    fun create(id: String): ArenaState {
        val base = when (id) {
            "grid" -> ArenaState(id = id, b = List(49) { 0 })
            "boxes" -> ArenaState(id = id, b = List(40) { 0 }, claim = List(16) { 0 }, score = listOf(0, 0))
            "ludo" -> ArenaState(id = id, b = List(8) { -1 }, die = 0, sixes = 0)
            "snakes" -> ArenaState(id = id, b = listOf(0, 0))
            "checkers" -> {
                val b = MutableList(64) { 0 }
                for (i in 0 until 64) {
                    if (((i % 8) + (i shr 3)) % 2 == 1) {
                        b[i] = when {
                            i < 24 -> -1
                            i >= 40 -> 1
                            else -> 0
                        }
                    }
                }
                ArenaState(id = id, b = b, chain = -1, quiet = 0)
            }
            "chess" -> {
                val row = listOf(4, 2, 3, 5, 6, 3, 2, 4)
                val b = row.map { -it } + List(8) { -1 } + List(32) { 0 } + List(8) { 1 } + row
                ArenaState(id = id, b = b, rights = 15, ep = -1, quiet = 0)
            }
            else -> throw IllegalArgumentException("Unknown game: $id")
        }
        return if (id == "checkers" || id == "chess") {
            base.copy(hist = listOf(positionKey(base)))
        } else base
    }

    private fun gridLine(b: List<Int>, i: Int, p: Int): List<Int>? {
        for (dir in DIRS) {
            val dx = dir[0]
            val dy = dir[1]
            val seq = ArrayDeque<Int>()
            seq.add(i)
            for (d in intArrayOf(-1, 1)) {
                var j = step(i, d * dx, d * dy, 7)
                while (j >= 0 && b[j] == p + 1) {
                    if (d < 0) seq.addFirst(j) else seq.addLast(j)
                    j = step(j, d * dx, d * dy, 7)
                }
            }
            if (seq.size >= 5) return seq.toList()
        }
        return null
    }

    private fun checkersActions(s: ArenaState): List<ArenaAction> {
        val quiet = mutableListOf<ArenaAction>()
        val hits = mutableListOf<ArenaAction>()
        for (i in 0 until 64) {
            val v = s.b[i]
            if (owner(v) != s.turn || (s.chain >= 0 && s.chain != i)) continue
            for (dir in DIAG) {
                val dx = dir[0]
                val dy = dir[1]
                val sgn = if (v > 0) 1 else -1
                if (abs(v) == 1 && dy != -sgn) continue
                val j = step(i, dx, dy)
                if (j < 0) continue
                if (s.b[j] == 0) {
                    quiet.add(ArenaAction(from = i, to = j))
                } else if (owner(s.b[j]) == 1 - s.turn) {
                    val k = step(j, dx, dy)
                    if (k >= 0 && s.b[k] == 0) {
                        hits.add(ArenaAction(from = i, to = k, capture = j))
                    }
                }
            }
        }
        return if (hits.isNotEmpty() || s.chain >= 0) hits else quiet
    }

    private fun attacked(b: List<Int>, idx: Int, byPlayer: Int): Boolean {
        if (idx < 0) return false
        val z = sign(byPlayer)
        for (dx in intArrayOf(-1, 1)) {
            val pIdx = step(idx, dx, z)
            if (pIdx >= 0 && b[pIdx] == z) return true
        }
        for (k in KNIGHTS) {
            val nIdx = step(idx, k[0], k[1])
            if (nIdx >= 0 && b[nIdx] == z * 2) return true
        }
        for (d in 0 until 8) {
            val dx = ALL_DIRS[d][0]
            val dy = ALL_DIRS[d][1]
            var j = step(idx, dx, dy)
            var dist = 1
            while (j >= 0) {
                val v = b[j] * z
                if (v != 0) {
                    if (v == 5 || v == (if (d < 4) 4 else 3) || (dist == 1 && v == 6)) return true
                    break
                }
                j = step(j, dx, dy)
                dist++
            }
        }
        return false
    }

    fun isInCheck(s: ArenaState, p: Int = s.turn): Boolean {
        val kingIdx = s.b.indexOf(6 * sign(p))
        return attacked(s.b, kingIdx, 1 - p)
    }

    private fun applyChessBoard(b: List<Int>, m: ArenaAction): List<Int> {
        val a = b.toMutableList()
        val from = m.from!!
        val to = m.to!!
        val v = b[from]
        val vSign = if (v > 0) 1 else -1
        a[to] = if (m.promote != null) vSign * m.promote else v
        a[from] = 0
        if (m.ep != null) a[m.ep] = 0
        if (m.rook != null) {
            a[(to + from) / 2] = a[m.rook]
            a[m.rook] = 0
        }
        return a
    }

    private fun chessActions(s: ArenaState): List<ArenaAction> {
        val b = s.b
        val p = s.turn
        val z = sign(p)
        val op = 1 - p
        val ki = b.indexOf(6 * z)
        val ms = mutableListOf<ArenaAction>()

        for (i in 0 until 64) {
            if (owner(b[i]) != p) continue
            val type = abs(b[i])

            fun add(j: Int, ep: Int? = null, rook: Int? = null) {
                if (j < 0 || owner(b[j]) == p || abs(b[j]) == 6) return
                val m = ArenaAction(from = i, to = j, ep = ep, rook = rook)
                val nextB = applyChessBoard(b, m)
                if (attacked(nextB, if (type == 6) j else ki, op)) return
                if (type == 1 && (j < 8 || j >= 56)) {
                    for (promo in intArrayOf(5, 4, 3, 2)) {
                        ms.add(m.copy(promote = promo))
                    }
                } else {
                    ms.add(m)
                }
            }

            when (type) {
                1 -> {
                    val j = step(i, 0, -z)
                    if (j >= 0 && b[j] == 0) {
                        add(j)
                        val startRank = if (p == 0) 6 else 1
                        val j2 = j - 8 * z
                        if ((i shr 3) == startRank && j2 in 0..63 && b[j2] == 0) add(j2)
                    }
                    for (dx in intArrayOf(-1, 1)) {
                        val h = step(i, dx, -z)
                        if (h < 0) continue
                        if (owner(b[h]) == op) {
                            add(h)
                        } else if (h == s.ep && h + 8 * z in 0..63 && b[h + 8 * z] == -z) {
                            add(h, ep = h + 8 * z)
                        }
                    }
                }
                2 -> for (k in KNIGHTS) add(step(i, k[0], k[1]))
                6 -> {
                    for (dir in ALL_DIRS) add(step(i, dir[0], dir[1]))
                    val homeKing = if (p == 0) 60 else 4
                    if (i == homeKing && !attacked(b, i, op)) {
                        for (d in intArrayOf(-1, 1)) {
                            val rook = i + if (d == 1) 3 else -4
                            val mask = (if (p == 0) 1 else 4) * (if (d == 1) 1 else 2)
                            if ((s.rights and mask) == 0) continue
                            if (b[rook] != 4 * z || b[i + d] != 0 || b[i + 2 * d] != 0) continue
                            if (d == -1 && b[i - 3] != 0) continue
                            if (!attacked(applyChessBoard(b, ArenaAction(from = i, to = i + d)), i + d, op)) {
                                add(i + d * 2, rook = rook)
                            }
                        }
                    }
                }
                else -> {
                    val dirs = when (type) {
                        3 -> DIAG
                        4 -> STRAIGHT
                        else -> ALL_DIRS
                    }
                    for (dir in dirs) {
                        var j = step(i, dir[0], dir[1])
                        while (j >= 0) {
                            add(j)
                            if (b[j] != 0) break
                            j = step(j, dir[0], dir[1])
                        }
                    }
                }
            }
        }
        return ms
    }

    private fun isDeadMaterial(b: List<Int>): Boolean {
        val ids = mutableListOf<Int>()
        for (i in b.indices) {
            if (b[i] != 0 && abs(b[i]) != 6) ids.add(i)
        }
        if (ids.size == 1) return abs(b[ids[0]]) in setOf(2, 3)
        if (ids.all { abs(b[it]) == 3 }) {
            val colors = ids.map { ((it shr 3) + it) % 2 }.toSet()
            return colors.size <= 1
        }
        return false
    }

    private fun positionKey(s: ArenaState): String {
        val ep = if (s.id == "chess" && s.ep >= 0 && chessActions(s).any { it.ep != null }) s.ep else -1
        return "${s.b.joinToString(",")}|${s.turn}|${s.rights}|$ep"
    }

    private fun chessStep(s: ArenaState, m: ArenaAction): ArenaState {
        val v = s.b[m.from!!]
        val capture = s.b[m.to!!] != 0
        val p = s.turn
        val nextB = applyChessBoard(s.b, m)
        var rights = s.rights
        if (abs(v) == 6) rights = rights and (if (p != 0) 3 else 12)
        val castleMask = mapOf(63 to 1, 56 to 2, 7 to 4, 0 to 8)
        rights = rights and ((castleMask[m.from] ?: 0) or (castleMask[m.to] ?: 0)).inv()
        val ep = if (abs(v) == 1 && abs(m.to - m.from) == 16) (m.to + m.from) / 2 else -1
        val quiet = if (capture || abs(v) == 1) 0 else s.quiet + 1
        return s.copy(b = nextB, rights = rights, ep = ep, quiet = quiet, turn = 1 - p)
    }

    private fun judge(s: ArenaState): ArenaState {
        val isChess = s.id == "chess"
        val baseHist = if (s.quiet == 0) emptyList() else s.hist
        val k = positionKey(s)
        val hist = baseHist + k
        val withHist = s.copy(hist = hist)
        val acts = actions(withHist)
        return when {
            acts.isEmpty() -> {
                if (!isChess) withHist.copy(result = 1 - withHist.turn, reason = "No moves left")
                else if (isInCheck(withHist)) withHist.copy(result = 1 - withHist.turn, reason = "Checkmate")
                else withHist.copy(result = 2, reason = "Stalemate")
            }
            isChess && isDeadMaterial(withHist.b) -> withHist.copy(result = 2, reason = "Insufficient material")
            hist.count { it == k } >= 3 -> withHist.copy(result = 2, reason = "Threefold repetition")
            withHist.quiet >= (if (isChess) 100 else 80) -> withHist.copy(
                result = 2,
                reason = if (isChess) "50-move rule" else "40 quiet moves",
            )
            else -> withHist
        }
    }

    fun actions(s: ArenaState): List<ArenaAction> {
        if (s.result != null) return emptyList()
        return when (s.id) {
            "grid", "boxes" -> s.b.mapIndexedNotNull { idx, v -> if (v == 0) ArenaAction(to = idx) else null }
            "chess" -> chessActions(s)
            "checkers" -> checkersActions(s)
            "snakes" -> listOf(ArenaAction(roll = true))
            "ludo" -> {
                if (s.die == 0) {
                    listOf(ArenaAction(roll = true))
                } else {
                    s.b.mapIndexedNotNull { i, v ->
                        if (i / 4 != s.turn || (v == -1 && s.die != 6)) return@mapIndexedNotNull null
                        val to = if (v == -1) 0 else v + s.die
                        if (to <= 56) ArenaAction(token = i, to = to) else null
                    }
                }
            }
            else -> throw IllegalArgumentException("Unknown game: ${s.id}")
        }
    }

    fun findCanonicalAction(s: ArenaState, requested: ArenaAction): ArenaAction? {
        return actions(s).firstOrNull { it == requested }
    }

    fun apply(state: ArenaState, requested: ArenaAction, die: Int? = null): ArenaState {
        val m = findCanonicalAction(state, requested)
            ?: throw IllegalArgumentException("Illegal action $requested for ${state.id}")
        val isRoll = m.roll == true
        if (isRoll && (die == null || die !in 1..6)) throw IllegalArgumentException("Invalid die: $die")
        if (!isRoll && die != null) throw IllegalArgumentException("Unexpected die for non-roll action")

        val p = state.turn
        val lastBase = ArenaLastAction(
            to = m.to, from = m.from, promote = m.promote, capture = m.capture,
            ep = m.ep, rook = m.rook, token = m.token, roll = m.roll,
            die = if (isRoll) die else null,
        )
        val ply = state.ply + 1

        return when (state.id) {
            "grid" -> {
                val b = state.b.toMutableList()
                b[m.to!!] = p + 1
                val winLine = gridLine(b, m.to, p)
                when {
                    winLine != null -> state.copy(b = b, line = winLine, result = p, reason = "Five in a row", turn = 1 - p, ply = ply, last = lastBase)
                    !b.contains(0) -> state.copy(b = b, line = null, result = 2, reason = "Full board", turn = 1 - p, ply = ply, last = lastBase)
                    else -> state.copy(b = b, line = null, turn = 1 - p, ply = ply, last = lastBase)
                }
            }
            "boxes" -> {
                val b = state.b.toMutableList()
                b[m.to!!] = p + 1
                val claim = (state.claim ?: List(16) { 0 }).toMutableList()
                val sc = (state.score ?: listOf(0, 0)).toMutableList()
                var got = 0
                for (i in 0 until 16) {
                    if (claim[i] == 0 && boxEdges(i).all { b[it] != 0 }) {
                        claim[i] = p + 1
                        sc[p]++
                        got++
                    }
                }
                val total = sc[0] + sc[1]
                val nextTurn = if (got == 0) 1 - p else p
                val res = if (total == 16) {
                    when {
                        sc[0] == 8 -> 2
                        sc[0] > 8 -> 0
                        else -> 1
                    }
                } else null
                val reason = if (res != null) "${sc[0]} – ${sc[1]} boxes" else ""
                state.copy(
                    b = b, claim = claim, score = sc, turn = nextTurn,
                    result = res, reason = reason, ply = ply, last = lastBase.copy(got = got),
                )
            }
            "snakes" -> {
                val dest = state.b[p] + die!!
                val b = state.b.toMutableList()
                if (dest <= 100) b[p] = JUMPS[dest] ?: dest
                val res = if (b[p] == 100) p else null
                val reason = if (res != null) "Reached 100" else ""
                state.copy(b = b, turn = 1 - p, result = res, reason = reason, ply = ply, last = lastBase.copy(landed = dest))
            }
            "ludo" -> {
                if (isRoll) {
                    val d = die!!
                    val nextSixes = if (d == 6) state.sixes + 1 else 0
                    val temp = state.copy(die = d, sixes = nextSixes, ply = ply, last = lastBase)
                    val legalAfterRoll = actions(temp)
                    if (nextSixes == 3 || legalAfterRoll.isEmpty()) {
                        val skipMsg = if (nextSixes == 3) "Third six" else "No legal move"
                        val changeTurn = d != 6 || nextSixes == 3
                        temp.copy(
                            die = 0,
                            turn = if (changeTurn) 1 - p else p,
                            sixes = if (changeTurn) 0 else nextSixes,
                            last = lastBase.copy(skip = skipMsg),
                        )
                    } else {
                        temp
                    }
                } else {
                    val d = state.die
                    val tok = m.token!!
                    val to = m.to!!
                    val caught = ludoVictims(state, tok, to)
                    val b = state.b.toMutableList()
                    for (j in caught) b[j] = -1
                    b[tok] = to
                    val won = b.subList(p * 4, p * 4 + 4).all { it == 56 }
                    val keepsTurn = caught.isNotEmpty() || d == 6
                    state.copy(
                        b = b,
                        die = 0,
                        turn = if (keepsTurn) p else 1 - p,
                        sixes = if (keepsTurn) state.sixes else 0,
                        result = if (won) p else null,
                        reason = if (won) "Four home" else "",
                        ply = ply,
                        last = lastBase.copy(die = d, caught = caught),
                    )
                }
            }
            "checkers" -> {
                val b = state.b.toMutableList()
                val from = m.from!!
                val to = m.to!!
                var v = b[from]
                b[from] = 0
                val crown = abs(v) == 1 && (to < 8 || to >= 56)
                if (crown) v *= 2
                b[to] = v
                if (m.capture != null) b[m.capture] = 0
                val quiet = if (m.capture != null || abs(v) == 1 || crown) 0 else state.quiet + 1
                val chained = state.copy(b = b, quiet = quiet, chain = to, ply = ply, last = lastBase)
                if (m.capture != null && !crown && checkersActions(chained).isNotEmpty()) {
                    chained
                } else {
                    judge(chained.copy(chain = -1, turn = 1 - p))
                }
            }
            "chess" -> {
                val stepped = chessStep(state, m).copy(ply = ply, last = lastBase)
                judge(stepped)
            }
            else -> throw IllegalArgumentException("Unknown game: ${state.id}")
        }
    }

    private fun scoreBotMove(s: ArenaState, m: ArenaAction): Double {
        return when (s.id) {
            "grid" -> {
                var value = 0.0
                for (p in intArrayOf(s.turn, 1 - s.turn)) {
                    val tempB = s.b.toMutableList()
                    tempB[m.to!!] = p + 1
                    if (gridLine(tempB, m.to, p) != null) return if (p == s.turn) 1e7 else 1e6
                    for (dir in DIRS) {
                        val dx = dir[0]
                        val dy = dir[1]
                        for (start in -4..0) {
                            var count = 0
                            for (j in start until start + 5) {
                                val off = step(m.to, j * dx, j * dy, 7)
                                if (off < 0 || s.b[off] == 2 - p) {
                                    count = -1
                                    break
                                }
                                if (s.b[off] == p + 1) count++
                            }
                            if (count >= 0) value += 11.0.pow(count) * if (p == s.turn) 1.25 else 1.0
                        }
                    }
                }
                value
            }
            "boxes" -> {
                var sc = 0.0
                for (i in 0 until 16) {
                    val e = boxEdges(i)
                    if (m.to!! !in e) continue
                    val n = e.count { s.b[it] != 0 }
                    sc += when (n) {
                        3 -> 20.0
                        2 -> -5.0
                        else -> 0.0
                    }
                }
                sc
            }
            "ludo" -> {
                val tok = m.token!!
                val to = m.to!!
                (if (to == 56) 500.0 else 0.0) +
                    ludoVictims(s, tok, to).size * 100.0 +
                    (if (s.b[tok] == -1) 45.0 else 0.0) +
                    (if (ludoTrack(tok, to) in LUDO_SAFE) 25.0 else 0.0) +
                    to * 0.1
            }
            "checkers" -> {
                val q = apply(s, m)
                if (q.result == s.turn) return 500.0
                val threat = actions(q).any { it.capture != null }
                val wasMan = abs(s.b[m.from!!]) == 1
                val isKing = abs(q.b[m.to!!]) == 2
                (if (m.capture != null) 40.0 else 0.0) +
                    (if (wasMan && isKing) 30.0 else 0.0) +
                    (if (threat) (if (q.turn == s.turn) 32.0 else -22.0) else 0.0) -
                    abs((m.to % 8) - 3.5)
            }
            "chess" -> {
                val n = chessStep(s, m)
                val replies = chessActions(n)
                val givesCheck = isInCheck(n)
                if (replies.isEmpty()) return if (givesCheck) 1e6 else -50.0
                val risk = replies.maxOfOrNull { CHESS_MATERIAL[abs(n.b[it.to!!])] + if (it.ep != null) 100 else 0 } ?: 0
                CHESS_MATERIAL[abs(s.b[m.to!!])].toDouble() +
                    (if (m.ep != null) 100.0 else 0.0) +
                    (if (m.promote != null) (CHESS_MATERIAL[m.promote] - 100).toDouble() else 0.0) +
                    (if (givesCheck) 25.0 else 0.0) +
                    (if (m.rook != null) 35.0 else 0.0) -
                    risk - 2.0 * (abs((m.to!! % 8) - 3.5) + abs((m.to shr 3) - 3.5))
            }
            else -> 0.0
        }
    }

    /**
     * Off-thread bot supporting difficulty tiers on strategy games and uniform legal choice on dice games.
     * Supports cooperative cancellation so restarts immediately discard stale searches.
     */
    fun bot(
        s: ArenaState,
        difficulty: AiDifficulty = AiDifficulty.MEDIUM,
        random: Random = Random.Default,
        isCancelled: () -> Boolean = { false },
    ): ArenaAction? {
        val list = actions(s)
        if (list.isEmpty() || isCancelled()) return null
        if (list.size == 1) return list.first()
        if (difficulty == AiDifficulty.EASY && s.id != "ludo" && s.id != "snakes") {
            return list[random.nextInt(list.size)]
        }

        // Reuse deep time-budgeted GridDuelAi on Hard/Expert for Grid Duel!
        if (s.id == "grid" && (difficulty == AiDifficulty.HARD || difficulty == AiDifficulty.EXPERT)) {
            val mapped = GridDuelState(
                cells = s.b,
                firstPlayer = PlayerMark.P1,
                currentPlayer = if (s.turn == 0) PlayerMark.P1 else PlayerMark.P2,
                moveCount = s.ply,
                version = s.ply,
            )
            val chosen = GridDuelAi(random).chooseMove(mapped, difficulty, difficulty.timeBudgetMs, isCancelled)
                ?: return null
            return ArenaAction(to = chosen.row * 7 + chosen.col)
        }

        var best: ArenaAction = list.first()
        var high = Double.NEGATIVE_INFINITY
        val deadline = System.nanoTime() + max(150L, difficulty.timeBudgetMs) * 1_000_000L
        for (m in list) {
            if (isCancelled()) return null
            var value = scoreBotMove(s, m) + random.nextDouble() * (if (difficulty == AiDifficulty.MEDIUM) 0.45 else 0.15)
            // One-ply lookahead bonus on Hard/Expert for Chess, Checkers, and Boxes
            if ((difficulty == AiDifficulty.HARD || difficulty == AiDifficulty.EXPERT) &&
                s.id in setOf("chess", "checkers", "boxes") &&
                System.nanoTime() < deadline
            ) {
                val after = apply(s, m)
                if (after.result == s.turn) return m
                if (after.result == null && after.turn != s.turn) {
                    val oppList = actions(after)
                    if (oppList.isNotEmpty()) {
                        val worst = oppList.take(12).maxOf { scoreBotMove(after, it) }
                        value -= worst * 0.45
                    }
                }
            }
            if (value > high) {
                high = value
                best = m
            }
        }
        return best
    }
}

object ArenaRegistry {
    val all: List<ArenaGameEngine> = ArenaGameId.entries.map { meta ->
        object : ArenaGameEngine {
            override val meta: ArenaGameId = meta
            override fun create(): ArenaState = ArenaRules.create(meta.id)
            override fun actions(state: ArenaState): List<ArenaAction> = ArenaRules.actions(state)
            override fun apply(state: ArenaState, requested: ArenaAction, die: Int?): ArenaState =
                ArenaRules.apply(state, requested, die)
            override fun bot(state: ArenaState, random: Random): ArenaAction? =
                ArenaRules.bot(state, AiDifficulty.MEDIUM, random)
        }
    }

    fun get(id: String): ArenaGameEngine = all.firstOrNull { it.meta.id == id }
        ?: throw IllegalArgumentException("Unknown game: $id")
}
