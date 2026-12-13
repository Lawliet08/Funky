package com.funky.neoncoil

/** Level objectives. */
object Goal {
    const val SLAY = 0
    const val SURVIVE = 1
    const val BIG_COILS = 2
    const val ELITES = 3
    const val BOSS = 4
}

/** Boss body shapes, one per world. */
object BossShape {
    const val MAW = 0
    const val HIVE = 1
    const val CRYSTAL = 2
    const val FLAME = 3
    const val SQUID = 4
    const val SUN = 5
    const val STAR = 6
    const val GLITCH = 7
}

/** Boss attacks. */
object Atk {
    const val RADIAL = 0
    const val AIMED = 1
    const val SPIRAL = 2
    const val SUMMON = 3
    const val DASH = 4
    const val TELEPORT = 5
}

/** Background art styles. */
object Style {
    const val GRID = 0
    const val HEX = 1
    const val LATTICE = 2
    const val MAGMA = 3
    const val WAVES = 4
    const val DECO = 5
    const val COSMOS = 6
    const val GLITCH = 7
}

class BossDef(
    val name: String,
    val title: String,
    val shape: Int,
    val color: Int,
    val hp: Float,
    val r: Float,
    val speed: Float,
    val dmg: Float,
    /** Fraction of max HP a coil takes off (plus normal coil damage). */
    val coilPct: Float,
    val attacks: IntArray,
    val minion: Int,
)

/** Parameters for the procedural music of a world. */
class MusicDef(
    val bpm: Double,
    /** Root note of the bass, in Hz. */
    val root: Double,
    /** Four chords, as semitone offsets from the root (3 or 4 notes each). */
    val chords: Array<IntArray>,
    /** 0 = soft sine-ish, 1 = square, 2 = saw. */
    val bassWave: Int,
    /** 0 = four on the floor, 1 = half-time, 2 = broken beat. */
    val drums: Int,
    val arp: IntArray,
    val arpOct: Double,
    val bright: Double,
    val crush: Boolean,
)

class Theme(
    val name: String,
    val tagline: String,
    val bg: Int,
    val deep: Int,
    val line: Int,
    val accent: Int,
    val accent2: Int,
    val style: Int,
    /** Enemy colours by type (see World.DRONE ... World.TOTEM). */
    val enemy: IntArray,
    val shot: Int,
    val boss: BossDef,
    val music: MusicDef,
)

class LevelDef(
    /** 1-based level number shown to the player. */
    val num: Int,
    val world: Int,
    /** 0..4 inside the world; 4 is the boss level. */
    val stage: Int,
    val goal: Int,
    val target: Int,
    /** For [Goal.BIG_COILS]: minimum enemies in one coil. */
    val coilSize: Int,
    /** Third star: land a coil of at least this many enemies. */
    val star3: Int,
    val hpMul: Float,
    val dmgMul: Float,
    val spdMul: Float,
    val rate0: Float,
    val rateK: Float,
    val rateMax: Float,
    /** Spawn weights by enemy type. */
    val weights: FloatArray,
    val eliteEvery: Float,
    val swarms: FloatArray,
    val bossAt: Float,
) {
    val theme get() = THEMES[world]
    val isBoss get() = goal == Goal.BOSS
}

private fun c(v: Long) = v.toInt()

