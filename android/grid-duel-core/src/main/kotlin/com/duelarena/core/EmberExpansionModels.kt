package com.duelarena.core

import kotlinx.serialization.Serializable

enum class EmberWeather(val label: String, val wetFactor: Double) {
    CLEAR("Clear Sunset", 0.0),
    RAIN("Monsoon Rain", 0.24),
    STORM("Thunderstorm", 0.34),
    SNOW("Alpine Snow", 0.14),
    FOG("Mountain Mist", 0.08),
    DYNAMIC("Changing Storm", 0.16),
}

enum class EmberDriverAbility(
    val id: String,
    val label: String,
    val shortName: String,
    val description: String,
    val durationSec: Double,
    val cooldownSec: Double,
    val accentHex: Long,
) {
    NITRO_SURGE("nitro_surge", "Nitro Surge", "SURGE", "+40% nitro tank & instant blast", 1.2, 14.0, 0xFFFFB238),
    SHIELD_PULSE("shield_pulse", "Shield Pulse", "SHIELD", "Repels rams, barriers, rocks & spikes", 4.0, 16.0, 0xFF56C8FF),
    EMP_SHOCK("emp_shock", "EMP Shockwave", "EMP", "Slows nearby rivals & cops within 45m", 3.5, 16.0, 0xFFA478FF),
    REPAIR_NANOS("repair_nanos", "Nano Repair", "REPAIR", "+35% HP, fixes flat tyre & cools engine", 1.5, 18.0, 0xFF5EE89A),
    GRIP_LOCK("grip_lock", "Grip Lock", "GRIP", "Max traction through rain, snow & mud", 5.0, 14.0, 0xFFFFD447),
    TURBO_DRAFT("turbo_draft", "Turbo Draft", "DRAFT", "Slipstream boost pull toward cars ahead", 4.0, 15.0, 0xFF58E4F2);

    companion object {
        fun fromId(id: String?): EmberDriverAbility =
            entries.firstOrNull { it.id == id } ?: NITRO_SURGE
    }
}

data class EmberBarnFindStage(
    val label: String,
    val costCredits: Int,
)

data class EmberBarnFindSpec(
    val carId: String,
    val title: String,
    val eraNote: String,
    val stages: List<EmberBarnFindStage>,
) {
    fun isComplete(doneStages: Int): Boolean = doneStages >= stages.size
    fun nextStage(doneStages: Int): EmberBarnFindStage? = stages.getOrNull(doneStages)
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
    COCKPIT("COCKPIT"),
    HOOD("HOOD"),
    BUMPER("BUMPER"),
}

enum class EmberQualityTier(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High"),
}

enum class EmberControlPreset(val id: String, val label: String) {
    CLASSIC("classic", "Classic Split"),
    MIRRORED("mirrored", "Mirrored Pedals"),
    THUMB_AUTO("auto", "One-Thumb Steer (Auto Gas)"),
    TILT_PRO("tilt", "Pro Tilt Steering"),
    ANALOGUE_STICK("stick", "Virtual Analogue Stick"),
}

enum class EmberReplayCamMode(val label: String) {
    BROADCAST("BROADCAST"),
    TRACKSIDE("TRACKSIDE"),
    WHEEL("WHEEL ARCH"),
    CHASE("CHASE"),
    COCKPIT("COCKPIT"),
}

enum class EmberMusicContext(val label: String) {
    GARAGE("GARAGE"),
    RACE("RACE"),
    RESULTS("RESULTS"),
}

@Serializable
data class EmberMusicPlaylist(
    val id: String,
    val name: String,
    val trackUris: List<String> = emptyList(),
)

enum class EmberTyreCompound(val id: String, val label: String, val tarmacGrip: Double, val wetGrip: Double, val looseGrip: Double, val wearRate: Double) {
    SOFT_SLICK("slick", "Soft Tarmac", 1.06, 0.78, 0.72, 1.35),
    WET_INTER("wet", "Wet Inter", 0.96, 1.08, 0.88, 1.0),
    GRAVEL_KNOBBY("gravel", "Gravel Rally", 0.88, 0.96, 1.18, 0.85),
    SNOW_STUD("snow", "Alpine Studded", 0.84, 0.94, 1.24, 0.90),
}

