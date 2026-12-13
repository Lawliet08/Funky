package com.funky.neoncoil

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.util.Random
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class Enemy {
    var type = 0
    var x = 0f
    var y = 0f
    var kx = 0f
    var ky = 0f
    var hp = 1f
    var maxHp = 1f
    var r = 16f
    var speed = 100f
    var dmg = 8f
    var xp = 1
    var flash = 0f
    var cd = 0f
    var cd2 = 0f
    var cd3 = 0f
    var bladeCd = 0f
    var venomCd = 0f
    var seed = 0f
    var elite = false
    var asleep = false
    var finalBoss = false
    var alive = false
}

class Shot {
    var x = 0f; var y = 0f; var vx = 0f; var vy = 0f
    var dmg = 0f; var r = 6f; var life = 0f
    var hostile = false; var alive = false
}

class Gem {
    var x = 0f; var y = 0f; var vx = 0f; var vy = 0f; var sp = 0f
    var v = 1; var heal = false; var pulled = false; var alive = false
}

class Mine {
    var x = 0f; var y = 0f; var arm = 0f; var life = 0f; var alive = false
}

class Part {
    var x = 0f; var y = 0f; var vx = 0f; var vy = 0f
    var life = 0f; var max = 1f; var color = 0; var size = 1f
}

class FloatText(val text: String, var x: Float, var y: Float, val color: Int, val size: Float, val max: Float) {
    var life = max
}

class Ring(val x: Float, val y: Float, val r: Float, val color: Int, val max: Float, val width: Float) {
    var life = max
}

class PolyFx(val xs: FloatArray, val ys: FloatArray, val n: Int, val max: Float, val color: Int) {
    var life = max
    var tick = 0f
    val minX: Float
    val maxX: Float
    val minY: Float
    val maxY: Float

    init {
        var a = Float.MAX_VALUE; var b = -Float.MAX_VALUE; var c = Float.MAX_VALUE; var d = -Float.MAX_VALUE
        for (i in 0 until n) {
            a = min(a, xs[i]); b = max(b, xs[i]); c = min(c, ys[i]); d = max(d, ys[i])
        }
        minX = a; maxX = b; minY = c; maxY = d
    }
}

class Bolt(val x1: Float, val y1: Float, val x2: Float, val y2: Float) {
    var life = 0.2f
}

/**
 * One run of NEON COIL. World units: the short side of the screen is 1000 units.
 * The snake's path is a ring buffer of points; closing a loop with your own body
 * ("a coil") crushes every enemy inside it.
 */