val THEMES = arrayOf(
    Theme(
        "NEON GRID", "WHERE IT ALL BEGINS",
        c(0xFF070814), c(0xFF02030A), c(0xFF7F8CFF), c(0xFF2EF2FF), c(0xFFFF2EC4), Style.GRID,
        intArrayOf(c(0xFFFF3B6B), c(0xFFFFE14D), c(0xFFFF8A2B), c(0xFF5CFF8A), c(0xFFB36BFF),
            c(0xFFFF2A4A), c(0xFFFF6AD5), c(0xFFFF7A1A), c(0xFF7AF0FF)),
        c(0xFFFF5A5A),
        BossDef("THE MAW", "IT HUNGERS", BossShape.MAW, c(0xFFFF2A4A), 2600f, 95f, 70f, 22f, 0.12f,
            intArrayOf(Atk.RADIAL, Atk.SUMMON, Atk.AIMED), 0),
        MusicDef(124.0, 110.0, arrayOf(intArrayOf(0, 3, 7, 12), intArrayOf(-4, 0, 3, 8), intArrayOf(3, 7, 10, 15), intArrayOf(-2, 2, 5, 10)),
            0, 0, intArrayOf(0, 1, 2, 3, 2, 1, 2, 3), 4.0, 0.25, false),
    ),
    Theme(
        "TOXIC BOG", "SOMETHING BUBBLES BELOW",
        c(0xFF06130B), c(0xFF020703), c(0xFF5CFF8A), c(0xFFB6FF3B), c(0xFFC86BFF), Style.HEX,
        intArrayOf(c(0xFFC86BFF), c(0xFFFFE14D), c(0xFFFF8A2B), c(0xFF8CFF3B), c(0xFFFF4DD2),
            c(0xFFB6FF3B), c(0xFFFF6AD5), c(0xFFFFA62B), c(0xFF4DFFB8)),
        c(0xFFB6FF3B),
        BossDef("HIVE QUEEN", "MOTHER OF THE SWARM", BossShape.HIVE, c(0xFFB6FF3B), 3200f, 100f, 62f, 24f, 0.12f,
            intArrayOf(Atk.SUMMON, Atk.AIMED, Atk.RADIAL), 4),
        MusicDef(112.0, 73.42, arrayOf(intArrayOf(0, 3, 7, 10), intArrayOf(1, 5, 8, 13), intArrayOf(0, 3, 7, 12), intArrayOf(-2, 2, 5, 10)),
            1, 2, intArrayOf(0, 2, 1, 3, 0, 2, 3, 1), 4.0, 0.35, false),
    ),
    Theme(
        "FROST VOID", "COLD ENOUGH TO SHATTER",
        c(0xFF061024), c(0xFF02050F), c(0xFFA8D8FF), c(0xFFBDF3FF), c(0xFF6FA8FF), Style.LATTICE,
        intArrayOf(c(0xFF7FD4FF), c(0xFFFFFFFF), c(0xFF8F9BFF), c(0xFF9AFFF0), c(0xFFC6A8FF),
            c(0xFF9FE8FF), c(0xFFFF5A8A), c(0xFFFFB04D), c(0xFF4DFFE0)),
        c(0xFFFF6A8A),
        BossDef("FROST HEART", "COLD AS THE VOID", BossShape.CRYSTAL, c(0xFF9FE8FF), 3800f, 95f, 75f, 24f, 0.11f,
            intArrayOf(Atk.SPIRAL, Atk.DASH, Atk.RADIAL), 6),
        MusicDef(100.0, 82.41, arrayOf(intArrayOf(0, 3, 7, 12), intArrayOf(-4, 0, 3, 7), intArrayOf(3, 7, 10, 14), intArrayOf(-2, 2, 5, 9)),
            0, 1, intArrayOf(0, 2, 3, 2, 1, 3, 2, 0), 8.0, 0.15, false),
    ),
    Theme(
        "MAGMA CORE", "THE GROUND IS ANGRY",
        c(0xFF150604), c(0xFF070201), c(0xFFFF5A1F), c(0xFFFF9F1C), c(0xFFFF3B1F), Style.MAGMA,
        intArrayOf(c(0xFFFFC14D), c(0xFFFFF0A0), c(0xFFFF5A1F), c(0xFFFF3B6B), c(0xFFFF8AD8),
            c(0xFFFF7A1A), c(0xFFFF4D4D), c(0xFFFFE14D), c(0xFFFF9F6B)),
        c(0xFFFFE14D),
        BossDef("MOLTEN TITAN", "THE CORE AWAKENS", BossShape.FLAME, c(0xFFFF7A1A), 4500f, 110f, 60f, 28f, 0.11f,
            intArrayOf(Atk.RADIAL, Atk.SUMMON, Atk.AIMED, Atk.SPIRAL), 7),
        MusicDef(138.0, 65.41, arrayOf(intArrayOf(0, 3, 7, 12), intArrayOf(-4, 0, 3, 8), intArrayOf(-2, 2, 5, 10), intArrayOf(-5, -1, 2, 7)),
            2, 0, intArrayOf(0, 1, 2, 1, 3, 1, 2, 1), 4.0, 0.45, false),
    ),
    Theme(
        "DEEP ABYSS", "NO LIGHT BUT YOURS",
        c(0xFF03111F), c(0xFF01060E), c(0xFF2EE6D6), c(0xFF2EE6D6), c(0xFF4D7CFF), Style.WAVES,
        intArrayOf(c(0xFF4DFFD2), c(0xFFB6FF3B), c(0xFFFF7A9C), c(0xFFFFD24D), c(0xFFC86BFF),
            c(0xFF5CFFD6), c(0xFFFF6AD5), c(0xFFFF9F1C), c(0xFF7FB2FF)),
        c(0xFFFF7A9C),
        BossDef("LEVIATHAN", "FROM THE DEEP", BossShape.SQUID, c(0xFF5CFFD6), 5200f, 110f, 70f, 28f, 0.10f,
            intArrayOf(Atk.AIMED, Atk.DASH, Atk.SUMMON, Atk.RADIAL), 1),
        MusicDef(92.0, 92.5, arrayOf(intArrayOf(0, 3, 7, 10), intArrayOf(-4, 0, 3, 7), intArrayOf(-9, -5, -2, 3), intArrayOf(-2, 2, 5, 9)),
            0, 1, intArrayOf(0, 1, 2, 3, 4, 3, 2, 1), 4.0, 0.12, false),
    ),
    Theme(
        "GOLDEN TEMPLE", "ALL THAT GLITTERS BITES",
        c(0xFF120D04), c(0xFF060401), c(0xFFFFD23F), c(0xFFFFD23F), c(0xFFFF8A2B), Style.DECO,
        intArrayOf(c(0xFFFFE9A8), c(0xFF4DE8FF), c(0xFFFF6A3D), c(0xFF5CFF8A), c(0xFFFF4DD2),
            c(0xFFFFC21F), c(0xFFFF3B6B), c(0xFFFF8A2B), c(0xFF4DE8FF)),
        c(0xFFFF6A3D),
        BossDef("SUN IDOL", "THE GOLDEN GOD", BossShape.SUN, c(0xFFFFC21F), 5600f, 105f, 55f, 30f, 0.10f,
            intArrayOf(Atk.SPIRAL, Atk.RADIAL, Atk.SUMMON, Atk.AIMED), 3),
        MusicDef(120.0, 110.0, arrayOf(intArrayOf(0, 3, 7, 12), intArrayOf(5, 8, 12, 17), intArrayOf(7, 11, 14, 19), intArrayOf(0, 3, 7, 11)),
            1, 0, intArrayOf(0, 1, 2, 3, 2, 3, 1, 2), 4.0, 0.3, false),
    ),
    Theme(
        "COSMIC RIFT", "THE STARS ARE HUNGRY",
        c(0xFF0A0618), c(0xFF030108), c(0xFFC86BFF), c(0xFFFF7EE6), c(0xFF8C7CFF), Style.COSMOS,
        intArrayOf(c(0xFFFF7EE6), c(0xFFFFE14D), c(0xFF9C8CFF), c(0xFF4DE8FF), c(0xFFFFA62B),
            c(0xFFE0B3FF), c(0xFFFF4D6A), c(0xFFFF9F1C), c(0xFF6BFFB0)),
        c(0xFF4DE8FF),
        BossDef("VOID STAR", "THE SKY FALLS", BossShape.STAR, c(0xFFE0B3FF), 6000f, 105f, 80f, 30f, 0.11f,
            intArrayOf(Atk.SPIRAL, Atk.DASH, Atk.RADIAL, Atk.TELEPORT), 6),
        MusicDef(128.0, 61.74, arrayOf(intArrayOf(0, 3, 7, 10), intArrayOf(-4, 0, 3, 7), intArrayOf(-9, -5, -2, 2), intArrayOf(-2, 2, 5, 9)),
            2, 2, intArrayOf(0, 2, 1, 3, 2, 0, 3, 1), 8.0, 0.4, false),
    ),
    Theme(
        "GLITCH", "REALITY.EXE HAS STOPPED",
        c(0xFF050506), c(0xFF000000), c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFFFF2E5F), Style.GLITCH,
        intArrayOf(c(0xFFFFFFFF), c(0xFF2EF2FF), c(0xFFFF2E5F), c(0xFF2EFF7E), c(0xFFFFE14D),
            c(0xFFFF2E5F), c(0xFFFF2EC4), c(0xFFFF9F1C), c(0xFF2E8CFF)),
        c(0xFFFF2E5F),
        BossDef("THE ERROR", "FATAL EXCEPTION", BossShape.GLITCH, c(0xFFFF2E5F), 7400f, 110f, 85f, 32f, 0.09f,
            intArrayOf(Atk.TELEPORT, Atk.SPIRAL, Atk.DASH, Atk.RADIAL, Atk.SUMMON, Atk.AIMED), 1),
        MusicDef(140.0, 65.41, arrayOf(intArrayOf(0, 3, 7, 10), intArrayOf(1, 4, 8, 11), intArrayOf(0, 3, 7, 10), intArrayOf(-1, 2, 6, 9)),
            1, 2, intArrayOf(0, 3, 1, 3, 2, 3, 0, 2), 4.0, 0.5, true),
    ),
)