@Serializable
data class EmberRallySetup(
    val tyreCompound: String = EmberTyreCompound.WET_INTER.id,
    val brakeBias: Int = 0, // -2 Rear .. +2 Front
    val suspStiff: Int = 0, // -2 Soft Gravel .. +2 Firm Tarmac
    val diffLock: Int = 1, // 0 Open .. 2 Locked 4WD
)

@Serializable
data class EmberRallyDamageState(
    val enginePct: Int = 100,
    val gearboxPct: Int = 100,
    val suspensionPct: Int = 100,
    val brakesPct: Int = 100,
    val tyresPct: Int = 100,
    val bodyPct: Int = 100,
    val serviceMinutesLeft: Int = 45,
)

@Serializable
data class EmberTouchLayoutConfig(
    val scale: Float = 1.0f,
    val opacity: Float = 0.85f,
    val speedoSize: Int = 1, // 0=Compact, 1=Standard, 2=Large
    val mapSize: Int = 1,
    val infoSize: Int = 1,
)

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
    val customPins: List<EmberCustomFeaturePin> = emptyList(),
    val dryRunBestMs: Long = 0L,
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

    val barnFinds: List<EmberBarnFindSpec> = listOf(
        EmberBarnFindSpec(
            carId = "mustang_gt",
            title = "1969 Fastback Barn Find",
            eraNote = "Classic V8 muscle shell rescued from a coastal shed",
            stages = listOf(
                EmberBarnFindStage("Bodywork & Rust Removal", 220),
                EmberBarnFindStage("V8 Engine Rebuild", 340),
                EmberBarnFindStage("Glass, Trim & Interior", 260),
                EmberBarnFindStage("Concours Paint & Finish", 380),
            ),
        ),
        EmberBarnFindSpec(
            carId = "skyline_r34",
            title = "R34 Skyline Relic",
            eraNote = "Midnight Touge legend awaiting twin-turbo revival",
            stages = listOf(
                EmberBarnFindStage("Chassis Alignment & Sandblast", 240),
                EmberBarnFindStage("RB26 Twin-Turbo Rebuild", 360),
                EmberBarnFindStage("Cockpit & Aero Fitment", 280),
                EmberBarnFindStage("Bayside Heritage Paint", 400),
            ),
        ),
        EmberBarnFindSpec(
            carId = "supra_mk5",
            title = "Supra RZ Warehouse Find",
            eraNote = "Forgotten drift icon needing carbon & inline-6 work",
            stages = listOf(
                EmberBarnFindStage("Shell Strip & Weld Repair", 200),
                EmberBarnFindStage("Inline-6 Turbo Restoration", 300),
                EmberBarnFindStage("Glass, Lights & Seats", 240),
                EmberBarnFindStage("Gloss Showroom Livery", 340),
            ),
        ),
    )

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

    val mechanics: List<EmberMechanicSpec> = listOf(
        EmberMechanicSpec("mech_pit", "Aarav Verma", "Pit Crew Chief", "40% faster Relay handovers & pit servicing; halves tyre wear.", 450),
        EmberMechanicSpec("mech_turbo", "Kiran Rao", "Turbo Engineer", "+3% Nitro capacity & +2.5% launch acceleration across all cars.", 600),
        EmberMechanicSpec("mech_aero", "Devika Nair", "Aero Strategist", "+2.5% Top Speed & +4% cornering grip on technical ghats.", 650),
        EmberMechanicSpec("mech_restorer", "Raju Mistri", "Body & Paint", "50% off Car Scratch Restoration & 35% less collision body wear.", 350),
    )

    val sponsors: List<EmberSponsorSpec> = listOf(
        EmberSponsorSpec("sp_apex", "Apex Tyres India", "Finish Top 2 in Quick Race, Career, or Reverse/Mirrored", 140),
        EmberSponsorSpec("sp_monsoon", "Monsoon Energy", "Finish cleanly or score 500+ Drift points", 160),
        EmberSponsorSpec("sp_khardung", "Khardung 4x4 Gear", "Win Off-Road, Drag, Elimination, or Co-op Relay", 220),
        EmberSponsorSpec("sp_blitz", "Blitz Turbo Labs", "Beat a Track Best or defeat a Heated Rival / Nemesis", 260),
    )

    val aiRivals: List<EmberRivalDriver> = listOf(
        EmberRivalDriver("rv_kenji", "Kenji Sato", "skyline_r34"),
        EmberRivalDriver("rv_rohan", "Rohan \"Apex\"", "ferrari_corsa"),
        EmberRivalDriver("rv_meera", "Meera GT", "porsche_gt3"),
        EmberRivalDriver("rv_vikram", "Vikram 4x4", "thar_roxx"),
        EmberRivalDriver("rv_zara", "Zara V12", "lambo_toro"),
        EmberRivalDriver("rv_kabir", "Kabir LT", "mclaren_apex"),
    )

    val communityLiveries: List<LiveryDto> = listOf(
        LiveryDto(
            id = "liv_fox_crimson",
            creatorUserId = "curated_1",
            creatorName = "SwiftFox",
            title = "Vermilion Fox Spec",
            carId = "ferrari_corsa",
            paintIndex = 1,
            primaryHex = 0xFFE01B14.toInt(),
            accentHex = 0xFFFFD06F.toInt(),
            decalId = "stripes",
            wheelId = "gold",
            bodyKitId = "gt",
            plateTag = "FOX-01",
            usesCount = 42,
        ),
        LiveryDto(
            id = "liv_ladakh_khaki",
            creatorUserId = "curated_2",
            creatorName = "GhatMaster",
            title = "Ladakh Baja Trail",
            carId = "thar_roxx",
            paintIndex = 7,
            primaryHex = 0xFFEAA02B.toInt(),
            accentHex = 0xFF1D1A16.toInt(),
            decalId = "tri",
            wheelId = "carbon",
            bodyKitId = "wide",
            plateTag = "LADAKH",
            usesCount = 31,
        ),
        LiveryDto(
            id = "liv_raven_stealth",
            creatorUserId = "curated_3",
            creatorName = "RavenNight",
            title = "Midnight Raven Carbon",
            carId = "porsche_gt3",
            paintIndex = 6,
            primaryHex = 0xFF23272F.toInt(),
            accentHex = 0xFFED421F.toInt(),
            decalId = "side",
            wheelId = "chrome",
            bodyKitId = "gt",
            plateTag = "RAVN-99",
            usesCount = 28,
        ),
    )
}

