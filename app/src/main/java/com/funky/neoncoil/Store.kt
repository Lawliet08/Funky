package com.funky.neoncoil

import android.content.Context

/** Persistent progress between runs. */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("neoncoil", Context.MODE_PRIVATE)

    private fun int(k: String, d: Int = 0) = p.getInt(k, d)
    private fun put(k: String, v: Int) = p.edit().putInt(k, v).apply()

    var crystals: Int get() = int("crystals"); set(v) = put("crystals", v)
    var bestTime: Int get() = int("bestTime"); set(v) = put("bestTime", v)
    var bestCoil: Int get() = int("bestCoil"); set(v) = put("bestCoil", v)
    var bestKills: Int get() = int("bestKills"); set(v) = put("bestKills", v)
    var victories: Int get() = int("victories"); set(v) = put("victories", v)
    var runs: Int get() = int("runs"); set(v) = put("runs", v)
    var skin: Int get() = int("skin"); set(v) = put("skin", v)
    var ownedMask: Int get() = int("owned", 1); set(v) = put("owned", v)
    var sound: Boolean get() = p.getBoolean("sound", true); set(v) = p.edit().putBoolean("sound", v).apply()
    var music: Boolean get() = p.getBoolean("music", true); set(v) = p.edit().putBoolean("music", v).apply()

    /** Bitmask of enemy types (and elites) the player has already been introduced to. */
    var seen: Int get() = int("seen"); set(v) = put("seen", v)
    /** Highest playable campaign level (1-based); LEVELS.size + 1 once the campaign is done. */
    var unlocked: Int get() = int("unlocked", 1); set(v) = put("unlocked", v)
    var endlessBest: Int get() = int("endlessBest"); set(v) = put("endlessBest", v)

    /** Stars earned on a level as a 3-bit mask (clear, 50% HP, big coil). */
    fun stars(num: Int) = int("st$num")
    fun setStars(num: Int, mask: Int) = put("st$num", mask)
    fun starCount(num: Int) = Integer.bitCount(stars(num))
    fun worldStars(w: Int): Int { var s = 0; for (k in 1..STAGES) s += starCount(w * STAGES + k); return s }
    fun totalStars(): Int { var s = 0; for (l in LEVELS) s += starCount(l.num); return s }

    fun perk(id: Int) = int("perk$id")
    fun setPerk(id: Int, v: Int) = put("perk$id", v)

    fun owns(i: Int) = ownedMask and (1 shl i) != 0
    fun own(i: Int) { ownedMask = ownedMask or (1 shl i) }
}
