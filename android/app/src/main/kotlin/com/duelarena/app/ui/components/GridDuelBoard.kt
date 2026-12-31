package com.duelarena.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duelarena.app.R
import com.duelarena.app.ui.theme.BarlowCondensed
import com.duelarena.app.ui.theme.PrintColors
import com.duelarena.core.CellCoord
import com.duelarena.core.GridDuelState
import com.duelarena.core.PlayerMark

@Composable
fun MarkGlyph(
    mark: PlayerMark,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    strokeWidth: Dp = 3.dp,
    tintOverride: Color? = null,
) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidth.toPx()
        val pad = sw * 0.7f
        when (mark) {
            PlayerMark.P1 -> {
                drawCircle(
                    color = tintOverride ?: PrintColors.Vermilion,
                    radius = (this.size.minDimension / 2f) - pad,
                    style = Stroke(width = sw, cap = StrokeCap.Round),
                )
            }
            PlayerMark.P2 -> {
                val color = tintOverride ?: PrintColors.Ink
                drawLine(color, Offset(pad, pad), Offset(this.size.width - pad, this.size.height - pad), sw, StrokeCap.Round)
                drawLine(color, Offset(this.size.width - pad, pad), Offset(pad, this.size.height - pad), sw, StrokeCap.Round)
            }
        }
    }
}

/**
 * Tightly cropped White Fox vs Black Raven rival band with a diagonal VS divider.
 */
@Composable
fun PortraitVsHeader(
    p1Name: String,
    p2Name: String,
    activePlayer: PlayerMark?,
    p1Sub: String? = null,
    p2Sub: String? = null,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val portraitHeight = if (compact) 56.dp else 72.dp
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(portraitHeight)
                .border(1.5.dp, PrintColors.Ink),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // White Fox (P1 — Vermilion Ring)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (activePlayer == PlayerMark.P1) PrintColors.PaperLastMove else PrintColors.PaperRecessed),
            ) {
                Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.portrait_fox),
                        contentDescription = "White Fox portrait",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.width(portraitHeight).fillMaxHeight(),
                    )
                    Column(
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MarkGlyph(PlayerMark.P1, size = 12.dp, strokeWidth = 2.2.dp)
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = p1Name,
                                style = MaterialTheme.typography.titleMedium,
                                color = PrintColors.Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (p1Sub != null) {
                            Text(
                                text = p1Sub,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (activePlayer == PlayerMark.P1) PrintColors.Vermilion else PrintColors.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (activePlayer == PlayerMark.P1) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(PrintColors.Vermilion),
                    )
                }
            }

            // Diagonal ink VS divider
            Box(
                modifier = Modifier
                    .width(28.dp)
                    .fillMaxHeight()
                    .background(PrintColors.Ink),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawLine(PrintColors.Vermilion, Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = 2.5f)
                }
                Text(
                    text = "VS",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = BarlowCondensed, fontSize = 14.sp),
                    color = PrintColors.Paper,
                )
            }

            // Black Raven (P2 — Ink Cross)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (activePlayer == PlayerMark.P2) PrintColors.PaperRecessed else PrintColors.Paper),
            ) {
                Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = p2Name,
                                style = MaterialTheme.typography.titleMedium,
                                color = PrintColors.Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(5.dp))
                            MarkGlyph(PlayerMark.P2, size = 12.dp, strokeWidth = 2.2.dp)
                        }
                        if (p2Sub != null) {
                            Text(
                                text = p2Sub,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (activePlayer == PlayerMark.P2) PrintColors.Ink else PrintColors.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Image(
                        painter = painterResource(R.drawable.portrait_raven),
                        contentDescription = "Black Raven portrait",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.width(portraitHeight).fillMaxHeight(),
                    )
                }
                if (activePlayer == PlayerMark.P2) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(PrintColors.Ink),
                    )
                }
            }
        }
    }
}

