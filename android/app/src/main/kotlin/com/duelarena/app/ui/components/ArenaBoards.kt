package com.duelarena.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duelarena.app.R
import com.duelarena.app.ui.theme.BarlowCondensed
import com.duelarena.app.ui.theme.PrintColors
import com.duelarena.core.ArenaAction
import com.duelarena.core.ArenaGameId
import com.duelarena.core.ArenaRules
import com.duelarena.core.ArenaState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Six bespoke native Compose board renderers matching the exact geometry & print palette
 * of `DuelArena_Six_Games_Kit/gameplay/boards.js` and `reference` PNGs.
 */
@Composable
fun ArenaBoardHost(
    game: ArenaGameId,
    state: ArenaState,
    legalActions: List<ArenaAction>,
    selectedSquare: Int,
    enabled: Boolean,
    reducedMotion: Boolean,
    onSquareTap: (Int) -> Unit,
    onDirectAction: (ArenaAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (game) {
        ArenaGameId.GRID -> GridArenaBoard(state, enabled, reducedMotion, onSquareTap, modifier)
        ArenaGameId.CHESS -> ChessCheckersBoard(true, state, legalActions, selectedSquare, enabled, onSquareTap, modifier)
        ArenaGameId.CHECKERS -> ChessCheckersBoard(false, state, legalActions, selectedSquare, enabled, onSquareTap, modifier)
        ArenaGameId.BOXES -> DotsBoxesArenaBoard(state, legalActions, enabled, onDirectAction, modifier)
        ArenaGameId.LUDO -> LudoArenaBoard(state, legalActions, enabled, onDirectAction, modifier)
        ArenaGameId.SNAKES -> SnakesArenaBoard(state, modifier)
    }
}

private fun squareName(i: Int, n: Int): String = "${'A' + (i % n)}${n - (i / n)}"

// =========================================================================
// 1. GRID DUEL (7x7, kit duel_ring / duel_cross, corner intersections)
// =========================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GridArenaBoard(
    state: ArenaState,
    enabled: Boolean,
    reducedMotion: Boolean,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ring = painterResource(R.drawable.duel_ring)
    val cross = painterResource(R.drawable.duel_cross)
    val winSet = state.line?.toSet() ?: emptySet()
    var pickR by remember { mutableIntStateOf(3) }
    var pickC by remember { mutableIntStateOf(3) }

    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(PrintColors.Paper)
                .border(2.dp, PrintColors.Ink),
        ) {
            val needPicker = maxWidth / 7f < 47.dp
            Column(Modifier.fillMaxSize()) {
                for (r in 0 until 7) {
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        for (c in 0 until 7) {
                            val idx = r * 7 + c
                            val v = state.b.getOrElse(idx) { 0 }
                            val isLast = state.last?.to == idx
                            val isWin = idx in winSet
                            val desc = buildString {
                                append("Row ${r + 1}, column ${c + 1}, ")
                                when (v) {
                                    1 -> append("Vermilion ring")
                                    2 -> append("Ink cross")
                                    else -> append("empty")
                                }
                                if (isLast) append(", last move")
                                if (isWin) append(", winning line")
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(
                                        when {
                                            isWin -> PrintColors.PaperWin
                                            isLast -> PrintColors.PaperLastMove
                                            else -> PrintColors.Paper
                                        }
                                    )
                                    .border(0.6.dp, PrintColors.GridEssential)
                                    .semantics { contentDescription = desc; role = Role.Button }
                                    .then(if (enabled && v == 0 && !state.isTerminal()) Modifier.clickable { onTap(idx) } else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (v == 1 || v == 2) {
                                    androidx.compose.foundation.Image(
                                        painter = if (v == 1) ring else cross,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(0.72f),
                                    )
                                }
                                if (isLast) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp)
                                            .size(5.dp)
                                            .background(if (v == 1) PrintColors.Vermilion else PrintColors.Ink),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // Go-style intersection dots & winning line stroke
            Canvas(Modifier.fillMaxSize()) {
                val step = size.width / 7f
                for (i in 1 until 7) {
                    for (j in 1 until 7) {
                        val dotR = if (i % 5 == 1 && j % 5 == 1) 2.2.dp.toPx() else 1.dp.toPx()
                        drawCircle(PrintColors.Ink, dotR, Offset(i * step, j * step))
                    }
                }
                val line = state.line
                if (line != null && line.size >= 2) {
                    val a = line.first()
                    val b = line.last()
                    drawLine(
                        color = if (state.result == 0) PrintColors.Vermilion else PrintColors.Ink,
                        start = Offset((a % 7 + 0.5f) * step, (a / 7 + 0.5f) * step),
                        end = Offset((b % 7 + 0.5f) * step, (b / 7 + 0.5f) * step),
                        strokeWidth = 4.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
            if (needPicker) Unit
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth / 7f < 47.dp && enabled && !state.isTerminal()) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 8.dp).background(PrintColors.PaperRecessed).border(1.dp, PrintColors.RuleDecorative).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Cell Picker (R${pickR + 1} C${pickC + 1})", style = MaterialTheme.typography.labelSmall, color = PrintColors.Ink)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (i in 0 until 7) SmallChip("R${i + 1}", pickR == i) { pickR = i }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (i in 0 until 7) SmallChip("C${i + 1}", pickC == i) { pickC = i }
                    }
                    val idx = pickR * 7 + pickC
                    PrintPrimaryButton(
                        text = if (state.b.getOrElse(idx) { 1 } == 0) "Place R${pickR + 1} C${pickC + 1}" else "Occupied",
                        enabled = state.b.getOrElse(idx) { 1 } == 0,
                        reducedMotion = reducedMotion,
                        onClick = { onTap(idx) },
                        modifier = Modifier.height(42.dp),
                    )
                }
            }
        }
    }
}

