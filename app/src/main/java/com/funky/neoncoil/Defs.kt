package com.funky.neoncoil

import android.graphics.Color

const val PIF = 3.1415927f
const val TAU = 6.2831855f
const val GOLD = 0xFFFFD23F.toInt()
const val BG = 0xFF070814.toInt()

fun withAlpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

fun lerpColor(a: Int, b: Int, f: Float): Int {
    val k = f.coerceIn(0f, 1f)
    val r = (((a shr 16) and 0xFF) + ((((b shr 16) and 0xFF) - ((a shr 16) and 0xFF)) * k)).toInt()
    val g = (((a shr 8) and 0xFF) + ((((b shr 8) and 0xFF) - ((a shr 8) and 0xFF)) * k)).toInt()
    val bl = ((a and 0xFF) + (((b and 0xFF) - (a and 0xFF)) * k)).toInt()
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
}

/** In-run upgrades offered on level-up. */
object Up {
    const val SPARK = 0
    const val BLADES = 1
    const val MINES = 2
    const val VENOM = 3
    const val NOVA = 4
    const val INFERNO = 5
    const val CHAIN = 6
    const val SWIFT = 7
    const val MAGNET = 8
    const val VITAL = 9
    const val GROWTH = 10
    const val REGEN = 11
    const val COUNT = 12
    const val HEAL = -1
    const val MAX = 5

    val NAMES = arrayOf(
        "SPARK POD", "ORBIT BLADES", "TAIL MINES", "VENOM SKIN", "NOVA COIL", "INFERNO COIL",
        "CHAIN COIL", "SWIFT", "MAGNET", "VITALITY", "GROWTH", "REGEN"
    )
    val COLORS = intArrayOf(
        0xFF4DE8FF.toInt(), 0xFFE6E6FF.toInt(), 0xFFFF9F1C.toInt(), 0xFF7CFF4D.toInt(),
        0xFFFF4DD2.toInt(), 0xFFFF5A1F.toInt(), 0xFF9C8CFF.toInt(),
        0xFF4DFFB8.toInt(), 0xFF4D9CFF.toInt(), 0xFFFF4D6A.toInt(), 0xFFB6FF3B.toInt(), 0xFFFF7EB3.toInt()
    )
    /** 0 = weapon, 1 = coil power, 2 = stat */
    val KIND = intArrayOf(0, 0, 0, 0, 1, 1, 1, 2, 2, 2, 2, 2)
    val KIND_NAMES = arrayOf("WEAPON", "COIL POWER", "STAT")

    fun name(id: Int) = if (id == HEAL) "PATCH UP" else NAMES[id]
    fun color(id: Int) = if (id == HEAL) 0xFFFF4D6A.toInt() else COLORS[id]

    fun desc(id: Int, next: Int): String = when (id) {
        SPARK -> if (next == 1) "A pod on your body zaps the nearest enemy" else "+1 pod · faster · +20% damage"
        BLADES -> if (next == 1) "Two blades spin around your head" else "+1 blade · +25% damage"
        MINES -> if (next == 1) "Your tail drops mines that blast enemies" else "Drops faster · bigger blasts"
        VENOM -> if (next == 1) "Enemies pressed against your body take damage" else "+60% venom damage"
        NOVA -> if (next == 1) "Every coil blasts outward and hits enemies nearby" else "Bigger, stronger blast"
        INFERNO -> if (next == 1) "Coils leave the ground inside burning" else "Burns hotter and longer"
        CHAIN -> if (next == 1) "Coil kills arc lightning to nearby enemies" else "+1 arc · +damage"
        SWIFT -> "+10% speed and turning"
        MAGNET -> "+40% gem pickup range"
        VITAL -> "+25 max HP and heal 25"
        GROWTH -> "Gems grow you 30% longer"
        REGEN -> "Recover +1 HP every second"
        else -> "Recover 40 HP"
    }
}

/** Permanent upgrades bought with crystals between runs. */
object Perk {
    const val HEALTH = 0
    const val SPEED = 1
    const val MAGNET = 2
    const val LENGTH = 3
    const val XP = 4
    const val COIL = 5
    const val REVIVE = 6
    const val REROLL = 7
    const val COUNT = 8

    val NAMES = arrayOf(
        "TOUGH SCALES", "QUICKNESS", "ATTRACTION", "LONG BODY", "WISDOM", "COIL POWER", "SECOND SKIN", "REROLL"
    )
    val DESC = arrayOf(
        "+10 max HP", "+3% speed", "+12% pickup range", "+10% starting length",
        "+8% XP gain", "+15% coil damage", "Revive free once per run", "+1 level-up reroll per run"
    )
    val MAX = intArrayOf(10, 10, 10, 10, 10, 10, 1, 3)
    private val BASE = intArrayOf(60, 60, 50, 80, 80, 100, 400, 120)

    fun cost(id: Int, lvl: Int) = BASE[id] * (lvl + 1) + BASE[id] * lvl * lvl / 3
}

class Skin(val name: String, val price: Int, val head: Int, val tail: Int, val rainbow: Boolean = false) {
    private val hsv = FloatArray(3)

    /** Body colour at fraction [f] from head (0) to tail (1). */
    fun colorAt(f: Float, time: Float): Int {
        if (!rainbow) return lerpColor(head, tail, f)
        hsv[0] = ((time * 90f + f * 300f) % 360f + 360f) % 360f
        hsv[1] = 0.75f
        hsv[2] = 1f
        return Color.HSVToColor(hsv)
    }
}

val SKINS = arrayOf(
    Skin("NEON", 0, 0xFF2EF2FF.toInt(), 0xFFFF2EC4.toInt()),
    Skin("VIPER", 150, 0xFFB6FF3B.toInt(), 0xFF00B3A4.toInt()),
    Skin("EMBER", 300, 0xFFFFE14D.toInt(), 0xFFFF3B3B.toInt()),
    Skin("FROST", 500, 0xFFFFFFFF.toInt(), 0xFF3D7BFF.toInt()),
    Skin("TOXIC", 800, 0xFF6BFF8E.toInt(), 0xFF9B4DFF.toInt()),
    Skin("SOLAR", 1200, 0xFFFFD23F.toInt(), 0xFFFF6A00.toInt()),
    Skin("SPECTRUM", 2000, 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), rainbow = true),
)