class World(
    val demo: Boolean,
    private val store: Store?,
    private val audio: Audio?,
    private val haptics: Haptics?,
) {
    companion object {
        const val SP = 10f
        const val HEAD_R = 20f
        const val BODY_R = 14f
        const val CLOSE_R = 28f
        const val NECK = 32
        const val MIN_AREA = 9000f
        const val CAP = 8192
        const val MASK = CAP - 1
        const val MAXE = 340
        const val CELL = 50f
        const val GW = 84
        const val GH = 120
        const val RUN_TIME = 300f
        const val BOSS1_T = 150f
        const val MAX_LEN = 4500f

        const val DRONE = 0
        const val RUNNER = 1
        const val BRUTE = 2
        const val SPITTER = 3
        const val SPLITTER = 4
        const val BOSS = 5
        val E_COLORS = intArrayOf(
            0xFFFF3B6B.toInt(), 0xFFFFE14D.toInt(), 0xFFFF8A2B.toInt(),
            0xFF5CFF8A.toInt(), 0xFFB36BFF.toInt(), 0xFFFF2A4A.toInt()
        )

        const val SRC_SHOT = 6
        val SRC_NAMES = arrayOf("A DRONE", "A RUNNER", "A BRUTE", "A SPITTER", "A SPLITTER", "THE MAW", "A BULLET")

        fun need(l: Int) = 4f + l * 3f + l * l * 0.4f
    }

    /** Damage taken by source (enemy type or SRC_SHOT) and the source of the killing blow. */
    val dmgBy = FloatArray(7)
    var killedBy = -1

    private val rnd = Random()
    var skin: Skin = SKINS[0]

    var t = 0f
    var time = 0f
    var hx = 0f
    var hy = 0f
    var ang = -PIF / 2f
    private var speed = 380f
    private var turn = 4.4f
    var length = 900f
    private val pxs = FloatArray(CAP)
    private val pys = FloatArray(CAP)
    private var pathN = 0

    var hp = 100f
    var maxHp = 100f
    private var baseHp = 100f
    private var invuln = 0f
    var level = 1
    var xp = 0f
    var xpNeed = need(1)
    var pendingLevels = 0
    var kills = 0
    var bestCoil = 0
    var coils = 0
    var bossesKilled = 0
    var dead = false
    var deadT = 0f
    var victory = false
    var victoryT = 0f
    var revived = false
    var rerolls = 0
    val ups = IntArray(Up.COUNT)
    var steering = false
    var steerAng = 0f

    private var pSpeed = 1f
    private var pMag = 1f
    private var pXp = 1f
    private var pCoil = 1f

    var boss: Enemy? = null
    var bossName = ""
    var banner = ""
    var bannerSub = ""
    var bannerColor = Color.WHITE
    var bannerT = 0f
    var hurtFlash = 0f
    var camX = 0f
    var camY = 0f
    var halfW = 500f
    var halfH = 1000f
    private var shakeAmt = 0f
    private var shX = 0f
    private var shY = 0f
    private var freeze = 0f
    private var loopCd = 0f
    /** Path index where the last coil closed: a new coil must be made of body laid down after it. */
    private var coilMark = 0
    /** First few runs: introduce each dangerous enemy with a banner the first time it shows up. */
    private val introBanners = !demo && (store?.runs ?: 0) < 3
    private var seenTypes = 0
    private var aliveCount = 0
    private var spawnAcc = 0f
    private var nextSwarm = 0
    private val swarmTimes = floatArrayOf(45f, 105f, 195f, 250f)
    private var boss1Spawned = false
    private var bossWarned = false
    private var finalWarned = false
    private var finalSpawned = false
    private var eliteT = 40f
    private var sparkCd = 0.5f
    private var mineCd = 1f
    private var gemStreak = 0
    private var gemStreakT = 0f
    var tutorial = false
        private set
    private var demoT = 0f
    private var demoDir = 1f
    private var demoStraight = false
    private var demoSpawn = 0f
    private var freeSlot = 0
    private var freeGem = 0
    private var partIdx = 0
    private var bite = 0f
    private var rpx = 0f
    private var rpy = 0f

    val es = Array(MAXE) { Enemy() }
    private val shots = Array(320) { Shot() }
    private val gems = Array(600) { Gem() }
    private val mines = Array(24) { Mine() }
    private val parts = Array(900) { Part() }
    private val texts = ArrayList<FloatText>()
    private val rings = ArrayList<Ring>()
    private val flashes = ArrayList<PolyFx>()
    private val zones = ArrayList<PolyFx>()
    private val bolts = ArrayList<Bolt>()
    private val splitQ = FloatArray(90)
    private var splitN = 0

    private val bHead = IntArray(GW * GH)
    private val bNext = IntArray(CAP)
    private val eHead = IntArray(GW * GH)
    private val eNext = IntArray(MAXE)
    private var gx0 = 0f
    private var gy0 = 0f

    private val polyX = FloatArray(CAP + 2)
    private val polyY = FloatArray(CAP + 2)
    private val killX = FloatArray(80)
    private val killY = FloatArray(80)

    // drawing
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); textAlign = Paint.Align.CENTER
    }
    private val textStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); textAlign = Paint.Align.CENTER
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; color = 0xE0000000.toInt()
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowCache = HashMap<Int, Shader>()
    private val path = Path()
    private val path2 = Path()
    private val rect = RectF()
    private val triPath = Path().apply { moveTo(1.1f, 0f); lineTo(-0.75f, 0.8f); lineTo(-0.75f, -0.8f); close() }
    private val sqPath = Path().apply { addRect(-0.82f, -0.82f, 0.82f, 0.82f, Path.Direction.CW) }
    private val diaPath = Path().apply { moveTo(0f, -1.1f); lineTo(0.85f, 0f); lineTo(0f, 1.1f); lineTo(-0.85f, 0f); close() }
    private val hexPath = Path().apply {
        for (k in 0 until 6) {
            val a = k * TAU / 6
            if (k == 0) moveTo(cos(a), sin(a)) else lineTo(cos(a), sin(a))
        }
        close()
    }
    private val spikePath = Path().apply { moveTo(0.82f, -0.16f); lineTo(1.3f, 0f); lineTo(0.82f, 0.16f); close() }

    init {
        val st = store
        if (st != null && !demo) {
            baseHp = 100f + 10f * st.perk(Perk.HEALTH)
            pSpeed = 1f + 0.04f * st.perk(Perk.SPEED)
            pMag = 1f + 0.12f * st.perk(Perk.MAGNET)
            pXp = 1f + 0.08f * st.perk(Perk.XP)
            pCoil = 1f + 0.15f * st.perk(Perk.COIL)
            length = 900f * (1f + 0.12f * st.perk(Perk.LENGTH))
            rerolls = st.perk(Perk.REROLL)
        }
        ups[Up.SPARK] = 1
        if (demo) { ups[Up.SPARK] = 2; ups[Up.BLADES] = 1; length = 1400f }
        maxHp = baseHp
        recalc()
        hp = maxHp
        val n = (length / SP).toInt() + 2
        for (k in n downTo 1) addPoint(hx - cos(ang) * k * SP, hy - sin(ang) * k * SP)
        addPoint(hx, hy)
        camX = hx; camY = hy
        if (!demo && (store?.runs ?: 0) < 3) spawnTutorial()
    }

    fun setView(hw: Float, hh: Float) { halfW = hw; halfH = hh }

    private fun recalc() {
        val sw = 1f + 0.1f * ups[Up.SWIFT]
        speed = 380f * sw * pSpeed
        turn = 4.4f * sw * pSpeed
        val newMax = baseHp + 25f * ups[Up.VITAL]
        if (newMax > maxHp) hp += newMax - maxHp
        maxHp = newMax
        hp = min(hp, maxHp)
    }

    private fun addPoint(x: Float, y: Float) {
        val i = pathN and MASK
        pxs[i] = x; pys[i] = y
        pathN++
    }

    private fun bodyCount() = min(pathN, (length / SP).toInt() + 1)
    private fun coilDamage() = 50f * (1f + 0.07f * (level - 1)) * pCoil

    // =====================================================================
    // update
    // =====================================================================

    fun update(dt: Float) {
        t += dt
        bannerT -= dt
        bite = max(0f, bite - dt)
        hurtFlash = max(0f, hurtFlash - dt * 2.5f)
        if (freeze > 0f) { freeze -= dt; updateFx(dt * 0.15f); return }
        updateFx(dt)
        if (dead) { deadT += dt; return }
        if (victory) {
            victoryT += dt
            steer(dt)
            buildEnemyGrid()
            updateGems(dt)
            moveCamera(dt)
            return
        }
        time += dt
        invuln = max(0f, invuln - dt)
        if (ups[Up.REGEN] > 0) hp = min(maxHp, hp + ups[Up.REGEN] * dt)
        if (demo) demoSteer(dt)
        steer(dt)
        buildBodyGrid()
        checkCoil()
        updateSpawns(dt)
        updateEnemies(dt)
        buildEnemyGrid()
        updateWeapons(dt)
        updateShots(dt)
        updateZones(dt)
        updateGems(dt)
        flushSplits()
        moveCamera(dt)
    }

    private fun demoSteer(dt: Float) {
        demoT -= dt
        if (demoT <= 0f) {
            demoT = 1.3f + rnd.nextFloat() * 1.8f
            demoDir = if (rnd.nextBoolean()) 1f else -1f
            demoStraight = rnd.nextFloat() < 0.25f
        }
        if (hypot(hx, hy) > 520f) { steering = true; steerAng = atan2(-hy, -hx) }
        else if (demoStraight) steering = false
        else { steering = true; steerAng = ang + demoDir * 1.3f }
    }

    private fun steer(dt: Float) {
        if (steering) {
            var d = steerAng - ang
            while (d > PIF) d -= TAU
            while (d < -PIF) d += TAU
            val mt = turn * dt
            ang += d.coerceIn(-mt, mt)
            if (ang > PIF) ang -= TAU else if (ang < -PIF) ang += TAU
        }
        hx += cos(ang) * speed * dt
        hy += sin(ang) * speed * dt
        val li = (pathN - 1) and MASK
        val dx = hx - pxs[li]; val dy = hy - pys[li]
        if (dx * dx + dy * dy >= SP * SP) addPoint(hx, hy)
        loopCd -= speed * dt
    }

    private fun moveCamera(dt: Float) {
        val lx = hx + cos(ang) * 90f
        val ly = hy + sin(ang) * 90f
        val k = 1f - exp(-dt * 6f)
        camX += (lx - camX) * k
        camY += (ly - camY) * k
    }

    // ------------------------- grids -------------------------

    private fun cx(x: Float) = ((x - gx0) / CELL).toInt().coerceIn(0, GW - 1)
    private fun cy(y: Float) = ((y - gy0) / CELL).toInt().coerceIn(0, GH - 1)

    private fun buildBodyGrid() {
        gx0 = camX - GW * CELL / 2f
        gy0 = camY - GH * CELL / 2f
        bHead.fill(-1)
        val nb = bodyCount()
        for (k in pathN - nb until pathN - 2) {
            val i = k and MASK
            val c = cy(pys[i]) * GW + cx(pxs[i])
            bNext[i] = bHead[c]
            bHead[c] = k
        }
    }

    private fun buildEnemyGrid() {
        eHead.fill(-1)
        for (i in 0 until MAXE) {
            val e = es[i]
            if (!e.alive || e.type == BOSS) continue
            val c = cy(e.y) * GW + cx(e.x)
            eNext[i] = eHead[c]
            eHead[c] = i
        }
    }

    private inline fun forBody(x: Float, y: Float, r: Float, f: (Int) -> Unit) {
        val x0 = cx(x - r); val x1 = cx(x + r); val y0 = cy(y - r); val y1 = cy(y + r)
        for (gy in y0..y1) for (gx in x0..x1) {
            var k = bHead[gy * GW + gx]
            while (k != -1) {
                val i = k and MASK
                f(i)
                k = bNext[i]
            }
        }
    }

    private inline fun forEnemies(x: Float, y: Float, r: Float, f: (Enemy) -> Unit) {
        val x0 = cx(x - r); val x1 = cx(x + r); val y0 = cy(y - r); val y1 = cy(y + r)
        for (gy in y0..y1) for (gx in x0..x1) {
            var j = eHead[gy * GW + gx]
            while (j != -1) {
                f(es[j])
                j = eNext[j]
            }
        }
        val b = boss
        if (b != null && b.alive) f(b)
    }

    // ------------------------- coils -------------------------

    private fun checkCoil() {
        if (loopCd > 0f) return
        val nb = bodyCount()
        val oldest = max(pathN - nb, coilMark)
        val newest = pathN - 1 - NECK
        if (newest <= oldest) return
        var best = -1
        var bd = CLOSE_R * CLOSE_R
        for (k in oldest..newest) {
            val i = k and MASK
            val dx = pxs[i] - hx; val dy = pys[i] - hy
            val d2 = dx * dx + dy * dy
            if (d2 < bd) { bd = d2; best = k }
        }
        if (best < 0) return
        var n = 0
        for (k in best until pathN) {
            val i = k and MASK
            polyX[n] = pxs[i]; polyY[n] = pys[i]; n++
        }
        polyX[n] = hx; polyY[n] = hy; n++
        var a = 0f
        for (j in 0 until n) {
            val j2 = if (j + 1 == n) 0 else j + 1
            a += polyX[j] * polyY[j2] - polyX[j2] * polyY[j]
        }
        a = abs(a) * 0.5f
        loopCd = 60f
        if (a < MIN_AREA) return
        coilMark = pathN
        resolveCoil(n, a)
    }

    private fun inside(x: Float, y: Float, xs: FloatArray, ys: FloatArray, n: Int): Boolean {
        var c = false
        var j = n - 1
        for (i in 0 until n) {
            val yi = ys[i]; val yj = ys[j]
            if ((yi > y) != (yj > y)) {
                val xi = xs[i]; val xj = xs[j]
                if (x < (xj - xi) * (y - yi) / (yj - yi) + xi) c = !c
            }
            j = i
        }
        return c
    }

    private fun resolveCoil(n: Int, area: Float) {
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var sx = 0f; var sy = 0f
        for (j in 0 until n) {
            val x = polyX[j]; val y = polyY[j]
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            sx += x; sy += y
        }
        val ccx = sx / n; val ccy = sy / n
        val dmg = coilDamage()
        var killed = 0; var hits = 0; var nk = 0
        for (e in es) {
            if (!e.alive) continue
            if (e.x < minX || e.x > maxX || e.y < minY || e.y > maxY) continue
            if (!inside(e.x, e.y, polyX, polyY, n)) continue
            hits++
            val ex = e.x; val ey = e.y
            val d = if (e.type == BOSS) e.maxHp * 0.12f + dmg else dmg
            if (hurt(e, d, true)) {
                killed++
                if (nk < killX.size) { killX[nk] = ex; killY[nk] = ey; nk++ }
            } else if (e.type == BOSS) {
                text(e.x, e.y - e.r - 30f, "-${d.toInt()}", GOLD, 54f, 1f)
            }
        }
        var gemsIn = 0
        for (g in gems) {
            if (!g.alive || g.pulled) continue
            if (g.x < minX || g.x > maxX || g.y < minY || g.y > maxY) continue
            if (inside(g.x, g.y, polyX, polyY, n)) { g.pulled = true; gemsIn++ }
        }
        val nova = ups[Up.NOVA]
        if (nova > 0) {
            val rr = sqrt(area / PIF) + 70f + 40f * nova
            val nd = dmg * (0.4f + 0.15f * nova)
            for (e in es) {
                if (!e.alive) continue
                val dx = e.x - ccx; val dy = e.y - ccy
                val d2 = dx * dx + dy * dy
                if (d2 < rr * rr) {
                    val d = sqrt(d2).coerceAtLeast(1f)
                    if (e.type != BOSS) { e.kx += dx / d * 500f; e.ky += dy / d * 500f }
                    hurt(e, nd, true)
                }
            }
            rings.add(Ring(ccx, ccy, rr, Up.COLORS[Up.NOVA], 0.45f, 18f))
        }
        if (hits == 0 && gemsIn == 0) {
            if (nova > 0) audio?.play("boom", 0.35f, 1.4f, 120)
            return
        }
        coils++
        if (ups[Up.INFERNO] > 0 && hits > 0) {
            if (zones.size >= 4) zones.removeAt(0)
            zones.add(PolyFx(polyX.copyOf(n), polyY.copyOf(n), n, 1.6f + 0.6f * ups[Up.INFERNO], Up.COLORS[Up.INFERNO]))
        }
        if (ups[Up.CHAIN] > 0 && nk > 0) chain(nk)
        if (flashes.size >= 4) flashes.removeAt(0)
        flashes.add(PolyFx(polyX.copyOf(n), polyY.copyOf(n), n, 0.55f, skin.colorAt(0f, t)))
        rings.add(Ring(ccx, ccy, sqrt(area / PIF) * 1.15f, Color.WHITE, 0.35f, 10f))
        if (killed > 0) {
            bestCoil = max(bestCoil, killed)
            val col = when {
                killed >= 50 -> 0xFFFF4DD2.toInt()
                killed >= 25 -> GOLD
                killed >= 10 -> 0xFF4DE8FF.toInt()
                else -> Color.WHITE
            }
            text(ccx, ccy, "COIL ×$killed", col, 58f + min(killed, 40) * 1.3f, 1.2f)
            val label = when {
                killed >= 50 -> "OMEGA COIL!"
                killed >= 25 -> "ULTRA COIL!"
                killed >= 10 -> "MEGA COIL!"
                else -> null
            }
            if (label != null) text(ccx, ccy + 72f, label, col, 46f, 1.2f)
            shake(min(42f, 8f + killed * 0.9f))
            if (killed >= 12) freeze = min(0.13f, 0.04f + killed * 0.002f)
            burst(ccx, ccy, col, min(60, 10 + killed), 500f)
            audio?.play("coil", 0.95f, max(0.6f, 1.2f - killed * 0.012f))
            haptics?.buzz(min(140L, 25L + killed * 4L), 230)
            if (tutorial && coils == 1) showBanner("NICE COIL!", "LOOPS CRUSH EVERYTHING INSIDE", skin.colorAt(0f, t))
        } else {
            audio?.play("coil", 0.45f, 1.5f)
        }
    }

    private fun chain(nk: Int) {
        val lvl = ups[Up.CHAIN]
        val dmg = 20f + 12f * lvl
        var zaps = 0
        for (k in 0 until nk) {
            var x = killX[k]; var y = killY[k]
            for (j in 0 until lvl) {
                var best: Enemy? = null
                var bd = 250f * 250f
                for (e in es) {
                    if (!e.alive) continue
                    val dx = e.x - x; val dy = e.y - y
                    val d2 = dx * dx + dy * dy
                    if (d2 < bd && d2 > 4f) { bd = d2; best = e }
                }
                val b = best ?: break
                if (bolts.size < 60) bolts.add(Bolt(x, y, b.x, b.y))
                val nx = b.x; val ny = b.y
                hurt(b, dmg, true)
                x = nx; y = ny
                zaps++
            }
            if (zaps > 50) break
        }
        if (zaps > 0) audio?.play("zap", 0.6f, 1f, 60)
    }

    // ------------------------- damage -------------------------

    private fun hurt(e: Enemy, d: Float, quiet: Boolean = false): Boolean {
        if (!e.alive) return false
        e.hp -= d
        e.flash = 0.1f
        e.asleep = false
        if (!quiet && d >= 14f) text(e.x, e.y - e.r - 6f, d.toInt().toString(), Color.WHITE, 26f, 0.6f)
        if (e.hp <= 0f) { kill(e); return true }
        return false
    }

    private fun kill(e: Enemy) {
        e.alive = false
        if (e.type == BOSS) { onBossDead(e); return }
        kills++
        val col = E_COLORS[e.type]
        burst(e.x, e.y, col, if (e.type == BRUTE || e.elite) 20 else 9, 280f)
        dropGem(e.x, e.y, e.xp)
        if (e.elite) {
            for (k in 0 until 6) dropGem(e.x + rnd.nextFloat() * 60f - 30f, e.y + rnd.nextFloat() * 60f - 30f, 4)
            dropHeal(e.x, e.y)
            text(e.x, e.y - 50f, "ELITE DOWN", GOLD, 40f, 1f)
        } else if (rnd.nextFloat() < 0.006f) dropHeal(e.x, e.y)
        if (e.type == SPLITTER && splitN + 3 <= splitQ.size / 3) {
            for (k in 0 until 3) {
                val a = k * TAU / 3 + rnd.nextFloat()
                splitQ[splitN * 3] = e.x + cos(a) * 22f
                splitQ[splitN * 3 + 1] = e.y + sin(a) * 22f
                splitQ[splitN * 3 + 2] = 0f
                splitN++
            }
        }
        audio?.play("kill", 0.45f, 0.8f + rnd.nextFloat() * 0.5f, 30)
    }

    private fun flushSplits() {
        for (k in 0 until splitN) spawn(DRONE, splitQ[k * 3], splitQ[k * 3 + 1], mini = true)
        splitN = 0
    }

    private fun damagePlayer(d: Float, src: Int) {
        if (demo || invuln > 0f || dead || victory) return
        hp -= d
        dmgBy[src] += d
        if (hp <= 0f) killedBy = src
        invuln = 0.7f
        hurtFlash = 1f
        shake(16f)
        text(hx, hy - 50f, "-${d.toInt()}", 0xFFFF3B3B.toInt(), 34f, 0.8f)
        audio?.play("hurt", 0.9f)
        haptics?.buzz(60, 200)
        if (hp <= 0f) die()
    }

    private fun die() {
        hp = 0f
        dead = true
        deadT = 0f
        burst(hx, hy, skin.colorAt(0f, t), 90, 650f)
        val nb = bodyCount()
        var k = pathN - nb
        while (k < pathN) { val i = k and MASK; burst(pxs[i], pys[i], skin.colorAt((pathN - k).toFloat() / nb, t), 2, 200f); k += 8 }
        shake(34f)
        audio?.play("death")
        haptics?.buzz(300, 255)
    }

    private fun onBossDead(e: Enemy) {
        bossesKilled++
        boss = null
        burst(e.x, e.y, E_COLORS[BOSS], 120, 900f)
        burst(e.x, e.y, Color.WHITE, 60, 600f)
        rings.add(Ring(e.x, e.y, 500f, E_COLORS[BOSS], 0.7f, 30f))
        rings.add(Ring(e.x, e.y, 300f, Color.WHITE, 0.5f, 20f))
        shake(45f)
        freeze = 0.18f
        for (k in 0 until 16) dropGem(e.x + rnd.nextFloat() * 200f - 100f, e.y + rnd.nextFloat() * 200f - 100f, 6)
        dropHeal(e.x - 40f, e.y); dropHeal(e.x + 40f, e.y)
        audio?.play("boom", 1f, 0.7f)
        audio?.musicRate(1f)
        haptics?.buzz(350, 255)
        if (e.finalBoss) {
            victory = true
            victoryT = 0f
            for (o in es) if (o.alive) { o.alive = false; burst(o.x, o.y, E_COLORS[o.type], 6, 300f) }
            for (s in shots) s.alive = false
            showBanner("VICTORY!", "THE ELDER MAW IS DEAD", GOLD)
            audio?.play("win")
        } else {
            showBanner("BOSS DEFEATED", "+GEMS · +HEALTH", GOLD)
        }
    }

    private fun shake(a: Float) { shakeAmt = max(shakeAmt, a) }

    private fun showBanner(text: String, sub: String, color: Int) {
        banner = text; bannerSub = sub; bannerColor = color; bannerT = 2f
    }

    // ------------------------- level ups -------------------------

    fun rollChoices(out: IntArray) {
        val avail = (0 until Up.COUNT).filter { ups[it] < Up.MAX }.toMutableList()
        avail.shuffle(rnd)
        // early on, make sure at least one option is a weapon or coil power
        if (level <= 6 && avail.size >= 3 && avail.take(3).all { Up.KIND[it] == 2 }) {
            val idx = avail.indexOfFirst { Up.KIND[it] != 2 }
            if (idx >= 0) { val v = avail.removeAt(idx); avail.add(0, v) }
        }
        for (k in 0 until 3) out[k] = if (k < avail.size) avail[k] else Up.HEAL
    }

    fun applyUp(id: Int) {
        if (id == Up.HEAL) { hp = min(maxHp, hp + 40f); return }
        ups[id] = min(Up.MAX, ups[id] + 1)
        recalc()
    }

    fun revive() {
        dead = false
        killedBy = -1
        revived = true
        hp = maxHp * 0.6f
        invuln = 2.5f
        for (e in es) {
            if (!e.alive || e.type == BOSS) continue
            if (hypot(e.x - hx, e.y - hy) < 520f) hurt(e, 99999f, true)
        }
        for (s in shots) if (s.hostile) s.alive = false
        rings.add(Ring(hx, hy, 520f, GOLD, 0.6f, 24f))
        showBanner("SECOND SKIN", "BACK IN THE FIGHT", GOLD)
        audio?.play("level")
    }

    // ------------------------- spawning -------------------------

    private fun ringPoint() {
        val a = if (rnd.nextFloat() < 0.45f) ang + (rnd.nextFloat() - 0.5f) * 2.1f else rnd.nextFloat() * TAU
        val ca = cos(a); val sa = sin(a)
        val dx = if (abs(ca) > 1e-3f) (halfW + 90f) / abs(ca) else 1e9f
        val dy = if (abs(sa) > 1e-3f) (halfH + 90f) / abs(sa) else 1e9f
        val d = min(dx, dy) + rnd.nextFloat() * 80f
        rpx = camX + ca * d
        rpy = camY + sa * d
    }

    private fun setStats(e: Enemy, r: Float, sp: Float, hp: Float, dmg: Float, xp: Int) {
        e.r = r; e.speed = sp; e.hp = hp; e.dmg = dmg; e.xp = xp
    }

    private fun spawn(type: Int, x: Float, y: Float, mini: Boolean = false): Enemy? {
        var tries = 0
        while (tries < MAXE) {
            val i = freeSlot
            freeSlot = (freeSlot + 1) % MAXE
            tries++
            val e = es[i]
            if (e.alive) continue
            e.type = type; e.x = x; e.y = y; e.kx = 0f; e.ky = 0f
            e.flash = 0f; e.cd = 1f + rnd.nextFloat() * 2f; e.cd2 = 4f; e.cd3 = 2f
            e.bladeCd = 0f; e.venomCd = 0f; e.seed = rnd.nextFloat() * 10f
            e.elite = false; e.asleep = false; e.finalBoss = false
            when (type) {
                DRONE -> if (mini) setStats(e, 11f, 150f, 5f, 5f, 1) else setStats(e, 16f, 115f, 10f, 8f, 1)
                RUNNER -> setStats(e, 12f, 215f, 7f, 6f, 1)
                BRUTE -> setStats(e, 32f, 72f, 70f, 18f, 5)
                SPITTER -> setStats(e, 18f, 105f, 22f, 8f, 2)
                SPLITTER -> setStats(e, 24f, 90f, 32f, 10f, 2)
                else -> setStats(e, 95f, 70f, 3400f, 25f, 0)
            }
            if (type != BOSS) {
                e.speed *= 0.9f + rnd.nextFloat() * 0.2f
                e.hp *= 1f + time / 90f
            }
            e.maxHp = e.hp
            e.alive = true
            return e
        }
        return null
    }

    private fun pickType(): Int {
        val wDrone = 10f
        val wRunner = if (time > 30f) 3f + time / 60f else 0f
        val wBrute = if (time > 20f) 1f + time / 100f else 0f
        val wSpit = if (time > 50f) 1.5f + time / 150f else 0f
        val wSplit = if (time > 90f) 2f else 0f
        var r = rnd.nextFloat() * (wDrone + wRunner + wBrute + wSpit + wSplit)
        r -= wDrone; if (r < 0f) return DRONE
        r -= wRunner; if (r < 0f) return RUNNER
        r -= wBrute; if (r < 0f) return BRUTE
        r -= wSpit; if (r < 0f) return SPITTER
        return SPLITTER
    }

    private fun spawnGroup() {
        val type = pickType()
        if (introBanners && type >= BRUTE && (seenTypes and (1 shl type)) == 0) {
            seenTypes = seenTypes or (1 shl type)
            when (type) {
                BRUTE -> showBanner("BRUTE", "TOO BIG TO EAT · LOOP IT", E_COLORS[BRUTE])
                SPITTER -> showBanner("SPITTER", "YOUR BODY BLOCKS ITS SHOTS", E_COLORS[SPITTER])
                SPLITTER -> showBanner("SPLITTER", "POPS INTO MINIS", E_COLORS[SPLITTER])
            }
        }
        ringPoint()
        val n = when (type) {
            DRONE -> 2 + rnd.nextInt(3) + (time / 90f).toInt()
            RUNNER -> 2 + rnd.nextInt(3)
            else -> 1 + if (time > 180f) rnd.nextInt(2) else 0
        }
        repeat(n) { spawn(type, rpx + rnd.nextGaussian().toFloat() * 45f, rpy + rnd.nextGaussian().toFloat() * 45f) }
    }

    private fun updateSpawns(dt: Float) {
        if (demo) {
            demoSpawn -= dt
            if (demoSpawn <= 0f) {
                demoSpawn = 0.5f
                if (aliveCount < 70) {
                    ringPoint()
                    val type = if (rnd.nextFloat() < 0.75f) DRONE else if (rnd.nextBoolean()) RUNNER else SPLITTER
                    repeat(3) { spawn(type, rpx + rnd.nextGaussian().toFloat() * 40f, rpy + rnd.nextGaussian().toFloat() * 40f) }
                }
            }
            return
        }
        if (nextSwarm < swarmTimes.size && time >= swarmTimes[nextSwarm]) { swarm(); nextSwarm++ }
        if (!bossWarned && time >= BOSS1_T - 4f) { bossWarned = true; showBanner("BOSS INCOMING", "THE MAW AWAKENS", E_COLORS[BOSS]); audio?.play("horn") }
        if (!boss1Spawned && time >= BOSS1_T) { boss1Spawned = true; spawnBoss(false) }
        if (!finalWarned && time >= RUN_TIME - 4f) { finalWarned = true; showBanner("FINAL BOSS", "THE ELDER MAW", E_COLORS[BOSS]); audio?.play("horn") }
        if (!finalSpawned && time >= RUN_TIME) { finalSpawned = true; spawnBoss(true) }
        if (time >= eliteT) { eliteT += 40f; spawnElite() }

        var rate = min(5f, 0.45f + time * 0.016f)
        if (boss?.alive == true) rate *= 0.45f
        if (tutorial && time < 4f) rate = 0f
        spawnAcc += rate * dt
        while (spawnAcc >= 1f) {
            spawnAcc -= 1f
            if (aliveCount < MAXE - 40) spawnGroup()
        }
    }

    private fun swarm() {
        val n = 26 + (time / 8f).toInt()
        val rr = 560f
        for (k in 0 until n) {
            val a = k * TAU / n
            spawn(if (time > 150f && k % 3 == 0) RUNNER else DRONE, hx + cos(a) * rr, hy + sin(a) * rr)
        }
        showBanner("SWARM!", "COIL THEM UP", E_COLORS[DRONE])
        audio?.play("horn", 0.6f, 1.4f)
    }

    private fun spawnElite() {
        ringPoint()
        val e = spawn(BRUTE, rpx, rpy) ?: return
        if (introBanners && (seenTypes and (1 shl 8)) == 0) {
            seenTypes = seenTypes or (1 shl 8)
            showBanner("ELITE", "GOLD RING · DROPS TREASURE", GOLD)
        }
        e.elite = true
        e.r = 40f
        e.hp *= 3f; e.maxHp = e.hp
        e.xp = 10
    }

    private fun spawnBoss(final: Boolean) {
        ringPoint()
        val e = spawn(BOSS, rpx, rpy) ?: return
        e.finalBoss = final
        if (final) { e.r = 120f; e.hp = 7500f; e.maxHp = 7500f; e.speed = 80f; e.dmg = 30f }
        boss = e
        bossName = if (final) "ELDER MAW" else "THE MAW"
        audio?.musicRate(1.06f)
        shake(20f)
    }

    private fun spawnTutorial() {
        tutorial = true
        val tx = 250f; val ty = -560f
        for (k in 0 until 9) {
            val a = rnd.nextFloat() * TAU
            val r = sqrt(rnd.nextFloat()) * 55f
            spawn(DRONE, tx + cos(a) * r, ty + sin(a) * r)?.asleep = true
        }
    }

    private fun relocate(e: Enemy) {
        ringPoint()
        e.x = rpx; e.y = rpy; e.kx = 0f; e.ky = 0f
    }

    // ------------------------- enemies -------------------------

    private fun updateEnemies(dt: Float) {
        buildEnemyGrid()
        var count = 0
        val farR = sqrt(halfW * halfW + halfH * halfH) + 650f
        val farR2 = farR * farR
        for (i in 0 until MAXE) {
            val e = es[i]
            if (!e.alive) continue
            val isBoss = e.type == BOSS
            if (!isBoss) count++
            e.flash -= dt; e.bladeCd -= dt; e.venomCd -= dt
            if (e.asleep && time > 12f) e.asleep = false
            val dx = hx - e.x; val dy = hy - e.y
            val d = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
            val nx = dx / d; val ny = dy / d
            var vx = 0f; var vy = 0f
            if (!e.asleep) {
                when (e.type) {
                    RUNNER -> {
                        val wig = sin(t * 7f + e.seed) * 0.45f
                        vx = (nx - ny * wig) * e.speed; vy = (ny + nx * wig) * e.speed
                    }
                    SPITTER -> {
                        val want = 360f
                        val s = if (d > want + 50f) 1f else if (d < want - 50f) -1f else 0f
                        vx = (nx * s - ny * 0.5f) * e.speed; vy = (ny * s + nx * 0.5f) * e.speed
                        e.cd -= dt
                        if (e.cd <= 0f && d < 760f) {
                            e.cd = 2.6f
                            enemyShot(e.x, e.y, nx * 300f, ny * 300f, 10f, 9f)
                            e.flash = 0.08f
                        }
                    }
                    BOSS -> { bossAI(e, dt, nx, ny); vx = nx * e.speed; vy = ny * e.speed }
                    else -> { vx = nx * e.speed; vy = ny * e.speed }
                }
            } else {
                vx = sin(t * 2f + e.seed) * 12f; vy = cos(t * 1.7f + e.seed) * 12f
            }
            e.x += (vx + e.kx) * dt; e.y += (vy + e.ky) * dt
            e.kx *= 0.9f; e.ky *= 0.9f
            if (!isBoss) {
                val fx = e.x - camX; val fy = e.y - camY
                if (fx * fx + fy * fy > farR2) { relocate(e); continue }
                separate(e, i)
                bodyPush(e)
                if (!e.alive) continue
            }
            val hdx = e.x - hx; val hdy = e.y - hy
            val rr = e.r + HEAD_R
            if (hdx * hdx + hdy * hdy < rr * rr) {
                if (demo) { if (!isBoss) hurt(e, 9999f, true); continue }
                if (e.type == DRONE || e.type == RUNNER) {
                    // the head eats small fry whole; only the big ones hurt
                    val bx = e.x; val by = e.y
                    hurt(e, 9999f, true)
                    burst(bx, by, Color.WHITE, 5, 220f)
                    bite = 0.12f
                    audio?.play("kill", 0.6f, 1.35f, 40)
                    continue
                }
                damagePlayer(e.dmg, e.type)
                if (!isBoss) {
                    val hd = sqrt(hdx * hdx + hdy * hdy).coerceAtLeast(1f)
                    e.kx += hdx / hd * 420f; e.ky += hdy / hd * 420f
                }
            }
        }
        aliveCount = count
    }

    private fun separate(e: Enemy, idx: Int) {
        val r = e.r + 34f
        val x0 = cx(e.x - r); val x1 = cx(e.x + r); val y0 = cy(e.y - r); val y1 = cy(e.y + r)
        for (gy in y0..y1) for (gx in x0..x1) {
            var j = eHead[gy * GW + gx]
            while (j != -1) {
                if (j != idx) {
                    val o = es[j]
                    if (o.alive) {
                        val dx = e.x - o.x; val dy = e.y - o.y
                        val rr = e.r + o.r
                        val d2 = dx * dx + dy * dy
                        if (d2 < rr * rr && d2 > 0.0001f) {
                            val d = sqrt(d2)
                            val push = (rr - d) * 0.35f
                            e.x += dx / d * push; e.y += dy / d * push
                        }
                    }
                }
                j = eNext[j]
            }
        }
    }

    private fun bodyPush(e: Enemy) {
        val rr = e.r + BODY_R
        val venom = ups[Up.VENOM]
        var touched = false
        forBody(e.x, e.y, rr) { i ->
            val dx = e.x - pxs[i]; val dy = e.y - pys[i]
            val d2 = dx * dx + dy * dy
            if (d2 < rr * rr) {
                val d = sqrt(d2).coerceAtLeast(0.01f)
                val push = rr - d
                e.x += dx / d * push; e.y += dy / d * push
                touched = true
            }
        }
        if (touched && venom > 0 && e.venomCd <= 0f) {
            e.venomCd = 0.25f
            hurt(e, (4f + 4f * venom) * (1f + 0.6f * (venom - 1)) * 0.5f, true)
            if (rnd.nextFloat() < 0.3f) burst(e.x, e.y, Up.COLORS[Up.VENOM], 2, 80f)
        }
    }

    private fun bossAI(e: Enemy, dt: Float, nx: Float, ny: Float) {
        e.cd -= dt; e.cd2 -= dt; e.cd3 -= dt; e.seed += dt
        if (e.cd <= 0f) {
            e.cd = if (e.finalBoss) 2.4f else 3.1f
            val n = if (e.finalBoss) 22 else 14
            val off = e.seed * 0.9f
            for (k in 0 until n) {
                val a = off + k * TAU / n
                enemyShot(e.x + cos(a) * e.r * 0.8f, e.y + sin(a) * e.r * 0.8f, cos(a) * 230f, sin(a) * 230f, 12f, 11f)
            }
            audio?.play("boom", 0.35f, 1.6f)
        }
        if (e.cd2 <= 0f) {
            e.cd2 = if (e.finalBoss) 5f else 6.5f
            for (k in 0 until 6) {
                val a = k * TAU / 6 + e.seed
                spawn(if (e.finalBoss && k % 2 == 0) RUNNER else DRONE, e.x + cos(a) * (e.r + 40f), e.y + sin(a) * (e.r + 40f))
            }
        }
        if (e.finalBoss && e.cd3 <= 0f) {
            e.cd3 = 2.2f
            val base = atan2(ny, nx)
            for (k in -1..1) {
                val a = base + k * 0.22f
                enemyShot(e.x, e.y, cos(a) * 320f, sin(a) * 320f, 14f, 10f)
            }
        }
    }

    // ------------------------- weapons -------------------------

    private fun nearest(x: Float, y: Float, r: Float): Enemy? {
        var best: Enemy? = null
        var bd = r * r
        for (e in es) {
            if (!e.alive) continue
            val dx = e.x - x; val dy = e.y - y
            val d2 = dx * dx + dy * dy
            if (d2 < bd) { bd = d2; best = e }
        }
        return best
    }

    private fun podIndex(p: Int, count: Int): Int {
        val nb = bodyCount()
        return (pathN - 1 - ((p + 1) * nb / (count + 1))) and MASK
    }

    private fun shoot(x: Float, y: Float, vx: Float, vy: Float, dmg: Float, r: Float, hostile: Boolean, life: Float) {
        for (s in shots) {
            if (s.alive) continue
            s.x = x; s.y = y; s.vx = vx; s.vy = vy; s.dmg = dmg; s.r = r
            s.hostile = hostile; s.life = life; s.alive = true
            return
        }
    }

    private fun enemyShot(x: Float, y: Float, vx: Float, vy: Float, dmg: Float, r: Float) =
        shoot(x, y, vx, vy, dmg, r, true, 5f)

    private fun updateWeapons(dt: Float) {
        val spark = ups[Up.SPARK]
        if (spark > 0) {
            sparkCd -= dt
            if (sparkCd <= 0f) {
                sparkCd = 0.62f - 0.05f * spark
                var fired = false
                for (p in 0 until spark) {
                    val i = podIndex(p, spark)
                    val ox = pxs[i]; val oy = pys[i]
                    val target = nearest(ox, oy, 700f) ?: continue
                    val dx = target.x - ox; val dy = target.y - oy
                    val d = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
                    shoot(ox, oy, dx / d * 950f, dy / d * 950f, 8f * (1f + 0.2f * (spark - 1)), 7f, false, 0.9f)
                    fired = true
                }
                if (fired) audio?.play("shot", 0.25f, 1f + rnd.nextFloat() * 0.2f, 70)
            }
        }
        val bl = ups[Up.BLADES]
        if (bl > 0) {
            val n = 1 + bl
            val dmg = 10f * (1f + 0.25f * (bl - 1))
            for (k in 0 until n) {
                val a = t * 4.2f + k * TAU / n
                val bx = hx + cos(a) * 80f; val by = hy + sin(a) * 80f
                forEnemies(bx, by, 60f) { e ->
                    if (e.alive && e.bladeCd <= 0f) {
                        val ddx = e.x - bx; val ddy = e.y - by
                        val rr = e.r + 16f
                        if (ddx * ddx + ddy * ddy < rr * rr) {
                            e.bladeCd = 0.3f
                            if (e.type != BOSS) { e.kx += ddx * 5f; e.ky += ddy * 5f }
                            hurt(e, dmg)
                            audio?.play("hit", 0.3f, 1f + rnd.nextFloat() * 0.3f, 50)
                        }
                    }
                }
            }
        }
        val mn = ups[Up.MINES]
        if (mn > 0) {
            mineCd -= dt
            if (mineCd <= 0f) {
                mineCd = 2.2f - 0.3f * (mn - 1)
                val ti = (pathN - bodyCount()) and MASK
                for (m in mines) if (!m.alive) { m.x = pxs[ti]; m.y = pys[ti]; m.arm = 0.5f; m.life = 12f; m.alive = true; break }
            }
            val br = 95f + 18f * mn
            val bdmg = 30f * (1f + 0.35f * (mn - 1))
            for (m in mines) {
                if (!m.alive) continue
                m.arm -= dt; m.life -= dt
                if (m.life <= 0f) { m.alive = false; continue }
                if (m.arm > 0f) continue
                var trig = false
                forEnemies(m.x, m.y, 50f) { e ->
                    if (e.alive) {
                        val dx = e.x - m.x; val dy = e.y - m.y
                        val rr = e.r + 18f
                        if (dx * dx + dy * dy < rr * rr) trig = true
                    }
                }
                if (trig) {
                    m.alive = false
                    for (e in es) {
                        if (!e.alive) continue
                        val dx = e.x - m.x; val dy = e.y - m.y
                        if (dx * dx + dy * dy < (br + e.r) * (br + e.r)) hurt(e, bdmg)
                    }
                    rings.add(Ring(m.x, m.y, br, Up.COLORS[Up.MINES], 0.35f, 16f))
                    burst(m.x, m.y, Up.COLORS[Up.MINES], 16, 350f)
                    shake(6f)
                    audio?.play("boom", 0.5f, 1.2f, 80)
                }
            }
        }
    }

    private fun updateShots(dt: Float) {
        val hitR = HEAD_R
        for (s in shots) {
            if (!s.alive) continue
            s.x += s.vx * dt; s.y += s.vy * dt; s.life -= dt
            if (s.life <= 0f) { s.alive = false; continue }
            if (s.hostile) {
                val dx = s.x - hx; val dy = s.y - hy
                val rr = s.r + hitR
                if (dx * dx + dy * dy < rr * rr) { s.alive = false; damagePlayer(s.dmg, SRC_SHOT); continue }
                var blocked = false
                val br = s.r + BODY_R
                forBody(s.x, s.y, br) { i ->
                    val ex = s.x - pxs[i]; val ey = s.y - pys[i]
                    if (ex * ex + ey * ey < br * br) blocked = true
                }
                if (blocked) { s.alive = false; burst(s.x, s.y, Color.WHITE, 4, 140f) }
            } else {
                var hit: Enemy? = null
                forEnemies(s.x, s.y, s.r + 40f) { e ->
                    if (hit == null && e.alive) {
                        val ex = e.x - s.x; val ey = e.y - s.y
                        val rr = e.r + s.r
                        if (ex * ex + ey * ey < rr * rr) hit = e
                    }
                }
                val h = hit
                if (h != null) {
                    s.alive = false
                    if (h.type != BOSS) { h.kx += s.vx * 0.12f; h.ky += s.vy * 0.12f }
                    hurt(h, s.dmg)
                    burst(s.x, s.y, Up.COLORS[Up.SPARK], 3, 120f)
                }
            }
        }
    }

    private fun updateZones(dt: Float) {
        val it = zones.iterator()
        val dps = 16f * ups[Up.INFERNO]
        while (it.hasNext()) {
            val z = it.next()
            z.life -= dt
            if (z.life <= 0f) { it.remove(); continue }
            z.tick -= dt
            if (z.tick > 0f) continue
            z.tick = 0.25f
            for (e in es) {
                if (!e.alive) continue
                if (e.x < z.minX || e.x > z.maxX || e.y < z.minY || e.y > z.maxY) continue
                if (inside(e.x, e.y, z.xs, z.ys, z.n)) hurt(e, dps * 0.25f, true)
            }
        }
    }

    // ------------------------- gems -------------------------

    private fun dropGem(x: Float, y: Float, v: Int) {
        var tries = 0
        while (tries < gems.size) {
            val g = gems[freeGem]
            freeGem = (freeGem + 1) % gems.size
            tries++
            if (g.alive) continue
            val a = rnd.nextFloat() * TAU
            g.x = x; g.y = y; g.vx = cos(a) * 90f; g.vy = sin(a) * 90f
            g.v = v; g.heal = false; g.pulled = false; g.sp = 0f; g.alive = true
            return
        }
        gems[rnd.nextInt(gems.size)].v += v
    }

    private fun dropHeal(x: Float, y: Float) {
        for (g in gems) if (!g.alive) {
            g.x = x; g.y = y; g.vx = 0f; g.vy = 0f; g.v = 0; g.heal = true; g.pulled = false; g.sp = 0f; g.alive = true
            return
        }
    }

    private fun updateGems(dt: Float) {
        val mr = 115f * (1f + 0.4f * ups[Up.MAGNET]) * pMag
        val mr2 = mr * mr
        gemStreakT -= dt
        val pick = HEAD_R + 14f
        for (g in gems) {
            if (!g.alive) continue
            val dx = hx - g.x; val dy = hy - g.y
            val d2 = dx * dx + dy * dy
            if (!g.pulled && (d2 < mr2 || victory)) g.pulled = true
            if (g.pulled) {
                val d = sqrt(d2).coerceAtLeast(0.01f)
                g.sp = min(g.sp + 2600f * dt, 1500f)
                val step = min(d, max(g.sp, speed * 1.2f) * dt)
                g.x += dx / d * step; g.y += dy / d * step
            } else {
                g.x += g.vx * dt; g.y += g.vy * dt
                g.vx *= 0.9f; g.vy *= 0.9f
            }
            val ex = hx - g.x; val ey = hy - g.y
            if (ex * ex + ey * ey < pick * pick) collect(g)
        }
    }

    private fun collect(g: Gem) {
        g.alive = false
        if (g.heal) {
            hp = min(maxHp, hp + 30f)
            text(hx, hy - 50f, "+30 HP", 0xFFFF4D6A.toInt(), 34f, 0.9f)
            audio?.play("power", 0.7f)
            return
        }
        if (demo) return
        xp += g.v * pXp
        length = min(MAX_LEN, length + g.v * 6f * (1f + 0.3f * ups[Up.GROWTH]))
        gemStreak = if (gemStreakT > 0f) gemStreak + 1 else 0
        gemStreakT = 0.35f
        audio?.play("gem", 0.3f, 1f + min(gemStreak, 20) * 0.05f, 28)
        while (xp >= xpNeed) {
            xp -= xpNeed
            level++
            xpNeed = need(level)
            pendingLevels++
        }
    }

    // ------------------------- fx -------------------------

    private fun burst(x: Float, y: Float, color: Int, n: Int, sp: Float) {
        repeat(n) {
            val p = parts[partIdx]
            partIdx = (partIdx + 1) % parts.size
            val a = rnd.nextFloat() * TAU
            val s = sp * (0.2f + rnd.nextFloat() * 0.8f)
            p.x = x; p.y = y; p.vx = cos(a) * s; p.vy = sin(a) * s
            p.max = 0.35f + rnd.nextFloat() * 0.5f; p.life = p.max
            p.color = color; p.size = 3f + rnd.nextFloat() * 7f
        }
    }

    private fun text(x: Float, y: Float, s: String, color: Int, size: Float, life: Float) {
        if (texts.size > 50) texts.removeAt(0)
        texts.add(FloatText(s, x, y, color, size, life))
    }

    private fun updateFx(dt: Float) {
        for (p in parts) {
            if (p.life <= 0f) continue
            p.life -= dt
            p.x += p.vx * dt; p.y += p.vy * dt
            p.vx *= 0.93f; p.vy *= 0.93f
        }
        val ti = texts.iterator()
        while (ti.hasNext()) { val x = ti.next(); x.life -= dt; x.y -= 50f * dt; if (x.life <= 0f) ti.remove() }
        val ri = rings.iterator()
        while (ri.hasNext()) { val x = ri.next(); x.life -= dt; if (x.life <= 0f) ri.remove() }
        val fi = flashes.iterator()
        while (fi.hasNext()) { val x = fi.next(); x.life -= dt; if (x.life <= 0f) fi.remove() }
        val bi = bolts.iterator()
        while (bi.hasNext()) { val x = bi.next(); x.life -= dt; if (x.life <= 0f) bi.remove() }
        shakeAmt *= 0.86f
        if (shakeAmt > 0.5f) {
            shX = (rnd.nextFloat() - 0.5f) * 2f * shakeAmt
            shY = (rnd.nextFloat() - 0.5f) * 2f * shakeAmt
        } else { shX = 0f; shY = 0f }
    }

    // =====================================================================
    // drawing
    // =====================================================================

    private fun visible(x: Float, y: Float, r: Float) =
        abs(x - camX) < halfW + r + 40f && abs(y - camY) < halfH + r + 40f

    private fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Int) {
        val key = color or 0xFF000000.toInt()
        val sh = glowCache.getOrPut(key) {
            RadialGradient(0f, 0f, 1f, intArrayOf(withAlpha(key, 255), withAlpha(key, 60), withAlpha(key, 0)),
                floatArrayOf(0f, 0.3f, 1f), Shader.TileMode.CLAMP)
        }
        glowPaint.shader = sh
        glowPaint.alpha = alpha.coerceIn(0, 255)
        c.save(); c.translate(x, y); c.scale(r, r)
        c.drawCircle(0f, 0f, 1f, glowPaint)
        c.restore()
    }

    fun draw(c: Canvas, w: Float, h: Float, u: Float) {
        c.save()
        c.translate(w / 2f, h / 2f)
        c.scale(u, u)
        c.translate(-camX + shX, -camY + shY)
        drawGrid(c)
        drawZones(c)
        drawFlashes(c)
        drawGems(c)
        drawMines(c)
        drawTutorial(c)
        if (!dead) drawBody(c)
        drawEnemies(c)
        drawShots(c)
        if (!dead) { drawBlades(c); drawHead(c) }
        drawRings(c)
        drawBolts(c)
        drawParticles(c)
        drawTexts(c)
        c.restore()
    }

    private fun drawGrid(c: Canvas) {
        val g = 125f
        val l = camX - halfW - g; val r = camX + halfW + g
        val tp = camY - halfH - g; val b = camY + halfH + g
        stroke.strokeWidth = 2f
        var x = floor(l / g) * g
        while (x < r) {
            val major = Math.floorMod(Math.round(x / g), 4) == 0
            stroke.color = if (major) 0x267F8CFF else 0x127F8CFF
            c.drawLine(x, tp, x, b, stroke)
            x += g
        }
        var y = floor(tp / g) * g
        while (y < b) {
            val major = Math.floorMod(Math.round(y / g), 4) == 0
            stroke.color = if (major) 0x267F8CFF else 0x127F8CFF
            c.drawLine(l, y, r, y, stroke)
            y += g
        }
    }

    private fun polyPath(xs: FloatArray, ys: FloatArray, n: Int) {
        path.reset()
        path.moveTo(xs[0], ys[0])
        for (i in 1 until n) path.lineTo(xs[i], ys[i])
        path.close()
    }

    private fun drawZones(c: Canvas) {
        for (z in zones) {
            polyPath(z.xs, z.ys, z.n)
            val k = min(1f, z.life / 0.4f)
            fill.color = withAlpha(z.color, ((60 + 30 * sin(t * 20f)) * k).toInt())
            c.drawPath(path, fill)
            stroke.strokeWidth = 6f
            stroke.color = withAlpha(0xFFFFB347.toInt(), (160 * k).toInt())
            c.drawPath(path, stroke)
        }
    }

    private fun drawFlashes(c: Canvas) {
        for (f in flashes) {
            val k = f.life / f.max
            polyPath(f.xs, f.ys, f.n)
            fill.color = withAlpha(f.color, (130 * k).toInt())
            c.drawPath(path, fill)
            stroke.strokeWidth = 10f * k + 2f
            stroke.color = withAlpha(Color.WHITE, (240 * k).toInt())
            c.drawPath(path, stroke)
        }
    }

    private fun drawGems(c: Canvas) {
        for (g in gems) {
            if (!g.alive || !visible(g.x, g.y, 20f)) continue
            if (g.heal) {
                val p = 1f + 0.15f * sin(t * 8f)
                glow(c, g.x, g.y, 40f, 0xFFFF4D6A.toInt(), 150)
                fill.color = 0xFFFF4D6A.toInt()
                c.drawRect(g.x - 14f * p, g.y - 5f * p, g.x + 14f * p, g.y + 5f * p, fill)
                c.drawRect(g.x - 5f * p, g.y - 14f * p, g.x + 5f * p, g.y + 14f * p, fill)
                continue
            }
            val s = when { g.v >= 20 -> 19f; g.v >= 5 -> 14f; g.v >= 2 -> 11f; else -> 8.5f }
            val col = when {
                g.v >= 20 -> 0xFFC86BFF.toInt()
                g.v >= 5 -> 0xFF4D9CFF.toInt()
                g.v >= 2 -> 0xFF5CFF8A.toInt()
                else -> 0xFF4DE8FF.toInt()
            }
            path.reset()
            path.moveTo(g.x, g.y - s); path.lineTo(g.x + s * 0.7f, g.y)
            path.lineTo(g.x, g.y + s); path.lineTo(g.x - s * 0.7f, g.y); path.close()
            fill.color = withAlpha(col, 60)
            c.drawCircle(g.x, g.y, s * 1.5f, fill)
            fill.color = col
            c.drawPath(path, fill)
        }
    }

    private fun drawMines(c: Canvas) {
        for (m in mines) {
            if (!m.alive || !visible(m.x, m.y, 20f)) continue
            fill.color = 0xFF1A1206.toInt()
            c.drawCircle(m.x, m.y, 14f, fill)
            stroke.strokeWidth = 4f
            stroke.color = Up.COLORS[Up.MINES]
            c.drawCircle(m.x, m.y, 14f, stroke)
            if (m.arm <= 0f && (t * 4f).toInt() % 2 == 0) {
                fill.color = Up.COLORS[Up.MINES]
                c.drawCircle(m.x, m.y, 6f, fill)
            }
        }
    }

    private fun drawTutorial(c: Canvas) {
        if (!tutorial) return
        var n = 0; var sx = 0f; var sy = 0f
        for (e in es) if (e.alive && e.asleep) { n++; sx += e.x; sy += e.y }
        if (n == 0) return
        val cx0 = sx / n; val cy0 = sy / n
        val rr = 150f
        stroke.strokeWidth = 7f
        stroke.color = withAlpha(skin.colorAt(0f, t), (150 + 90 * sin(t * 5f)).toInt())
        rect.set(cx0 - rr, cy0 - rr, cx0 + rr, cy0 + rr)
        val off = t * 70f
        for (k in 0 until 18) c.drawArc(rect, off + k * 20f, 11f, false, stroke)
        drawWorldText(c, "LOOP AROUND THEM!", cx0, cy0 - rr - 34f, 44f, Color.WHITE, 255)
    }

    private fun drawBody(c: Canvas) {
        val nb = bodyCount()
        if (nb < 2) return
        val start = pathN - nb
        path2.reset()
        path2.moveTo(hx, hy)
        var k = pathN - 1
        while (k >= start) { val i = k and MASK; path2.lineTo(pxs[i], pys[i]); k-- }
        stroke.strokeWidth = 58f
        stroke.color = withAlpha(skin.colorAt(0.25f, t), 36)
        c.drawPath(path2, stroke)

        val ch = 6
        var lo = start
        while (lo < pathN - 1) {
            val hi = min(lo + ch, pathN - 1)
            path.reset()
            val i0 = lo and MASK
            path.moveTo(pxs[i0], pys[i0])
            for (kk in lo + 1..hi) { val ii = kk and MASK; path.lineTo(pxs[ii], pys[ii]) }
            if (hi == pathN - 1) path.lineTo(hx, hy)
            val fh = ((pathN - 1) - (lo + hi) * 0.5f) / nb
            stroke.strokeWidth = 30f - 16f * fh
            stroke.color = skin.colorAt(fh, t)
            c.drawPath(path, stroke)
            lo = hi
        }
        stroke.strokeWidth = 5f
        stroke.color = 0x50FFFFFF
        c.drawPath(path2, stroke)

        val spark = ups[Up.SPARK]
        for (p in 0 until spark) {
            val i = podIndex(p, spark)
            glow(c, pxs[i], pys[i], 46f, Up.COLORS[Up.SPARK], 150)
            fill.color = Color.WHITE
            c.drawCircle(pxs[i], pys[i], 9f, fill)
        }
    }

    private fun drawHead(c: Canvas) {
        val col = skin.colorAt(0f, t)
        if (invuln > 0f && (t * 14f).toInt() % 2 == 0) return
        glow(c, hx, hy, 90f, col, 170)
        fill.color = col
        c.drawCircle(hx, hy, HEAD_R + 2f + bite * 40f, fill)
        val ca = cos(ang); val sa = sin(ang)
        val ex = hx + ca * 6f; val ey = hy + sa * 6f
        fill.color = 0xFF0A0A14.toInt()
        c.drawCircle(ex - sa * 8f, ey + ca * 8f, 5.5f, fill)
        c.drawCircle(ex + sa * 8f, ey - ca * 8f, 5.5f, fill)
        fill.color = Color.WHITE
        c.drawCircle(ex - sa * 8f + ca * 1.8f, ey + ca * 8f + sa * 1.8f, 2.2f, fill)
        c.drawCircle(ex + sa * 8f + ca * 1.8f, ey - ca * 8f + sa * 1.8f, 2.2f, fill)
    }

    private fun drawBlades(c: Canvas) {
        val bl = ups[Up.BLADES]
        if (bl <= 0) return
        val n = 1 + bl
        for (k in 0 until n) {
            val a = t * 4.2f + k * TAU / n
            val bx = hx + cos(a) * 80f; val by = hy + sin(a) * 80f
            glow(c, bx, by, 34f, Up.COLORS[Up.BLADES], 120)
            c.save(); c.translate(bx, by); c.rotate(t * 720f); c.scale(16f, 16f)
            fill.color = Up.COLORS[Up.BLADES]
            c.drawPath(diaPath, fill)
            c.restore()
        }
    }

    private fun drawEnemies(c: Canvas) {
        for (e in es) {
            if (!e.alive || !visible(e.x, e.y, e.r * 1.6f)) continue
            val base = E_COLORS[e.type]
            val col = if (e.flash > 0f) Color.WHITE else base
            if (e.type == BOSS) { drawBoss(c, e, col); continue }
            fill.color = withAlpha(base, 46)
            c.drawCircle(e.x, e.y, e.r * 1.7f, fill)
            if (e.type == DRONE) {
                fill.color = col
                c.drawCircle(e.x, e.y, e.r, fill)
                fill.color = 0xFF1A0610.toInt()
                c.drawCircle(e.x, e.y, e.r * 0.42f, fill)
            } else {
                val p = when (e.type) { RUNNER -> triPath; BRUTE -> sqPath; SPITTER -> diaPath; else -> hexPath }
                val rot = when (e.type) {
                    RUNNER -> atan2(hy - e.y, hx - e.x) * 57.29578f
                    BRUTE -> t * 40f + e.seed * 50f
                    SPLITTER -> -t * 60f + e.seed * 30f
                    else -> 0f
                }
                c.save(); c.translate(e.x, e.y); c.rotate(rot); c.scale(e.r, e.r)
                fill.color = col
                c.drawPath(p, fill)
                c.scale(0.45f, 0.45f)
                fill.color = 0xFF14060E.toInt()
                c.drawPath(p, fill)
                c.restore()
            }
            if (e.elite) {
                stroke.strokeWidth = 6f; stroke.color = GOLD
                c.drawCircle(e.x, e.y, e.r * 1.4f, stroke)
            }
            if (e.asleep) drawWorldText(c, "z", e.x + e.r, e.y - e.r - 4f + sin(t * 3f + e.seed) * 4f, 22f, Color.WHITE, 180)
            if ((e.type == BRUTE || e.elite) && e.hp < e.maxHp) {
                val bw = e.r * 2f
                fill.color = 0x80000000.toInt()
                c.drawRect(e.x - bw / 2, e.y - e.r - 18f, e.x + bw / 2, e.y - e.r - 12f, fill)
                fill.color = if (e.elite) GOLD else base
                c.drawRect(e.x - bw / 2, e.y - e.r - 18f, e.x - bw / 2 + bw * (e.hp / e.maxHp), e.y - e.r - 12f, fill)
            }
        }
    }

    private fun drawBoss(c: Canvas, e: Enemy, col: Int) {
        glow(c, e.x, e.y, e.r * 2.5f, E_COLORS[BOSS], 160)
        c.save(); c.translate(e.x, e.y); c.rotate(t * 35f); c.scale(e.r, e.r)
        fill.color = col
        for (k in 0 until 10) { c.drawPath(spikePath, fill); c.rotate(36f) }
        c.restore()
        fill.color = col
        c.drawCircle(e.x, e.y, e.r, fill)
        fill.color = 0xFF16040A.toInt()
        c.drawCircle(e.x, e.y, e.r * 0.74f, fill)
        val dx = hx - e.x; val dy = hy - e.y
        val d = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
        fill.color = 0xFFFFE6EA.toInt()
        c.drawCircle(e.x + dx / d * e.r * 0.12f, e.y + dy / d * e.r * 0.12f, e.r * 0.38f, fill)
        fill.color = E_COLORS[BOSS]
        c.drawCircle(e.x + dx / d * e.r * 0.3f, e.y + dy / d * e.r * 0.3f, e.r * 0.17f, fill)
        rect.set(e.x - e.r * 1.5f, e.y - e.r * 1.5f, e.x + e.r * 1.5f, e.y + e.r * 1.5f)
        stroke.strokeWidth = 9f
        stroke.color = 0x40FFFFFF
        c.drawArc(rect, -90f, 360f, false, stroke)
        stroke.color = GOLD
        c.drawArc(rect, -90f, 360f * (e.hp / e.maxHp), false, stroke)
    }

    private fun drawShots(c: Canvas) {
        for (s in shots) {
            if (!s.alive || !visible(s.x, s.y, 20f)) continue
            if (s.hostile) {
                fill.color = withAlpha(0xFFFF3B3B.toInt(), 70)
                c.drawCircle(s.x, s.y, s.r * 2f, fill)
                fill.color = 0xFFFF5A5A.toInt()
                c.drawCircle(s.x, s.y, s.r, fill)
                fill.color = Color.WHITE
                c.drawCircle(s.x, s.y, s.r * 0.45f, fill)
            } else {
                stroke.strokeWidth = 7f
                stroke.color = Up.COLORS[Up.SPARK]
                c.drawLine(s.x - s.vx * 0.025f, s.y - s.vy * 0.025f, s.x, s.y, stroke)
                fill.color = Color.WHITE
                c.drawCircle(s.x, s.y, 4f, fill)
            }
        }
    }

    private fun drawRings(c: Canvas) {
        for (r in rings) {
            val k = r.life / r.max
            stroke.strokeWidth = r.width * k + 1f
            stroke.color = withAlpha(r.color, (230 * k).toInt())
            c.drawCircle(r.x, r.y, r.r * (0.25f + 0.75f * (1f - k * k)), stroke)
        }
    }

    private fun drawBolts(c: Canvas) {
        stroke.strokeWidth = 5f
        for (b in bolts) {
            stroke.color = withAlpha(Up.COLORS[Up.CHAIN], (255 * b.life / 0.2f).toInt())
            var px = b.x1; var py = b.y1
            for (k in 1..4) {
                val f = k / 4f
                val nx = b.x1 + (b.x2 - b.x1) * f + if (k < 4) (rnd.nextFloat() - 0.5f) * 30f else 0f
                val ny = b.y1 + (b.y2 - b.y1) * f + if (k < 4) (rnd.nextFloat() - 0.5f) * 30f else 0f
                c.drawLine(px, py, nx, ny, stroke)
                px = nx; py = ny
            }
        }
    }

    private fun drawParticles(c: Canvas) {
        for (p in parts) {
            if (p.life <= 0f || !visible(p.x, p.y, 10f)) continue
            val f = p.life / p.max
            fill.color = withAlpha(p.color, (f * 255).toInt())
            c.drawCircle(p.x, p.y, p.size * (0.3f + 0.7f * f), fill)
        }
    }

    private fun drawWorldText(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, alpha: Int) {
        textStroke.textSize = size
        textStroke.strokeWidth = size * 0.16f
        textStroke.alpha = (alpha * 0.85f).toInt()
        c.drawText(s, x, y, textStroke)
        textPaint.textSize = size
        textPaint.color = withAlpha(color, alpha)
        c.drawText(s, x, y, textPaint)
    }

    private fun drawTexts(c: Canvas) {
        for (tx in texts) {
            val k = tx.life / tx.max
            val pop = if (k > 0.85f) 1f + (k - 0.85f) * 2.5f else 1f
            drawWorldText(c, tx.text, tx.x, tx.y, tx.size * pop, tx.color, (min(1f, k * 3f) * 255).toInt())
        }
    }
}
