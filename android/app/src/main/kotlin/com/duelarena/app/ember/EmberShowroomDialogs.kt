package com.duelarena.app.ember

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duelarena.app.ui.theme.BarlowCondensed
import com.duelarena.app.ui.theme.DmSans
import com.duelarena.core.EmberAchievements
import com.duelarena.core.EmberBodyKit
import com.duelarena.core.EmberBodyShape
import com.duelarena.core.EmberCarClass
import com.duelarena.core.EmberCarSpec
import com.duelarena.core.EmberCarWearRecord
import com.duelarena.core.EmberCustomFeaturePin
import com.duelarena.core.EmberCustomTrackConfig
import com.duelarena.core.EmberDecalStyle
import com.duelarena.core.EmberDriverOutfit
import com.duelarena.core.EmberDryRunResult
import com.duelarena.core.EmberEngine
import com.duelarena.core.EmberLanBeacon
import com.duelarena.core.EmberLanMatchMode
import com.duelarena.core.EmberLanRole
import com.duelarena.core.EmberM3Systems
import com.duelarena.core.EmberRallySetup
import com.duelarena.core.EmberRivalRecord
import com.duelarena.core.EmberTimeOfDay
import com.duelarena.core.EmberTouchLayoutConfig
import com.duelarena.core.EmberTuningConfig
import com.duelarena.core.EmberTyreCompound
import com.duelarena.core.EmberWeather
import com.duelarena.core.EmberWheelStyle
import com.duelarena.core.EmberWorldCatalog
import com.duelarena.core.LiveryDto
import com.duelarena.core.TotdStatusDto

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmberGarageLobbyOverlay(
    ui: EmberHudUiState,
    onlineLiveries: List<LiveryDto> = emptyList(),
    onUnlockOrSelectCar: (String) -> Boolean,
    onPurchaseOrSelectPart: (Int, (EmberSettings) -> EmberSettings) -> Boolean,
    onRestoreWear: (String) -> Boolean,
    onHireMechanic: (String) -> Boolean,
    onSignSponsor: (String) -> Unit,
    onBuyUpgrade: (String) -> Boolean,
    onPublishLivery: (String) -> Unit,
    onEquipLivery: (LiveryDto) -> Unit,
    onTuneSaved: () -> Unit = {},
    onUpdateSettings: ((EmberSettings) -> EmberSettings) -> Unit,
    onBack: () -> Unit,
    onDrive: () -> Unit,
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0=Cars, 1=Paint/Decals, 2=Kits/Wheels, 3=Tune, 4=Team, 5=Livery
    var activeFilter by remember { mutableStateOf(EmberCarClass.ALL) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var plateInput by remember(ui.settings.numberPlate) { mutableStateOf(ui.settings.numberPlate) }
    var liveryTitle by remember { mutableStateOf("") }

    val selectedCar = EmberEngine.carSpecById(ui.selectedCarId)
    val filtered = if (activeFilter == EmberCarClass.ALL) {
        EmberEngine.carCatalog
    } else {
        EmberEngine.carCatalog.filter { it.carClass == activeFilter }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to Color(0xCC0C1620),
                    0.28f to Color(0xE80C1620),
                    1.0f to Color(0xFA0C1620),
                ),
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val isLandscape = maxWidth > maxHeight
        val cols = when {
            maxWidth >= 820.dp -> 3
            maxWidth >= 540.dp || isLandscape -> 2
            else -> 1
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                EmberSlantedTab("<  BACK", selected = false, onClick = onBack, modifier = Modifier.width(96.dp).height(38.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                    Text(
                        text = "GARAGE · LVL ${(ui.settings.xp / 300) + 1} · ${ui.settings.credits} CR · [${ui.settings.numberPlate}]",
                        fontFamily = BarlowCondensed,
                        fontSize = 13.sp,
                        color = Color(0xFFFFD06F),
                    )
                    Text(
                        text = selectedCar.name.uppercase(),
                        fontFamily = BarlowCondensed,
                        fontSize = if (isLandscape) 22.sp else 26.sp,
                        fontStyle = FontStyle.Italic,
                        color = Color(0xFFFFF1D4),
                    )
                }
                EmberActionButton("DRIVE >>", accent = true, onClick = onDrive, modifier = Modifier.height(40.dp))
            }

            if (statusMsg != null) {
                Spacer(Modifier.height(4.dp))
                Text(statusMsg!!, fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFFF9471))
            }

            Spacer(Modifier.height(8.dp))

            // Two crisp 3-tab rows so zero labels ever wrap or clip
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("CARS (${EmberEngine.carCatalog.size})", "PAINT", "KITS").forEachIndexed { idx, label ->
                    EmberSlantedTab(
                        label = label,
                        selected = activeTab == idx,
                        onClick = { activeTab = idx; statusMsg = null },
                        modifier = Modifier.weight(1f).height(36.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("TUNE", "TEAM", "LIVERY", "CLASSIC").forEachIndexed { idx, label ->
                    val tabId = idx + 3
                    EmberSlantedTab(
                        label = label,
                        selected = activeTab == tabId,
                        onClick = { activeTab = tabId; statusMsg = null },
                        modifier = Modifier.weight(1f).height(36.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (activeTab) {
                    0 -> {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            EmberCarClass.entries.forEach { cls ->
                                EmberSlantedTab(cls.label, selected = activeFilter == cls, onClick = { activeFilter = cls }, modifier = Modifier.height(32.dp))
                            }
                        }
                        filtered.chunked(cols).forEach { rowCars ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                rowCars.forEach { car ->
                                    val unlocked = car.id in ui.settings.unlockedCarIds
                                    val cost = EmberWorldCatalog.unlockCostForCar(car)
                                    val wear = ui.settings.carWear[car.id] ?: EmberCarWearRecord(carId = car.id)
                                    val hasRestorer = "mech_restorer" in ui.settings.hiredMechanicIds
                                    EmberGarageCarCard(
                                        car = car,
                                        selected = car.id == selectedCar.id,
                                        unlocked = unlocked,
                                        unlockCost = cost,
                                        wear = wear,
                                        restoreCost = wear.restoreCost(hasRestorer),
                                        onRestoreWear = {
                                            if (onRestoreWear(car.id)) {
                                                statusMsg = "${car.name} restored to 100% MINT!"
                                            } else {
                                                statusMsg = "Need ${wear.restoreCost(hasRestorer)} CR to restore body scratches."
                                            }
                                        },
                                        onClick = {
                                            if (!onUnlockOrSelectCar(car.id)) {
                                                statusMsg = "Need $cost Credits to unlock ${car.name}. Win races or grab track stars!"
                                            } else {
                                                statusMsg = if (!unlocked) "Unlocked ${car.name}!" else null
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(cols - rowCars.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }

                    1 -> {
                        Text("BODY PAINT SWATCHES", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EmberWorldCatalog.paintSwatches.forEachIndexed { idx, (name, palette) ->
                                val col = if (idx == 0) Color(selectedCar.skinColors[0]) else Color(palette[0])
                                val sel = ui.settings.paintIndex == idx
                                Column(
                                    modifier = Modifier
                                        .width(104.dp)
                                        .background(if (sel) Color(0xFF1A2937) else Color(0xFF223441))
                                        .border(if (sel) 2.dp else 1.dp, if (sel) Color(0xFFFFD06F) else Color(0x44FFF1D4))
                                        .clickable { onUpdateSettings { it.copy(paintIndex = idx) } }
                                        .padding(8.dp),
                                ) {
                                    Box(Modifier.fillMaxWidth().height(18.dp).background(col))
                                    Spacer(Modifier.height(4.dp))
                                    Text(name, fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFFFF1D4))
                                }
                            }
                        }
                        Text("RACING DECALS", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EmberDecalStyle.entries.forEach { dec ->
                                val sel = ui.settings.decalId == dec.id
                                val tag = if (dec.cost > 0 && !sel) "${dec.label} (${dec.cost} CR)" else dec.label
                                EmberSlantedTab(
                                    label = tag,
                                    selected = sel,
                                    onClick = {
                                        if (!onPurchaseOrSelectPart(if (sel) 0 else 0) { it.copy(decalId = dec.id) }) {
                                            statusMsg = "Insufficient Credits"
                                        }
                                    },
                                    modifier = Modifier.height(38.dp),
                                )
                            }
                        }
                    }

                    2 -> {
                        Text("AERO BODY KITS (REAL GRIP / SPEED IMPACT)", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        EmberBodyKit.entries.forEach { kit ->
                            val sel = ui.settings.bodyKitId == kit.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (sel) Color(0xFF1A2937) else Color(0xFF223441))
                                    .border(if (sel) 2.dp else 1.dp, if (sel) Color(0xFFFFD06F) else Color(0x33FFF1D4))
                                    .clickable { onUpdateSettings { it.copy(bodyKitId = kit.id) } }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(kit.label.uppercase(), fontFamily = BarlowCondensed, fontSize = 19.sp, color = Color(0xFFFFF1D4))
                                    Text(
                                        "Grip +${(kit.gripBonus * 100).toInt()}% · Speed ${(kit.speedBonus * 100).toInt()}%",
                                        fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFEBC294),
                                    )
                                }
                                Text(if (sel) "EQUIPPED" else "EQUIP", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("ALLOY WHEEL RIMS", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EmberWheelStyle.entries.forEach { wh ->
                                val sel = ui.settings.wheelId == wh.id
                                EmberSlantedTab(
                                    label = wh.label,
                                    selected = sel,
                                    onClick = { onUpdateSettings { it.copy(wheelId = wh.id) } },
                                    modifier = Modifier.height(38.dp),
                                )
                            }
                        }
                    }

                    3 -> {
                        val tune = ui.settings.tuning
                        Text("MECHANICAL TUNING", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        TuneStepRow("Final Gear Ratio", tune.gearRatio, "-2 Accel", "+2 Top Spd") { next ->
                            onUpdateSettings { it.copy(tuning = it.tuning.copy(gearRatio = next).clamped()) }
                            onTuneSaved()
                        }
                        TuneStepRow("Suspension Stiffness", tune.suspension, "-2 Drift", "+2 Grip") { next ->
                            onUpdateSettings { it.copy(tuning = it.tuning.copy(suspension = next).clamped()) }
                            onTuneSaved()
                        }
                        TuneStepRow("Nitro Injection Mix", tune.nitroMix, "-2 Regen", "+2 Surge") { next ->
                            onUpdateSettings { it.copy(tuning = it.tuning.copy(nitroMix = next).clamped()) }
                            onTuneSaved()
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("CUSTOM NUMBER PLATE", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = plateInput,
                                onValueChange = {
                                    plateInput = it.uppercase().take(10)
                                    onUpdateSettings { s -> s.copy(numberPlate = plateInput) }
                                },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                label = { Text("Plate (e.g. THAR-4X4)", color = Color(0xFFEBC294)) },
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("DRIVER OUTFIT", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EmberDriverOutfit.entries.forEach { out ->
                                val sel = ui.settings.outfitId == out.id
                                EmberSlantedTab(out.label, selected = sel, onClick = { onUpdateSettings { it.copy(outfitId = out.id) } }, modifier = Modifier.height(38.dp))
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("SPECIAL DRIVER ABILITY (HUD BUTTON / F / R2)", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        com.duelarena.core.EmberDriverAbility.entries.forEach { ab ->
                            val sel = ui.settings.selectedAbilityId == ab.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (sel) Color(0xFF1A2937) else Color(0xFF223441))
                                    .border(if (sel) 2.dp else 1.dp, if (sel) Color(ab.accentHex) else Color(0x33FFF1D4))
                                    .clickable { onUpdateSettings { it.copy(selectedAbilityId = ab.id) } }
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ab.label.uppercase(), fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(ab.accentHex))
                                    Text("${ab.description} · CD ${ab.cooldownSec.toInt()}s", fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294))
                                }
                                Text(if (sel) "ACTIVE" else "EQUIP", fontFamily = BarlowCondensed, fontSize = 15.sp, color = if (sel) Color(ab.accentHex) else Color(0xFFFFF1D4))
                            }
                        }
                    }

                    4 -> {
                        val up = ui.settings.upgrades
                        Text("WORKSHOP UPGRADES (SPEND WINNINGS)", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        listOf(
                            Triple("engine", "Engine Block (+Speed/Accel)", up.engine),
                            Triple("nitro", "Twin-Shot Nitro (+Capacity)", up.nitro),
                            Triple("grip", "Sport Suspension (+Grip)", up.grip),
                            Triple("armor", "Reinforced Rollcage (-Wear)", up.armor),
                        ).forEach { (key, title, lvl) ->
                            val nextCost = when (lvl) { 0 -> 200; 1 -> 400; 2 -> 700; else -> 0 }
                            Row(
                                modifier = Modifier.fillMaxWidth().background(Color(0xFF223441)).padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("$title · STG $lvl/3", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFF1D4))
                                    Text(if (lvl >= 3) "MAX STAGE REACHED" else "Next stage: $nextCost CR", fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294))
                                }
                                EmberSlantedTab(
                                    label = if (lvl >= 3) "MAX" else "UPGRADE",
                                    selected = lvl >= 3,
                                    onClick = {
                                        if (lvl < 3) {
                                            if (onBuyUpgrade(key)) statusMsg = "Upgraded $key to Stage ${lvl + 1}!"
                                            else statusMsg = "Need $nextCost CR to upgrade."
                                        }
                                    },
                                    modifier = Modifier.height(34.dp),
                                )
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                        Text("HIRE MECHANICS (PASSIVE TEAM BONUSES)", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        EmberWorldCatalog.mechanics.forEach { mech ->
                            val hired = mech.id in ui.settings.hiredMechanicIds
                            Row(
                                modifier = Modifier.fillMaxWidth().background(if (hired) Color(0xFF172B24) else Color(0xFF223441)).border(1.dp, if (hired) Color(0xFF66D19E) else Color(0x33FFF1D4)).padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${mech.name.uppercase()} · ${mech.role}", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFF1D4))
                                    Text(mech.perk, fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294))
                                }
                                EmberSlantedTab(
                                    label = if (hired) "HIRED" else "${mech.costCredits} CR",
                                    selected = hired,
                                    onClick = {
                                        if (!hired) {
                                            if (onHireMechanic(mech.id)) statusMsg = "Hired ${mech.name}!"
                                            else statusMsg = "Need ${mech.costCredits} CR to hire ${mech.name}."
                                        }
                                    },
                                    modifier = Modifier.height(34.dp),
                                )
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                        Text("TEAM SPONSOR CONTRACTS (+BONUS CR)", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        EmberWorldCatalog.sponsors.forEach { sp ->
                            val signed = ui.settings.activeSponsorId == sp.id
                            Row(
                                modifier = Modifier.fillMaxWidth().background(if (signed) Color(0xFF1A2937) else Color(0xFF223441)).border(if (signed) 2.dp else 1.dp, if (signed) Color(0xFFFFD06F) else Color(0x33FFF1D4)).clickable { onSignSponsor(sp.id); statusMsg = "Signed with ${sp.name}!" }.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${sp.name.uppercase()} (+${sp.bonusCredits} CR)", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                                    Text(sp.objective, fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFFFF1D4))
                                }
                                Text(if (signed) "SIGNED" else "SIGN", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                        Text("AI RIVALRY WATCHLIST", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFF9471))
                        EmberWorldCatalog.aiRivals.forEach { drv ->
                            val rec = ui.settings.rivals[drv.id] ?: EmberRivalRecord(drv.id, drv.name, drv.defaultCarId)
                            Row(
                                modifier = Modifier.fillMaxWidth().background(Color(0xFF182430)).border(1.dp, if (rec.heat >= 50) Color(0xFFED421F) else Color(0x28FFF1D4)).padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${drv.name.uppercase()} · ${rec.tier().label}", fontFamily = BarlowCondensed, fontSize = 16.sp, color = if (rec.heat >= 50) Color(0xFFFF9471) else Color(0xFFFFF1D4))
                                    Text("W ${rec.timesPlayerBeatRival} - L ${rec.timesRivalBeatPlayer} · Bumps: ${rec.bumpsByPlayer}", fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294))
                                }
                                Text("HEAT ${rec.heat}%", fontFamily = BarlowCondensed, fontSize = 16.sp, color = Color(0xFFFFD06F))
                            }
                        }
                    }

                    5 -> {
                        Text("SHARE DESIGN TO LIVERY MARKET (+50 CR)", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = liveryTitle,
                                onValueChange = { liveryTitle = it.take(24) },
                                label = { Text("Livery Name (e.g. Ghat Crimson)", color = Color(0xFFEBC294)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            EmberActionButton("PUBLISH", accent = true, onClick = {
                                onPublishLivery(liveryTitle)
                                liveryTitle = ""
                                statusMsg = "Livery published! +50 Credits earned (others using yours earn +25 CR each)."
                            }, modifier = Modifier.height(48.dp))
                        }

                        Spacer(Modifier.height(6.dp))
                        Text("UNLOCKABLE COURSE ACHIEVEMENT LIVERIES (EQUAL SPEC)", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        com.duelarena.core.EmberAchievementLiveries.all.forEach { ach ->
                            val unlockedAch = ach.id in ui.settings.unlockedAchievementLiveries
                            val sw = EmberWorldCatalog.paintSwatches.getOrNull(ach.paintIndex)
                            val col = Color(sw?.second?.getOrNull(0) ?: 0xFFFFD06F.toInt())
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (unlockedAch) Color(0xFF172B24) else Color(0xFF223441))
                                    .border(1.dp, if (unlockedAch) Color(0xFF66D19E) else Color(0x33FFF1D4))
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Box(Modifier.size(width = 10.dp, height = 38.dp).background(col))
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(ach.title.uppercase(), fontFamily = BarlowCondensed, fontSize = 18.sp, color = Color(0xFFFFF1D4))
                                        Text(ach.requirementDesc, fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294))
                                    }
                                }
                                EmberSlantedTab(
                                    label = if (unlockedAch) "EQUIP" else "LOCKED",
                                    selected = unlockedAch,
                                    onClick = {
                                        if (unlockedAch) {
                                            onUpdateSettings { s ->
                                                s.copy(
                                                    paintIndex = ach.paintIndex,
                                                    decalId = ach.decalId,
                                                    bodyKitId = ach.bodyKitId,
                                                )
                                            }
                                            statusMsg = "Equipped achievement livery '${ach.title}'!"
                                        } else {
                                            statusMsg = ach.requirementDesc
                                        }
                                    },
                                    modifier = Modifier.height(34.dp),
                                )
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        Text("COMMUNITY & ONLINE PAINT DESIGNS", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        val combined = (onlineLiveries + ui.settings.publishedLiveries + EmberWorldCatalog.communityLiveries).distinctBy { it.id }
                        combined.forEach { liv ->
                            Row(
                                modifier = Modifier.fillMaxWidth().background(Color(0xFF223441)).border(1.dp, Color(0x33FFF1D4)).padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Box(Modifier.size(width = 8.dp, height = 38.dp).background(Color(liv.primaryHex)))
                                    Box(Modifier.size(width = 5.dp, height = 38.dp).background(Color(liv.accentHex)))
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(liv.title.uppercase(), fontFamily = BarlowCondensed, fontSize = 18.sp, color = Color(0xFFFFF1D4))
                                        Text(
                                            "By ${liv.creatorName} · ${EmberEngine.carSpecById(liv.carId).name} · [${liv.plateTag}] · Uses ${liv.usesCount}",
                                            fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294),
                                        )
                                    }
                                }
                                EmberSlantedTab("EQUIP", selected = false, onClick = {
                                    onEquipLivery(liv)
                                    statusMsg = "Applied '${liv.title}' (+25 CR creator reward triggered)!"
                                }, modifier = Modifier.height(36.dp))
                            }
                        }
                    }

                    6 -> {
                        Text("BARN-FIND CLASSIC CAR RESTORATION", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                        Text(
                            "Restore forgotten icons stage by stage using race credits. Completing Stage 4 unlocks the car!",
                            fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFEBC294),
                        )
                        EmberWorldCatalog.barnFinds.forEach { bf ->
                            val done = (ui.settings.barnFindStages[bf.carId] ?: 0).coerceIn(0, bf.stages.size)
                            val complete = bf.isComplete(done)
                            val nextStage = bf.nextStage(done)
                            val spec = EmberEngine.carSpecById(bf.carId)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (complete) Color(0xFF172B24) else Color(0xFF223441))
                                    .border(1.dp, if (complete) Color(0xFF66D19E) else Color(0x44FFD06F))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${bf.title.uppercase()} · ${spec.name}", fontFamily = BarlowCondensed, fontSize = 19.sp, color = Color(0xFFFFF1D4))
                                        Text(bf.eraNote, fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294))
                                    }
                                    Text(
                                        if (complete) "RESTORED ★" else "$done / ${bf.stages.size}",
                                        fontFamily = BarlowCondensed, fontSize = 17.sp,
                                        color = if (complete) Color(0xFF66D19E) else Color(0xFFFFD06F),
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    bf.stages.forEachIndexed { sIdx, st ->
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(8.dp)
                                                .background(if (sIdx < done) Color(0xFF66D19E) else Color(0xFF14202B)),
                                        )
                                    }
                                }
                                if (nextStage != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Next: ${nextStage.label} (${nextStage.costCredits} CR)", fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFFFF1D4))
                                        EmberSlantedTab(
                                            label = "RESTORE (${nextStage.costCredits} CR)",
                                            selected = ui.settings.credits >= nextStage.costCredits,
                                            onClick = {
                                                val ok = onPurchaseOrSelectPart(nextStage.costCredits) { s ->
                                                    val nextDone = done + 1
                                                    val nextMap = s.barnFindStages + (bf.carId to nextDone)
                                                    val nextUnlocked = if (nextDone >= bf.stages.size) s.unlockedCarIds + bf.carId else s.unlockedCarIds
                                                    s.copy(
                                                        barnFindStages = nextMap,
                                                        unlockedCarIds = nextUnlocked,
                                                        selectedCarId = if (nextDone >= bf.stages.size) bf.carId else s.selectedCarId,
                                                    )
                                                }
                                                statusMsg = if (ok) {
                                                    if (done + 1 >= bf.stages.size) "${spec.name} FULLY RESTORED & UNLOCKED!"
                                                    else "Completed ${nextStage.label}!"
                                                } else {
                                                    "Need ${nextStage.costCredits} CR for ${nextStage.label}."
                                                }
                                            },
                                            modifier = Modifier.height(34.dp),
                                        )
                                    }
                                } else {
                                    Text("Showroom condition · Unlocked in Garage", fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFF66D19E))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun TuneStepRow(title: String, value: Int, minLabel: String, maxLabel: String, onChange: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF223441))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(title, fontFamily = DmSans, fontSize = 13.sp, color = Color(0xFFFFF1D4))
            Text("$minLabel  ·  Now: ${if (value > 0) "+$value" else "$value"}  ·  $maxLabel", fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EmberSlantedTab("-", selected = false, onClick = { onChange((value - 1).coerceIn(-2, 2)) }, modifier = Modifier.size(36.dp))
            EmberSlantedTab("+", selected = false, onClick = { onChange((value + 1).coerceIn(-2, 2)) }, modifier = Modifier.size(36.dp))
        }
    }
}

@Composable
internal fun EmberGarageCarCard(
    car: EmberCarSpec,
    selected: Boolean,
    unlocked: Boolean,
    unlockCost: Int,
    wear: EmberCarWearRecord = EmberCarWearRecord(car.id),
    restoreCost: Int = 0,
    onRestoreWear: () -> Unit = {},
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = Color(car.skinColors[0])
    val hi = Color(car.skinColors[1])
    val edge = Color(car.skinColors[4])
    Column(
        modifier = modifier
            .background(if (selected) Color(0xFF1A2937) else Color(0xFF223441).copy(alpha = 0.94f))
            .border(if (selected) 2.dp else 1.dp, if (selected) Color(0xFFFFD06F) else Color(0x40FFF1D4))
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(Brush.horizontalGradient(listOf(primary, hi, edge))),
        )
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.background(primary).padding(horizontal = 6.dp, vertical = 2.dp)) {
                            Text(car.badge, fontFamily = BarlowCondensed, fontSize = 11.sp, color = Color.White)
                        }
                        Text(car.carClass.label, fontFamily = BarlowCondensed, fontSize = 12.sp, color = Color(0xFFFFD06F))
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = car.name.uppercase(),
                        fontFamily = BarlowCondensed,
                        fontSize = 22.sp,
                        fontStyle = FontStyle.Italic,
                        color = Color(0xFFFFF1D4),
                        lineHeight = 24.sp,
                    )
                    Text(car.subtitle, fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294))
                }
                Box(
                    modifier = Modifier
                        .background(if (selected) Color(0xFFFFD06F) else if (unlocked) Color(0xFF2D4353) else Color(0xFFED421F))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = if (selected) "ACTIVE" else if (unlocked) "OWNED" else "$unlockCost CR",
                        fontFamily = BarlowCondensed,
                        fontSize = 12.sp,
                        color = if (selected) Color(0xFF141E25) else Color(0xFFFFF1D4),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .background(Color(0xB80C1620))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                EmberCarSilhouetteIcon(shape = car.shape, bodyColor = primary, trimColor = edge, modifier = Modifier.fillMaxSize())
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                EmberStatBar("SPEED", car.speedStat, Color(0xFFED421F))
                EmberStatBar("ACCEL", car.accelStat, Color(0xFFFFD06F))
                EmberStatBar("GRIP", car.gripStat, Color(0xFF66D19E))
                EmberStatBar("NITRO", car.nitroStat, Color(0xFF69C5F5))
            }
            Text(car.perk, fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFFFF1D4))
            // Car Wear, Mileage & Trophy Stickers + Restore Button
            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0x880C1620)).padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "ODO ${"%.1f".format(wear.odometerKm())}km · COND ${100 - wear.scratchPct}% · ★×${wear.wins}",
                    fontFamily = BarlowCondensed,
                    fontSize = 13.sp,
                    color = if (wear.scratchPct > 25) Color(0xFFFF9471) else Color(0xFFFFD06F),
                )
                if (wear.scratchPct > 0 && unlocked) {
                    Text(
                        text = "RESTORE ($restoreCost CR)",
                        fontFamily = BarlowCondensed,
                        fontSize = 13.sp,
                        color = Color(0xFF66D19E),
                        modifier = Modifier
                            .border(1.dp, Color(0xFF66D19E))
                            .clickable(onClick = onRestoreWear)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmberStatBar(label: String, value: Int, fillCol: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, fontFamily = BarlowCondensed, fontSize = 12.sp, color = Color(0xFFEBC294), modifier = Modifier.width(42.dp))
        Box(modifier = Modifier.weight(1f).height(6.dp).background(Color(0x38FFFFFF))) {
            Box(modifier = Modifier.fillMaxWidth((value.coerceIn(0, 100) / 100f)).fillMaxHeight().background(fillCol))
        }
        Spacer(Modifier.width(8.dp))
        Text("$value", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFFFFF1D4), modifier = Modifier.width(24.dp), textAlign = TextAlign.End)
    }
}