const val STAGES = 5
val WORLDS get() = THEMES.size

/** Spawn weights per world: drone, runner, brute, spitter, splitter, (boss), dasher, bomber, totem. */
private val ROSTERS = arrayOf(
    floatArrayOf(10f, 3f, 1.2f, 0f, 0f, 0f, 0f, 0f, 0f),
    floatArrayOf(10f, 3f, 1.1f, 1.6f, 1.6f, 0f, 0f, 0f, 0f),
    floatArrayOf(9f, 4f, 1.1f, 1.2f, 1f, 0f, 1.8f, 0f, 0f),
    floatArrayOf(9f, 3f, 1.3f, 1f, 1f, 0f, 1f, 2f, 0f),
    floatArrayOf(9f, 4f, 1.2f, 1.4f, 1.1f, 0f, 1f, 1f, 0.6f),
    floatArrayOf(9f, 4f, 1.5f, 1.4f, 1.3f, 0f, 1.3f, 1.3f, 0.7f),
    floatArrayOf(8f, 5f, 1.5f, 1.5f, 1.3f, 0f, 1.7f, 1.3f, 0.8f),
    floatArrayOf(8f, 5f, 1.8f, 1.7f, 1.5f, 0f, 1.9f, 1.7f, 1f),
)

fun rosterFor(world: Int): FloatArray = ROSTERS[world.coerceIn(0, ROSTERS.size - 1)]

