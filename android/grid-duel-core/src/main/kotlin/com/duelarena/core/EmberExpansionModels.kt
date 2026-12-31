package com.duelarena.core

import kotlinx.serialization.Serializable

enum class EmberWeather(val label: String, val wetFactor: Double) {
    CLEAR("Clear Sunset", 0.0),
    RAIN("Monsoon Rain", 0.24),
    FOG("Mountain Mist", 0.08),
    DYNAMIC("Changing Storm", 0.16),
}

enum class EmberTimeOfDay(val label: String) {
    SUNSET("Golden Sunset"),
    DUSK("Evening Dusk"),
    NIGHT("Midnight Headlights"),
}

enum class EmberBodyKit(val id: String, val label: String, val gripBonus: Double, val speedBonus: Double, val cost: Int) {
    STOCK("stock", "Factory Aero", 0.0, 0.0, 0),
    STREET_LIP("lip", "Carbon Lip Kit", 0.02, 0.01, 250),
    GT_AERO("gt", "GT Twin-Wing Aero", 0.04, 0.02, 600),
    WIDEBODY("wide", "Widebody Baja/GT", 0.06, -0.005, 850),
}

enum class EmberDecalStyle(val id: String, val label: String, val cost: Int) {
    NONE("none", "Clean Gloss", 0),
    RACING_STRIPES("stripes", "Twin Rally Stripes", 150),
    SIDE_STRIPE("side", "Apex Side Blade", 200),
    CHECKERED("check", "Sector Checker", 300),
    TRICOLOR("tri", "Heritage Tricolor", 400),
}

enum class EmberWheelStyle(val id: String, val label: String, val rimColorHex: Int, val cost: Int) {
    STOCK_ALLOY("stock", "Twin-Spoke Alloy", 0xFF838896.toInt(), 0),
    GOLD_RALLY("gold", "Gold Forged Rally", 0xFFFFC845.toInt(), 250),
    CARBON_DEEP("carbon", "Stealth Carbon", 0xFF28303A.toInt(), 400),
    CHROME_TURBINE("chrome", "Silver Turbine", 0xFFECEFF4.toInt(), 350),
}

enum class EmberDriverOutfit(val id: String, val label: String, val badgeColor: Long, val cost: Int) {
    EMBER_SUIT("ember", "Ember Racing Suit", 0xFFED421F, 0),
    FOX_RALLY("fox", "White Fox Jacket", 0xFFF8EAD6, 200),
    RAVEN_CARBON("raven", "Raven Obsidian Gear", 0xFF1D1A16, 350),
    GOLD_CHAMP("champ", "Champion Gold Helmet", 0xFFFFD06F, 700),
}

enum class EmberColorBlindMode(val id: String, val label: String) {
    OFF("off", "Standard Palette"),
    DEUTERANOPIA("deutan", "Deuteranopia High-Contrast"),
    PROTANOPIA("protan", "Protanopia High-Contrast"),
    TRITANOPIA("tritan", "Tritanopia High-Contrast"),
}

enum class EmberCameraMode(val label: String) {
    CLOSE("CLOSE"),
    FAR("FAR"),
    HOOD("HOOD"),
    BUMPER("BUMPER"),
}

enum class EmberControlPreset(val id: String, val label: String) {
    CLASSIC("classic", "Classic Split"),
    MIRRORED("mirrored", "Mirrored Pedals"),
    THUMB_AUTO("auto", "One-Thumb Steer (Auto Gas)"),
    TILT_PRO("tilt", "Pro Tilt Steering"),
}

@Serializable
data class EmberTuningConfig(
    val gearRatio: Int = 0, // -2 (Accel) .. +2 (Top Speed)
    val suspension: Int = 0, // -2 (Drift/Slide) .. +2 (Max Grip)
    val nitroMix: Int = 0, // -2 (Quick Regen) .. +2 (Peak Boost)
) {
    fun clamped(): EmberTuningConfig = EmberTuningConfig(
        gearRatio = gearRatio.coerceIn(-2, 2),
        suspension = suspension.coerceIn(-2, 2),
        nitroMix = nitroMix.coerceIn(-2, 2),
    )
}