@Composable
internal fun EmberCarSilhouetteIcon(
    shape: EmberBodyShape,
    bodyColor: Color,
    trimColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path()
        when (shape) {
            EmberBodyShape.BOXY_4X4_SUV -> {
                path.moveTo(w * 0.14f, h * 0.72f)
                path.lineTo(w * 0.16f, h * 0.22f)
                path.lineTo(w * 0.56f, h * 0.22f)
                path.lineTo(w * 0.66f, h * 0.44f)
                path.lineTo(w * 0.89f, h * 0.46f)
                path.lineTo(w * 0.91f, h * 0.72f)
                path.close()
                drawPath(path, bodyColor)
                drawRect(Color(0xFF141E25), topLeft = Offset(w * 0.16f, h * 0.22f), size = Size(w * 0.40f, h * 0.08f))
                drawCircle(Color(0xFF141E25), radius = h * 0.16f, center = Offset(w * 0.12f, h * 0.50f))
                drawCircle(trimColor, radius = h * 0.07f, center = Offset(w * 0.12f, h * 0.50f))
            }
            EmberBodyShape.HYPER_WEDGE -> {
                path.moveTo(w * 0.09f, h * 0.72f)
                path.lineTo(w * 0.12f, h * 0.42f)
                path.lineTo(w * 0.24f, h * 0.44f)
                path.lineTo(w * 0.46f, h * 0.25f)
                path.lineTo(w * 0.70f, h * 0.42f)
                path.lineTo(w * 0.93f, h * 0.60f)
                path.lineTo(w * 0.92f, h * 0.74f)
                path.close()
                drawPath(path, bodyColor)
                drawLine(trimColor, Offset(w * 0.08f, h * 0.36f), Offset(w * 0.19f, h * 0.36f), strokeWidth = 3f)
            }
            EmberBodyShape.LOW_SUPERCAR -> {
                path.moveTo(w * 0.10f, h * 0.72f)
                path.lineTo(w * 0.14f, h * 0.45f)
                path.lineTo(w * 0.36f, h * 0.28f)
                path.lineTo(w * 0.62f, h * 0.30f)
                path.lineTo(w * 0.74f, h * 0.48f)
                path.lineTo(w * 0.92f, h * 0.58f)
                path.lineTo(w * 0.91f, h * 0.74f)
                path.close()
                drawPath(path, bodyColor)
                drawLine(trimColor, Offset(w * 0.09f, h * 0.38f), Offset(w * 0.20f, h * 0.38f), strokeWidth = 3f)
            }
            EmberBodyShape.MUSCLE_GT -> {
                path.moveTo(w * 0.10f, h * 0.72f)
                path.lineTo(w * 0.12f, h * 0.40f)
                path.lineTo(w * 0.31f, h * 0.26f)
                path.lineTo(w * 0.60f, h * 0.26f)
                path.lineTo(w * 0.72f, h * 0.46f)
                path.lineTo(w * 0.91f, h * 0.48f)
                path.lineTo(w * 0.90f, h * 0.74f)
                path.close()
                drawPath(path, bodyColor)
                drawLine(trimColor, Offset(w * 0.24f, h * 0.60f), Offset(w * 0.86f, h * 0.60f), strokeWidth = 2.5f)
            }
            EmberBodyShape.TRACK_COUPE -> {
                path.moveTo(w * 0.10f, h * 0.72f)
                path.lineTo(w * 0.15f, h * 0.44f)
                path.lineTo(w * 0.38f, h * 0.27f)
                path.lineTo(w * 0.60f, h * 0.28f)
                path.lineTo(w * 0.75f, h * 0.48f)
                path.lineTo(w * 0.91f, h * 0.56f)
                path.lineTo(w * 0.90f, h * 0.74f)
                path.close()
                drawPath(path, bodyColor)
            }
        }
        val wheelR = if (shape == EmberBodyShape.BOXY_4X4_SUV) h * 0.18f else h * 0.15f
        for (wx in floatArrayOf(w * 0.27f, w * 0.75f)) {
            drawCircle(Color(0xFF0E121A), radius = wheelR, center = Offset(wx, h * 0.76f))
            drawCircle(trimColor, radius = wheelR * 0.48f, center = Offset(wx, h * 0.76f))
        }
    }
}