enum class EmberSabotageKind(val id: String, val label: String, val shortHint: String) {
    RAIN_STORM("rain", "MONSOON RAIN", "Slick asphalt & mist for 8s"),
    OIL_SLICK("oil", "DROP OIL SLICK", "Places slick oil ahead of leader"),
    DROP_BARRIER("barrier", "DROP BARRIER", "Drops chicane cone ahead of leader"),
    CROSSWIND_GUST("wind", "GALE CROSSWIND", "Pushes cars off apex for 5s"),
}

enum class EmberRivalTier(val label: String) {
    NEUTRAL("NEUTRAL"),
    COMPETITOR("COMPETITOR"),
    HEATED("HEATED RIVAL"),
    NEMESIS("NEMESIS"),
}

@Serializable
data class EmberRivalDriver(
    val id: String,
    val name: String,
    val defaultCarId: String,
)

@Serializable
data class EmberRivalRecord(
    val rivalId: String,
    val rivalName: String,
    val carId: String,
    val bumpsByPlayer: Int = 0,
    val timesPlayerBeatRival: Int = 0,
    val timesRivalBeatPlayer: Int = 0,
    val heat: Int = 0, // 0..100
) {
    fun tier(): EmberRivalTier = when {
        heat >= 75 -> EmberRivalTier.NEMESIS
        heat >= 50 -> EmberRivalTier.HEATED
        heat >= 25 -> EmberRivalTier.COMPETITOR
        else -> EmberRivalTier.NEUTRAL
    }
}

