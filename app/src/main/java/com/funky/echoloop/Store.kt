package com.funky.echoloop

import android.content.Context
import java.time.LocalDate

/** Persistent player progress. */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("echoloop", Context.MODE_PRIVATE)

    private fun int(k: String, d: Int = 0) = p.getInt(k, d)
    private fun put(k: String, v: Int) = p.edit().putInt(k, v).apply()
    private fun bool(k: String, d: Boolean) = p.getBoolean(k, d)
    private fun put(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()

    var best: Int get() = int("best"); set(v) = put("best", v)
    var shards: Int get() = int("shards"); set(v) = put("shards", v)
    var skin: Int get() = int("skin"); set(v) = put("skin", v)
    var ownedMask: Int get() = int("owned", 1); set(v) = put("owned", v)
    var runs: Int get() = int("runs"); set(v) = put("runs", v)
    var totalOrbs: Int get() = int("orbs"); set(v) = put("orbs", v)
    var sound: Boolean get() = bool("sound", true); set(v) = put("sound", v)
    var music: Boolean get() = bool("music", true); set(v) = put("music", v)

    var lastDaily: Int get() = int("lastDaily"); set(v) = put("lastDaily", v)
    var streak: Int get() = int("streak"); set(v) = put("streak", v)
    private var dailyBestDay: Int get() = int("dailyBestDay"); set(v) = put("dailyBestDay", v)
    private var dailyBestRaw: Int get() = int("dailyBest"); set(v) = put("dailyBest", v)

    var dailyBest: Int
        get() = if (dailyBestDay == today()) dailyBestRaw else 0
        set(v) { dailyBestDay = today(); dailyBestRaw = v }

    /** Streak that is still alive today (played today or yesterday). */
    val liveStreak: Int get() = if (lastDaily == today() || lastDaily == yesterday()) streak else 0

    // missions: 3 active slots, each holds a mission type; each type has its own level
    fun slotType(i: Int) = int("ms$i", i)
    fun setSlotType(i: Int, type: Int) = put("ms$i", type)
    fun typeLevel(type: Int) = int("ml$type")
    fun setTypeLevel(type: Int, lvl: Int) = put("ml$type", lvl)

    fun owns(i: Int) = ownedMask and (1 shl i) != 0
    fun own(i: Int) { ownedMask = ownedMask or (1 shl i) }

    companion object {
        private fun key(d: LocalDate) = d.year * 10000 + d.monthValue * 100 + d.dayOfMonth
        fun today() = key(LocalDate.now())
        fun yesterday() = key(LocalDate.now().minusDays(1))
    }
}