@Composable
internal fun EmberCareerHubOverlay(
    ui: EmberHudUiState,
    onStartCareerEvent: (String) -> Unit,
    onStartNightCupStage: (Int) -> Unit,
    onUpdateClubName: (String) -> Unit,
    onBack: () -> Unit,
) {
    var clubInput by remember(ui.settings.clubName) { mutableStateOf(ui.settings.clubName) }
    val lvl = (ui.settings.xp / 300) + 1
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEB0C1620))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                EmberSlantedTab("<  MENU", selected = false, onClick = onBack, modifier = Modifier.width(96.dp).height(38.dp))
                Text("CAREER · EVENTS · CLUBS", fontFamily = BarlowCondensed, fontSize = 24.sp, color = Color(0xFFFFF1D4))
                Box(Modifier.background(Color(0xFF223441)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text("LVL $lvl · ${ui.settings.xp} XP", fontFamily = BarlowCondensed, fontSize = 14.sp, color = Color(0xFFFFD06F))
                }
            }

            // Racing Club Tag
            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF1A2937)).border(1.dp, Color(0x44FFF1D4)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = clubInput,
                    onValueChange = { clubInput = it.take(18); onUpdateClubName(clubInput) },
                    label = { Text("Racing Club Name", color = Color(0xFFEBC294)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Text("${ui.settings.credits} CR", fontFamily = BarlowCondensed, fontSize = 20.sp, color = Color(0xFFFFD06F))
            }

            Text("CAREER CHAMPIONSHIP STAGES", fontFamily = BarlowCondensed, fontSize = 18.sp, color = Color(0xFFFFD06F))
            EmberWorldCatalog.careerEvents.forEach { ev ->
                val done = ev.id in ui.settings.completedEventIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (done) Color(0xFF172B24) else Color(0xFF223441))
                        .border(1.dp, if (done) Color(0xFF66D19E) else Color(0x33FFF1D4))
                        .clickable { onStartCareerEvent(ev.id) }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "STAGE ${ev.stageNumber} · ${ev.title.uppercase()} ${if (done) "✓" else ""}",
                            fontFamily = BarlowCondensed, fontSize = 20.sp, color = Color(0xFFFFF1D4),
                        )
                        Text(ev.subtitle, fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFEBC294))
                        Text("${ev.recommendedClass} · +${ev.xpReward} XP · +${ev.coinReward} CR", fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFFFD06F))
                    }
                    EmberActionButton("RACE", accent = !done, onClick = { onStartCareerEvent(ev.id) }, modifier = Modifier.height(38.dp))
                }
            }

            // 3-Event Night Cup across Forward, Reversed & Mirrored familiar roads
            val activeNC = ui.settings.nightCupStage.coerceIn(0, EmberM3Systems.nightCupStages.lastIndex)
            Column(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF141E2B)).border(1.dp, Color(0xFF70AEC4)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("3-EVENT NIGHT CUP SERIES", fontFamily = BarlowCondensed, fontSize = 19.sp, color = Color(0xFF9CE8FF))
                    Text("CUPS WON: ${ui.settings.nightCupWins} · ${ui.settings.nightCupPoints} PTS", fontFamily = BarlowCondensed, fontSize = 14.sp, color = Color(0xFFFFD06F))
                }
                EmberM3Systems.nightCupStages.forEach { stg ->
                    val isCur = stg.stageIndex == activeNC
                    Row(
                        modifier = Modifier.fillMaxWidth().background(if (isCur) Color(0xFF1F3244) else Color(0xFF101822)).padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stg.title.uppercase(), fontFamily = BarlowCondensed, fontSize = 16.sp, color = if (isCur) Color(0xFFFFD06F) else Color(0xFFFFF1D4))
                            Text(stg.note, fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294))
                        }
                        EmberSlantedTab(
                            label = if (isCur) "NEXT >>" else "RUN",
                            selected = isCur,
                            onClick = { onStartNightCupStage(stg.stageIndex) },
                            modifier = Modifier.height(34.dp),
                        )
                    }
                }
            }

            Text("LIVE TIMED EVENTS & CHALLENGES", fontFamily = BarlowCondensed, fontSize = 18.sp, color = Color(0xFFFFD06F))
            EmberWorldCatalog.trackEventsList.forEach { (title, sub) ->
                Box(Modifier.fillMaxWidth().background(Color(0xFF182430)).border(1.dp, Color(0xFFED421F)).padding(10.dp)) {
                    Column {
                        Text(title, fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFF9471))
                        Text(sub, fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFFFF1D4))
                    }
                }
            }
            EmberWorldCatalog.liveEvents.forEach { ch ->
                val done = ch.id in ui.settings.completedChallengeIds
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF223441)).padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ch.title, fontFamily = BarlowCondensed, fontSize = 16.sp, color = Color(0xFFFFF1D4))
                        Text(ch.description, fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294))
                    }
                    Text(if (done) "DONE" else "+${ch.rewardCredits} CR", fontFamily = BarlowCondensed, fontSize = 15.sp, color = if (done) Color(0xFF66D19E) else Color(0xFFFFD06F))
                }
            }

            Spacer(Modifier.height(6.dp))
            Text("OFFLINE ACHIEVEMENT LOG (MEASURED GOALS)", fontFamily = BarlowCondensed, fontSize = 18.sp, color = Color(0xFFFFD06F))
            EmberAchievements.buildList(ui.settings.achievementIds, ui.settings.achievementProgress).forEach { prog ->
                val frac = (prog.currentValue.toFloat() / prog.spec.targetValue.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (prog.unlocked) Color(0xFF172B24) else Color(0xFF1D2C3A))
                        .border(1.dp, if (prog.unlocked) Color(0xFF66D19E) else Color(0x33FFF1D4))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${prog.spec.title.uppercase()} ${if (prog.unlocked) "✓ UNLOCKED" else ""}", fontFamily = BarlowCondensed, fontSize = 17.sp, color = if (prog.unlocked) Color(0xFF66D19E) else Color(0xFFFFF1D4))
                        Text("${prog.currentValue}/${prog.spec.targetValue} ${prog.spec.unitLabel} · +${prog.spec.rewardCredits} CR", fontFamily = BarlowCondensed, fontSize = 14.sp, color = Color(0xFFFFD06F))
                    }
                    Text(prog.spec.description, fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294))
                    Box(modifier = Modifier.fillMaxWidth().height(5.dp).background(Color(0x33FFFFFF))) {
                        Box(modifier = Modifier.fillMaxWidth(frac).fillMaxHeight().background(if (prog.unlocked) Color(0xFF66D19E) else Color(0xFFFFD06F)))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmberTrackEditorOverlay(
    ui: EmberHudUiState,
    onSaveCustomTrack: (EmberCustomTrackConfig) -> Unit,
    onBack: () -> Unit,
) {
    val existing = ui.settings.customTracks.firstOrNull() ?: EmberCustomTrackConfig()
    var name by remember { mutableStateOf(existing.name) }
    var lengthKm by remember { mutableFloatStateOf(existing.lengthMeters / 1000f) }
    var curviness by remember { mutableFloatStateOf(existing.curvinessPct.toFloat()) }
    var elevation by remember { mutableFloatStateOf(existing.elevationPct.toFloat()) }
    var tunnels by remember { mutableStateOf(existing.hasTunnels) }
    var jumps by remember { mutableStateOf(existing.hasJumps) }
    var weather by remember { mutableStateOf(existing.weather) }
    var tod by remember { mutableStateOf(existing.timeOfDay) }
    var pins by remember { mutableStateOf(existing.customPins) }
    var pinKind by remember { mutableStateOf("BOOST_PAD") }
    var pinStation by remember { mutableFloatStateOf(420f) }
    var pinLane by remember { mutableFloatStateOf(0f) }
    var dryRunResult by remember { mutableStateOf<EmberDryRunResult?>(null) }

    val draftConfig = EmberCustomTrackConfig(
        id = "custom_user_1",
        name = name.ifBlank { "Custom Peak" },
        lengthMeters = (lengthKm * 1000).toInt(),
        curvinessPct = curviness.toInt(),
        elevationPct = elevation.toInt(),
        hazardDensity = 2,
        hasTunnels = tunnels,
        hasJumps = jumps,
        hasShortcuts = true,
        hasCollectibles = true,
        weather = weather,
        timeOfDay = tod,
        customPins = pins,
        dryRunBestMs = dryRunResult?.takeIf { it.passed }?.finishMillis ?: existing.dryRunBestMs,
    )
    val validation = remember(draftConfig) { EmberM3Systems.validateCustomTrack(draftConfig) }
    val snappedPreview = remember(pinStation, pinLane, pinKind, lengthKm) {
        EmberM3Systems.snapPinToRoad(pinStation.toInt(), pinLane, pinKind, (lengthKm * 1000).toInt())
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEB0C1620))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .background(Color(0xFF13202D))
                .border(1.dp, Color(0x44FFF1D4))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                EmberSlantedTab("< BACK", selected = false, onClick = onBack, modifier = Modifier.width(88.dp).height(36.dp))
                Text("TRACK EDITOR", fontFamily = BarlowCondensed, fontSize = 26.sp, color = Color(0xFFFFF1D4))
                Spacer(Modifier.width(88.dp))
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(24) },
                label = { Text("Circuit Name", color = Color(0xFFEBC294)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text("LENGTH: ${"%.1f".format(lengthKm)} KM", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
            Slider(value = lengthKm, onValueChange = { lengthKm = it }, valueRange = 1.5f..5.5f, colors = SliderDefaults.colors(thumbColor = Color(0xFFFFD06F), activeTrackColor = Color(0xFFED421F)))

            Text("CORNER INTENSITY: ${curviness.toInt()}%", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
            Slider(value = curviness, onValueChange = { curviness = it }, valueRange = 25f..120f, colors = SliderDefaults.colors(thumbColor = Color(0xFFFFD06F), activeTrackColor = Color(0xFFED421F)))

            Text("ELEVATION CRESTS: ${elevation.toInt()}%", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
            Slider(value = elevation, onValueChange = { elevation = it }, valueRange = 10f..130f, colors = SliderDefaults.colors(thumbColor = Color(0xFFFFD06F), activeTrackColor = Color(0xFFED421F)))

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EmberSlantedTab(if (tunnels) "Tunnels: ON" else "Tunnels: OFF", selected = tunnels, onClick = { tunnels = !tunnels }, modifier = Modifier.height(36.dp))
                EmberSlantedTab(if (jumps) "Ramps: ON" else "Ramps: OFF", selected = jumps, onClick = { jumps = !jumps }, modifier = Modifier.height(36.dp))
            }

            Text("WEATHER & TIME OF DAY", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EmberWeather.entries.forEach { w ->
                    EmberSlantedTab(w.label, selected = weather == w.name, onClick = { weather = w.name }, modifier = Modifier.height(34.dp))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EmberTimeOfDay.entries.forEach { t ->
                    EmberSlantedTab(t.label, selected = tod == t.name, onClick = { tod = t.name }, modifier = Modifier.height(34.dp))
                }
            }

            // Road-Snapped Feature Pins + Track Validation + CPU Dry Run Check
            Column(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF0E1822)).border(1.dp, Color(0x44FFF1D4)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ROAD-SNAPPED FEATURE PINS (${pins.size})", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
                    if (pins.isNotEmpty()) {
                        Text("CLEAR ALL", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFFFF9471), modifier = Modifier.clickable { pins = emptyList(); dryRunResult = null })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("BOOST_PAD" to "BOOST", "JUMP_RAMP" to "RAMP", "WET_SLICK" to "SLICK", "CHICANE_BARRIER" to "BARRIER", "PIT_LANE" to "PIT").forEach { (id, lbl) ->
                        EmberSlantedTab(lbl, selected = pinKind == id, onClick = { pinKind = id }, modifier = Modifier.height(30.dp))
                    }
                }
                Text("SPOT: ${snappedPreview.sMeters}M", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFF9CE8FF))
                Slider(value = pinStation, onValueChange = { pinStation = it }, valueRange = 140f..((lengthKm * 1000f) - 140f).coerceAtLeast(220f))
                Slider(value = pinLane, onValueChange = { pinLane = it }, valueRange = -2.8f..2.8f)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EmberSlantedTab("+ SNAP & ADD PIN", selected = false, onClick = {
                        pins = (pins + snappedPreview).take(16)
                        dryRunResult = null
                    }, modifier = Modifier.weight(1f).height(34.dp))
                    EmberSlantedTab("TEST TRACK", selected = dryRunResult?.passed == true, onClick = {
                        dryRunResult = EmberM3Systems.runCustomTrackDryRun(draftConfig.copy(customPins = validation.snappedPins))
                    }, modifier = Modifier.weight(1f).height(34.dp))
                }
                if (pins.isNotEmpty()) {
                    Text(
                        pins.joinToString(" · ") { "${it.kindName.take(4)}@${it.sMeters}m(${it.laneX})" },
                        fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294),
                    )
                }
                if (!validation.isValid) {
                    Text("INVALID: ${validation.errors.first()}", fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFFF7A66))
                } else if (validation.warnings.isNotEmpty()) {
                    Text("VALID (WARN): ${validation.warnings.first()}", fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFFFD06F))
                } else {
                    Text("VALIDATION: CLEAN CLEARANCE & MONOTONIC ORDER ✓", fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFF66D19E))
                }
                dryRunResult?.let { dr ->
                    Text(dr.summary, fontFamily = BarlowCondensed, fontSize = 14.sp, color = if (dr.passed) Color(0xFF66D19E) else Color(0xFFFF7A66))
                }
            }

            EmberActionButton(
                label = if (validation.isValid) "SAVE & USE TRACK >>" else "FIX ERRORS TO SAVE",
                accent = validation.isValid,
                onClick = {
                    if (validation.isValid) {
                        onSaveCustomTrack(draftConfig.copy(customPins = validation.snappedPins))
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
            )
        }
    }
}

