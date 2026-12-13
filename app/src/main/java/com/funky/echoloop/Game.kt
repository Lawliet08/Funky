package com.funky.echoloop

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A replay of one of the player's past rounds. Touching it is fatal (unless you're hunting). */
class Echo(val pts: FloatArray, val n: Int) {
    var t = 0f
    var fade = 0f
    var nearCd = 0f
    var x = 0f
    var y = 0f
}

class Skin(val name: String, val price: Int, val color: Int, val rainbow: Boolean = false)

class MissionDef(val fmt: String, val targets: IntArray)

private class Particle {
    var x = 0f; var y = 0f; var vx = 0f; var vy = 0f
    var life = 0f; var max = 1f; var color = 0; var size = 0f
}

private class Floater(val text: String, var x: Float, var y: Float, val color: Int, val size: Float) {
    var life = 0f
}

private class Wave(val x: Float, val y: Float, val maxR: Float, val color: Int) {
    var age = 0f
}

class Game(ctx: Context) {
    companion object {
        const val SENS = 1.6f
        const val FADE_IN = 0.35f
        const val QUICK = 2.2f
        const val REVIVE_COST = 40
        const val HUNT_TIME = 4.5f
        const val SLOW_TIME = 5f
        const val PU_SHIELD = 0
        const val PU_SLOW = 1
        const val PU_BOMB = 2
        val SKINS = arrayOf(
            Skin("PULSE", 0, 0xFF29F3FF.toInt()),
            Skin("EMBER", 100, 0xFFFF8A00.toInt()),
            Skin("TOXIC", 200, 0xFF7CFF3B.toInt()),
            Skin("ORCHID", 350, 0xFFC86BFF.toInt()),
            Skin("SOLAR", 600, 0xFFFFD23F.toInt()),
            Skin("FROST", 900, 0xFFBFEFFF.toInt()),
            Skin("BLOSSOM", 1500, 0xFFFF7EC8.toInt()),
            Skin("PRISM", 2500, 0xFFFFFFFF.toInt(), rainbow = true),
        )
        val MISSIONS = arrayOf(
            MissionDef("GRAB %d ORBS IN ONE RUN", intArrayOf(8, 12, 16, 20, 25, 30, 40)),
            MissionDef("GET %d CLOSE CALLS IN ONE RUN", intArrayOf(3, 5, 8, 12, 16, 20, 25)),
            MissionDef("SMASH %d ECHOES IN ONE RUN", intArrayOf(2, 4, 6, 9, 12, 16, 20)),
            MissionDef("CHAIN %d QUICK GRABS", intArrayOf(3, 4, 5, 6, 7, 8, 10)),
            MissionDef("SCORE %d IN ONE RUN", intArrayOf(1500, 3000, 5000, 8000, 12000, 18000, 25000)),
            MissionDef("USE %d POWER-UPS IN ONE RUN", intArrayOf(1, 2, 3, 4, 5, 6, 8)),
        )
        val PU_COLORS = intArrayOf(0xFF4DFFC3.toInt(), 0xFF8C7BFF.toInt(), 0xFFFF9F1C.toInt())
        val PU_NAMES = arrayOf("SHIELD", "SLOW-MO", "BOMB")
        val PU_DESC = arrayOf("BLOCKS ONE HIT", "ECHOES CRAWL", "BOOM")
        const val ECHO_COLOR = 0xFFFF2E63.toInt()
        const val HUNT_COLOR = 0xFF3D7BFF.toInt()
        const val GOLD = 0xFFFFD23F.toInt()
        const val BG = 0xFF06060E.toInt()
    }

    enum class St { MENU, PLAY, PAUSE, DEAD, SHOP }

    val store = Store(ctx)
    val sfx = Sfx(ctx)
    private val haptics = Haptics(ctx)

    var st = St.MENU
        private set
    private var w = 1f
    private var h = 1f
    private var S = 1f
    private val arena = RectF()
    private var t = 0f

    // player
    private var px = 0f
    private var py = 0f
    private var pr = 10f
    private var invuln = 0f
    private var shield = false
    private val TR = 26
    private val trailX = FloatArray(TR)
    private val trailY = FloatArray(TR)
    private var trailHead = 0

    // current round recording (normalized arena coords)
    private var rec = FloatArray(4096)
    private var recN = 0
    private val echoes = ArrayList<Echo>()
    private val toSmash = ArrayList<Echo>()

    // orb
    private var ox = 0f
    private var oy = 0f
    private var orbPrism = false
    private var orbBorn = 0f

    // power-up on the field
    private var puType = -1
    private var pux = 0f
    private var puy = 0f
    private var puBorn = 0f

    // run
    private var round = 0
    private var score = 0
    private var combo = 0
    private var maxCombo = 0
    private var roundTime = 0f
    private var fuse = 0f
    private var fuseMax = 7f
    private var huntT = 0f
    private var huntChain = 0
    private var slowT = 0f
    private var hitStop = 0f
    private var runNear = 0
    private var smashed = 0
    private var powerUsed = 0
    private var daily = false
    private var rng = Random()
    private var puRng = Random()
    private var revived = false
    private var killer: Echo? = null
    private var outOfTime = false
    private var deadTimer = 0f
    private var shardsAwarded = 0
    private var missionShards = 0
    private val missionsDone = ArrayList<String>()
    private val slotLocked = BooleanArray(3) // a slot refilled mid-run only counts from the next run
    private var newBest = false
    private var dailyBonus = 0
    private var displayScore = 0f

    // fx
    private var shake = 0f
    private var flash = 0f
    private var flashColor = Color.WHITE
    private val particles = Array(800) { Particle() }
    private var partIdx = 0
    private val floaters = ArrayList<Floater>()
    private val waves = ArrayList<Wave>()
    private var toast = ""
    private var toastT = 0f
    private var banner = ""
    private var bannerSub = ""
    private var bannerColor = Color.WHITE
    private var bannerT = 0f

    // input
    private var pid = -1
    private var lx = 0f
    private var ly = 0f
    private var pressed: String? = null
    private val btns = LinkedHashMap<String, RectF>()

    // paints
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val glowCache = HashMap<Int, Shader>()
    private var vignette: Shader? = null
    private var huntVignette: Shader? = null
    private val tmpRect = RectF()
    private val path = Path()
    private val rng2 = Random()
    private var sx = 0f
    private var sy = 0f

    init {
        sfx.soundOn = store.sound
        sfx.setMusic(store.music)
    }

    // =====================================================================
    // lifecycle
    // =====================================================================