/** Objective order of the first four stages per world; stage 5 is always the boss. */
private val ORDERS = arrayOf(
    intArrayOf(Goal.SLAY, Goal.SURVIVE, Goal.BIG_COILS, Goal.ELITES),
    intArrayOf(Goal.SURVIVE, Goal.SLAY, Goal.ELITES, Goal.BIG_COILS),
    intArrayOf(Goal.SLAY, Goal.BIG_COILS, Goal.SURVIVE, Goal.ELITES),
    intArrayOf(Goal.SURVIVE, Goal.ELITES, Goal.SLAY, Goal.BIG_COILS),
    intArrayOf(Goal.BIG_COILS, Goal.SLAY, Goal.ELITES, Goal.SURVIVE),
    intArrayOf(Goal.SLAY, Goal.SURVIVE, Goal.BIG_COILS, Goal.ELITES),
    intArrayOf(Goal.ELITES, Goal.BIG_COILS, Goal.SURVIVE, Goal.SLAY),
    intArrayOf(Goal.SURVIVE, Goal.SLAY, Goal.ELITES, Goal.BIG_COILS),
)

val LEVELS: List<LevelDef> = buildLevels()

private fun buildLevels(): List<LevelDef> {
    val out = ArrayList<LevelDef>()
    for (w in THEMES.indices) {
        for (s in 0 until STAGES) {
            val g = w * STAGES + s
            val goal = if (s == STAGES - 1) Goal.BOSS else ORDERS[w][s]
            val target: Int
            var coilSize = 0
            when (goal) {
                Goal.SLAY -> target = 70 + 42 * w + 12 * s
                Goal.SURVIVE -> target = 70 + 8 * w + 3 * s
                Goal.BIG_COILS -> { target = 2 + (w + 1) / 3; coilSize = 8 + 3 * w / 4 }
                Goal.ELITES -> target = 2 + (w + 1) / 3
                else -> target = 1
            }
            // the very first level eases new players in
            val ease = if (g == 0) 0.7f else 1f
            val weights = ROSTERS[w].copyOf()
            if (s == 0 && w > 0) for (k in 2 until weights.size) weights[k] *= 0.7f
            out.add(
                LevelDef(
                    num = g + 1, world = w, stage = s, goal = goal, target = target, coilSize = coilSize,
                    star3 = 8 + 2 * w + s,
                    hpMul = 1f + 0.035f * g,
                    dmgMul = 1f + 0.018f * g,
                    spdMul = 1f + 0.005f * g,
                    rate0 = (0.55f + 0.02f * g) * ease,
                    rateK = 0.014f + 0.0004f * g,
                    rateMax = 3.2f + 0.045f * g,
                    weights = weights,
                    eliteEvery = if (goal == Goal.ELITES) (24f - w).coerceAtLeast(15f) else 40f,
                    swarms = if (goal == Goal.SURVIVE) floatArrayOf(30f, 60f + 5f * w) else floatArrayOf(45f),
                    bossAt = if (goal == Goal.BOSS) 32f else -1f,
                )
            )
        }
    }
    return out
}