// =========================================================================
// 2 & 4. CHESS & CHECKERS (8x8 dark squares, exact silhouettes, kings, check)
// =========================================================================
private val CHESS_PATHS = mapOf(
    1 to "M-11 13L-6 8L-4 0C-16 -12 3 -23 7 -12Q10 -5 4 0L6 8L11 13Z",
    2 to "M-11 14L-7 4L1 -2L-10 2L-15 -3L-11 -10L-6 -13L-7 -19L3 -15Q16 -11 13 14Z",
    3 to "M-13 14L-5 4Q-14 -2 0 -17Q14 -3 5 4L13 14Z",
    4 to "M-13 14L-9 9L-8 -5L-13 -10V-16H-7V-11H-3V-16H3V-11H7V-16H13V-10L8 -5L9 9L13 14Z",
    5 to "M-13 14L-10 7L-16 -11L-6 -5L0 -16L6 -5L16 -11L10 7L13 14Z",
    6 to "M-12 13L-9 5Q-25 -11 -8 -10L0 -6L8 -10Q25 -11 9 5L12 13Z",
)
private const val CHESS_BASE_PATH = "M-14 13H14L16 18H-16Z"

@Composable
private fun ChessCheckersBoard(
    isChess: Boolean,
    state: ArenaState,
    legalActions: List<ArenaAction>,
    selected: Int,
    enabled: Boolean,
    onSquareTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val parsedShapes = remember { CHESS_PATHS.mapValues { PathParser().parsePathString(it.value).toPath() } }
    val parsedBase = remember { PathParser().parsePathString(CHESS_BASE_PATH).toPath() }
    val star = painterResource(R.drawable.duel_ic_star)
    val inCheckNow = isChess && state.result != 2 && ArenaRules.isInCheck(state)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .background(PrintColors.Paper)
            .border(2.dp, PrintColors.Ink),
    ) {
        Column(Modifier.fillMaxSize()) {
            for (r in 0 until 8) {
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    for (c in 0 until 8) {
                        val idx = r * 8 + c
                        val v = state.b.getOrElse(idx) { 0 }
                        val dark = (r + c) % 2 == 1
                        val isLast = state.last?.to == idx || state.last?.from == idx
                        val isTarget = legalActions.any { it.from == selected && it.to == idx }
                        val isSelected = idx == selected || (!isChess && state.chain == idx)
                        val isCheckKing = isChess && inCheckNow && abs(v) == 6 && ((v > 0) == (state.turn == 0))
                        val isForcedFrom = !isChess && selected < 0 && legalActions.any { it.from == idx && it.capture != null }

                        val bg = when {
                            isSelected || isCheckKing -> PrintColors.Vermilion
                            isLast -> PrintColors.PaperLastMove
                            dark -> if (isChess) PrintColors.ChessDark else PrintColors.CheckersDark
                            else -> PrintColors.Paper
                        }
                        val pieceName = when {
                            v == 0 -> "empty"
                            isChess -> (if (v > 0) "Light " else "Dark ") + listOf("", "Pawn", "Knight", "Bishop", "Rook", "Queen", "King")[abs(v)]
                            else -> (if (v > 0) "Fox " else "Raven ") + (if (abs(v) == 2) "King" else "Checker")
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(bg)
                                .semantics {
                                    contentDescription = "${squareName(idx, 8)}, $pieceName" + if (isTarget) ", legal move" else ""
                                    role = Role.Button
                                }
                                .then(
                                    if (enabled && !state.isTerminal() && (isTarget || legalActions.any { it.from == idx })) {
                                        Modifier.clickable { onSquareTap(idx) }
                                    } else Modifier
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (v != 0) {
                                if (isChess) {
                                    Canvas(Modifier.fillMaxSize()) {
                                        val k = abs(v)
                                        val sc = size.minDimension / 48f
                                        val fill = if (v > 0) PrintColors.Paper else PrintColors.Ink
                                        val detail = if (v > 0) PrintColors.Ink else PrintColors.Paper
                                        withTransform({
                                            translate(size.width / 2f, size.height / 2f)
                                            scale(sc, sc, Offset.Zero)
                                        }) {
                                            parsedShapes[k]?.let { p ->
                                                drawPath(p, fill)
                                                drawPath(p, PrintColors.Ink, style = Stroke(2.05f, join = StrokeJoin.Round, cap = StrokeCap.Round))
                                            }
                                            if (k == 1) drawLine(detail, Offset(-5f, 2f), Offset(5f, 2f), 1.9f)
                                            if (k == 2) drawCircle(detail, 1.7f, Offset(-6f, -8f))
                                            if (k == 3) {
                                                drawLine(detail, Offset(6f, -11f), Offset(-1f, -3f), 2f)
                                                drawLine(detail, Offset(-6f, 4f), Offset(6f, 4f), 2f)
                                            }
                                            if (k == 4) {
                                                drawLine(detail, Offset(-8f, -5f), Offset(8f, -5f), 1.8f)
                                                drawLine(detail, Offset(-9f, 8f), Offset(9f, 8f), 1.8f)
                                            }
                                            if (k == 5) {
                                                drawLine(detail, Offset(-9f, 4f), Offset(9f, 4f), 1.6f)
                                                drawCircle(PrintColors.Ink, 2.4f, Offset(-16f, -12f))
                                                drawCircle(PrintColors.Ink, 2.4f, Offset(0f, -17f))
                                                drawCircle(PrintColors.Ink, 2.4f, Offset(16f, -12f))
                                            }
                                            if (k == 6) {
                                                drawLine(detail, Offset(-9f, 4f), Offset(9f, 4f), 1.7f)
                                                drawLine(PrintColors.Ink, Offset(0f, -19f), Offset(0f, -6f), 3.1f)
                                                drawLine(PrintColors.Ink, Offset(-5f, -15f), Offset(5f, -15f), 3.1f)
                                            }
                                            drawPath(parsedBase, fill)
                                            drawPath(parsedBase, PrintColors.Ink, style = Stroke(2f, join = StrokeJoin.Round))
                                        }
                                    }
                                } else {
                                    // Layered woodblock Checkers disc
                                    Canvas(Modifier.fillMaxSize(0.84f)) {
                                        val r0 = size.minDimension / 2f
                                        val f = if (v > 0) PrintColors.Vermilion else PrintColors.Ink
                                        drawCircle(PrintColors.Ink, r0, Offset(r0, r0 + 1.5.dp.toPx()))
                                        drawCircle(PrintColors.Paper, r0, Offset(r0, r0))
                                        drawCircle(f, r0 * 0.91f, Offset(r0, r0))
                                        drawCircle(PrintColors.Paper, r0 * 0.68f, Offset(r0, r0))
                                        drawCircle(f, r0 * 0.60f, Offset(r0, r0))
                                    }
                                    if (abs(v) == 2) {
                                        androidx.compose.material3.Icon(
                                            painter = star,
                                            contentDescription = "King",
                                            tint = PrintColors.Paper,
                                            modifier = Modifier.fillMaxSize(0.36f),
                                        )
                                    }
                                }
                            }
                            if (isTarget) {
                                Canvas(Modifier.fillMaxSize()) {
                                    if (v != 0) {
                                        drawCircle(PrintColors.Vermilion, size.minDimension * 0.43f, style = Stroke(3.dp.toPx()))
                                    } else {
                                        drawCircle(PrintColors.Paper, 6.5.dp.toPx())
                                        drawCircle(PrintColors.Vermilion, 4.8.dp.toPx())
                                    }
                                }
                            } else if (isForcedFrom) {
                                Canvas(Modifier.fillMaxSize()) {
                                    drawCircle(PrintColors.Paper, 3.2.dp.toPx(), Offset(size.width / 2f, size.height / 2f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 5. DOTS & BOXES (5x5 dots, 16 squares, 40 numbered edges)
// =========================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DotsBoxesArenaBoard(
    state: ArenaState,
    legalActions: List<ArenaAction>,
    enabled: Boolean,
    onAction: (ArenaAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ring = painterResource(R.drawable.duel_ring)
    val cross = painterResource(R.drawable.duel_cross)
    val openEdges = legalActions.mapNotNull { it.to }.toSet()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(PrintColors.Paper)
                .padding(14.dp),
        ) {
            // Layer 1: Claimed boxes
            Column(Modifier.fillMaxSize()) {
                for (r in 0 until 4) {
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        for (c in 0 until 4) {
                            val claim = state.claim?.getOrElse(r * 4 + c) { 0 } ?: 0
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(
                                        when (claim) {
                                            1 -> PrintColors.Vermilion.copy(alpha = 0.12f)
                                            2 -> PrintColors.Ink.copy(alpha = 0.10f)
                                            else -> Color.Transparent
                                        }
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (claim == 1 || claim == 2) {
                                    androidx.compose.foundation.Image(
                                        painter = if (claim == 1) ring else cross,
                                        contentDescription = if (claim == 1) "Fox box" else "Raven box",
                                        modifier = Modifier.fillMaxSize(0.55f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Layer 2: Edges & dots
            Canvas(Modifier.fillMaxSize()) {
                val h = size.width / 4f
                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 10f), 0f)
                for (k in 0 until 40) {
                    val hor = k < 20
                    val t = k % 20
                    val x = (t % if (hor) 4 else 5) * h
                    val y = (t / if (hor) 4 else 5) * h
                    val ex = x + if (hor) h else 0f
                    val ey = y + if (hor) 0f else h
                    val v = state.b.getOrElse(k) { 0 }
                    if (v == 0) {
                        drawLine(PrintColors.GridEssential, Offset(x, y), Offset(ex, ey), 1.4.dp.toPx(), pathEffect = dash)
                    } else {
                        drawLine(if (v == 1) PrintColors.Vermilion else PrintColors.Ink, Offset(x, y), Offset(ex, ey), 5.dp.toPx(), cap = StrokeCap.Round)
                        if (state.last?.to == k) drawCircle(PrintColors.Paper, 2.2.dp.toPx(), Offset((x + ex) / 2f, (y + ey) / 2f))
                    }
                }
                for (j in 0 until 25) {
                    drawCircle(PrintColors.Ink, 5.dp.toPx(), Offset((j % 5) * h, (j / 5) * h))
                }
            }

            // Layer 3: Touch hitboxes centered over each vacant edge
            if (enabled && !state.isTerminal()) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val stepW = maxWidth / 4f
                    val stepH = maxHeight / 4f
                    for (k in 0 until 40) {
                        if (k !in openEdges) continue
                        val hor = k < 20
                        val t = k % 20
                        val col = t % if (hor) 4 else 5
                        val row = t / if (hor) 4 else 5
                        val midX = stepW * col + if (hor) stepW / 2f else 0.dp
                        val midY = stepH * row + if (hor) 0.dp else stepH / 2f
                        val hitW = if (hor) stepW * 0.72f else 30.dp
                        val hitH = if (hor) 30.dp else stepH * 0.72f
                        Box(
                            modifier = Modifier
                                .padding(
                                    start = (midX - hitW / 2f).coerceAtLeast(0.dp),
                                    top = (midY - hitH / 2f).coerceAtLeast(0.dp),
                                )
                                .width(hitW)
                                .height(hitH)
                                .semantics {
                                    contentDescription = "Edge ${k + 1}, " + (if (hor) "horizontal" else "vertical") + " open"
                                    role = Role.Button
                                }
                                .clickable { onAction(ArenaAction(to = k)) },
                        )
                    }
                }
            }
        }

        // Accessible open-edge selector (for precision/TalkBack near dense edges)
        if (enabled && openEdges.isNotEmpty()) {
            Text(
                text = "Open edges (${openEdges.size} left) — tap on grid or below:",
                style = MaterialTheme.typography.labelSmall,
                color = PrintColors.Muted,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                openEdges.take(12).forEach { k ->
                    val label = if (k < 20) "H${k + 1}" else "V${k - 19}"
                    SmallChip(label, false) { onAction(ArenaAction(to = k)) }
                }
            }
        }
    }
}

// =========================================================================
// 3. LUDO (15x15 cross, exact LPATH, yards, stars, center, stacks)
// =========================================================================
private fun ludoGridCoord(tokenIdx: Int, progress: Int): Pair<Float, Float> {
    if (progress < 0) {
        val bx = if (tokenIdx < 4) 0f else 9f
        val by = if (tokenIdx < 4) 0f else 9f
        return (1.25f + (tokenIdx % 2) * 2.5f + bx) to (1.25f + ((tokenIdx / 2) % 2) * 2.5f + by)
    }
    if (progress == 56) return (if (tokenIdx < 4) 6.5f else 7.5f) to 7f
    if (progress > 50) return (if (tokenIdx < 4) (progress - 50).toFloat() else (64 - progress).toFloat()) to 7f
    val pt = ArenaRules.LUDO_PATH[ArenaRules.ludoTrack(tokenIdx, progress)]
    return pt.first.toFloat() to pt.second.toFloat()
}

@Composable
private fun LudoArenaBoard(
    state: ArenaState,
    legalActions: List<ArenaAction>,
    enabled: Boolean,
    onAction: (ArenaAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val star = painterResource(R.drawable.duel_ic_star)
    val ring = painterResource(R.drawable.duel_ring)
    val cross = painterResource(R.drawable.duel_cross)
    val foxHome = state.b.take(4).count { it == 56 }
    val ravenHome = state.b.drop(4).take(4).count { it == 56 }
    val movableTokens = legalActions.mapNotNull { it.token }.toSet()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(PrintColors.Paper)
                .border(2.dp, PrintColors.Ink),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val d = size.width / 15f
                fun cellCenter(gx: Float, gy: Float) = Offset((gx + 0.5f) * d, (gy + 0.5f) * d)
                fun cellRect(i: Int, j: Int, col: Color) {
                    drawRect(col, Offset(i * d, j * d), Size(d, d))
                    drawRect(PrintColors.GridEssential, Offset(i * d, j * d), Size(d, d), style = Stroke(0.75.dp.toPx()))
                }
                // Yards & home corners
                for (j in intArrayOf(0, 9)) {
                    for (k in intArrayOf(0, 9)) {
                        val playerCol = if (j == 0) PrintColors.Vermilion else PrintColors.Ink
                        if (j == k) {
                            drawRect(playerCol, Offset(j * d, k * d), Size(6 * d, 6 * d))
                            drawRect(PrintColors.Paper, Offset((j + 0.53f) * d, (k + 0.53f) * d), Size(4.94f * d, 4.94f * d))
                            for (i in 0 until 4) {
                                val (gx, gy) = ludoGridCoord((if (j > 0) 4 else 0) + i, -1)
                                drawCircle(playerCol, d * 0.72f, cellCenter(gx, gy))
                                drawCircle(PrintColors.Paper, d * 0.64f, cellCenter(gx, gy))
                            }
                        } else {
                            drawRect(PrintColors.PaperRecessed, Offset(j * d, k * d), Size(6 * d, 6 * d))
                            val painter = if (j == 0) cross else ring
                            withTransform({ translate((j + 2.15f) * d, (k + 1.6f) * d) }) {
                                with(painter) { draw(Size(1.7f * d, 1.7f * d)) }
                            }
                        }
                    }
                }
                // 52-cell track
                for ((i, pt) in ArenaRules.LUDO_PATH.withIndex()) {
                    val col = when (i) {
                        0 -> PrintColors.Vermilion
                        26 -> PrintColors.Ink
                        else -> PrintColors.Paper
                    }
                    cellRect(pt.first, pt.second, col)
                    if (i in ArenaRules.LUDO_SAFE) {
                        withTransform({ translate((pt.first + 0.18f) * d, (pt.second + 0.18f) * d) }) {
                            with(star) {
                                draw(
                                    Size(d * 0.64f, d * 0.64f),
                                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                                        if (i == 0 || i == 26) PrintColors.Paper else PrintColors.Ink
                                    ),
                                )
                            }
                        }
                    }
                }
                // Private home lanes
                for (j in 1..5) {
                    cellRect(j, 7, PrintColors.LudoFoxLane)
                    cellRect(14 - j, 7, PrintColors.LudoRavenLane)
                    cellRect(7, j, PrintColors.PaperRecessed)
                    cellRect(7, 14 - j, PrintColors.PaperRecessed)
                }
                // Center home triangles
                val cx = 7.5f * d
                val cy = 7.5f * d
                val leftTri = Path().apply { moveTo(6 * d, 6 * d); lineTo(cx, cy); lineTo(6 * d, 9 * d); close() }
                val rightTri = Path().apply { moveTo(9 * d, 6 * d); lineTo(cx, cy); lineTo(9 * d, 9 * d); close() }
                val topTri = Path().apply { moveTo(6 * d, 6 * d); lineTo(cx, cy); lineTo(9 * d, 6 * d); close() }
                val botTri = Path().apply { moveTo(6 * d, 9 * d); lineTo(cx, cy); lineTo(9 * d, 9 * d); close() }
                drawPath(leftTri, PrintColors.Vermilion)
                drawPath(rightTri, PrintColors.Ink)
                drawPath(topTri, PrintColors.Paper)
                drawPath(botTri, PrintColors.Paper)

                // Draw tokens (grouped cleanly when stacked)
                val groups = linkedMapOf<Pair<Float, Float>, MutableList<Int>>()
                state.b.forEachIndexed { tok, prog ->
                    if (prog == 56) return@forEachIndexed
                    val pos = ludoGridCoord(tok, prog)
                    groups.getOrPut(pos) { mutableListOf() }.add(tok)
                }
                for ((pos, stack) in groups) {
                    val center = cellCenter(pos.first, pos.second)
                    val chosen = stack.firstOrNull { it in movableTokens } ?: stack.first()
                    val isHot = stack.any { it in movableTokens }
                    val rad = if (state.b[chosen] == -1) d * 0.48f else d * 0.38f
                    if (isHot) {
                        drawCircle(PrintColors.Ink, rad + 2.4.dp.toPx(), center)
                        drawCircle(PrintColors.Paper, rad + 1.4.dp.toPx(), center)
                    }
                    drawCircle(if (chosen < 4) PrintColors.Vermilion else PrintColors.Ink, rad, center)
                    drawCircle(PrintColors.Paper, rad * 0.85f, center, style = Stroke(1.2.dp.toPx()))
                }
            }

            // Home counts overlay cleanly positioned in opposite corner panels
            Text(
                text = "$ravenHome / 4 home",
                style = MaterialTheme.typography.labelSmall,
                color = PrintColors.Ink,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 86.dp, end = 16.dp),
            )
            Text(
                text = "$foxHome / 4 home",
                style = MaterialTheme.typography.labelSmall,
                color = PrintColors.Vermilion,
                modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 16.dp, start = 20.dp),
            )
        }

        // Large accessible A–D controls directly below board (handles stacked tokens cleanly!)
        if (state.die > 0 && enabled && !state.isTerminal()) {
            val baseIdx = state.turn * 4
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (offset in 0 until 4) {
                    val tok = baseIdx + offset
                    val action = legalActions.firstOrNull { it.token == tok }
                    val letter = "ABCD"[offset].toString()
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .background(
                                when {
                                    action == null -> PrintColors.PaperRecessed
                                    state.turn == 0 -> PrintColors.Vermilion
                                    else -> PrintColors.Ink
                                }
                            )
                            .border(1.5.dp, if (action != null) PrintColors.Ink else PrintColors.RuleDecorative)
                            .then(if (action != null) Modifier.clickable { onAction(action) } else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = letter,
                            style = MaterialTheme.typography.titleLarge,
                            color = if (action != null) PrintColors.Paper else PrintColors.Muted,
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// 6. SNAKES & LADDERS (10x10 serpentine, exact jumps, ladders & snakes)
// =========================================================================
private fun snakeCenterOffset(square: Int, step: Float): Offset {
    val a = square - 1
    val rowFromBottom = a / 10
    val col = if (rowFromBottom % 2 == 1) 9 - (a % 10) else a % 10
    val rowFromTop = 9 - rowFromBottom
    return Offset((col + 0.5f) * step, (rowFromTop + 0.5f) * step)
}

@Composable
private fun SnakesArenaBoard(
    state: ArenaState,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .background(PrintColors.Paper)
            .border(2.dp, PrintColors.Ink),
    ) {
        // Serpentine checkerboard + numbers
        Column(Modifier.fillMaxSize()) {
            for (rTop in 0 until 10) {
                val rBottom = 9 - rTop
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    for (c in 0 until 10) {
                        val num = rBottom * 10 + (if (rBottom % 2 == 1) 9 - c else c) + 1
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(if (num % 2 == 1) PrintColors.SnakesAlt else PrintColors.Paper)
                                .border(0.4.dp, PrintColors.RuleDecorative)
                                .padding(2.dp),
                        ) {
                            Text(
                                text = "$num",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = if (num == 100) FontWeight.Bold else FontWeight.Normal,
                                ),
                                color = if (num == 100) PrintColors.Vermilion else PrintColors.Ink,
                            )
                        }
                    }
                }
            }
        }
        // Ladders, curved snakes, and player pins
        Canvas(Modifier.fillMaxSize()) {
            val step = size.width / 10f
            for ((k, v) in ArenaRules.JUMPS) {
                val start = snakeCenterOffset(k, step)
                val end = snakeCenterOffset(v, step)
                val len = hypot(end.x - start.x, end.y - start.y)
                val deg = (atan2(end.y - start.y, end.x - start.x) * 180.0 / PI).toFloat()
                withTransform({
                    translate(start.x, start.y)
                    rotate(deg, Offset.Zero)
                }) {
                    if (v > k) {
                        // Ladder (ink rails + rungs)
                        drawLine(PrintColors.Ink, Offset(0f, -4.dp.toPx()), Offset(len, -4.dp.toPx()), 2.dp.toPx())
                        drawLine(PrintColors.Ink, Offset(0f, 4.dp.toPx()), Offset(len, 4.dp.toPx()), 2.dp.toPx())
                        var x = 6.dp.toPx()
                        while (x < len - 4.dp.toPx()) {
                            drawLine(PrintColors.Ink, Offset(x, -4.dp.toPx()), Offset(x, 4.dp.toPx()), 1.4.dp.toPx())
                            x += 9.dp.toPx()
                        }
                    } else {
                        // Curved vermilion snake with head & eyes
                        val path = Path().apply {
                            moveTo(0f, 0f)
                            cubicTo(len * 0.33f, -18.dp.toPx(), len * 0.6f, 20.dp.toPx(), len, 0f)
                        }
                        drawPath(path, PrintColors.Vermilion, style = Stroke(4.5.dp.toPx(), cap = StrokeCap.Round))
                        drawCircle(PrintColors.Vermilion, 5.2.dp.toPx(), Offset.Zero)
                        drawCircle(PrintColors.Paper, 1.dp.toPx(), Offset(-1.dp.toPx(), 2.dp.toPx()))
                        drawCircle(PrintColors.Paper, 1.dp.toPx(), Offset(-1.dp.toPx(), -2.dp.toPx()))
                    }
                }
            }
            // Player pins (both share cell cleanly offset)
            val p0 = state.b.getOrElse(0) { 0 }
            val p1 = state.b.getOrElse(1) { 0 }
            listOf(0 to p0, 1 to p1).forEach { (seat, pos) ->
                if (pos > 0) {
                    val base = snakeCenterOffset(pos, step)
                    val same = p0 == p1
                    val offset = if (same) (if (seat == 0) -6.dp.toPx() else 6.dp.toPx()) else 2.dp.toPx()
                    val r = if (same) 6.5.dp.toPx() else 9.dp.toPx()
                    val pt = Offset(base.x + offset, base.y + 3.dp.toPx())
                    drawCircle(PrintColors.Paper, r + 1.5.dp.toPx(), pt)
                    drawCircle(if (seat == 0) PrintColors.Vermilion else PrintColors.Ink, r, pt)
                    if (seat == 0) {
                        drawCircle(PrintColors.Paper, r * 0.48f, pt, style = Stroke(1.8.dp.toPx()))
                    } else {
                        val s = r * 0.38f
                        drawLine(PrintColors.Paper, Offset(pt.x - s, pt.y - s), Offset(pt.x + s, pt.y + s), 1.8.dp.toPx())
                        drawLine(PrintColors.Paper, Offset(pt.x + s, pt.y - s), Offset(pt.x - s, pt.y + s), 1.8.dp.toPx())
                    }
                }
            }
        }
    }
}

/**
 * Crisp woodblock die face (renders ONLY server/referee-selected values!).
 */
@Composable
fun PrintDieFace(value: Int, size: Dp = 46.dp, modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .size(size)
            .background(PrintColors.Paper)
            .border(1.8.dp, PrintColors.Ink),
    ) {
        val w = this.size.width
        val r = w * 0.088f
        val pips = when (value) {
            1 -> listOf(0.5f to 0.5f)
            2 -> listOf(0.28f to 0.28f, 0.72f to 0.72f)
            3 -> listOf(0.28f to 0.28f, 0.5f to 0.5f, 0.72f to 0.72f)
            4 -> listOf(0.28f to 0.28f, 0.72f to 0.28f, 0.28f to 0.72f, 0.72f to 0.72f)
            5 -> listOf(0.28f to 0.28f, 0.72f to 0.28f, 0.5f to 0.5f, 0.28f to 0.72f, 0.72f to 0.72f)
            6 -> listOf(0.28f to 0.24f, 0.72f to 0.24f, 0.28f to 0.5f, 0.72f to 0.5f, 0.28f to 0.76f, 0.72f to 0.76f)
            else -> emptyList()
        }
        pips.forEachIndexed { idx, (px, py) ->
            val col = if (value == 1 || (value == 5 && idx == 2)) PrintColors.Vermilion else PrintColors.Ink
            drawCircle(col, r, Offset(w * px, w * py))
        }
    }
}

@Composable
private fun SmallChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(if (selected) PrintColors.Ink else PrintColors.Paper)
            .border(1.dp, PrintColors.Ink)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) PrintColors.Paper else PrintColors.Ink)
    }
}
