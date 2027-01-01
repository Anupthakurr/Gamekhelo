package com.duelarena.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duelarena.app.R
import com.duelarena.app.ui.theme.BarlowCondensed
import com.duelarena.app.ui.theme.PrintColors
import com.duelarena.core.ArenaGameId

/**
 * Maps canonical ArenaGameId to the kit's bespoke 100-unit vector emblem & string resource.
 */
fun ArenaGameId.emblemRes(): Int = when (this) {
    ArenaGameId.GRID -> R.drawable.arena_grid
    ArenaGameId.CHESS -> R.drawable.arena_chess
    ArenaGameId.LUDO -> R.drawable.arena_ludo
    ArenaGameId.CHECKERS -> R.drawable.arena_checkers
    ArenaGameId.BOXES -> R.drawable.arena_boxes
    ArenaGameId.SNAKES -> R.drawable.arena_snakes
}

fun ArenaGameId.titleRes(): Int = when (this) {
    ArenaGameId.GRID -> R.string.arena_grid_name
    ArenaGameId.CHESS -> R.string.arena_chess_name
    ArenaGameId.LUDO -> R.string.arena_ludo_name
    ArenaGameId.CHECKERS -> R.string.arena_checkers_name
    ArenaGameId.BOXES -> R.string.arena_boxes_name
    ArenaGameId.SNAKES -> R.string.arena_snakes_name
}

/**
 * Seven-Game Picker landing screen adapted from `DuelArena_Seven_Games_Kit/android/kotlin/GamePicker.kt`.
 * Responsive grid: 1 col (large font > 1.45x or < 310dp), 2 cols (phones), 3 cols (tablets >= 630dp).
 */