fun goalText(l: LevelDef): String = when (l.goal) {
    Goal.SLAY -> "SLAY ${l.target} ENEMIES"
    Goal.SURVIVE -> "SURVIVE ${l.target / 60}:${"%02d".format(l.target % 60)}"
    Goal.BIG_COILS -> "LAND ${l.target} COILS OF ${l.coilSize}+"
    Goal.ELITES -> "DEFEAT ${l.target} ELITES"
    else -> "DEFEAT ${l.theme.boss.name}"
}

fun starText(l: LevelDef, k: Int): String = when (k) {
    0 -> "CLEAR THE LEVEL"
    1 -> "FINISH WITH 50%+ HP"
    else -> "CRUSH ${l.star3}+ IN ONE COIL"
}

/** Names of enemy types for intros and the "slain by" line. */
val ENEMY_NAMES = arrayOf("DRONE", "RUNNER", "BRUTE", "SPITTER", "SPLITTER", "BOSS", "DASHER", "BOMBER", "TURRET")
val ENEMY_TIPS = arrayOf(
    "", "", "TOO BIG TO EAT · LOOP IT", "YOUR BODY BLOCKS ITS SHOTS", "POPS INTO MINIS", "",
    "CHARGES IN A LINE · BLOCK IT WITH YOUR BODY", "BLOWS UP NEAR YOU · HURTS ITS FRIENDS TOO", "STANDS STILL AND SPRAYS · LOOP IT",
)