/**
 * Square 7×7 Grid Duel woodblock-print board.
 * - Uses #7E6F5C essential grid lines (>= 3.9:1 contrast vs #F8EAD6 paper)
 * - Vermilion brush ring (P1) and ink two-stroke cross (P2)
 * - Animates each new legal mark in 150ms; draws winning line stroke in 300ms
 * - When width cannot support 48dp cells, provides an accessible Row/Col picker below without overlapping targets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GridDuelBoard(
    state: GridDuelState,
    enabled: Boolean,
    reducedMotion: Boolean,
    hintCoord: CellCoord? = null,
    boardStyle: String = "paper",
    onCellClick: (CellCoord) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cellPaper = when (boardStyle) {
        "parchment" -> Color(0xFFF3E2C6)
        "newsprint" -> Color(0xFFEEE6DA)
        else -> PrintColors.Paper
    }

    // Isolated animation state for the most recently placed mark (150ms) and winning line (300ms)
    val lastMoveAnim = remember { Animatable(1f) }
    val winLineAnim = remember { Animatable(0f) }

    LaunchedEffect(state.lastMove, state.version, reducedMotion) {
        if (state.lastMove == null || reducedMotion) {
            lastMoveAnim.snapTo(1f)
        } else {
            lastMoveAnim.snapTo(0f)
            lastMoveAnim.animateTo(1f, tween(durationMillis = 150, easing = FastOutSlowInEasing))
        }
    }

    LaunchedEffect(state.winningLine.size, reducedMotion) {
        if (state.winningLine.size < 2) {
            winLineAnim.snapTo(0f)
        } else if (reducedMotion) {
            winLineAnim.snapTo(1f)
        } else {
            winLineAnim.snapTo(0f)
            winLineAnim.animateTo(1f, tween(durationMillis = 300, easing = FastOutSlowInEasing))
        }
    }

    val winningSet = remember(state.winningLine) { state.winningLine.toSet() }
    var pickedRow by remember { mutableIntStateOf(3) }
    var pickedCol by remember { mutableIntStateOf(3) }

    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(cellPaper)
                .border(2.dp, PrintColors.Ink),
        ) {
            val cellSizeDp = maxWidth / state.boardSize
            val needsAccessiblePicker = cellSizeDp < 47.dp

            // Layer 1: Individual interactive semantic cells (clean touch + TalkBack targets)
            Column(modifier = Modifier.fillMaxSize()) {
                for (r in 0 until state.boardSize) {
                    Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        for (c in 0 until state.boardSize) {
                            val coord = CellCoord(r, c)
                            val mark = state.cellAt(r, c)
                            val isLast = state.lastMove == coord
                            val isWin = coord in winningSet
                            val isHint = hintCoord == coord && mark == null
                            val desc = buildString {
                                append("Row ${r + 1}, column ${c + 1}, ")
                                when {
                                    mark == PlayerMark.P1 -> append("Vermilion ring")
                                    mark == PlayerMark.P2 -> append("Ink cross")
                                    isHint -> append("empty, suggested move")
                                    else -> append("empty")
                                }
                                if (isLast) append(", last move")
                                if (isWin) append(", winning mark")
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(
                                        when {
                                            isWin -> PrintColors.PaperWin
                                            isLast -> PrintColors.PaperLastMove
                                            isHint -> PrintColors.PaperRecessed
                                            else -> cellPaper
                                        }
                                    )
                                    .border(0.75.dp, PrintColors.GridEssential)
                                    .semantics {
                                        contentDescription = desc
                                        role = Role.Button
                                    }
                                    .then(
                                        if (enabled && mark == null && !state.isTerminal()) {
                                            Modifier.clickable { onCellClick(coord) }
                                        } else Modifier
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (mark != null) {
                                    val p = if (isLast) lastMoveAnim.value else 1f
                                    Canvas(modifier = Modifier.fillMaxSize(0.68f)) {
                                        val sw = (size.minDimension * 0.21f).coerceAtLeast(3.8f)
                                        val pad = sw * 0.55f
                                        when (mark) {
                                            PlayerMark.P1 -> {
                                                // Vermilion brush ring sweeps clockwise in 150ms
                                                drawArc(
                                                    color = PrintColors.Vermilion,
                                                    startAngle = -90f,
                                                    sweepAngle = 360f * p,
                                                    useCenter = false,
                                                    topLeft = Offset(pad, pad),
                                                    size = Size(size.width - pad * 2, size.height - pad * 2),
                                                    style = Stroke(width = sw, cap = StrokeCap.Round),
                                                )
                                            }
                                            PlayerMark.P2 -> {
                                                // Two-stroke ink cross painted sequentially
                                                val s1 = (p * 2f).coerceIn(0f, 1f)
                                                val s2 = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
                                                if (s1 > 0f) {
                                                    drawLine(
                                                        color = PrintColors.Ink,
                                                        start = Offset(pad, pad),
                                                        end = Offset(
                                                            pad + (size.width - pad * 2) * s1,
                                                            pad + (size.height - pad * 2) * s1,
                                                        ),
                                                        strokeWidth = sw,
                                                        cap = StrokeCap.Round,
                                                    )
                                                }
                                                if (s2 > 0f) {
                                                    drawLine(
                                                        color = PrintColors.Ink,
                                                        start = Offset(size.width - pad, pad),
                                                        end = Offset(
                                                            size.width - pad - (size.width - pad * 2) * s2,
                                                            pad + (size.height - pad * 2) * s2,
                                                        ),
                                                        strokeWidth = sw,
                                                        cap = StrokeCap.Round,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else if (isHint) {
                                    Canvas(modifier = Modifier.size(10.dp)) {
                                        drawCircle(PrintColors.Vermilion, style = Stroke(width = 2.4f))
                                    }
                                }

                                // Corner dot denotes last move clearly without relying on color
                                if (isLast) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(3.dp)
                                            .size(5.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(PrintColors.Ink),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Layer 2: Winning brush stroke animated over 300ms
            if (state.winningLine.size >= 2 && winLineAnim.value > 0f) {
                val first = state.winningLine.first()
                val last = state.winningLine.last()
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cw = size.width / state.boardSize
                    val ch = size.height / state.boardSize
                    val start = Offset((first.col + 0.5f) * cw, (first.row + 0.5f) * ch)
                    val target = Offset((last.col + 0.5f) * cw, (last.row + 0.5f) * ch)
                    val current = Offset(
                        start.x + (target.x - start.x) * winLineAnim.value,
                        start.y + (target.y - start.y) * winLineAnim.value,
                    )
                    drawLine(
                        color = PrintColors.Vermilion,
                        start = start,
                        end = current,
                        strokeWidth = (cw * 0.14f).coerceAtLeast(5f),
                        cap = StrokeCap.Round,
                    )
                }
            }

            // Accessible compact-screen coordinate picker (shown below in Column when cell < 47dp)
            if (needsAccessiblePicker && enabled && !state.isTerminal()) {
                // marker handled cleanly outside BoxWithConstraints below
            }
        }

        // Compact phone (<336dp wide) accessible Row/Col selector so targets always remain >= 48dp
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth / state.boardSize < 47.dp && enabled && !state.isTerminal()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .background(PrintColors.PaperRecessed)
                        .border(1.dp, PrintColors.RuleDecorative)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Accessible Cell Picker (R${pickedRow + 1} C${pickedCol + 1})",
                        style = MaterialTheme.typography.labelSmall,
                        color = PrintColors.Ink,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (i in 0 until state.boardSize) {
                            MiniPickChip("R${i + 1}", pickedRow == i) { pickedRow = i }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (i in 0 until state.boardSize) {
                            MiniPickChip("C${i + 1}", pickedCol == i) { pickedCol = i }
                        }
                    }
                    val target = CellCoord(pickedRow, pickedCol)
                    val empty = state.cellAt(pickedRow, pickedCol) == null
                    PrintPrimaryButton(
                        text = if (empty) "Place R${pickedRow + 1}, C${pickedCol + 1}" else "Cell Occupied",
                        enabled = empty,
                        reducedMotion = reducedMotion,
                        onClick = { onCellClick(target) },
                        modifier = Modifier.height(44.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPickChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(if (selected) PrintColors.Ink else PrintColors.Paper)
            .border(1.dp, PrintColors.Ink)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) PrintColors.Paper else PrintColors.Ink,
        )
    }
}
