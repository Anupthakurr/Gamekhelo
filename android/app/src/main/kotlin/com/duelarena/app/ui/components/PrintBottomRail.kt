package com.duelarena.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.duelarena.app.R
import com.duelarena.app.ui.theme.PrintColors

enum class MainNavTab(val route: String, val label: String, val iconRes: Int) {
    ARENA("home", "Arena", R.drawable.duel_ic_swords),
    RANKS("ranks", "Ranks", R.drawable.duel_ic_trophy),
    LOCKER("locker", "Locker", R.drawable.duel_ic_locker),
    PROFILE("profile", "Profile", R.drawable.duel_ic_profile),
}

/**
 * Ink-black bottom navigation rail using the official kit `duel_ic_*.xml` icons.
 * Active destination is marked by BOTH the slanted #F04B2B bar AND bold label text.
 */
@Composable
fun PrintBottomRail(
    currentRoute: String?,
    onSelect: (MainNavTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val slantShape = remember { SlantedBrushShape(8f) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(PrintColors.Ink)
            .padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MainNavTab.entries.forEach { tab ->
            val isSelected = currentRoute == tab.route
            val tint = if (isSelected) PrintColors.RailActiveVermilion else PrintColors.MutedOnDark
            Column(
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        role = Role.Tab
                        selected = isSelected
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(4.dp)
                        .then(
                            if (isSelected) {
                                Modifier.clip(slantShape).background(PrintColors.RailActiveVermilion)
                            } else Modifier
                        ),
                )
                Spacer(Modifier.height(7.dp))
                Icon(
                    painter = painterResource(tab.iconRes),
                    contentDescription = tab.label,
                    tint = tint,
                    modifier = Modifier.size(21.dp),
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) PrintColors.PaperOnDark else PrintColors.MutedOnDark,
                    maxLines = 1,
                )
            }
        }
    }
}