@Serializable
data class EmberCustomTrackConfig(
    val id: String = "custom_1",
    val name: String = "My Ghat Circuit",
    val lengthMeters: Int = 3000,
    val curvinessPct: Int = 70, // 25..120
    val elevationPct: Int = 75, // 10..130
    val hazardDensity: Int = 2, // 0..3
    val hasTunnels: Boolean = true,
    val hasJumps: Boolean = true,
    val hasShortcuts: Boolean = true,
    val hasCollectibles: Boolean = true,
    val weather: String = "CLEAR",
    val timeOfDay: String = "SUNSET",
)

data class EmberCareerEvent(
    val id: String,
    val stageNumber: Int,
    val title: String,
    val subtitle: String,
    val modeName: String,
    val trackIndex: Int,
    val weather: EmberWeather,
    val timeOfDay: EmberTimeOfDay,
    val recommendedClass: String,
    val xpReward: Int,
    val coinReward: Int,
    val targetNote: String,
)

data class EmberChallengeSpec(
    val id: String,
    val title: String,
    val description: String,
    val rewardXp: Int,
    val rewardCredits: Int,
)

data class EmberCarSnapshotState(
    val s: Double,
    val x: Double,
    val v: Double,
    val lat: Double,
    val steer: Double,
    val yaw: Double,
    val roll: Double,
    val nitro: Double,
    val boost: Boolean,
    val cool: Double,
    val health: Double,
    val tyreHealth: Double,
    val fuel: Double,
    val jumpY: Double,
    val jumpVz: Double,
    val driftScore: Double,
    val finish: Double,
    val eliminated: Boolean,
)

data class EmberRunSnapshot(
    val tick: Int,
    val time: Double,
    val place: Int,
    val elimTimerSec: Double,
    val bustedSec: Double,
    val cars: List<EmberCarSnapshotState>,
)

object EmberWorldCatalog {
    val paintSwatches: List<Pair<String, IntArray>> = listOf(
        "Stock Factory" to intArrayOf(0),
        "Rosso Corsa Red" to intArrayOf(0xFFE01B14.toInt(), 0xFFFF5942.toInt(), 0xFF960E09.toInt(), 0xFF5A0806.toInt(), 0xFFFFD06F.toInt()),
        "Mantis Acid Lime" to intArrayOf(0xFF8CD618.toInt(), 0xFFBDF54A.toInt(), 0xFF52880C.toInt(), 0xFF2B4D06.toInt(), 0xFFFFFFFF.toInt()),
        "Weissach Chalk" to intArrayOf(0xFFECE9DE.toInt(), 0xFFFFFFFF.toInt(), 0xFFAEAA9D.toInt(), 0xFF6B6961.toInt(), 0xFFED421F.toInt()),
        "Bayside Cobalt" to intArrayOf(0xFF175AC6.toInt(), 0xFF478BFF.toInt(), 0xFF0D3882.toInt(), 0xFF082252.toInt(), 0xFFFFF1D4.toInt()),
        "Papaya McLaren" to intArrayOf(0xFFFF6816.toInt(), 0xFFFF984D.toInt(), 0xFFB53D05.toInt(), 0xFF6B2204.toInt(), 0xFF141E25.toInt()),
        "Stealth Carbon Black" to intArrayOf(0xFF23272F.toInt(), 0xFF3E4552.toInt(), 0xFF14171D.toInt(), 0xFF0B0D12.toInt(), 0xFFED421F.toInt()),
        "Solar Champion Gold" to intArrayOf(0xFFEAA02B.toInt(), 0xFFFFD76B.toInt(), 0xFFA4521B.toInt(), 0xFF662407.toInt(), 0xFFFFFAF0.toInt()),
        "British Racing Green" to intArrayOf(0xFF16523C.toInt(), 0xFF2C8062.toInt(), 0xFF0D3627.toInt(), 0xFF082118.toInt(), 0xFFC5F467.toInt()),
        "Midnight Violet" to intArrayOf(0xFF5A2E8A.toInt(), 0xFF8C56C9.toInt(), 0xFF371A59.toInt(), 0xFF1F0E36.toInt(), 0xFFFFD06F.toInt()),
    )