@Composable
fun HomeScreen(
    savedGameIds: Set<String>,
    onPickGame: (ArenaGameId) -> Unit,
    onOpenIron: () -> Unit = {},
    onOpenEmber: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(PrintColors.Paper),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isLandscapeHero = maxWidth > maxHeight && maxWidth >= 560.dp
        val compactBannerTextOnly = fontScale >= 1.65f || maxWidth < 310.dp
        val columns = when {
            fontScale > 1.45f || maxWidth < 310.dp -> 1
            maxWidth >= 600.dp && fontScale <= 1.25f -> 3
            else -> 2
        }
        val rows = ArenaGameId.entries.chunked(columns)

        Column(
            modifier = Modifier
                .widthIn(max = 860.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = if (isLandscapeHero) 10.dp else 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (isLandscapeHero) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.duel_wordmark),
                            contentDescription = stringResource(R.string.arena_wordmark),
                            modifier = Modifier
                                .widthIn(max = 260.dp)
                                .fillMaxWidth(0.85f)
                                .aspectRatio(333f / 58f),
                        )
                        Spacer(Modifier.height(6.dp))
                        Image(
                            painter = painterResource(R.drawable.duel_rivals),
                            contentDescription = "Engraved white fox and black raven facing off across a vermilion sun",
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2.8f),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    Column(modifier = Modifier.weight(1.05f)) {
                        com.duelarena.app.iron.IronCircuitBanner(
                            hideArt = compactBannerTextOnly,
                            onClick = onOpenIron,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        EmberPassBanner(
                            hideArt = compactBannerTextOnly,
                            onClick = onOpenEmber,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                Image(
                    painter = painterResource(R.drawable.duel_wordmark),
                    contentDescription = stringResource(R.string.arena_wordmark),
                    modifier = Modifier
                        .widthIn(max = 300.dp)
                        .fillMaxWidth(0.72f)
                        .aspectRatio(333f / 58f),
                )
                Spacer(Modifier.height(10.dp))
                Image(
                    painter = painterResource(R.drawable.duel_rivals),
                    contentDescription = "Engraved white fox and black raven facing off across a vermilion sun",
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2.65f),
                    contentScale = ContentScale.Crop,
                )

                Spacer(Modifier.height(10.dp))
                com.duelarena.app.iron.IronCircuitBanner(
                    hideArt = compactBannerTextOnly,
                    onClick = onOpenIron,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(10.dp))
                EmberPassBanner(
                    hideArt = compactBannerTextOnly,
                    onClick = onOpenEmber,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f).height(1.dp).background(PrintColors.Ink))
                Text(
                    text = stringResource(R.string.arena_choose_game),
                    modifier = Modifier.padding(horizontal = 13.dp),
                    color = PrintColors.Ink,
                    fontFamily = BarlowCondensed,
                    fontSize = 23.sp,
                    textAlign = TextAlign.Center,
                )
                Box(Modifier.weight(1f).height(1.dp).background(PrintColors.Ink))
            }

            rows.forEachIndexed { rowIndex, row ->
                if (rowIndex != 0) {
                    Box(Modifier.fillMaxWidth(0.88f).height(1.dp).background(PrintColors.RuleDecorative))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .height(IntrinsicSize.Min),
                ) {
                    row.forEachIndexed { i, game ->
                        if (i != 0) {
                            Box(Modifier.fillMaxHeight().width(1.dp).background(PrintColors.RuleDecorative))
                        }
                        val hasSave = game.id in savedGameIds
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { onPickGame(game) }
                                .padding(horizontal = 6.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Image(
                                painter = painterResource(game.emblemRes()),
                                contentDescription = null,
                                modifier = Modifier.size(76.dp),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(game.titleRes()),
                                color = PrintColors.Ink,
                                fontFamily = BarlowCondensed,
                                fontSize = 21.sp,
                                lineHeight = 23.sp,
                                textAlign = TextAlign.Center,
                            )
                            if (hasSave) {
                                Text(
                                    text = "SAVED MATCH",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PrintColors.Vermilion,
                                )
                            }
                        }
                    }
                    // Pad uneven last row if 3-column tablet or 1-column fallback
                    repeat(columns - row.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun EmberPassBanner(
    hideArt: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bannerBg = Color(0xFF151B22)
    val warmCream = Color(0xFFFFF1D4)
    val amberGold = Color(0xFFFFCC8A)
    val vermilion = Color(0xFFED421F)

    Box(
        modifier = modifier
            .border(1.5.dp, PrintColors.Ink)
            .background(bannerBg)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "Ember Pass Mountain Racing. Tap to open racing mode selection."
            }
            .height(if (hideArt) 96.dp else 108.dp),
    ) {
        if (!hideArt) {
            Image(
                painter = painterResource(R.drawable.ember_gt),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .align(Alignment.CenterEnd),
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterEnd,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.0f to bannerBg,
                                0.44f to bannerBg.copy(alpha = 0.94f),
                                0.68f to bannerBg.copy(alpha = 0.56f),
                                1.0f to Color.Transparent,
                            ),
                        ),
                    ),
            )
        }

        // Angled stripe accent echoing the DuelArena wordmark slant
        Canvas(
            modifier = Modifier
                .width(12.dp)
                .fillMaxHeight()
                .align(Alignment.CenterStart),
        ) {
            val stripe = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width * 0.55f, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(stripe, color = vermilion)
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = warmCream)) { append("EMBER ") }
                            withStyle(SpanStyle(color = Color(0xFFFF572D))) { append("PASS") }
                        },
                        fontFamily = BarlowCondensed,
                        fontSize = 27.sp,
                        fontStyle = FontStyle.Italic,
                        lineHeight = 29.sp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Canvas(modifier = Modifier.size(width = 24.dp, height = 16.dp)) {
                        val barW = size.width / 3.6f
                        val skew = size.height * 0.25f
                        listOf(vermilion, Color(0xFFF47945), Color(0xFFFFD06F)).forEachIndexed { idx, col ->
                            val x = idx * (barW * 1.15f)
                            val p = Path().apply {
                                moveTo(x + skew, 0f)
                                lineTo(x + skew + barW, 0f)
                                lineTo(x + barW, size.height)
                                lineTo(x, size.height)
                                close()
                            }
                            drawPath(p, color = col)
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.arena_ember_tag),
                    color = amberGold,
                    fontFamily = BarlowCondensed,
                    fontSize = 14.sp,
                    letterSpacing = 0.8.sp,
                )
            }
        }
    }
}