@Composable
internal fun EmberPhotoModeOverlay(
    ui: EmberHudUiState,
    onUpdatePhotoFly: (orbitDeg: Float, zoom: Float, heightOffsetM: Float, tiltDeg: Float, fovDeg: Float, exposureEv: Float) -> Unit,
    onSavePhotoPng: () -> Unit,
    onToggleHudHidden: () -> Unit,
    onToggleStudioInspect: () -> Unit,
    onToggleAutoOrbit: () -> Unit,
    onToggleEffectsDisabled: () -> Unit,
    onJumpBendPoint: (Double) -> Unit,
    onPlayBendClip: () -> Unit,
    onClose: () -> Unit,
) {
    if (ui.hudHidden) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(12.dp),
            contentAlignment = Alignment.TopEnd,
        ) {
            Box(
                modifier = Modifier
                    .background(Color(0x400C1620))
                    .clickable(onClick = onToggleHudHidden)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text("UI", fontFamily = BarlowCondensed, fontSize = 12.sp, color = Color(0xAAFFF1D4))
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.background(Color(0x880C1620)).padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text("PHOTO FLY-AROUND · ${EmberEngine.carSpecById(ui.selectedCarId).name.uppercase()}", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                ui.photoSaveNote?.let { note ->
                    Text(note, fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFF66D19E))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EmberSlantedTab("SAVE PNG", selected = true, onClick = onSavePhotoPng, modifier = Modifier.height(36.dp))
                EmberSlantedTab("HIDE UI", selected = false, onClick = onToggleHudHidden, modifier = Modifier.height(36.dp))
                EmberActionButton("DONE", accent = true, onClick = onClose, modifier = Modifier.height(36.dp))
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .background(Color(0xB30C1620))
                .border(1.dp, Color(0x38FFF1D4))
                .padding(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                EmberSlantedTab("STUDIO", selected = ui.isStudioInspect, onClick = onToggleStudioInspect, modifier = Modifier.weight(1f).height(30.dp))
                EmberSlantedTab("ORBIT", selected = ui.autoOrbitInspect, onClick = onToggleAutoOrbit, modifier = Modifier.weight(0.95f).height(30.dp))
                EmberSlantedTab("NO FX", selected = ui.effectsDisabled, onClick = onToggleEffectsDisabled, modifier = Modifier.weight(0.95f).height(30.dp))
                EmberSlantedTab("LVL", selected = false, onClick = { onUpdatePhotoFly(ui.photoOrbitDeg, ui.photoZoom, ui.photoHeightOffsetM, 0f, ui.photoFovDeg, ui.photoExposureEv) }, modifier = Modifier.weight(0.75f).height(30.dp))
                EmberSlantedTab("120", selected = false, onClick = { onJumpBendPoint(120.0) }, modifier = Modifier.weight(0.75f).height(30.dp))
                EmberSlantedTab("171", selected = false, onClick = { onJumpBendPoint(171.0) }, modifier = Modifier.weight(0.75f).height(30.dp))
                EmberSlantedTab("265", selected = false, onClick = { onJumpBendPoint(265.0) }, modifier = Modifier.weight(0.75f).height(30.dp))
                EmberSlantedTab("RUN", selected = false, onClick = onPlayBendClip, modifier = Modifier.weight(0.85f).height(30.dp))
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("ORBIT (${ui.photoOrbitDeg.toInt()}°)", fontFamily = BarlowCondensed, fontSize = 12.sp, color = Color(0xFFFFF1D4))
                    Slider(value = ui.photoOrbitDeg, onValueChange = { onUpdatePhotoFly(it, ui.photoZoom, ui.photoHeightOffsetM, ui.photoTiltDeg, ui.photoFovDeg, ui.photoExposureEv) }, valueRange = -180f..180f)
                }
                Column(Modifier.weight(1f)) {
                    Text("DISTANCE (${"%.1f".format(ui.photoZoom)}x)", fontFamily = BarlowCondensed, fontSize = 12.sp, color = Color(0xFFFFF1D4))
                    Slider(value = ui.photoZoom, onValueChange = { onUpdatePhotoFly(ui.photoOrbitDeg, it, ui.photoHeightOffsetM, ui.photoTiltDeg, ui.photoFovDeg, ui.photoExposureEv) }, valueRange = 0.55f..2.2f)
                }
                Column(Modifier.weight(1f)) {
                    Text("HEIGHT (${"%.1f".format(ui.photoHeightOffsetM)}m)", fontFamily = BarlowCondensed, fontSize = 12.sp, color = Color(0xFFFFF1D4))
                    Slider(value = ui.photoHeightOffsetM, onValueChange = { onUpdatePhotoFly(ui.photoOrbitDeg, ui.photoZoom, it, ui.photoTiltDeg, ui.photoFovDeg, ui.photoExposureEv) }, valueRange = -0.6f..4.0f)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("LENS (${ui.photoFovDeg.toInt()}°)", fontFamily = BarlowCondensed, fontSize = 12.sp, color = Color(0xFFFFF1D4))
                    Slider(value = ui.photoFovDeg, onValueChange = { onUpdatePhotoFly(ui.photoOrbitDeg, ui.photoZoom, ui.photoHeightOffsetM, ui.photoTiltDeg, it, ui.photoExposureEv) }, valueRange = 22f..75f)
                }
                Column(Modifier.weight(1f)) {
                    Text("TILT (${ui.photoTiltDeg.toInt()}°)", fontFamily = BarlowCondensed, fontSize = 12.sp, color = Color(0xFFFFF1D4))
                    Slider(value = ui.photoTiltDeg, onValueChange = { onUpdatePhotoFly(ui.photoOrbitDeg, ui.photoZoom, ui.photoHeightOffsetM, it, ui.photoFovDeg, ui.photoExposureEv) }, valueRange = -20f..20f)
                }
                Column(Modifier.weight(1f)) {
                    Text("EXPOSURE (${"%.1f".format(ui.photoExposureEv)} EV)", fontFamily = BarlowCondensed, fontSize = 12.sp, color = Color(0xFFFFF1D4))
                    Slider(value = ui.photoExposureEv, onValueChange = { onUpdatePhotoFly(ui.photoOrbitDeg, ui.photoZoom, ui.photoHeightOffsetM, ui.photoTiltDeg, ui.photoFovDeg, it) }, valueRange = -0.8f..0.9f)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmberRallyServiceOverlay(
    ui: EmberHudUiState,
    onRepairPart: (String) -> Unit,
    onUpdateRallySetup: ((EmberRallySetup) -> EmberRallySetup) -> Unit,
    onResetDamage: () -> Unit,
    onStartStage: () -> Unit,
    onBack: () -> Unit,
) {
    val track = EmberEngine.tracks[ui.trackIndex]
    val dmg = ui.settings.rallyDamage
    val setup = ui.settings.rallySetup
    val weather = EmberWeather.entries.firstOrNull { it.name == ui.settings.weather } ?: EmberWeather.CLEAR

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEB0C1620))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .background(Color(0xFF13202D))
                .border(1.dp, Color(0x55FFD06F))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                EmberSlantedTab("< BACK", selected = false, onClick = onBack, modifier = Modifier.width(88.dp).height(36.dp))
                Text("RALLY SERVICE PARK", fontFamily = BarlowCondensed, fontSize = 25.sp, color = Color(0xFFFFD06F))
                Text("${dmg.serviceMinutesLeft}m LEFT", fontFamily = BarlowCondensed, fontSize = 16.sp, color = if (dmg.serviceMinutesLeft >= 15) Color(0xFF66D19E) else Color(0xFFFF9471))
            }

            Box(modifier = Modifier.fillMaxWidth().background(Color(0xFF1A2937)).border(1.dp, Color(0xFFED421F)).padding(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${(ui.customTrackName ?: track.name).uppercase()} · ${"%.2f".format(track.len / 1000.0)} KM", fontFamily = BarlowCondensed, fontSize = 21.sp, color = Color(0xFFFFF1D4))
                    Text("FORECAST: ${weather.label.uppercase()} · BOOST DISABLED BY RALLY RULES · CO-DRIVER NOTES ON", fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFFFD06F))
                }
            }

            Text("TYRE COMPOUND CHOICE", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EmberTyreCompound.entries.forEach { cmp ->
                    val sel = setup.tyreCompound == cmp.id
                    EmberSlantedTab(
                        label = cmp.label,
                        selected = sel,
                        onClick = { onUpdateRallySetup { it.copy(tyreCompound = cmp.id) } },
                        modifier = Modifier.height(36.dp),
                    )
                }
            }
            val selCmp = EmberTyreCompound.entries.firstOrNull { it.id == setup.tyreCompound } ?: EmberTyreCompound.WET_INTER
            Text(
                "Trade-off -> Tarmac ${(selCmp.tarmacGrip * 100).toInt()}% · Wet ${(selCmp.wetGrip * 100).toInt()}% · Loose ${(selCmp.looseGrip * 100).toInt()}% · Wear ${selCmp.wearRate}x",
                fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294),
            )

            Text("STAGE SETUP ADJUSTMENTS", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
            TuneStepRow("Brake Bias", setup.brakeBias, "-2 Rear", "+2 Front") { v -> onUpdateRallySetup { it.copy(brakeBias = v) } }
            TuneStepRow("Suspension Stiffness", setup.suspStiff, "-2 Loose Gravel", "+2 Asphalt") { v -> onUpdateRallySetup { it.copy(suspStiff = v) } }
            TuneStepRow("Center Diff Lock", setup.diffLock - 1, "-1 Open", "+1 Locked 4WD") { v -> onUpdateRallySetup { it.copy(diffLock = (v + 1).coerceIn(0, 2)) } }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("PERSISTED STAGE DAMAGE (${dmg.serviceMinutesLeft}m BUDGET)", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
                Text("NEW RALLY", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFF9CE8FF), modifier = Modifier.clickable(onClick = onResetDamage))
            }
            listOf(
                Triple("engine", "Engine & Turbo", dmg.enginePct),
                Triple("gearbox", "Gearbox & Drivetrain", dmg.gearboxPct),
                Triple("suspension", "Suspension & Steering", dmg.suspensionPct),
                Triple("brakes", "Brakes", dmg.brakesPct),
                Triple("tyres", "Tyres", dmg.tyresPct),
                Triple("body", "Body & Lamps", dmg.bodyPct),
            ).forEach { (partKey, label, pct) ->
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF223441)).padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("$label: $pct%", fontFamily = BarlowCondensed, fontSize = 16.sp, color = if (pct < 70) Color(0xFFFF9471) else Color(0xFFFFF1D4))
                    EmberSlantedTab(
                        label = if (pct >= 100) "100%" else "REPAIR (-10m)",
                        selected = pct < 100 && dmg.serviceMinutesLeft >= 5,
                        onClick = { if (pct < 100) onRepairPart(partKey) },
                        modifier = Modifier.height(30.dp),
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            EmberActionButton("START RALLY STAGE >>", accent = true, onClick = onStartStage, modifier = Modifier.fillMaxWidth().height(52.dp))
        }
    }
}