    fun resize(width: Int, height: Int) {
        val oldArena = RectF(arena)
        w = width.toFloat(); h = height.toFloat()
        S = min(w, h)
        val m = S * 0.04f
        arena.set(m, h * 0.14f, w - m, h - m * 1.5f)
        pr = S * 0.026f
        vignette = RadialGradient(
            w / 2, h / 2, hypot(w, h) * 0.6f,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, 0xCC000000.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        huntVignette = RadialGradient(
            w / 2, h / 2, hypot(w, h) * 0.6f,
            intArrayOf(Color.TRANSPARENT, 0x103D7BFF, 0x703D7BFF),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        if (oldArena.width() > 0 && st != St.MENU && st != St.SHOP) {
            fun rx(v: Float) = arena.left + (v - oldArena.left) / oldArena.width() * arena.width()
            fun ry(v: Float) = arena.top + (v - oldArena.top) / oldArena.height() * arena.height()
            px = rx(px); py = ry(py); ox = rx(ox); oy = ry(oy); pux = rx(pux); puy = ry(puy)
        }
    }

    fun onPause() {
        if (st == St.PLAY) st = St.PAUSE
        pid = -1
        sfx.pause()
    }

    fun onResume() = sfx.resume()

    /** @return true if the back press was consumed. */
    fun onBack(): Boolean = when (st) {
        St.PLAY -> { st = St.PAUSE; true }
        St.PAUSE, St.DEAD, St.SHOP -> { goMenu(); true }
        St.MENU -> false
    }

    private fun goMenu() {
        st = St.MENU
        sfx.musicVol(0.35f)
        sfx.musicRate(1f)
    }

    // =====================================================================
    // run flow
    // =====================================================================

    private fun startRun(isDaily: Boolean) {
        daily = isDaily
        val seed = Store.today().toLong() * 7919L
        rng = if (isDaily) Random(seed) else Random()
        puRng = if (isDaily) Random(seed + 1) else Random()
        echoes.clear()
        round = 0; score = 0; combo = 0; maxCombo = 0; runNear = 0; smashed = 0; powerUsed = 0
        revived = false; killer = null; outOfTime = false
        shardsAwarded = 0; missionShards = 0; missionsDone.clear(); slotLocked.fill(false)
        newBest = false; dailyBonus = 0
        huntT = 0f; slowT = 0f; shield = false; hitStop = 0f
        displayScore = 0f
        px = arena.centerX(); py = arena.centerY()
        for (i in 0 until TR) { trailX[i] = px; trailY[i] = py }
        invuln = 0f
        floaters.clear(); waves.clear(); bannerT = 0f
        st = St.PLAY
        sfx.musicVol(0.22f)
        sfx.musicRate(1f)
        startRound()
    }

    private fun startRound() {
        recN = 0
        roundTime = 0f
        fuseMax = max(4.5f, 7f - round * 0.06f)
        fuse = fuseMax
        for (e in echoes) { e.t = 0f; e.fade = 0f; e.nearCd = 0f; posAt(e, 0f) }
        spawnOrb()
        puType = -1
        if (round >= 2 && !orbPrism && puRng.nextFloat() < 0.38f) spawnPowerUp()
    }

    private fun randomSpot(r: Random, minFromPlayer: Float): Pair<Float, Float> {
        val m = 0.08f
        var nx = m + r.nextFloat() * (1 - 2 * m)
        var ny = m + r.nextFloat() * (1 - 2 * m)
        val aw = arena.width(); val ah = arena.height()
        val pnx = (px - arena.left) / aw; val pny = (py - arena.top) / ah
        fun d() = hypot((nx - pnx) * aw, (ny - pny) * ah)
        if (d() < minFromPlayer) { nx = 1 - nx; ny = 1 - ny }
        if (d() < minFromPlayer) {
            var dx = (nx - pnx) * aw; var dy = (ny - pny) * ah
            val l = hypot(dx, dy).let { if (it < 1f) { dx = 1f; dy = 0f; 1f } else it }
            nx = (pnx + dx / l * minFromPlayer / aw).coerceIn(m, 1 - m)
            ny = (pny + dy / l * minFromPlayer / ah).coerceIn(m, 1 - m)
        }
        return (arena.left + nx * aw) to (arena.top + ny * ah)
    }

    private fun spawnOrb() {
        val (x, y) = randomSpot(rng, S * 0.33f)
        ox = x; oy = y
        orbPrism = round % 5 == 4
        orbBorn = t
    }

    private fun spawnPowerUp() {
        var best: Pair<Float, Float>? = null
        repeat(6) {
            val p = randomSpot(puRng, S * 0.2f)
            if (hypot(p.first - ox, p.second - oy) > S * 0.18f) { best = p; return@repeat }
        }
        val p = best ?: return
        pux = p.first; puy = p.second
        puType = puRng.nextInt(3)
        puBorn = t
    }

    private fun echoSpeed(): Float {
        var s = min(1.5f, 1f + round * 0.012f)
        if (huntT > 0f) s *= 0.5f
        if (slowT > 0f) s *= 0.45f
        return s
    }

    private fun mult() = 1f + min(combo, 8) * 0.5f

    private fun showBanner(text: String, sub: String, color: Int) {
        banner = text; bannerSub = sub; bannerColor = color; bannerT = 1.4f
    }

    private fun collect() {
        val quick = roundTime < QUICK
        combo = if (quick) combo + 1 else 0
        maxCombo = max(maxCombo, combo)
        val pts = (100 * mult()).toInt() + if (quick) 50 else 0
        score += pts
        store.totalOrbs = store.totalOrbs + 1
        val col = if (orbPrism) GOLD else skinColor()
        burst(ox, oy, col, 26, S * 0.6f)
        floaters.add(Floater("+$pts", ox, oy - S * 0.05f, col, S * 0.055f))
        sfx.play("pickup", 0.8f, 1f + min(combo, 8) * 0.1f)
        haptics.buzz(12, 90)

        val shout = when (combo) {
            3 -> "NICE!"; 5 -> "GREAT!"; 7 -> "INSANE!"; 9 -> "UNSTOPPABLE!"
            else -> if (combo > 9 && combo % 3 == 0) "GODLIKE!" else null
        }
        if (shout != null) {
            showBanner(shout, "x${fmtMult()} MULTIPLIER", skinColor())
            waves.add(Wave(px, py, S * 0.5f, skinColor()))
        }

        if (orbPrism) startHunt()

        if (recN >= 4) echoes.add(Echo(rec.copyOf(recN), recN / 2))
        round++
        if (round % 10 == 0 && shout == null && !orbPrism) showBanner("WAVE ${round / 10 + 1}", "ECHOES GETTING FASTER", Color.WHITE)
        startRound()
    }

    private fun startHunt() {
        huntT = HUNT_TIME
        huntChain = 0
        showBanner("HUNT!", "SMASH YOUR ECHOES", HUNT_COLOR)
        flash = 0.4f; flashColor = HUNT_COLOR
        shake = max(shake, 0.3f)
        waves.add(Wave(ox, oy, S * 1.2f, HUNT_COLOR))
        sfx.play("hunt", 0.9f)
        sfx.musicRate(1.12f)
        haptics.buzz(60, 200)
    }

    private fun smash(e: Echo, cause: String) {
        smashed++
        val pts: Int
        if (huntT > 0f && cause == "hunt") {
            huntChain++
            pts = 200 shl min(huntChain - 1, 4)
        } else pts = 150
        score += pts
        floaters.add(Floater("+$pts", e.x, e.y - S * 0.05f, if (cause == "hunt") HUNT_COLOR else GOLD, S * (0.05f + min(huntChain, 5) * 0.008f)))
        burst(e.x, e.y, ECHO_COLOR, 34, S * 0.9f)
        burst(e.x, e.y, Color.WHITE, 12, S * 0.6f)
        waves.add(Wave(e.x, e.y, S * 0.22f, Color.WHITE))
        hitStop = 0.07f
        shake = max(shake, 0.45f)
        sfx.play("smash", 1f, 1f + min(huntChain, 8) * 0.08f)
        haptics.buzz(35, 220)
    }

    private fun usePowerUp(type: Int) {
        powerUsed++
        puType = -1
        sfx.play("power")
        haptics.buzz(25, 160)
        burst(pux, puy, PU_COLORS[type], 24, S * 0.5f)
        showBanner(PU_NAMES[type], PU_DESC[type], PU_COLORS[type])
        when (type) {
            PU_SHIELD -> shield = true
            PU_SLOW -> slowT = SLOW_TIME
            PU_BOMB -> {
                val r = S * 0.34f
                waves.add(Wave(px, py, r, PU_COLORS[PU_BOMB]))
                flash = 0.3f; flashColor = PU_COLORS[PU_BOMB]
                val hit = echoes.filter { it.fade > 0.2f && hypot(it.x - px, it.y - py) < r }
                for (e in hit) { smash(e, "bomb"); echoes.remove(e) }
            }
        }
    }

    private fun near(e: Echo) {
        runNear++
        val pts = (25 * mult()).toInt()
        score += pts
        floaters.add(Floater("CLOSE +$pts", (px + e.x) / 2, (py + e.y) / 2 - S * 0.04f, ECHO_COLOR, S * 0.04f))
        sfx.play("near", 0.6f, 1.1f)
        haptics.buzz(8, 60)
    }

    private fun die(e: Echo?) {
        killer = e
        outOfTime = e == null
        st = St.DEAD
        deadTimer = 0f
        pid = -1
        huntT = 0f; slowT = 0f
        sfx.musicRate(1f)
        burst(px, py, skinColor(), 70, S * 1.3f)
        if (e != null) burst(e.x, e.y, ECHO_COLOR, 40, S * 0.9f)
        shake = 1f
        flash = 0.6f; flashColor = ECHO_COLOR
        sfx.play("death")
        haptics.buzz(220, 255)
        store.runs = store.runs + 1
        checkMissions()
        awardShards()
        if (daily) {
            if (score > store.dailyBest) { store.dailyBest = score; newBest = true }
            val today = Store.today()
            if (store.lastDaily != today) {
                store.streak = if (store.lastDaily == Store.yesterday()) store.streak + 1 else 1
                store.lastDaily = today
                dailyBonus = min(store.streak, 7) * 10
                store.shards = store.shards + dailyBonus
            }
        } else if (score > store.best) {
            store.best = score; newBest = true
        }
    }

    private fun earned() = score / 80 + round + runNear + smashed * 2

    private fun awardShards() {
        val e = earned()
        store.shards = store.shards + (e - shardsAwarded)
        shardsAwarded = e
    }

    private fun revive() {
        if (revived || store.shards < REVIVE_COST) return
        store.shards = store.shards - REVIVE_COST
        revived = true
        killer?.let { k ->
            echoes.remove(k)
            burst(k.x, k.y, GOLD, 30, S * 0.7f)
        }
        killer = null
        outOfTime = false
        invuln = 2f
        combo = 0
        st = St.PLAY
        flash = 0.4f; flashColor = GOLD
        sfx.play("shatter")
        startRound()
    }

    // ------------------------- missions -------------------------

    private fun missionProgress(type: Int) = when (type) {
        0 -> round; 1 -> runNear; 2 -> smashed; 3 -> maxCombo; 4 -> score; else -> powerUsed
    }

    private fun missionTarget(type: Int): Int {
        val d = MISSIONS[type]
        val lvl = store.typeLevel(type)
        return if (lvl < d.targets.size) d.targets[lvl] else d.targets.last() + (lvl - d.targets.size + 1) * d.targets.last() / 4
    }

    private fun missionText(type: Int) = String.format(MISSIONS[type].fmt, missionTarget(type))
    private fun missionReward(type: Int) = 30 + store.typeLevel(type) * 20

    private fun checkMissions() {
        for (slot in 0 until 3) {
            if (slotLocked[slot]) continue
            val type = store.slotType(slot)
            if (missionProgress(type) >= missionTarget(type)) {
                val reward = missionReward(type)
                missionsDone.add(missionText(type))
                store.shards = store.shards + reward
                missionShards += reward
                store.setTypeLevel(type, store.typeLevel(type) + 1)
                val used = (0 until 3).filter { it != slot }.map { store.slotType(it) }.toSet()
                val free = MISSIONS.indices.filter { it !in used && it != type }
                store.setSlotType(slot, free[rng2.nextInt(free.size)])
                slotLocked[slot] = true
                if (st == St.PLAY) {
                    showBanner("MISSION COMPLETE", "+$reward ◆", GOLD)
                    sfx.play("buy")
                }
            }
        }
    }

    // =====================================================================
    // update
    // =====================================================================

    fun update(dt: Float) {
        t += dt
        shake = max(0f, shake - dt * 2.2f)
        flash = max(0f, flash - dt * 1.8f)
        toastT -= dt
        bannerT -= dt
        displayScore += (score - displayScore) * min(1f, dt * 12f)
        if (hitStop > 0f) { hitStop -= dt; updateFx(dt * 0.25f); return }
        updateFx(dt)
        when (st) {
            St.PLAY -> updatePlay(dt)
            St.DEAD -> deadTimer += dt
            else -> {}
        }
    }

    private fun updatePlay(dt: Float) {
        roundTime += dt
        invuln = max(0f, invuln - dt)
        slowT = max(0f, slowT - dt)
        if (huntT > 0f) {
            huntT -= dt
            if (huntT <= 0f) { huntT = 0f; sfx.musicRate(1f) }
        } else {
            fuse -= dt
            if (fuse < 2f && ((fuse * 4).toInt() != ((fuse + dt) * 4).toInt())) sfx.play("tick", 0.5f, if (fuse < 1f) 1.4f else 1f)
            if (fuse <= 0f) { die(null); return }
        }

        if (recN + 2 > rec.size) rec = rec.copyOf(rec.size * 2)
        rec[recN++] = (px - arena.left) / arena.width()
        rec[recN++] = (py - arena.top) / arena.height()

        trailX[trailHead] = px; trailY[trailHead] = py
        trailHead = (trailHead + 1) % TR

        val sp = echoSpeed()
        val hitR = pr * 2f * 0.72f
        val nearR = pr * 2f + S * 0.04f
        toSmash.clear()
        for (e in echoes) {
            if (e.n >= 2) {
                e.t += sp
                if (e.t >= e.n - 1) { e.t = 0f; e.fade = 0f }
            }
            e.fade = min(1f, e.fade + dt / FADE_IN)
            e.nearCd -= dt
            posAt(e, e.t)
            val d = hypot(e.x - px, e.y - py)
            if (huntT > 0f) {
                if (e.fade > 0.3f && d < pr * 2.3f) toSmash.add(e)
            } else if (e.fade >= 1f && invuln <= 0f) {
                if (d < hitR) {
                    if (shield) {
                        shield = false
                        invuln = 1f
                        toSmash.add(e)
                        showBanner("SHIELD BROKE", "", PU_COLORS[PU_SHIELD])
                    } else { die(e); return }
                } else if (d < nearR && e.nearCd <= 0f) { e.nearCd = 1.2f; near(e) }
            }
        }
        for (e in toSmash) { smash(e, if (huntT > 0f) "hunt" else "shield"); echoes.remove(e) }

        if (puType >= 0 && hypot(pux - px, puy - py) < pr + S * 0.035f) usePowerUp(puType)
        if (hypot(ox - px, oy - py) < pr + orbR()) collect()
        if ((t * 4).toInt() != ((t - dt) * 4).toInt()) checkMissions()
    }

    private fun orbR() = S * 0.03f

    /** Computes echo [e]'s position at sample time [tt] into sx/sy (and e.x/e.y when [writeToEcho]). */
    private fun posAt(e: Echo, tt: Float, writeToEcho: Boolean = true) {
        val n = e.n
        val nx: Float; val ny: Float
        if (n < 2) { nx = e.pts[0]; ny = e.pts[1] } else {
            val i = tt.toInt().coerceIn(0, n - 2)
            val f = (tt - i).coerceIn(0f, 1f)
            nx = e.pts[2 * i] + (e.pts[2 * i + 2] - e.pts[2 * i]) * f
            ny = e.pts[2 * i + 1] + (e.pts[2 * i + 3] - e.pts[2 * i + 1]) * f
        }
        val x = arena.left + nx * arena.width()
        val y = arena.top + ny * arena.height()
        if (writeToEcho) { e.x = x; e.y = y }
        sx = x; sy = y
    }

    private fun updateFx(dt: Float) {
        for (p in particles) {
            if (p.life <= 0f) continue
            p.life -= dt
            p.x += p.vx * dt; p.y += p.vy * dt
            p.vx *= 0.96f; p.vy *= 0.96f
        }
        val it = floaters.iterator()
        while (it.hasNext()) {
            val f = it.next()
            f.life += dt
            f.y -= S * 0.08f * dt
            if (f.life > 1.1f) it.remove()
        }
        val wi = waves.iterator()
        while (wi.hasNext()) { val wv = wi.next(); wv.age += dt; if (wv.age > 0.5f) wi.remove() }
    }

    private fun burst(x: Float, y: Float, color: Int, n: Int, speed: Float) {
        repeat(n) {
            val p = particles[partIdx]
            partIdx = (partIdx + 1) % particles.size
            val a = rng2.nextFloat() * 2 * PI.toFloat()
            val s = speed * (0.2f + rng2.nextFloat() * 0.8f)
            p.x = x; p.y = y
            p.vx = cos(a) * s; p.vy = sin(a) * s
            p.max = 0.4f + rng2.nextFloat() * 0.6f
            p.life = p.max
            p.color = color
            p.size = S * (0.004f + rng2.nextFloat() * 0.01f)
        }
    }

    // =====================================================================
    // input
    // =====================================================================

    fun touch(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                val x = e.getX(i); val y = e.getY(i)
                if (st == St.PLAY) {
                    if (btns["pause"]?.let { hit(it, x, y) } == true) { st = St.PAUSE; sfx.play("tap"); return }
                    if (pid == -1) { pid = e.getPointerId(i); lx = x; ly = y }
                } else if (pid == -1) {
                    pid = e.getPointerId(i)
                    pressed = btnAt(x, y)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (st == St.PLAY && pid != -1) {
                    val i = e.findPointerIndex(pid)
                    if (i >= 0) {
                        val x = e.getX(i); val y = e.getY(i)
                        px = (px + (x - lx) * SENS).coerceIn(arena.left + pr, arena.right - pr)
                        py = (py + (y - ly) * SENS).coerceIn(arena.top + pr, arena.bottom - pr)
                        lx = x; ly = y
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                if (e.getPointerId(i) == pid) {
                    pid = -1
                    if (st != St.PLAY) {
                        val b = btnAt(e.getX(i), e.getY(i))
                        if (b != null && b == pressed) onButton(b)
                        pressed = null
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> { pid = -1; pressed = null }
        }
    }

    private fun hit(r: RectF, x: Float, y: Float): Boolean {
        val pad = S * 0.02f
        return x >= r.left - pad && x <= r.right + pad && y >= r.top - pad && y <= r.bottom + pad
    }

    private fun btnAt(x: Float, y: Float): String? {
        if (st == St.DEAD && deadTimer < 0.9f) return null
        for ((k, r) in btns) if (k != "pause" && hit(r, x, y)) return k
        return null
    }

    private fun onButton(id: String) {
        sfx.play("tap")
        when (id) {
            "play" -> startRun(false)
            "daily" -> startRun(true)
            "shop" -> st = St.SHOP
            "sound" -> { store.sound = !store.sound; sfx.soundOn = store.sound }
            "music" -> { store.music = !store.music; sfx.setMusic(store.music) }
            "resume" -> st = St.PLAY
            "quit", "menu", "back" -> goMenu()
            "retry" -> startRun(daily)
            "revive" -> revive()
            else -> if (id.startsWith("skin")) shopTap(id.removePrefix("skin").toInt())
        }
    }

    private fun shopTap(i: Int) {
        val s = SKINS[i]
        if (store.owns(i)) {
            store.skin = i
        } else if (store.shards >= s.price) {
            store.shards = store.shards - s.price
            store.own(i)
            store.skin = i
            sfx.play("buy")
            haptics.buzz(30, 150)
            showToast("${s.name} UNLOCKED")
        } else {
            showToast("NEED ${s.price - store.shards} MORE ◆")
            haptics.buzz(20, 80)
        }
    }

    private fun showToast(s: String) { toast = s; toastT = 1.6f }

    // =====================================================================
    // drawing
    // =====================================================================

    private fun rainbow() = Color.HSVToColor(floatArrayOf(((t * 120f).toInt() / 10 * 10 % 360).toFloat(), 0.75f, 1f))

    private fun skinColor(): Int {
        val s = SKINS[store.skin.coerceIn(0, SKINS.size - 1)]
        return if (s.rainbow) rainbow() else s.color
    }

    private fun withAlpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

    private fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Int) {
        val key = color or 0xFF000000.toInt()
        val sh = glowCache.getOrPut(key) {
            RadialGradient(0f, 0f, 1f, intArrayOf(withAlpha(key, 255), withAlpha(key, 70), withAlpha(key, 0)),
                floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
        }
        glowPaint.shader = sh
        glowPaint.alpha = alpha.coerceIn(0, 255)
        c.save(); c.translate(x, y); c.scale(r, r)
        c.drawCircle(0f, 0f, 1f, glowPaint)
        c.restore()
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int,
                     align: Paint.Align = Paint.Align.CENTER, alpha: Int = 255) {
        textPaint.textSize = size
        textPaint.color = color
        textPaint.alpha = alpha.coerceIn(0, 255)
        textPaint.textAlign = align
        c.drawText(s, x, y, textPaint)
    }

    private fun button(c: Canvas, id: String, cx: Float, cy: Float, bw: Float, bh: Float, label: String,
                       accent: Int, enabled: Boolean = true, sub: String? = null) {
        val r = RectF(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2)
        if (enabled) btns[id] = r
        val isPressed = pressed == id
        val rad = bh * 0.28f
        fill.shader = null
        fill.color = if (isPressed) withAlpha(accent, 90) else 0xCC0C0C1C.toInt()
        c.drawRoundRect(r, rad, rad, fill)
        stroke.strokeWidth = S * 0.005f
        stroke.color = withAlpha(accent, if (enabled) 255 else 70)
        c.drawRoundRect(r, rad, rad, stroke)
        val a = if (enabled) 255 else 90
        if (sub == null) {
            text(c, label, cx, cy + bh * 0.13f, bh * 0.36f, Color.WHITE, alpha = a)
        } else {
            text(c, label, cx, cy + bh * 0.02f, bh * 0.32f, Color.WHITE, alpha = a)
            text(c, sub, cx, cy + bh * 0.3f, bh * 0.2f, accent, alpha = a)
        }
    }

    fun draw(c: Canvas) {
        btns.clear()
        c.save()
        if (shake > 0f) {
            val m = shake * shake * S * 0.035f
            c.translate((rng2.nextFloat() - 0.5f) * 2 * m, (rng2.nextFloat() - 0.5f) * 2 * m)
        }
        drawBg(c)
        when (st) {
            St.MENU -> { drawDemo(c); drawParticles(c); drawMenu(c) }
            St.SHOP -> { drawDemo(c); drawParticles(c); drawShop(c) }
            St.PLAY, St.PAUSE, St.DEAD -> {
                drawWorld(c)
                drawHud(c)
                drawBanner(c)
                if (st == St.PAUSE) drawPause(c)
                if (st == St.DEAD && deadTimer > 0.8f) drawDead(c)
            }
        }
        c.restore()
        if (flash > 0f) {
            fill.shader = null
            fill.color = withAlpha(flashColor, (flash * 110).toInt())
            c.drawRect(0f, 0f, w, h, fill)
        }
        if (toastT > 0f) {
            val a = (min(1f, toastT * 3) * 255).toInt()
            tmpRect.set(w * 0.15f, h * 0.88f, w * 0.85f, h * 0.94f)
            fill.color = withAlpha(0x10101E, (a * 0.9f).toInt())
            c.drawRoundRect(tmpRect, S * 0.03f, S * 0.03f, fill)
            text(c, toast, w / 2, h * 0.92f, S * 0.042f, Color.WHITE, alpha = a)
        }
    }

    private fun drawBg(c: Canvas) {
        c.drawColor(BG)
        val g = S * 0.08f
        val off = (t * S * 0.01f) % g
        stroke.strokeWidth = 1f
        stroke.color = if (huntT > 0f && st == St.PLAY) 0x283D7BFF else 0x12FFFFFF
        var x = -off
        while (x < w) { c.drawLine(x, 0f, x, h, stroke); x += g }
        var y = -off
        while (y < h) { c.drawLine(0f, y, w, y, stroke); y += g }
        val v = if (huntT > 0f && st != St.MENU && st != St.SHOP) huntVignette else vignette
        v?.let { fill.shader = it; c.drawRect(0f, 0f, w, h, fill); fill.shader = null }
    }

    private fun drawWorld(c: Canvas) {
        val hunting = huntT > 0f
        // arena (border turns red as the fuse runs out)
        stroke.strokeWidth = S * 0.004f
        stroke.color = when {
            hunting -> withAlpha(HUNT_COLOR, 160)
            fuse < 2f && st == St.PLAY -> withAlpha(ECHO_COLOR, (90 + 90 * sin(t * 20)).toInt())
            else -> withAlpha(skinColor(), 50)
        }
        c.drawRoundRect(arena, S * 0.03f, S * 0.03f, stroke)

        // shockwaves
        for (wv in waves) {
            val k = wv.age / 0.5f
            stroke.strokeWidth = S * 0.012f * (1 - k)
            stroke.color = withAlpha(wv.color, ((1 - k) * 220).toInt())
            c.drawCircle(wv.x, wv.y, wv.maxR * (0.2f + 0.8f * k), stroke)
        }

        // echoes
        val sp = echoSpeed()
        val huntEnding = hunting && huntT < 1.2f && ((t * 8).toInt() % 2 == 0)
        val ecol = if (hunting) (if (huntEnding) Color.WHITE else HUNT_COLOR) else ECHO_COLOR
        for ((idx, e) in echoes.withIndex()) {
            val age = (echoes.size - 1 - idx).toFloat()
            val baseA = (255 * (1f - min(0.35f, age * 0.03f))).toInt()
            for (k in 14 downTo 1) {
                val tt = e.t - k * 2f * sp
                if (tt < 0f) continue
                posAt(e, tt, false)
                val f = 1f - k / 15f
                fill.shader = null
                fill.color = withAlpha(ecol, (f * 80 * e.fade).toInt())
                c.drawCircle(sx, sy, pr * (0.35f + 0.6f * f), fill)
            }
            if (e.fade < 1f) {
                stroke.strokeWidth = S * 0.004f
                stroke.color = withAlpha(ecol, (180 * e.fade).toInt())
                c.drawCircle(e.x, e.y, pr * (3f - 2f * e.fade), stroke)
                glow(c, e.x, e.y, pr * 2.2f, ecol, (60 * e.fade).toInt())
                fill.color = withAlpha(ecol, (90 * e.fade).toInt())
                c.drawCircle(e.x, e.y, pr, fill)
            } else {
                glow(c, e.x, e.y, pr * 3.2f, ecol, (baseA * 0.55f).toInt())
                fill.color = withAlpha(ecol, baseA)
                val wob = if (hunting) 1f + 0.12f * sin(t * 18 + idx) else 1f
                c.drawCircle(e.x, e.y, pr * wob, fill)
                if (hunting) {
                    // frightened face: two eyes
                    fill.color = Color.WHITE
                    c.drawCircle(e.x - pr * 0.35f, e.y - pr * 0.15f, pr * 0.18f, fill)
                    c.drawCircle(e.x + pr * 0.35f, e.y - pr * 0.15f, pr * 0.18f, fill)
                } else {
                    fill.color = withAlpha(0x2A0010, 220)
                    c.drawCircle(e.x, e.y, pr * 0.5f, fill)
                }
            }
        }

        // power-up
        if (puType >= 0 && st != St.DEAD) drawPowerUp(c, pux, puy, puType, min(1f, (t - puBorn) * 5f))

        // orb
        if (st != St.DEAD) {
            val age = t - orbBorn
            val pop = min(1f, age * 5f)
            val pulse = 1f + 0.12f * sin(t * 6f)
            val oc = if (orbPrism) GOLD else Color.WHITE
            val r = orbR() * pop * pulse * (if (orbPrism) 1.25f else 1f)
            glow(c, ox, oy, r * 3.5f, if (orbPrism) GOLD else skinColor(), 150)
            fill.color = oc
            c.drawCircle(ox, oy, r * 0.6f, fill)
            stroke.strokeWidth = S * 0.005f
            stroke.color = oc
            c.drawCircle(ox, oy, r, stroke)
            if (orbPrism) {
                path.reset()
                for (k in 0 until 3) {
                    val a = t * 2f + k * 2f * PI.toFloat() / 3f
                    val vx = ox + cos(a) * r * 1.7f; val vy = oy + sin(a) * r * 1.7f
                    if (k == 0) path.moveTo(vx, vy) else path.lineTo(vx, vy)
                }
                path.close()
                c.drawPath(path, stroke)
            }
            if (roundTime < QUICK && st == St.PLAY) {
                val frac = 1f - roundTime / QUICK
                tmpRect.set(ox - r * 1.6f, oy - r * 1.6f, ox + r * 1.6f, oy + r * 1.6f)
                stroke.color = withAlpha(skinColor(), 200)
                stroke.strokeWidth = S * 0.006f
                c.drawArc(tmpRect, -90f, 360f * frac, false, stroke)
            }
        }

        drawParticles(c)

        // player
        if (st != St.DEAD) {
            val pc = if (hunting) Color.WHITE else skinColor()
            val sizeK = if (hunting) 1.25f else 1f
            for (k in 1 until TR) {
                val i = (trailHead - k + TR * 2) % TR
                val f = 1f - k.toFloat() / TR
                fill.color = withAlpha(if (hunting) HUNT_COLOR else pc, (f * 110).toInt())
                c.drawCircle(trailX[i], trailY[i], pr * f * 0.85f * sizeK, fill)
            }
            val blink = invuln > 0f && ((t * 12).toInt() % 2 == 0)
            if (!blink) {
                glow(c, px, py, pr * 3.6f * sizeK, if (hunting) HUNT_COLOR else pc, 200)
                fill.color = pc
                c.drawCircle(px, py, pr * sizeK, fill)
                fill.color = if (hunting) HUNT_COLOR else Color.WHITE
                c.drawCircle(px, py, pr * 0.5f * sizeK, fill)
            }
            if (shield) {
                stroke.strokeWidth = S * 0.006f
                stroke.color = withAlpha(PU_COLORS[PU_SHIELD], (180 + 60 * sin(t * 6)).toInt())
                c.drawCircle(px, py, pr * 1.9f, stroke)
            }
        }

        for (f in floaters) {
            val a = ((1f - f.life / 1.1f) * 255).toInt()
            text(c, f.text, f.x, f.y, f.size, f.color, alpha = a)
        }
    }

    private fun drawPowerUp(c: Canvas, x: Float, y: Float, type: Int, pop: Float) {
        val col = PU_COLORS[type]
        val r = S * 0.032f * pop * (1f + 0.08f * sin(t * 5))
        glow(c, x, y, r * 3f, col, 140)
        c.save(); c.translate(x, y); c.rotate(t * 60f)
        fill.color = withAlpha(0x0C0C1C, 230)
        tmpRect.set(-r, -r, r, r)
        c.drawRoundRect(tmpRect, r * 0.3f, r * 0.3f, fill)
        stroke.strokeWidth = S * 0.005f; stroke.color = col
        c.drawRoundRect(tmpRect, r * 0.3f, r * 0.3f, stroke)
        c.restore()
        fill.color = col
        stroke.color = col
        when (type) {
            PU_SHIELD -> {
                stroke.strokeWidth = S * 0.005f
                c.drawCircle(x, y, r * 0.55f, stroke)
                c.drawCircle(x, y, r * 0.22f, fill)
            }
            PU_SLOW -> {
                path.reset()
                path.moveTo(x - r * 0.45f, y - r * 0.55f); path.lineTo(x + r * 0.45f, y - r * 0.55f)
                path.lineTo(x - r * 0.45f, y + r * 0.55f); path.lineTo(x + r * 0.45f, y + r * 0.55f)
                path.close()
                c.drawPath(path, fill)
            }
            else -> {
                stroke.strokeWidth = S * 0.006f
                for (k in 0 until 8) {
                    val a = k * PI.toFloat() / 4f
                    c.drawLine(x + cos(a) * r * 0.2f, y + sin(a) * r * 0.2f, x + cos(a) * r * 0.6f, y + sin(a) * r * 0.6f, stroke)
                }
            }
        }
    }

    private fun drawParticles(c: Canvas) {
        fill.shader = null
        for (p in particles) {
            if (p.life <= 0f) continue
            val f = p.life / p.max
            fill.color = withAlpha(p.color, (f * 255).toInt())
            c.drawCircle(p.x, p.y, p.size * (0.4f + f), fill)
        }
    }

    private fun drawBanner(c: Canvas) {
        if (bannerT <= 0f || st != St.PLAY) return
        val age = 1.4f - bannerT
        val pop = if (age < 0.12f) 0.6f + age / 0.12f * 0.55f else if (age < 0.22f) 1.15f - (age - 0.12f) * 1.5f else 1f
        val a = (min(1f, bannerT * 3f) * 255).toInt()
        val y = arena.top + arena.height() * 0.28f
        text(c, banner, w / 2, y, S * 0.12f * pop, bannerColor, alpha = a)
        if (bannerSub.isNotEmpty()) text(c, bannerSub, w / 2, y + S * 0.065f, S * 0.04f, Color.WHITE, alpha = a)
    }

    private fun fmtMult(): String {
        val m = mult()
        return if (m == m.toInt().toFloat()) m.toInt().toString() else String.format("%.1f", m)
    }

    private fun drawHud(c: Canvas) {
        val top = arena.top
        text(c, displayScore.toInt().toString(), w / 2, top * 0.5f, S * 0.09f, Color.WHITE)
        val bestLabel = if (daily) "DAILY BEST ${store.dailyBest}" else "BEST ${store.best}"
        text(c, bestLabel, w / 2, top * 0.72f, S * 0.032f, 0xFF8888AA.toInt())
        text(c, "ECHOES", arena.left + S * 0.01f, top * 0.38f, S * 0.03f, 0xFF8888AA.toInt(), Paint.Align.LEFT)
        text(c, echoes.size.toString(), arena.left + S * 0.01f, top * 0.7f, S * 0.065f, if (huntT > 0f) HUNT_COLOR else ECHO_COLOR, Paint.Align.LEFT)
        if (combo > 0) {
            text(c, "x${fmtMult()}", arena.right - S * 0.12f, top * 0.7f, S * 0.055f, skinColor(), Paint.Align.RIGHT)
        }
        val bx = arena.right - S * 0.04f; val by = top * 0.5f; val bs = S * 0.035f
        btns["pause"] = RectF(bx - bs * 1.4f, by - bs * 1.4f, bx + bs * 1.4f, by + bs * 1.4f)
        fill.color = 0xAAFFFFFF.toInt()
        c.drawRect(bx - bs * 0.6f, by - bs * 0.7f, bx - bs * 0.2f, by + bs * 0.7f, fill)
        c.drawRect(bx + bs * 0.2f, by - bs * 0.7f, bx + bs * 0.6f, by + bs * 0.7f, fill)

        // fuse / hunt / slow bar
        val barY = top - S * 0.025f
        val bl = arena.left; val br = arena.right
        val bh = S * 0.014f
        fill.color = 0x22FFFFFF
        tmpRect.set(bl, barY - bh / 2, br, barY + bh / 2)
        c.drawRoundRect(tmpRect, bh, bh, fill)
        val (frac, col) = when {
            huntT > 0f -> huntT / HUNT_TIME to HUNT_COLOR
            else -> (fuse / fuseMax).coerceIn(0f, 1f) to
                if (fuse < 2f) (if ((t * 8).toInt() % 2 == 0) ECHO_COLOR else Color.WHITE) else skinColor()
        }
        fill.color = col
        tmpRect.set(bl, barY - bh / 2, bl + (br - bl) * frac, barY + bh / 2)
        c.drawRoundRect(tmpRect, bh, bh, fill)
        val label = when { huntT > 0f -> "HUNT"; else -> "FUSE" }
        text(c, label, bl, barY - bh * 1.2f, S * 0.026f, col, Paint.Align.LEFT)
        if (slowT > 0f) text(c, "SLOW-MO ${"%.1f".format(slowT)}", br, barY - bh * 1.2f, S * 0.026f, PU_COLORS[PU_SLOW], Paint.Align.RIGHT)

        if (st == St.PLAY && store.runs < 3) {
            val hint = when (round) {
                0 -> "DRAG ANYWHERE · GRAB THE ORB BEFORE THE FUSE BURNS"
                1 -> "THAT RED GHOST IS YOUR PAST. DON'T TOUCH IT."
                2 -> "BRUSH PAST ECHOES FOR CLOSE-CALL POINTS"
                3 -> "GRAB POWER-UPS: SHIELD · SLOW-MO · BOMB"
                4 -> "GOLD ORB = HUNT! TURN THE TABLES"
                else -> null
            }
            if (hint != null) {
                val a = (150 + 100 * sin(t * 4)).toInt()
                text(c, hint, w / 2, arena.bottom - S * 0.05f, S * 0.034f, Color.WHITE, alpha = a)
            }
        }
        if (daily && st == St.PLAY && round == 0) {
            text(c, "DAILY ECHO · SAME ORBS FOR EVERYONE TODAY", w / 2, arena.top + S * 0.07f, S * 0.032f, GOLD)
        }
    }

    private fun dim(c: Canvas, a: Int) {
        fill.shader = null
        fill.color = withAlpha(0x000006, a)
        c.drawRect(0f, 0f, w, h, fill)
    }

    private fun drawPause(c: Canvas) {
        dim(c, 170)
        text(c, "PAUSED", w / 2, h * 0.3f, S * 0.11f, Color.WHITE)
        drawMissionList(c, h * 0.37f, false)
        val bw = S * 0.6f; val bh = S * 0.14f
        button(c, "resume", w / 2, h * 0.6f, bw, bh, "RESUME", skinColor())
        button(c, "quit", w / 2, h * 0.6f + bh * 1.3f, bw, bh, "MENU", 0xFF8888AA.toInt())
    }

    /** Draws the 3 active missions; with [progress] shows this run's progress. Returns the y below it. */
    private fun drawMissionList(c: Canvas, y0: Float, progress: Boolean, alpha: Int = 255): Float {
        var y = y0
        text(c, "MISSIONS", w / 2, y, S * 0.032f, GOLD, alpha = alpha)
        y += S * 0.055f
        val left = w * 0.12f; val right = w * 0.88f
        for (slot in 0 until 3) {
            val type = store.slotType(slot)
            text(c, missionText(type), left, y, S * 0.034f, Color.WHITE, Paint.Align.LEFT, alpha)
            val locked = progress && slotLocked[slot]
            val rightLabel = when {
                locked -> "NEW · NEXT RUN"
                progress -> "${min(missionProgress(type), missionTarget(type))}/${missionTarget(type)}"
                else -> "+${missionReward(type)} ◆"
            }
            text(c, rightLabel, right, y, S * 0.034f, if (progress) 0xFF9999BB.toInt() else GOLD, Paint.Align.RIGHT, alpha)
            if (progress && !locked) {
                val f = min(1f, missionProgress(type).toFloat() / missionTarget(type))
                fill.color = withAlpha(0x2A2A44, alpha)
                tmpRect.set(left, y + S * 0.012f, right, y + S * 0.018f)
                c.drawRect(tmpRect, fill)
                fill.color = withAlpha(GOLD, alpha)
                tmpRect.set(left, y + S * 0.012f, left + (right - left) * f, y + S * 0.018f)
                c.drawRect(tmpRect, fill)
            }
            y += S * 0.062f
        }
        return y
    }

    private fun drawDead(c: Canvas) {
        val k = min(1f, (deadTimer - 0.8f) * 4f)
        dim(c, (185 * k).toInt())
        val a = (255 * k).toInt()
        var y = h * 0.15f
        text(c, if (outOfTime) "THE FUSE BURNED OUT" else "CAUGHT BY YOUR PAST", w / 2, y, S * 0.065f, ECHO_COLOR, alpha = a)
        y += S * 0.19f
        text(c, score.toString(), w / 2, y, S * 0.17f, Color.WHITE, alpha = a)
        y += S * 0.075f
        if (newBest) {
            val pulse = (200 + 55 * sin(t * 8)).toInt()
            text(c, if (daily) "NEW DAILY BEST!" else "NEW BEST!", w / 2, y, S * 0.05f, GOLD, alpha = min(a, pulse))
        } else {
            text(c, if (daily) "DAILY BEST ${store.dailyBest}" else "BEST ${store.best}", w / 2, y, S * 0.045f, 0xFF8888AA.toInt(), alpha = a)
        }
        y += S * 0.08f
        text(c, "ORBS $round  ·  SMASHED $smashed  ·  CLOSE CALLS $runNear", w / 2, y, S * 0.034f, 0xFFBBBBDD.toInt(), alpha = a)
        y += S * 0.07f
        val total = shardsAwarded + missionShards + dailyBonus
        text(c, "+$total ◆", w / 2, y, S * 0.06f, skinColor(), alpha = a)
        if (dailyBonus > 0) {
            y += S * 0.055f
            text(c, "DAILY STREAK ${store.streak} 🔥  +$dailyBonus ◆", w / 2, y, S * 0.036f, GOLD, alpha = a)
        }
        for (m in missionsDone) {
            y += S * 0.05f
            text(c, "✓ $m", w / 2, y, S * 0.032f, GOLD, alpha = a)
        }
        y += S * 0.09f
        drawMissionList(c, y, true, a)
        if (k < 1f) return
        val bw = S * 0.66f; val bh = S * 0.13f
        var by = max(y + S * 0.32f, h * 0.7f)
        by = min(by, h - bh * 3.4f)
        if (!revived && (echoes.isNotEmpty() || outOfTime)) {
            val can = store.shards >= REVIVE_COST
            button(c, "revive", w / 2, by, bw, bh, "REWIND", GOLD, can,
                sub = if (can) (if (outOfTime) "REFILL THE FUSE" else "ERASE THAT ECHO") + " · $REVIVE_COST ◆" else "NEED $REVIVE_COST ◆ (YOU HAVE ${store.shards})")
            by += bh * 1.2f
        }
        button(c, "retry", w / 2, by, bw, bh, "PLAY AGAIN", skinColor())
        by += bh * 1.2f
        button(c, "menu", w / 2, by, bw, bh * 0.8f, "MENU", 0xFF8888AA.toInt())
    }

    /** Ambient attract-mode: ghosts chasing a glowing orb on lissajous curves. */
    private fun drawDemo(c: Canvas) {
        val cx = w / 2; val cy = h * 0.55f; val rx = w * 0.38f; val ry = h * 0.3f
        fun lx(tt: Float) = cx + rx * sin(tt * 0.7f)
        fun ly(tt: Float) = cy + ry * sin(tt * 1.1f + 0.6f)
        for (g in 1..4) {
            val lag = g * 1.3f
            for (k in 10 downTo 0) {
                val tt = t - lag - k * 0.05f
                val f = 1f - k / 11f
                fill.shader = null
                fill.color = withAlpha(ECHO_COLOR, (f * (if (k == 0) 200 else 60)).toInt())
                c.drawCircle(lx(tt), ly(tt), pr * (0.4f + 0.6f * f), fill)
            }
            glow(c, lx(t - lag), ly(t - lag), pr * 3f, ECHO_COLOR, 90)
        }
        val pc = skinColor()
        for (k in 14 downTo 1) {
            val tt = t - k * 0.04f
            val f = 1f - k / 15f
            fill.color = withAlpha(pc, (f * 110).toInt())
            c.drawCircle(lx(tt), ly(tt), pr * f * 0.85f, fill)
        }
        glow(c, lx(t), ly(t), pr * 3.6f, pc, 200)
        fill.color = pc; c.drawCircle(lx(t), ly(t), pr, fill)
        fill.color = Color.WHITE; c.drawCircle(lx(t), ly(t), pr * 0.5f, fill)
        dim(c, 120)
    }

    private fun drawTitle(c: Canvas, y: Float) {
        val size = S * 0.17f
        for (k in 3 downTo 1) {
            val off = sin(t * 1.5f - k * 0.5f) * S * 0.012f * k
            text(c, "ECHOLOOP", w / 2 + off, y + k * S * 0.004f, size, ECHO_COLOR, alpha = 70 - k * 15)
        }
        textPaint.shader = LinearGradient(w * 0.2f, 0f, w * 0.8f, 0f, Color.WHITE, skinColor(), Shader.TileMode.CLAMP)
        text(c, "ECHOLOOP", w / 2, y, size, Color.WHITE)
        textPaint.shader = null
        text(c, "OUTRUN YOUR PAST · THEN HUNT IT", w / 2, y + S * 0.075f, S * 0.04f, 0xFF9999BB.toInt())
    }

    private fun drawShards(c: Canvas) {
        text(c, "${store.shards} ◆", w - S * 0.05f, S * 0.1f, S * 0.05f, skinColor(), Paint.Align.RIGHT)
    }

    private fun drawMenu(c: Canvas) {
        drawShards(c)
        val ty = h * 0.19f
        drawTitle(c, ty)
        text(c, "BEST ${store.best}", w / 2, ty + S * 0.16f, S * 0.05f, Color.WHITE)
        drawMissionList(c, ty + S * 0.26f, false)

        val bw = S * 0.7f; val bh = S * 0.14f
        var y = max(h * 0.52f, ty + S * 0.6f)
        button(c, "play", w / 2, y, bw, bh, "PLAY", skinColor())
        y += bh * 1.25f
        val streak = store.liveStreak
        val playedToday = store.lastDaily == Store.today()
        val sub = when {
            playedToday -> "TODAY'S BEST ${store.dailyBest}" + if (streak > 0) " · STREAK $streak 🔥" else ""
            streak > 0 -> "KEEP YOUR $streak-DAY STREAK · +${min(streak + 1, 7) * 10} ◆"
            else -> "NEW EVERY DAY · BONUS ◆"
        }
        button(c, "daily", w / 2, y, bw, bh, "DAILY ECHO", GOLD, sub = sub)
        y += bh * 1.25f
        button(c, "shop", w / 2, y, bw, bh, "SKINS", 0xFFC86BFF.toInt())
        y += bh * 1.2f
        val sbw = bw * 0.47f
        button(c, "sound", w / 2 - bw / 2 + sbw / 2, y, sbw, bh * 0.72f, if (store.sound) "SOUND ON" else "SOUND OFF", 0xFF8888AA.toInt())
        button(c, "music", w / 2 + bw / 2 - sbw / 2, y, sbw, bh * 0.72f, if (store.music) "MUSIC ON" else "MUSIC OFF", 0xFF8888AA.toInt())
        text(c, "ORBS COLLECTED ${store.totalOrbs}  ·  RUNS ${store.runs}", w / 2, h - S * 0.05f, S * 0.03f, 0xFF666688.toInt())
    }

    private fun drawShop(c: Canvas) {
        drawShards(c)
        text(c, "SKINS", w / 2, h * 0.12f, S * 0.1f, Color.WHITE)
        text(c, "EARN ◆ BY PLAYING · MISSIONS PAY BIG", w / 2, h * 0.12f + S * 0.06f, S * 0.032f, 0xFF9999BB.toInt())
        val cols = 2
        val gap = S * 0.04f
        val cw = (w - gap * 3) / cols
        val ch = min(cw * 0.62f, (h * 0.68f - gap * 4) / 4)
        val top = h * 0.2f
        for ((i, s) in SKINS.withIndex()) {
            val col = i % cols; val row = i / cols
            val l = gap + col * (cw + gap)
            val tp = top + row * (ch + gap)
            val r = RectF(l, tp, l + cw, tp + ch)
            btns["skin$i"] = r
            val owned = store.owns(i)
            val equipped = store.skin == i
            val color = if (s.rainbow) rainbow() else s.color
            fill.shader = null
            fill.color = if (pressed == "skin$i") withAlpha(color, 60) else 0xCC0C0C1C.toInt()
            c.drawRoundRect(r, S * 0.03f, S * 0.03f, fill)
            stroke.strokeWidth = if (equipped) S * 0.008f else S * 0.004f
            stroke.color = if (equipped) color else withAlpha(color, if (owned) 140 else 60)
            c.drawRoundRect(r, S * 0.03f, S * 0.03f, stroke)
            val ocx = l + cw * 0.25f; val ocy = tp + ch / 2
            val bob = sin(t * 3 + i) * ch * 0.04f
            glow(c, ocx, ocy + bob, ch * 0.4f, color, if (owned) 200 else 80)
            fill.color = withAlpha(color, if (owned) 255 else 110)
            c.drawCircle(ocx, ocy + bob, ch * 0.14f, fill)
            fill.color = withAlpha(Color.WHITE, if (owned) 255 else 110)
            c.drawCircle(ocx, ocy + bob, ch * 0.07f, fill)
            val tx = l + cw * 0.5f
            text(c, s.name, tx, tp + ch * 0.45f, ch * 0.2f, Color.WHITE, Paint.Align.LEFT, if (owned) 255 else 170)
            val (label, lc) = when {
                equipped -> "EQUIPPED" to color
                owned -> "TAP TO EQUIP" to 0xFF9999BB.toInt()
                store.shards >= s.price -> "${s.price} ◆ · BUY" to GOLD
                else -> "${s.price} ◆" to 0xFF666688.toInt()
            }
            text(c, label, tx, tp + ch * 0.72f, ch * 0.14f, lc, Paint.Align.LEFT)
        }
        button(c, "back", w / 2, h - S * 0.14f, S * 0.5f, S * 0.12f, "BACK", 0xFF8888AA.toInt())
    }
}
