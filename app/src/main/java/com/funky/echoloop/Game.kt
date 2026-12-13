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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A replay of one of the player's past rounds. Touching it is fatal. */
class Echo(val pts: FloatArray, val n: Int) {
    var t = 0f
    var fade = 0f
    var nearCd = 0f
    var x = 0f
    var y = 0f
}

class Skin(val name: String, val price: Int, val color: Int, val rainbow: Boolean = false)

private class Particle {
    var x = 0f; var y = 0f; var vx = 0f; var vy = 0f
    var life = 0f; var max = 1f; var color = 0; var size = 0f
}

private class Floater(val text: String, var x: Float, var y: Float, val color: Int, val size: Float) {
    var life = 0f
}

class Game(ctx: Context) {
    companion object {
        const val SENS = 1.45f
        const val FADE_IN = 0.35f
        const val QUICK = 2.2f
        const val REVIVE_COST = 40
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
        const val ECHO_COLOR = 0xFFFF2E63.toInt()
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
    private val TR = 26
    private val trailX = FloatArray(TR)
    private val trailY = FloatArray(TR)
    private var trailHead = 0

    // current round recording (normalized arena coords)
    private var rec = FloatArray(4096)
    private var recN = 0
    private val echoes = ArrayList<Echo>()

    // orb
    private var ox = 0f
    private var oy = 0f
    private var orbPrism = false
    private var orbBorn = 0f

    // run
    private var round = 0
    private var score = 0
    private var combo = 0
    private var roundTime = 0f
    private var runNear = 0
    private var daily = false
    private var rng = Random()
    private var revived = false
    private var killer: Echo? = null
    private var deadTimer = 0f
    private var shardsAwarded = 0
    private var newBest = false
    private var dailyBonus = 0
    private var displayScore = 0f

    // fx
    private var shake = 0f
    private var flash = 0f
    private var flashColor = Color.WHITE
    private val particles = Array(700) { Particle() }
    private var partIdx = 0
    private val floaters = ArrayList<Floater>()
    private var toast = ""
    private var toastT = 0f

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
    private val tmpRect = RectF()
    private val path = Path()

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
        arena.set(m, h * 0.13f, w - m, h - m * 1.5f)
        pr = S * 0.026f
        vignette = RadialGradient(
            w / 2, h / 2, hypot(w, h) * 0.6f,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, 0xCC000000.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        if (oldArena.width() > 0 && st != St.MENU && st != St.SHOP) {
            px = arena.left + (px - oldArena.left) / oldArena.width() * arena.width()
            py = arena.top + (py - oldArena.top) / oldArena.height() * arena.height()
            ox = arena.left + (ox - oldArena.left) / oldArena.width() * arena.width()
            oy = arena.top + (oy - oldArena.top) / oldArena.height() * arena.height()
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
    }

    // =====================================================================
    // run flow
    // =====================================================================

    private fun startRun(isDaily: Boolean) {
        daily = isDaily
        rng = if (isDaily) Random(Store.today().toLong() * 7919L) else Random()
        echoes.clear()
        round = 0; score = 0; combo = 0; runNear = 0
        revived = false; killer = null; shardsAwarded = 0; newBest = false; dailyBonus = 0
        displayScore = 0f
        px = arena.centerX(); py = arena.centerY()
        for (i in 0 until TR) { trailX[i] = px; trailY[i] = py }
        invuln = 0f
        floaters.clear()
        st = St.PLAY
        sfx.musicVol(0.22f)
        startRound()
    }

    private fun startRound() {
        recN = 0
        roundTime = 0f
        for (e in echoes) { e.t = 0f; e.fade = 0f; e.nearCd = 0f; echoPos(e) }
        spawnOrb()
    }

    private fun spawnOrb() {
        val m = 0.08f
        var nx = m + rng.nextFloat() * (1 - 2 * m)
        var ny = m + rng.nextFloat() * (1 - 2 * m)
        val aw = arena.width(); val ah = arena.height()
        val pnx = (px - arena.left) / aw; val pny = (py - arena.top) / ah
        val minD = S * 0.33f
        fun d() = hypot((nx - pnx) * aw, (ny - pny) * ah)
        if (d() < minD) { nx = 1 - nx; ny = 1 - ny }
        if (d() < minD) {
            var dx = (nx - pnx) * aw; var dy = (ny - pny) * ah
            val l = hypot(dx, dy).let { if (it < 1f) { dx = 1f; dy = 0f; 1f } else it }
            nx = (pnx + dx / l * minD / aw).coerceIn(m, 1 - m)
            ny = (pny + dy / l * minD / ah).coerceIn(m, 1 - m)
        }
        ox = arena.left + nx * aw
        oy = arena.top + ny * ah
        orbPrism = round % 5 == 4
        orbBorn = t
    }

    private fun echoSpeed() = min(1.5f, 1f + round * 0.012f)
    private fun mult() = 1f + min(combo, 8) * 0.5f

    private fun collect() {
        val quick = roundTime < QUICK
        combo = if (quick) combo + 1 else 0
        val pts = (100 * mult()).toInt() + if (quick) 50 else 0
        score += pts
        store.totalOrbs = store.totalOrbs + 1
        val col = if (orbPrism) GOLD else skinColor()
        burst(ox, oy, col, 26, S * 0.6f)
        floaters.add(Floater("+$pts", ox, oy - S * 0.05f, col, S * 0.055f))
        if (combo >= 2) floaters.add(Floater("x${fmtMult()} COMBO", ox, oy - S * 0.11f, Color.WHITE, S * 0.04f))
        sfx.play("pickup", 0.8f, 1f + min(combo, 8) * 0.1f)
        haptics.buzz(12, 90)

        if (orbPrism && echoes.isNotEmpty()) {
            val k = min(3, echoes.size)
            repeat(k) {
                val e = echoes.removeAt(0)
                burst(e.x, e.y, ECHO_COLOR, 30, S * 0.8f)
                burst(e.x, e.y, GOLD, 14, S * 0.5f)
            }
            floaters.add(Floater("SHATTER ×$k", w / 2, arena.top + arena.height() * 0.3f, GOLD, S * 0.07f))
            flash = 0.35f; flashColor = GOLD
            shake = max(shake, 0.35f)
            sfx.play("shatter")
            haptics.buzz(40, 180)
        }

        if (recN >= 4) echoes.add(Echo(rec.copyOf(recN), recN / 2))
        round++
        startRound()
    }

    private fun near(e: Echo) {
        runNear++
        val pts = (25 * mult()).toInt()
        score += pts
        floaters.add(Floater("CLOSE +$pts", (px + e.x) / 2, (py + e.y) / 2 - S * 0.04f, ECHO_COLOR, S * 0.04f))
        sfx.play("near", 0.6f, 1.1f)
        haptics.buzz(8, 60)
    }

    private fun die(e: Echo) {
        killer = e
        st = St.DEAD
        deadTimer = 0f
        pid = -1
        burst(px, py, skinColor(), 70, S * 1.3f)
        burst(e.x, e.y, ECHO_COLOR, 40, S * 0.9f)
        shake = 1f
        flash = 0.6f; flashColor = ECHO_COLOR
        sfx.play("death")
        haptics.buzz(220, 255)
        store.runs = store.runs + 1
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

    private fun earned() = score / 40 + round * 2 + runNear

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
        invuln = 2f
        combo = 0
        st = St.PLAY
        flash = 0.4f; flashColor = GOLD
        sfx.play("shatter")
        startRound()
    }

    // =====================================================================
    // update
    // =====================================================================

    fun update(dt: Float) {
        t += dt
        shake = max(0f, shake - dt * 2.2f)
        flash = max(0f, flash - dt * 1.8f)
        toastT -= dt
        displayScore += (score - displayScore) * min(1f, dt * 12f)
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

        if (recN + 2 > rec.size) rec = rec.copyOf(rec.size * 2)
        rec[recN++] = (px - arena.left) / arena.width()
        rec[recN++] = (py - arena.top) / arena.height()

        trailX[trailHead] = px; trailY[trailHead] = py
        trailHead = (trailHead + 1) % TR

        val sp = echoSpeed()
        val hitR = pr * 2f * 0.72f
        val nearR = pr * 2f + S * 0.04f
        for (e in echoes) {
            if (e.n >= 2) {
                e.t += sp
                if (e.t >= e.n - 1) { e.t = 0f; e.fade = 0f }
            }
            e.fade = min(1f, e.fade + dt / FADE_IN)
            e.nearCd -= dt
            echoPos(e)
            if (e.fade >= 1f && invuln <= 0f) {
                val d = hypot(e.x - px, e.y - py)
                if (d < hitR) { die(e); return }
                if (d < nearR && e.nearCd <= 0f) { e.nearCd = 1.2f; near(e) }
            }
        }

        if (hypot(ox - px, oy - py) < pr + orbR()) collect()
    }

    private fun orbR() = S * 0.03f

    private fun echoPos(e: Echo) = posAt(e, e.t)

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
    private var sx = 0f
    private var sy = 0f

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
    private val rng2 = Random()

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

    private fun skinColor(): Int {
        val s = SKINS[store.skin.coerceIn(0, SKINS.size - 1)]
        return if (s.rainbow) Color.HSVToColor(floatArrayOf(((t * 120f).toInt() / 10 * 10 % 360).toFloat(), 0.75f, 1f)) else s.color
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
        stroke.color = 0x12FFFFFF
        var x = -off
        while (x < w) { c.drawLine(x, 0f, x, h, stroke); x += g }
        var y = -off
        while (y < h) { c.drawLine(0f, y, w, y, stroke); y += g }
        vignette?.let { fill.shader = it; c.drawRect(0f, 0f, w, h, fill); fill.shader = null }
    }

    private fun drawWorld(c: Canvas) {
        // arena
        stroke.strokeWidth = S * 0.004f
        stroke.color = withAlpha(skinColor(), 50)
        c.drawRoundRect(arena, S * 0.03f, S * 0.03f, stroke)

        // echoes
        val sp = echoSpeed()
        for ((idx, e) in echoes.withIndex()) {
            val age = (echoes.size - 1 - idx).toFloat()
            val baseA = (255 * (1f - min(0.35f, age * 0.03f))).toInt()
            // trail
            for (k in 14 downTo 1) {
                val tt = e.t - k * 2f * sp
                if (tt < 0f) continue
                posAt(e, tt, false)
                val f = 1f - k / 15f
                fill.shader = null
                fill.color = withAlpha(ECHO_COLOR, (f * 80 * e.fade).toInt())
                c.drawCircle(sx, sy, pr * (0.35f + 0.6f * f), fill)
            }
            if (e.fade < 1f) {
                // spawn warning ring
                stroke.strokeWidth = S * 0.004f
                stroke.color = withAlpha(ECHO_COLOR, (180 * e.fade).toInt())
                c.drawCircle(e.x, e.y, pr * (3f - 2f * e.fade), stroke)
                glow(c, e.x, e.y, pr * 2.2f, ECHO_COLOR, (60 * e.fade).toInt())
                fill.color = withAlpha(ECHO_COLOR, (90 * e.fade).toInt())
                c.drawCircle(e.x, e.y, pr, fill)
            } else {
                glow(c, e.x, e.y, pr * 3.2f, ECHO_COLOR, (baseA * 0.55f).toInt())
                fill.color = withAlpha(ECHO_COLOR, baseA)
                c.drawCircle(e.x, e.y, pr, fill)
                fill.color = withAlpha(0x2A0010, 220)
                c.drawCircle(e.x, e.y, pr * 0.5f, fill)
            }
        }

        // orb
        if (st != St.DEAD) {
            val age = t - orbBorn
            val pop = min(1f, age * 5f)
            val pulse = 1f + 0.12f * sin(t * 6f)
            val oc = if (orbPrism) GOLD else Color.WHITE
            val r = orbR() * pop * pulse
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
            // quick-bonus timer arc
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
            val pc = skinColor()
            for (k in 1 until TR) {
                val i = (trailHead - k + TR * 2) % TR
                val f = 1f - k.toFloat() / TR
                fill.color = withAlpha(pc, (f * 110).toInt())
                c.drawCircle(trailX[i], trailY[i], pr * f * 0.85f, fill)
            }
            val blink = invuln > 0f && ((t * 12).toInt() % 2 == 0)
            if (!blink) {
                glow(c, px, py, pr * 3.6f, pc, 200)
                fill.color = pc
                c.drawCircle(px, py, pr, fill)
                fill.color = Color.WHITE
                c.drawCircle(px, py, pr * 0.5f, fill)
            }
        }

        // floaters
        for (f in floaters) {
            val a = ((1f - f.life / 1.1f) * 255).toInt()
            text(c, f.text, f.x, f.y, f.size, f.color, alpha = a)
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

    private fun fmtMult(): String {
        val m = mult()
        return if (m == m.toInt().toFloat()) m.toInt().toString() else String.format("%.1f", m)
    }

    private fun drawHud(c: Canvas) {
        val top = arena.top
        text(c, displayScore.toInt().toString(), w / 2, top * 0.55f, S * 0.09f, Color.WHITE)
        val bestLabel = if (daily) "DAILY BEST ${store.dailyBest}" else "BEST ${store.best}"
        text(c, bestLabel, w / 2, top * 0.82f, S * 0.032f, 0xFF8888AA.toInt())
        text(c, "ECHOES", arena.left + S * 0.01f, top * 0.42f, S * 0.03f, 0xFF8888AA.toInt(), Paint.Align.LEFT)
        text(c, echoes.size.toString(), arena.left + S * 0.01f, top * 0.78f, S * 0.065f, ECHO_COLOR, Paint.Align.LEFT)
        if (combo > 0) {
            text(c, "x${fmtMult()}", arena.right - S * 0.12f, top * 0.78f, S * 0.055f, skinColor(), Paint.Align.RIGHT)
        }
        // pause button
        val bx = arena.right - S * 0.04f; val by = top * 0.55f; val bs = S * 0.035f
        btns["pause"] = RectF(bx - bs * 1.4f, by - bs * 1.4f, bx + bs * 1.4f, by + bs * 1.4f)
        fill.color = 0xAAFFFFFF.toInt()
        c.drawRect(bx - bs * 0.6f, by - bs * 0.7f, bx - bs * 0.2f, by + bs * 0.7f, fill)
        c.drawRect(bx + bs * 0.2f, by - bs * 0.7f, bx + bs * 0.6f, by + bs * 0.7f, fill)

        // tutorial hints
        if (st == St.PLAY && store.runs < 3) {
            val hint = when (round) {
                0 -> "DRAG ANYWHERE TO MOVE · GRAB THE ORB"
                1 -> "THAT RED GHOST IS YOUR PAST. AVOID IT."
                2, 3 -> "EVERY ORB ADDS AN ECHO. MOVE SMART."
                4 -> "GOLD PRISM ORB SHATTERS OLD ECHOES"
                else -> null
            }
            if (hint != null) {
                val a = (150 + 100 * sin(t * 4)).toInt()
                text(c, hint, w / 2, arena.bottom - S * 0.05f, S * 0.036f, Color.WHITE, alpha = a)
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
        text(c, "PAUSED", w / 2, h * 0.38f, S * 0.11f, Color.WHITE)
        val bw = S * 0.6f; val bh = S * 0.14f
        button(c, "resume", w / 2, h * 0.5f, bw, bh, "RESUME", skinColor())
        button(c, "quit", w / 2, h * 0.5f + bh * 1.3f, bw, bh, "MENU", 0xFF8888AA.toInt())
    }

    private fun drawDead(c: Canvas) {
        val k = min(1f, (deadTimer - 0.8f) * 4f)
        dim(c, (180 * k).toInt())
        val a = (255 * k).toInt()
        var y = h * 0.2f
        text(c, "CAUGHT BY YOUR PAST", w / 2, y, S * 0.065f, ECHO_COLOR, alpha = a)
        y += S * 0.2f
        text(c, score.toString(), w / 2, y, S * 0.18f, Color.WHITE, alpha = a)
        y += S * 0.08f
        if (newBest) {
            val pulse = (200 + 55 * sin(t * 8)).toInt()
            text(c, if (daily) "NEW DAILY BEST!" else "NEW BEST!", w / 2, y, S * 0.05f, GOLD, alpha = min(a, pulse))
        } else {
            text(c, if (daily) "DAILY BEST ${store.dailyBest}" else "BEST ${store.best}", w / 2, y, S * 0.045f, 0xFF8888AA.toInt(), alpha = a)
        }
        y += S * 0.09f
        text(c, "ORBS $round  ·  CLOSE CALLS $runNear", w / 2, y, S * 0.038f, 0xFFBBBBDD.toInt(), alpha = a)
        y += S * 0.075f
        text(c, "+$shardsAwarded ◆", w / 2, y, S * 0.06f, skinColor(), alpha = a)
        if (dailyBonus > 0) {
            y += S * 0.065f
            text(c, "DAILY STREAK ${store.streak} 🔥  +$dailyBonus ◆", w / 2, y, S * 0.04f, GOLD, alpha = a)
        }
        if (k < 1f) return
        val bw = S * 0.66f; val bh = S * 0.14f
        var by = h * 0.66f
        if (!revived && echoes.isNotEmpty()) {
            val can = store.shards >= REVIVE_COST
            button(c, "revive", w / 2, by, bw, bh, "REWIND", GOLD, can,
                sub = if (can) "ERASE THAT ECHO · $REVIVE_COST ◆" else "NEED $REVIVE_COST ◆ (YOU HAVE ${store.shards})")
            by += bh * 1.25f
        }
        button(c, "retry", w / 2, by, bw, bh, "PLAY AGAIN", skinColor())
        by += bh * 1.25f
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
        dim(c, 110)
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
        text(c, "OUTRUN YOUR PAST", w / 2, y + S * 0.075f, S * 0.042f, 0xFF9999BB.toInt())
    }

    private fun drawShards(c: Canvas) {
        text(c, "${store.shards} ◆", w - S * 0.05f, S * 0.1f, S * 0.05f, skinColor(), Paint.Align.RIGHT)
    }

    private fun drawMenu(c: Canvas) {
        drawShards(c)
        drawTitle(c, h * 0.25f)
        text(c, "BEST ${store.best}", w / 2, h * 0.25f + S * 0.17f, S * 0.05f, Color.WHITE)

        val bw = S * 0.7f; val bh = S * 0.15f
        var y = h * 0.52f
        button(c, "play", w / 2, y, bw, bh, "PLAY", skinColor())
        y += bh * 1.3f
        val streak = store.liveStreak
        val playedToday = store.lastDaily == Store.today()
        val sub = when {
            playedToday -> "TODAY'S BEST ${store.dailyBest}" + if (streak > 0) " · STREAK $streak 🔥" else ""
            streak > 0 -> "KEEP YOUR $streak-DAY STREAK · +${min(streak + 1, 7) * 10} ◆"
            else -> "NEW EVERY DAY · BONUS ◆"
        }
        button(c, "daily", w / 2, y, bw, bh, "DAILY ECHO", GOLD, sub = sub)
        y += bh * 1.3f
        button(c, "shop", w / 2, y, bw, bh, "SKINS", 0xFFC86BFF.toInt())
        y += bh * 1.3f
        val sbw = bw * 0.47f
        button(c, "sound", w / 2 - bw / 2 + sbw / 2, y, sbw, bh * 0.75f, if (store.sound) "SOUND ON" else "SOUND OFF", 0xFF8888AA.toInt())
        button(c, "music", w / 2 + bw / 2 - sbw / 2, y, sbw, bh * 0.75f, if (store.music) "MUSIC ON" else "MUSIC OFF", 0xFF8888AA.toInt())
        text(c, "ORBS COLLECTED ${store.totalOrbs}  ·  RUNS ${store.runs}", w / 2, h - S * 0.06f, S * 0.03f, 0xFF666688.toInt())
    }

    private fun drawShop(c: Canvas) {
        drawShards(c)
        text(c, "SKINS", w / 2, h * 0.12f, S * 0.1f, Color.WHITE)
        text(c, "EARN ◆ BY PLAYING · CLOSE CALLS PAY EXTRA", w / 2, h * 0.12f + S * 0.06f, S * 0.032f, 0xFF9999BB.toInt())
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
            val color = if (s.rainbow) Color.HSVToColor(floatArrayOf(((t * 120f).toInt() / 10 * 10 % 360).toFloat(), 0.75f, 1f)) else s.color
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