@Composable
internal fun EmberTouchLayoutEditorOverlay(
    ui: EmberHudUiState,
    onUpdateLayout: ((EmberTouchLayoutConfig) -> EmberTouchLayoutConfig) -> Unit,
    onUpdateGamepadDeadzone: (Float) -> Unit,
    onUpdateVibrationStrength: (Float) -> Unit,
    onDone: () -> Unit,
) {
    val cfg = ui.settings.touchLayout
    var undoCfg by remember { mutableStateOf(cfg) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE80C1620))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 500.dp)
                .fillMaxSize()
                .background(Color(0xFF13202D))
                .border(1.dp, Color(0x55FFF1D4))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                EmberSlantedTab("< BACK", selected = false, onClick = onDone, modifier = Modifier.width(88.dp).height(36.dp))
                Text("TOUCH & HUD LAYOUT", fontFamily = BarlowCondensed, fontSize = 24.sp, color = Color(0xFFFFD06F))
                EmberSlantedTab("RESET", selected = false, onClick = {
                    undoCfg = cfg
                    onUpdateLayout { EmberTouchLayoutConfig() }
                }, modifier = Modifier.height(36.dp))
            }

            // Live Size/Opacity Preview Box
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .background(Color(0xFF0B141D))
                    .border(1.dp, Color(0x38FFF1D4))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val previewSize = (56f * cfg.scale).dp
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(previewSize).background(Color(0xFF263643).copy(alpha = cfg.opacity)).border(2.dp, Color(0xFFFFF1D4).copy(alpha = cfg.opacity)), contentAlignment = Alignment.Center) {
                        Text("<", fontFamily = BarlowCondensed, fontSize = (22f * cfg.scale).sp, color = Color(0xFFFFF1D4))
                    }
                    Box(Modifier.size(previewSize).background(Color(0xFF263643).copy(alpha = cfg.opacity)).border(2.dp, Color(0xFFFFF1D4).copy(alpha = cfg.opacity)), contentAlignment = Alignment.Center) {
                        Text(">", fontFamily = BarlowCondensed, fontSize = (22f * cfg.scale).sp, color = Color(0xFFFFF1D4))
                    }
                }
                Text(
                    "184",
                    fontFamily = BarlowCondensed,
                    fontSize = when (cfg.speedoSize) { 0 -> 24.sp; 2 -> 38.sp; else -> 30.sp },
                    color = Color(0xFFFFFAF0),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(previewSize).background(Color(0xFF263643).copy(alpha = cfg.opacity)).border(2.dp, Color(0xFFFF9471).copy(alpha = cfg.opacity)), contentAlignment = Alignment.Center) {
                        Text("(!)", fontFamily = BarlowCondensed, fontSize = (18f * cfg.scale).sp, color = Color(0xFFFF9471))
                    }
                    Box(Modifier.size(previewSize).background(Color(0xFF263643).copy(alpha = cfg.opacity)).border(2.dp, Color(0xFFFFD06F).copy(alpha = cfg.opacity)), contentAlignment = Alignment.Center) {
                        Text("⚡", fontFamily = BarlowCondensed, fontSize = (18f * cfg.scale).sp, color = Color(0xFFFFD06F))
                    }
                }
            }

            Text("PEDAL SCALE (${"%.2f".format(cfg.scale)}x)", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
            Slider(value = cfg.scale, onValueChange = { v -> onUpdateLayout { it.copy(scale = v.coerceIn(0.75f, 1.35f)) } }, valueRange = 0.75f..1.35f)

            Text("CONTROL OPACITY (${(cfg.opacity * 100).toInt()}%)", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
            Slider(value = cfg.opacity, onValueChange = { v -> onUpdateLayout { it.copy(opacity = v.coerceIn(0.45f, 1.0f)) } }, valueRange = 0.45f..1.0f)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EmberSlantedTab("SPEED: ${listOf("S", "M", "L").getOrElse(cfg.speedoSize) { "M" }}", selected = false, onClick = { onUpdateLayout { it.copy(speedoSize = (it.speedoSize + 1) % 3) } }, modifier = Modifier.weight(1f).height(36.dp))
                EmberSlantedTab("MAP: ${listOf("S", "M", "L").getOrElse(cfg.mapSize) { "M" }}", selected = false, onClick = { onUpdateLayout { it.copy(mapSize = (it.mapSize + 1) % 3) } }, modifier = Modifier.weight(1f).height(36.dp))
                EmberSlantedTab("INFO: ${listOf("S", "M", "L").getOrElse(cfg.infoSize) { "M" }}", selected = false, onClick = { onUpdateLayout { it.copy(infoSize = (it.infoSize + 1) % 3) } }, modifier = Modifier.weight(1f).height(36.dp))
            }

            Text("GAMEPAD DEADZONE (${"%.2f".format(ui.settings.gamepadDeadzone)})", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
            Slider(value = ui.settings.gamepadDeadzone, onValueChange = onUpdateGamepadDeadzone, valueRange = 0.04f..0.30f)

            Text("HAPTIC VIBRATION STRENGTH (${(ui.settings.vibrationStrength * 100).toInt()}%)", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
            Slider(value = ui.settings.vibrationStrength, onValueChange = onUpdateVibrationStrength, valueRange = 0f..1f)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EmberSlantedTab("UNDO", selected = false, onClick = { onUpdateLayout { undoCfg } }, modifier = Modifier.weight(1f).height(46.dp))
                EmberActionButton("APPLY LAYOUT >>", accent = true, onClick = onDone, modifier = Modifier.weight(2f).height(46.dp))
            }
        }
    }
}