    val starterUnlockedCars: Set<String> = setOf("gt_ember", "thar_roxx", "ferrari_corsa", "porsche_gt3")

    fun unlockCostForCar(car: EmberCarSpec): Int = when (car.id) {
        in starterUnlockedCars -> 0
        "scorpio_n", "supra_mk5" -> 350
        "skyline_r34", "mustang_gt", "aston_amr" -> 550
        "fortuner_gr", "defender_v8" -> 650
        "mclaren_apex" -> 850
        "lambo_toro" -> 1000
        "bugatti_w16" -> 1400
        else -> 400
    }

    val careerEvents: List<EmberCareerEvent> = listOf(
        EmberCareerEvent("ev_1", 1, "Lake Asahi Opener", "Win a 4-car Sunset Sprint on Lake Asahi.", "RACE", 0, EmberWeather.CLEAR, EmberTimeOfDay.SUNSET, "ANY", 180, 250, "Finish Top 2"),
        EmberCareerEvent("ev_2", 2, "Cedar Drift Invitational", "Slide through forest chicanes for a high drift score.", "DRIFT", 1, EmberWeather.CLEAR, EmberTimeOfDay.DUSK, "COUPE / SUPERCAR", 240, 320, "Reach 1,200 Drift Pts"),
        EmberCareerEvent("ev_3", 3, "Quarter-Mile Drag Showdown", "Pure straight-line speed test with perfect nitro timing.", "DRAG", 0, EmberWeather.CLEAR, EmberTimeOfDay.NIGHT, "MUSCLE / HYPER", 260, 350, "Finish 1st in 1,000m"),
        EmberCareerEvent("ev_4", 4, "Thar Roxx Monsoon Off-Road", "Conquer muddy slides, jumps & rocks on Khardung Ridge.", "OFFROAD", 4, EmberWeather.RAIN, EmberTimeOfDay.DUSK, "4x4 SUV", 320, 450, "Finish Top 2"),
        EmberCareerEvent("ev_5", 5, "Midnight Ghat Pursuit", "Outrun 3 interceptors through Monsoon Ghats tunnels.", "POLICE_CHASE", 3, EmberWeather.RAIN, EmberTimeOfDay.NIGHT, "ANY", 380, 550, "Escape to Finish"),
        EmberCareerEvent("ev_6", 6, "Summit Knockout Eliminator", "Survive every 15-second elimination round on Summit Run.", "ELIMINATION", 2, EmberWeather.DYNAMIC, EmberTimeOfDay.SUNSET, "SUPERCAR / HYPER", 450, 700, "Last Car Standing"),
    )

    val liveEvents: List<EmberChallengeSpec> = listOf(
        EmberChallengeSpec("ch_drift", "Apex Sideways", "Score 1,000+ drift points in one run.", 150, 200),
        EmberChallengeSpec("ch_jumps", "Mountain Flyer", "Hit jump ramps & earn 2+ Airtime bonuses.", 150, 220),
        EmberChallengeSpec("ch_chase", "Outrun the Sirens", "Escape Police Chase on any course.", 200, 300),
        EmberChallengeSpec("ch_coins", "Treasure Hunter", "Collect 5+ golden stars on track.", 140, 180),
        EmberChallengeSpec("ch_pit", "Endurance Strategist", "Complete a Pit Stop repair/refuel mid-race.", 160, 210),
    )

    val trackEventsList: List<Pair<String, String>> = listOf(
        "WEEKEND TIME ATTACK" to "Monsoon Ghats · Rain · Extra XP & Credits",
        "4x4 LADAKH RALLY" to "Khardung Off-Road · Thar Roxx & SUVs +50% Bonus",
        "MIDNIGHT INTERCEPT" to "Night Police Chase · Survive & Earn Gold Suit",
    )
}
