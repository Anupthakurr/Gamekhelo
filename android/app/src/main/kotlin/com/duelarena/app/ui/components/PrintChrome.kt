package com.duelarena.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duelarena.app.R
import com.duelarena.app.ui.theme.PrintColors
import com.duelarena.app.ui.theme.printPressSettle

fun SlantedBrushShape(slantPx: Float = 14f) = GenericShape { size, _ ->
    val s = slantPx.coerceAtMost(size.width * 0.14f)
    moveTo(s, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width - s, size.height)
    lineTo(0f, size.height)
    close()
}

@Composable
fun DuelArenaWordmark(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.duel_wordmark),
        contentDescription = stringResource(R.string.arena_wordmark),
        modifier = modifier
            .widthIn(max = 310.dp)
            .fillMaxWidth(0.76f)
            .aspectRatio(333f / 58f),
    )
}

@Composable
fun PrintPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    darkVariant: Boolean = false,
    leadingIconRes: Int? = null,
    trailingIconRes: Int? = null,
    reducedMotion: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val shape = remember { SlantedBrushShape(16f) }
    val bg = when {
        !enabled -> PrintColors.RuleDecorative
        darkVariant -> PrintColors.Ink
        else -> PrintColors.Vermilion
    }
    val fg = if (enabled) PrintColors.Paper else PrintColors.Muted

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .printPressSettle(interaction, reducedMotion)
            .clip(shape)
            .background(bg)
            .then(if (focused) Modifier.border(2.dp, if (darkVariant) PrintColors.Vermilion else PrintColors.Ink, shape) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (leadingIconRes != null) {
                Icon(painterResource(leadingIconRes), contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = text.uppercase(),
                style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 1.4.sp),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (trailingIconRes != null) {
                Spacer(Modifier.width(10.dp))
                Icon(painterResource(trailingIconRes), contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
fun PrintQuietActionRow(
    title: String,
    subtitle: String,
    leading: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    reducedMotion: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .printPressSettle(interaction, reducedMotion)
                .then(if (focused) Modifier.border(1.5.dp, PrintColors.Vermilion) else Modifier)
                .onFocusChanged { focused = it.isFocused }
                .focusable()
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(vertical = 13.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading()
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = PrintColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = PrintColors.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = trailing,
                    style = MaterialTheme.typography.labelSmall,
                    color = PrintColors.Vermilion,
                )
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                painter = painterResource(R.drawable.duel_ic_arrow),
                contentDescription = null,
                tint = PrintColors.Ink,
                modifier = Modifier.size(16.dp),
            )
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(PrintColors.RuleDecorative))
    }
}

@Composable
fun BackLineIcon(color: Color, size: Dp = 22.dp, modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(R.drawable.duel_ic_back),
        contentDescription = "Back",
        tint = color,
        modifier = modifier.size(size),
    )
}

@Composable
fun FriendsLineIcon(color: Color, size: Dp = 22.dp, modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(R.drawable.duel_ic_friends),
        contentDescription = null,
        tint = color,
        modifier = modifier.size(size),
    )
}

@Composable
fun ComputerLineIcon(color: Color, size: Dp = 22.dp, modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(R.drawable.duel_ic_chip),
        contentDescription = null,
        tint = color,
        modifier = modifier.size(size),
    )
}