data class EmberMechanicSpec(
    val id: String,
    val name: String,
    val role: String,
    val perk: String,
    val costCredits: Int,
)

data class EmberSponsorSpec(
    val id: String,
    val name: String,
    val objective: String,
    val bonusCredits: Int,
)

@Serializable
data class EmberUpgradeLevels(
    val engine: Int = 0, // 0..3
    val nitro: Int = 0,  // 0..3
    val grip: Int = 0,   // 0..3
    val armor: Int = 0,  // 0..3
) {
    fun clamped(): EmberUpgradeLevels = EmberUpgradeLevels(
        engine = engine.coerceIn(0, 3),
        nitro = nitro.coerceIn(0, 3),
        grip = grip.coerceIn(0, 3),
        armor = armor.coerceIn(0, 3),
    )
}

@Serializable
data class EmberCarWearRecord(
    val carId: String,
    val odometerMeters: Long = 0L,
    val scratchPct: Int = 0,
    val racesRun: Int = 0,
    val wins: Int = 0,
    val podiums: Int = 0,
) {
    fun odometerKm(): Double = odometerMeters / 1000.0
    fun restoreCost(hasRestorerMechanic: Boolean): Int {
        val raw = 25 + scratchPct * 2
        return if (hasRestorerMechanic) raw / 2 else raw
    }
}

enum class EmberRivalTactic(val label: String) {
    LATE_BRAKER("Late Braker"),
    SMOOTH_APEX("Smooth Apex"),
    STRAIGHTLINE_SAVER("Straightline Boost"),
}

data class EmberUnlockableLiverySpec(
    val id: String,
    val title: String,
    val courseIndex: Int,
    val requirementDesc: String,
    val paintIndex: Int,
    val decalId: String,
    val bodyKitId: String,
)

object EmberAchievementLiveries {
    val all: List<EmberUnlockableLiverySpec> = listOf(
        EmberUnlockableLiverySpec(
            id = "ach_asahi_gold",
            title = "Asahi Sunset GT",
            courseIndex = 0,
            requirementDesc = "Win on Lake Asahi with a clean Exit Boost",
            paintIndex = 7, // Solar Champion Gold
            decalId = "stripes",
            bodyKitId = "gt",
        ),
        EmberUnlockableLiverySpec(
            id = "ach_cedar_canopy",
            title = "Cedar Canopy Racing",
            courseIndex = 1,
            requirementDesc = "Finish Podium cleanly on Cedar Crest",
            paintIndex = 8, // British Racing Green
            decalId = "side",
            bodyKitId = "lip",
        ),
        EmberUnlockableLiverySpec(
            id = "ach_summit_alpine",
            title = "Summit Cobalt Alpine",
            courseIndex = 2,
            requirementDesc = "Conquer Summit Run switchbacks cleanly",
            paintIndex = 4, // Bayside Cobalt
            decalId = "check",
            bodyKitId = "gt",
        ),
    )
}

@Serializable
data class EmberTrackOfDaySpec(
    val dateKey: String,
    val title: String,
    val config: EmberCustomTrackConfig,
    val weather: EmberWeather,
    val timeOfDay: EmberTimeOfDay,
    val reversed: Boolean,
    val mirrored: Boolean,
    val maxAttempts: Int = 3,
)

@Serializable
data class EmberTotdAttemptRecord(
    val dateKey: String,
    val attemptsUsed: Int = 0,
    val bestMillis: Long = 0L,
    val recentTimesMs: List<Long> = emptyList(),
)