@Composable
internal fun EmberTotdHubOverlay(
    ui: EmberHudUiState,
    onlineStatus: TotdStatusDto? = null,
    onStartAttempt: () -> Boolean,
    onBack: () -> Unit,
) {
    val spec = ui.totdSpec
    val rec = ui.settings.totdRecord
    val localUsed = if (rec.dateKey == spec.dateKey) rec.attemptsUsed else 0
    val used = maxOf(localUsed, onlineStatus?.myAttempts ?: 0)
    val left = (spec.maxAttempts - used).coerceAtLeast(0)
    val bestMs = listOfNotNull(
        rec.takeIf { it.dateKey == spec.dateKey && it.bestMillis > 0L }?.bestMillis,
        onlineStatus?.myBestMs?.takeIf { it > 0L },
    ).minOrNull()
    var msg by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEB0C1620))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 500.dp)
                .fillMaxSize()
                .background(Color(0xFF13202D))
                .border(1.dp, Color(0x55FFD06F))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                EmberSlantedTab("<  MENU", selected = false, onClick = onBack, modifier = Modifier.width(88.dp).height(36.dp))
                Text("TRACK OF THE DAY", fontFamily = BarlowCondensed, fontSize = 26.sp, color = Color(0xFFFFD06F))
                Text(spec.dateKey, fontFamily = BarlowCondensed, fontSize = 14.sp, color = Color(0xFFEBC294))
            }

            Column(modifier = Modifier.fillMaxWidth().background(Color(0xFF1A2937)).border(1.dp, Color(0xFFED421F)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(spec.title.uppercase(), fontFamily = BarlowCondensed, fontSize = 28.sp, fontStyle = FontStyle.Italic, color = Color(0xFFFFF1D4))
                val tags = buildList {
                    add("${"%.2f".format(spec.config.lengthMeters / 1000.0)} KM")
                    add(spec.weather.label.uppercase())
                    add(spec.timeOfDay.label.uppercase())
                    if (spec.reversed) add("REVERSED")
                    if (spec.mirrored) add("MIRRORED")
                }.joinToString(" · ")
                Text(tags, fontFamily = BarlowCondensed, fontSize = 14.sp, color = Color(0xFFFFD06F))
                Text("Identical daily track seed for every player. Max 3 runs per day — compare your fastest time!", fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFEBC294))
                Spacer(Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ATTEMPTS LEFT: $left / ${spec.maxAttempts}", fontFamily = BarlowCondensed, fontSize = 18.sp, color = if (left > 0) Color(0xFF66D19E) else Color(0xFFFF9471))
                    Text("BEST: ${bestMs?.let { EmberEngine.formatLapMillis(it) } ?: "--"}", fontFamily = BarlowCondensed, fontSize = 18.sp, color = Color(0xFFFFF1D4))
                }
            }

            if (msg != null) {
                Text(msg!!, fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFFF9471))
            }

            EmberActionButton(
                label = if (left > 0) "RUN DAILY ATTEMPT ($left LEFT) >>" else "NO ATTEMPTS LEFT TODAY",
                accent = left > 0,
                onClick = {
                    if (!onStartAttempt()) msg = "Daily limit of ${spec.maxAttempts} attempts reached. Come back tomorrow!"
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
            )

            Text("DAILY LEADERBOARD COMPARISON", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFFFFD06F))
            val board = onlineStatus?.entries.orEmpty()
            if (board.isEmpty()) {
                val localRuns = rec.takeIf { it.dateKey == spec.dateKey }?.recentTimesMs.orEmpty()
                if (localRuns.isEmpty()) {
                    Text("Set a daily time offline or online to compare runs here.", fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFEBC294))
                } else {
                    localRuns.sorted().forEachIndexed { idx, ms ->
                        Row(modifier = Modifier.fillMaxWidth().background(Color(0xFF223441)).padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("#${idx + 1} YOU (LOCAL)", fontFamily = BarlowCondensed, fontSize = 16.sp, color = Color(0xFFFFF1D4))
                            Text(EmberEngine.formatLapMillis(ms), fontFamily = BarlowCondensed, fontSize = 16.sp, color = Color(0xFFFFD06F))
                        }
                    }
                }
            } else {
                board.forEach { e ->
                    Row(modifier = Modifier.fillMaxWidth().background(Color(0xFF223441)).padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("#${e.rank} ${e.displayName} · ${EmberEngine.carSpecById(e.carId).name}", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFF1D4))
                        Text(EmberEngine.formatLapMillis(e.bestTimeMs), fontFamily = BarlowCondensed, fontSize = 16.sp, color = Color(0xFFFFD06F))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmberLanHubOverlay(
    ui: EmberHudUiState,
    defaultDriverName: String = "Driver",
    onStartHost: (displayName: String, trackId: Int, matchMode: EmberLanMatchMode) -> Unit,
    onLaunchHostedMatch: () -> Unit,
    onJoinHost: (hostIp: String, port: Int, inviteCode: String, displayName: String, asSpectator: Boolean) -> Unit,
    onCloseSession: () -> Unit,
    onBack: () -> Unit,
) {
    var driverName by remember(defaultDriverName) {
        mutableStateOf(defaultDriverName.takeIf { it.isNotBlank() && it != "Player" } ?: ui.settings.clubName.ifBlank { "Driver" })
    }
    var hostMode by remember { mutableStateOf(EmberLanMatchMode.LAN_RACE) }
    var hostTrackId by remember { mutableIntStateOf(ui.trackIndex.coerceIn(0, EmberEngine.FOUNDRY_TRACK_ID)) }
    var tabHost by remember { mutableStateOf(true) }
    var joinIp by remember { mutableStateOf("") }
    var joinPort by remember { mutableStateOf("") }
    var joinCode by remember { mutableStateOf("") }

    val lanSt = ui.lanStatus
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEB0C1620))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxSize()
                .background(Color(0xFF13202D))
                .border(1.dp, Color(0x44FFF1D4))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                EmberSlantedTab("<  MENU", selected = false, onClick = onBack, modifier = Modifier.width(88.dp).height(36.dp))
                Text("LOCAL WI-FI PLAY", fontFamily = BarlowCondensed, fontSize = 24.sp, color = Color(0xFFFFD06F))
                Text("OFFLINE", fontFamily = BarlowCondensed, fontSize = 12.sp, color = Color(0xFF66D19E))
            }

            Text(
                "Connect both phones to the same Wi-Fi network or mobile hotspot. No internet or cloud account required.",
                fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFEBC294),
            )

            val lanFieldColors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color(0xFFFFF1D4),
                unfocusedTextColor = Color(0xFFFFF1D4),
                focusedBorderColor = Color(0xFFFFD06F),
                unfocusedBorderColor = Color(0x66FFF1D4),
                focusedLabelColor = Color(0xFFFFD06F),
                unfocusedLabelColor = Color(0xFFEBC294),
                cursorColor = Color(0xFFFFD06F),
            )
            OutlinedTextField(
                value = driverName,
                onValueChange = { driverName = it.take(18) },
                label = { Text("Your Driver Name") },
                singleLine = true,
                colors = lanFieldColors,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EmberSlantedTab("HOST ROOM", selected = tabHost, onClick = { tabHost = true }, modifier = Modifier.weight(1f).height(36.dp))
                EmberSlantedTab("JOIN / WATCH (${ui.discoveredLanHosts.size})", selected = !tabHost, onClick = { tabHost = false }, modifier = Modifier.weight(1f).height(36.dp))
            }

            if (lanSt is EmberLanStatus.Error) {
                Text("ERROR: ${lanSt.message}", fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFFF7A66))
            }

            when {
                lanSt is EmberLanStatus.HostingLobby -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().background(Color(0xFF0E1A26)).border(1.dp, Color(0xFF66D19E)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("ROOM OPEN · READY TO JOIN", fontFamily = BarlowCondensed, fontSize = 17.sp, color = Color(0xFF66D19E))
                        Text("IP: ${lanSt.hostIp}  ·  PORT: ${lanSt.port}", fontFamily = BarlowCondensed, fontSize = 18.sp, color = Color(0xFFFFF1D4))
                        Text("ROOM CODE: ${lanSt.inviteCode}", fontFamily = BarlowCondensed, fontSize = 24.sp, color = Color(0xFFFFD06F))
                        Text("TRACK: ${EmberEngine.tracks[lanSt.trackId].name.uppercase()} · ${lanSt.matchMode.label}", fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFEBC294))
                        Text(
                            "RACER: ${lanSt.guestName ?: "Waiting for friend…"}  ·  WATCHING: ${lanSt.spectatorCount}/2",
                            fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFF9CE8FF),
                        )
                        Spacer(Modifier.height(4.dp))
                        EmberActionButton(
                            label = if (lanSt.guestName != null) "START RACE >>" else "WAITING FOR RACER…",
                            accent = lanSt.guestName != null,
                            onClick = { if (lanSt.guestName != null) onLaunchHostedMatch() },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        )
                        EmberSlantedTab("CLOSE ROOM", selected = false, onClick = onCloseSession, modifier = Modifier.fillMaxWidth().height(34.dp))
                    }
                }
                lanSt is EmberLanStatus.JoinedLobby -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().background(Color(0xFF0E1A26)).border(1.dp, Color(0xFFFFD06F)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("JOINED ${lanSt.hostName.uppercase()}'S ROOM", fontFamily = BarlowCondensed, fontSize = 20.sp, color = Color(0xFFFFD06F))
                        Text("ROLE: ${lanSt.role.label} ${if (lanSt.role == EmberLanRole.SPECTATOR) "(Spectating)" else "(Racer)"}", fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFF9CE8FF))
                        Text("TRACK: ${EmberEngine.tracks[lanSt.trackId].name.uppercase()} · ${lanSt.matchMode.label}", fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFEBC294))
                        Text("Waiting for host to launch countdown…", fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFFFF1D4))
                        EmberSlantedTab("LEAVE ROOM", selected = false, onClick = onCloseSession, modifier = Modifier.fillMaxWidth().height(34.dp))
                    }
                }
                lanSt is EmberLanStatus.Connecting -> {
                    Text("Connecting to ${lanSt.target}…", fontFamily = BarlowCondensed, fontSize = 18.sp, color = Color(0xFFFFD06F))
                }
                tabHost -> {
                    Text("MODE", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        EmberLanMatchMode.entries.forEach { mm ->
                            EmberSlantedTab(mm.label, selected = hostMode == mm, onClick = { hostMode = mm }, modifier = Modifier.height(34.dp))
                        }
                    }
                    Text(hostMode.description, fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294))

                    Text("TRACK (${EmberEngine.tracks[hostTrackId].name.uppercase()})", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        for (tid in 0..EmberEngine.FOUNDRY_TRACK_ID) {
                            EmberSlantedTab(EmberEngine.tracks[tid].name, selected = hostTrackId == tid, onClick = { hostTrackId = tid }, modifier = Modifier.height(32.dp))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    EmberActionButton(
                        label = "HOST ROOM >>",
                        accent = true,
                        onClick = { onStartHost(driverName, hostTrackId, hostMode) },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    )
                }
                else -> {
                    Text("DISCOVERED ON THIS WI-FI", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFFFFD06F))
                    if (ui.discoveredLanHosts.isEmpty()) {
                        Text("Looking for nearby rooms on this Wi-Fi… or enter the room details below.", fontFamily = DmSans, fontSize = 12.sp, color = Color(0xFFEBC294))
                    } else {
                        ui.discoveredLanHosts.forEach { b: EmberLanBeacon ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF1A2A38))
                                    .border(1.dp, Color(0xFF66D19E))
                                    .clickable {
                                        joinIp = b.hostIp
                                        joinPort = b.port.toString()
                                        joinCode = b.inviteCode
                                    }
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text("${b.hostName.uppercase()} · ${EmberEngine.tracks.getOrNull(b.trackId)?.name ?: "Track"}", fontFamily = BarlowCondensed, fontSize = 16.sp, color = Color(0xFFFFF1D4))
                                    Text("${b.hostIp}:${b.port} · ${b.matchMode.label} · Tap to fill", fontFamily = DmSans, fontSize = 11.sp, color = Color(0xFFEBC294))
                                }
                                Text(if (b.acceptingRacers) "OPEN" else "WATCH", fontFamily = BarlowCondensed, fontSize = 14.sp, color = Color(0xFF66D19E))
                            }
                        }
                    }

                    val joinFieldColors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color(0xFFFFF1D4),
                        unfocusedTextColor = Color(0xFFFFF1D4),
                        focusedBorderColor = Color(0xFFFFD06F),
                        unfocusedBorderColor = Color(0x66FFF1D4),
                        focusedLabelColor = Color(0xFFFFD06F),
                        unfocusedLabelColor = Color(0xFFEBC294),
                        cursorColor = Color(0xFFFFD06F),
                    )
                    OutlinedTextField(value = joinIp, onValueChange = { joinIp = it.trim() }, label = { Text("Host IP (e.g. 192.168.43.1)") }, singleLine = true, colors = joinFieldColors, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = joinPort, onValueChange = { joinPort = it.filter(Char::isDigit).take(5) }, label = { Text("Port") }, singleLine = true, colors = joinFieldColors, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = joinCode, onValueChange = { joinCode = it.uppercase().take(6) }, label = { Text("Invite Code") }, singleLine = true, colors = joinFieldColors, modifier = Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EmberActionButton(
                            label = "JOIN RACER >>",
                            accent = true,
                            onClick = { onJoinHost(joinIp, joinPort.toIntOrNull() ?: 0, joinCode, driverName, false) },
                            modifier = Modifier.weight(1f).height(48.dp),
                        )
                        EmberSlantedTab(
                            label = "WATCH LIVE",
                            selected = false,
                            onClick = { onJoinHost(joinIp, joinPort.toIntOrNull() ?: 0, joinCode, driverName, true) },
                            modifier = Modifier.weight(0.9f).height(48.dp),
                        )
                    }
                }
            }
        }
    }
}
