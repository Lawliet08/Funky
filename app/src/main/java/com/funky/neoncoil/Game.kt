package com.funky.neoncoil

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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Screens, HUD and input. The simulation itself lives in [World]. */
class Game(ctx: Context) {
    companion object {
        const val REVIVE_COST = 75
        private const val GREY = 0xFF8C8CB0.toInt()
        private const val PINK = 0xFFFF3B6B.toInt()
        private const val VIOLET = 0xFFC86BFF.toInt()
        private const val CYAN = 0xFF4DE8FF.toInt()
    }

    enum class St { MENU, PLAY, LEVELUP, PAUSE, OVER, SHOP }

    val store = Store(ctx)
    val audio = Audio(ctx)
    private val haptics = Haptics(ctx)

    var st = St.MENU
        private set
    private var w = 1f
    private var h = 1f
    private var S = 1f
    private var U = 1f
    private var insetTop = 0f
    private var insetBottom = 0f
    private var t = 0f
    private val demo = World(true, null, null, null)
    var world: World? = null
        private set
    val choices = IntArray(3)
    private var cardsT = 0f
    private var overT = 0f
    private var awarded = 0
    private var runCounted = false
    private var victoryCounted = false
    private var newRecordTime = false
    private var newRecordCoil = false
    private var shopTab = 0
    private var toast = ""
    private var toastT = 0f

    // input
    private var pid = -1
    private var ax = 0f
    private var ay = 0f
    private var jx = 0f
    private var jy = 0f
    private var joy = false
    private var pressed: String? = null
    private val btns = LinkedHashMap<String, RectF>()

    // paints
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); textAlign = Paint.Align.CENTER
    }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-black", Typeface.NORMAL); textAlign = Paint.Align.CENTER
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowCache = HashMap<Int, Shader>()
    private var vignette: Shader? = null
    private var hurtVignette: Shader? = null
    private var xpShader: Shader? = null
    private val path = Path()
    private val tmp = RectF()

    init {
        audio.soundOn = store.sound
        audio.setMusic(store.music)
        demo.skin = skin()
    }

    fun skin(): Skin = SKINS[store.skin.coerceIn(0, SKINS.size - 1)]

    // =====================================================================
    // lifecycle
    // =====================================================================

    fun setInsets(top: Float, bottom: Float) { insetTop = top; insetBottom = bottom }

    fun resize(width: Int, height: Int) {
        w = width.toFloat(); h = height.toFloat()
        S = min(w, h); U = S / 1000f
        val hw = w / (2f * U); val hh = h / (2f * U)
        demo.setView(hw, hh)
        world?.setView(hw, hh)
        vignette = RadialGradient(w / 2, h / 2, hypot(w, h) * 0.62f,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, 0xB0000000.toInt()),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        hurtVignette = RadialGradient(w / 2, h / 2, hypot(w, h) * 0.6f,
            intArrayOf(Color.TRANSPARENT, 0x00FF1030, 0xD0FF1030.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        xpShader = LinearGradient(S * 0.04f, 0f, w - S * 0.04f, 0f, CYAN, VIOLET, Shader.TileMode.CLAMP)
    }

    private fun top() = max(insetTop, S * 0.03f)

    fun onPause() {
        if (st == St.PLAY) st = St.PAUSE
        releaseJoy()
        audio.pause()
    }

    fun onResume() = audio.resume()

    /** @return true if the back press was consumed. */
    fun onBack(): Boolean = when (st) {
        St.PLAY -> { st = St.PAUSE; releaseJoy(); true }
        St.LEVELUP -> true
        St.PAUSE -> { st = St.PLAY; true }
        St.OVER -> { goMenu(); true }
        St.SHOP -> { st = St.MENU; true }
        St.MENU -> false
    }

    private fun releaseJoy() {
        pid = -1; joy = false; pressed = null
        world?.steering = false
    }

    private fun goMenu() {
        if (st == St.PAUSE) settleRun()
        st = St.MENU
        world = null
        audio.musicRate(1f)
    }

    // =====================================================================
    // run flow
    // =====================================================================

    private fun startRun() {
        val wd = World(false, store, audio, haptics)
        wd.skin = skin()
        wd.setView(w / (2f * U), h / (2f * U))
        world = wd
        awarded = 0; runCounted = false; victoryCounted = false
        newRecordTime = false; newRecordCoil = false
        st = St.PLAY
        releaseJoy()
        audio.musicRate(1f)
    }

    private fun runReward(wd: World) =
        wd.kills / 5 + (wd.time / 6f).toInt() + wd.bossesKilled * 60 + (if (wd.victory) 150 else 0) + wd.level * 2

    /** Pays out crystals and records for the run so far (safe to call more than once). */
    private fun settleRun() {
        val wd = world ?: return
        val r = runReward(wd)
        store.crystals = store.crystals + (r - awarded)
        awarded = r
        if (!runCounted) { runCounted = true; store.runs = store.runs + 1 }
        if (wd.victory && !victoryCounted) { victoryCounted = true; store.victories = store.victories + 1 }
        val secs = wd.time.toInt()
        if (secs > store.bestTime) { store.bestTime = secs; newRecordTime = true }
        if (wd.bestCoil > store.bestCoil) { store.bestCoil = wd.bestCoil; newRecordCoil = true }
        if (wd.kills > store.bestKills) store.bestKills = wd.kills
    }

    private fun enterOver() {
        st = St.OVER
        overT = 0f
        releaseJoy()
        settleRun()
    }

    private fun canRevive(wd: World) = !wd.revived && !wd.victory &&
        (store.perk(Perk.REVIVE) > 0 || store.crystals >= REVIVE_COST)

    private fun doRevive() {
        val wd = world ?: return
        if (!canRevive(wd)) return
        if (store.perk(Perk.REVIVE) == 0) store.crystals = store.crystals - REVIVE_COST
        wd.revive()
        st = St.PLAY
    }

    private fun openLevelUp() {
        val wd = world ?: return
        wd.rollChoices(choices)
        st = St.LEVELUP
        cardsT = 0f
        releaseJoy()
        audio.play("level", 0.9f)
        haptics.buzz(40, 160)
    }

    private fun pick(k: Int) {
        val wd = world ?: return
        wd.applyUp(choices[k])
        wd.pendingLevels--
        audio.play("power", 0.8f)
        if (wd.pendingLevels > 0) { wd.rollChoices(choices); cardsT = 0f } else st = St.PLAY
    }

    // =====================================================================
    // update
    // =====================================================================

    fun update(dt: Float) {
        t += dt
        toastT -= dt
        when (st) {
            St.MENU, St.SHOP -> demo.update(dt)
            St.PLAY -> {
                val wd = world ?: return
                wd.update(dt)
                if (wd.pendingLevels > 0 && !wd.dead && !wd.victory) openLevelUp()
                else if (wd.dead && wd.deadT > 1.3f) enterOver()
                else if (wd.victory && wd.victoryT > 2.6f) enterOver()
            }
            St.LEVELUP -> cardsT += dt
            St.OVER -> { overT += dt; world?.update(dt) }
            St.PAUSE -> {}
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
                    if (btns["pause"]?.let { hit(it, x, y) } == true) {
                        st = St.PAUSE; releaseJoy(); audio.play("select"); return
                    }
                    if (pid == -1) { pid = e.getPointerId(i); ax = x; ay = y; jx = x; jy = y; joy = true }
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
                        jx = x; jy = y
                        var dx = x - ax; var dy = y - ay
                        val d = hypot(dx, dy)
                        val maxR = S * 0.09f
                        if (d > maxR) {
                            ax = x - dx / d * maxR; ay = y - dy / d * maxR
                            dx = x - ax; dy = y - ay
                        }
                        if (d > S * 0.018f) {
                            world?.steering = true
                            world?.steerAng = atan2(dy, dx)
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                if (e.getPointerId(i) == pid) {
                    pid = -1
                    if (st == St.PLAY) {
                        joy = false
                        world?.steering = false
                    } else {
                        val b = btnAt(e.getX(i), e.getY(i))
                        if (b != null && b == pressed) onButton(b)
                        pressed = null
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> releaseJoy()
        }
    }

    private fun hit(r: RectF, x: Float, y: Float): Boolean {
        val pad = S * 0.015f
        return x >= r.left - pad && x <= r.right + pad && y >= r.top - pad && y <= r.bottom + pad
    }

    private fun btnAt(x: Float, y: Float): String? {
        if (st == St.OVER && overT < 0.6f) return null
        for ((k, r) in btns) if (k != "pause" && hit(r, x, y)) return k
        return null
    }

    private fun onButton(id: String) {
        audio.play("select")
        when {
            id == "play" || id == "retry" -> startRun()
            id == "upgrades" -> { if (st == St.OVER) world = null; st = St.SHOP; shopTab = 0 }
            id == "skins" -> { st = St.SHOP; shopTab = 1 }
            id == "tab0" -> shopTab = 0
            id == "tab1" -> shopTab = 1
            id == "sound" -> { store.sound = !store.sound; audio.soundOn = store.sound }
            id == "music" -> { store.music = !store.music; audio.setMusic(store.music) }
            id == "resume" -> st = St.PLAY
            id == "quit" || id == "menu" || id == "back" -> goMenu()
            id == "revive" -> doRevive()
            id == "reroll" -> world?.let { if (it.rerolls > 0) { it.rerolls--; it.rollChoices(choices); cardsT = 0.3f } }
            id.startsWith("card") -> pick(id.removePrefix("card").toInt())
            id.startsWith("perk") -> buyPerk(id.removePrefix("perk").toInt())
            id.startsWith("skin") -> tapSkin(id.removePrefix("skin").toInt())
        }
    }

    private fun buyPerk(i: Int) {
        val lvl = store.perk(i)
        if (lvl >= Perk.MAX[i]) return
        val cost = Perk.cost(i, lvl)
        if (store.crystals < cost) { showToast("NEED ${cost - store.crystals} MORE ◆"); haptics.buzz(20, 80); return }
        store.crystals = store.crystals - cost
        store.setPerk(i, lvl + 1)
        audio.play("level")
        haptics.buzz(30, 150)
        showToast("${Perk.NAMES[i]} UPGRADED")
    }

    private fun tapSkin(i: Int) {
        val s = SKINS[i]
        if (store.owns(i)) {
            store.skin = i
        } else if (store.crystals >= s.price) {
            store.crystals = store.crystals - s.price
            store.own(i); store.skin = i
            audio.play("level"); haptics.buzz(30, 150)
            showToast("${s.name} UNLOCKED")
        } else {
            showToast("NEED ${s.price - store.crystals} MORE ◆"); haptics.buzz(20, 80)
        }
        demo.skin = skin()
    }

    private fun showToast(s: String) { toast = s; toastT = 1.8f }

    // =====================================================================
    // drawing helpers
    // =====================================================================

    private fun fmtTime(sec: Float): String {
        val s = sec.toInt().coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }

    private fun easeOutBack(x: Float): Float {
        val c1 = 1.70158f; val c3 = c1 + 1f
        val k = x - 1f
        return 1f + c3 * k * k * k + c1 * k * k
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int,
                     align: Paint.Align = Paint.Align.CENTER, alpha: Int = 255, maxW: Float = 0f) {
        textPaint.textSize = size
        if (maxW > 0f) {
            val tw = textPaint.measureText(s)
            if (tw > maxW) textPaint.textSize = size * maxW / tw
        }
        textPaint.color = color
        textPaint.alpha = (alpha * Color.alpha(color) / 255).coerceIn(0, 255)
        textPaint.textAlign = align
        c.drawText(s, x, y, textPaint)
    }

    private fun title(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, alpha: Int = 255) {
        titlePaint.textSize = size
        val tw = titlePaint.measureText(s)
        if (tw > w * 0.92f) titlePaint.textSize = size * w * 0.92f / tw
        titlePaint.color = withAlpha(color, alpha / 4)
        c.drawText(s, x + S * 0.006f, y + S * 0.008f, titlePaint)
        titlePaint.color = withAlpha(color, alpha)
        c.drawText(s, x, y, titlePaint)
    }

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

    private fun dim(c: Canvas, a: Int) {
        fill.shader = null
        fill.color = withAlpha(0x03030A, a)
        c.drawRect(0f, 0f, w, h, fill)
    }

    private fun button(c: Canvas, id: String, cx: Float, cy: Float, bw: Float, bh: Float, label: String,
                       accent: Int, enabled: Boolean = true, sub: String? = null, filled: Boolean = false) {
        val r = RectF(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2)
        if (enabled) btns[id] = r
        val isPressed = pressed == id
        val rad = bh * 0.3f
        fill.shader = null
        fill.color = when {
            isPressed -> withAlpha(accent, 120)
            filled && enabled -> withAlpha(accent, 60)
            else -> 0xD00C0C1C.toInt()
        }
        c.drawRoundRect(r, rad, rad, fill)
        stroke.strokeWidth = S * 0.006f
        stroke.color = withAlpha(accent, if (enabled) 255 else 70)
        c.drawRoundRect(r, rad, rad, stroke)
        val a = if (enabled) 255 else 100
        if (sub == null) {
            text(c, label, cx, cy + bh * 0.14f, bh * 0.4f, Color.WHITE, alpha = a, maxW = bw * 0.9f)
        } else {
            text(c, label, cx, cy + bh * 0.04f, bh * 0.34f, Color.WHITE, alpha = a, maxW = bw * 0.9f)
            text(c, sub, cx, cy + bh * 0.32f, bh * 0.2f, accent, alpha = a, maxW = bw * 0.9f)
        }
    }

    private fun crystalsLabel(c: Canvas) {
        text(c, "${store.crystals} ◆", w - S * 0.05f, top() + S * 0.07f, S * 0.055f, CYAN, Paint.Align.RIGHT)
    }

    // =====================================================================
    // drawing
    // =====================================================================

    fun draw(c: Canvas) {
        btns.clear()
        c.drawColor(BG)
        when (st) {
            St.MENU -> { demo.draw(c, w, h, U); overlay(c); dim(c, 95); drawMenu(c) }
            St.SHOP -> { demo.draw(c, w, h, U); overlay(c); dim(c, 205); drawShop(c) }
            else -> {
                val wd = world ?: return
                wd.draw(c, w, h, U)
                overlay(c)
                val low = wd.hp < wd.maxHp * 0.3f && !wd.dead
                val hurtA = max(wd.hurtFlash, if (low) 0.35f + 0.25f * sin(t * 6f) else 0f)
                if (hurtA > 0f) {
                    fill.shader = hurtVignette
                    fill.alpha = (hurtA * 255).toInt().coerceIn(0, 255)
                    c.drawRect(0f, 0f, w, h, fill)
                    fill.shader = null; fill.alpha = 255
                }
                drawHud(c, wd)
                if (st == St.PLAY && joy) drawJoystick(c)
                when (st) {
                    St.LEVELUP -> drawLevelUp(c, wd)
                    St.PAUSE -> drawPause(c, wd)
                    St.OVER -> drawOver(c, wd)
                    else -> {}
                }
            }
        }
        if (toastT > 0f) {
            val a = (min(1f, toastT * 3f) * 255).toInt()
            tmp.set(w * 0.12f, h * 0.86f, w * 0.88f, h * 0.92f)
            fill.shader = null
            fill.color = withAlpha(0x15152A, (a * 0.95f).toInt())
            c.drawRoundRect(tmp, S * 0.03f, S * 0.03f, fill)
            text(c, toast, w / 2, h * 0.9f, S * 0.042f, Color.WHITE, alpha = a, maxW = w * 0.7f)
        }
    }

    private fun overlay(c: Canvas) {
        val v = vignette ?: return
        fill.shader = v
        c.drawRect(0f, 0f, w, h, fill)
        fill.shader = null
    }

    private fun drawJoystick(c: Canvas) {
        stroke.strokeWidth = S * 0.005f
        stroke.color = 0x40FFFFFF
        c.drawCircle(ax, ay, S * 0.09f, stroke)
        var dx = jx - ax; var dy = jy - ay
        val d = hypot(dx, dy)
        val m = S * 0.09f
        if (d > m) { dx = dx / d * m; dy = dy / d * m }
        fill.shader = null
        fill.color = 0x50FFFFFF
        c.drawCircle(ax + dx, ay + dy, S * 0.035f, fill)
    }

    private fun drawHud(c: Canvas, wd: World) {
        val top = top()
        val bx0 = S * 0.04f; val bx1 = w - S * 0.04f; val bh = S * 0.026f
        fill.shader = null
        fill.color = 0x38FFFFFF
        tmp.set(bx0, top, bx1, top + bh)
        c.drawRoundRect(tmp, bh / 2, bh / 2, fill)
        val f = (wd.xp / wd.xpNeed).coerceIn(0f, 1f)
        if (f > 0f) {
            tmp.set(bx0, top, bx0 + max(bh, (bx1 - bx0) * f), top + bh)
            fill.shader = xpShader
            c.drawRoundRect(tmp, bh / 2, bh / 2, fill)
            fill.shader = null
        }
        text(c, "LV ${wd.level}", bx0 + S * 0.018f, top + bh * 0.8f, bh * 0.85f, Color.WHITE, Paint.Align.LEFT)

        val rowY = top + bh + S * 0.075f
        // pause button
        val pxc = S * 0.075f
        btns["pause"] = RectF(pxc - S * 0.055f, rowY - S * 0.055f, pxc + S * 0.055f, rowY + S * 0.055f)
        fill.color = 0xB0FFFFFF.toInt()
        val pb = S * 0.022f
        c.drawRect(pxc - pb * 0.9f, rowY - pb * 1.1f, pxc - pb * 0.3f, rowY + pb * 1.1f, fill)
        c.drawRect(pxc + pb * 0.3f, rowY - pb * 1.1f, pxc + pb * 0.9f, rowY + pb * 1.1f, fill)

        // timer + hp
        val toGo = if (wd.time < World.BOSS1_T) World.BOSS1_T else World.RUN_TIME
        text(c, fmtTime(wd.time), w / 2, rowY + S * 0.022f, S * 0.07f, Color.WHITE)
        if (wd.boss == null && !wd.victory) {
            text(c, if (toGo == World.BOSS1_T) "BOSS AT 2:30" else "FINAL BOSS AT 5:00", w / 2, rowY + S * 0.06f, S * 0.026f, GREY)
        }
        val hw = S * 0.4f; val hy = rowY + S * 0.08f; val hh = S * 0.024f
        fill.color = 0x38FFFFFF
        tmp.set(w / 2 - hw / 2, hy, w / 2 + hw / 2, hy + hh)
        c.drawRoundRect(tmp, hh / 2, hh / 2, fill)
        val hf = (wd.hp / wd.maxHp).coerceIn(0f, 1f)
        if (hf > 0f) {
            fill.color = if (hf < 0.3f && (t * 6f).toInt() % 2 == 0) Color.WHITE else PINK
            tmp.set(w / 2 - hw / 2, hy, w / 2 - hw / 2 + max(hh, hw * hf), hy + hh)
            c.drawRoundRect(tmp, hh / 2, hh / 2, fill)
        }
        text(c, "${wd.hp.toInt()} / ${wd.maxHp.toInt()}", w / 2, hy + hh * 0.82f, hh * 0.85f, Color.WHITE)

        // kills
        text(c, "${wd.kills}", w - S * 0.05f, rowY + S * 0.015f, S * 0.055f, Color.WHITE, Paint.Align.RIGHT)
        text(c, "KILLS", w - S * 0.05f, rowY + S * 0.048f, S * 0.026f, GREY, Paint.Align.RIGHT)

        // boss bar
        val b = wd.boss
        if (b != null && b.alive) {
            val by = hy + hh + S * 0.075f
            text(c, wd.bossName, w / 2, by, S * 0.042f, World.E_COLORS[World.BOSS])
            fill.color = 0x40FFFFFF
            tmp.set(S * 0.1f, by + S * 0.018f, w - S * 0.1f, by + S * 0.042f)
            c.drawRoundRect(tmp, S * 0.012f, S * 0.012f, fill)
            fill.color = World.E_COLORS[World.BOSS]
            tmp.right = tmp.left + (w - S * 0.2f) * (b.hp / b.maxHp).coerceIn(0f, 1f)
            c.drawRoundRect(tmp, S * 0.012f, S * 0.012f, fill)
        }

        // banner
        if (wd.bannerT > 0f) {
            val age = 2f - wd.bannerT
            val pop = when {
                age < 0.15f -> 0.5f + age / 0.15f * 0.65f
                age < 0.3f -> 1.15f - (age - 0.15f)
                else -> 1f
            }
            val a = (min(1f, wd.bannerT * 2.5f) * 255).toInt()
            val y = h * 0.32f
            title(c, wd.banner, w / 2, y, S * 0.11f * pop, wd.bannerColor, a)
            if (wd.bannerSub.isNotEmpty()) text(c, wd.bannerSub, w / 2, y + S * 0.07f, S * 0.042f, Color.WHITE, alpha = a)
        }

        if (st == St.PLAY && store.runs < 3 && wd.time < 16f) {
            val a = (170 + 80 * sin(t * 4f)).toInt()
            val first = wd.time < 8f
            text(c, if (first) "DRAG ANYWHERE TO STEER" else "YOUR HEAD EATS THE SMALL ONES",
                w / 2, h - insetBottom - S * 0.14f, S * 0.045f, Color.WHITE, alpha = a)
            text(c, if (first) "CROSS YOUR OWN BODY TO CLOSE A LOOP" else "BIG ONES HURT · LOOP AROUND THEM",
                w / 2, h - insetBottom - S * 0.09f, S * 0.034f, CYAN, alpha = a)
        }
    }

    // ------------------------- level up -------------------------

    private fun drawLevelUp(c: Canvas, wd: World) {
        dim(c, 210)
        val k0 = min(1f, cardsT * 4f)
        val ty = top() + h * 0.12f
        glow(c, w / 2, ty - S * 0.04f, S * 0.45f, GOLD, (90 * k0).toInt())
        title(c, "LEVEL UP!", w / 2, ty, S * 0.13f * (0.6f + 0.4f * easeOutBack(k0)), GOLD)
        text(c, "LEVEL ${wd.level - wd.pendingLevels + 1} · CHOOSE ONE", w / 2, ty + S * 0.065f, S * 0.038f, 0xFFBBBBDD.toInt())
        val cw = S * 0.9f; val ch = S * 0.21f; val gap = S * 0.04f
        val y0 = ty + S * 0.13f
        for (k in 0 until 3) {
            val a = ((cardsT - 0.12f - k * 0.08f) * 4.5f).coerceIn(0f, 1f)
            val e = easeOutBack(a)
            val left = (w - cw) / 2 + (1f - e) * w
            val topY = y0 + k * (ch + gap)
            val r = RectF(left, topY, left + cw, topY + ch)
            if (a >= 1f && cardsT > 0.5f) btns["card$k"] = r
            drawCard(c, r, choices[k], wd, pressed == "card$k")
        }
        if (wd.rerolls > 0) {
            button(c, "reroll", w / 2, y0 + 3 * (ch + gap) + S * 0.05f, S * 0.5f, S * 0.11f,
                "REROLL (${wd.rerolls})", Up.COLORS[Up.CHAIN], cardsT > 0.5f)
        }
    }

    private fun drawCard(c: Canvas, r: RectF, id: Int, wd: World, down: Boolean) {
        val col = Up.color(id)
        val rad = S * 0.035f
        fill.shader = null
        fill.color = if (down) withAlpha(col, 90) else 0xF2101024.toInt()
        c.drawRoundRect(r, rad, rad, fill)
        stroke.strokeWidth = S * 0.006f
        stroke.color = col
        c.drawRoundRect(r, rad, rad, stroke)
        val ih = r.height()
        drawIcon(c, id, r.left + ih * 0.5f, r.centerY(), ih * 0.3f)
        val tx = r.left + ih * 0.95f
        val lvl = if (id >= 0) wd.ups[id] else 0
        val tag = when { id < 0 -> ""; lvl == 0 -> "NEW!"; else -> "LV $lvl → ${lvl + 1}" }
        text(c, tag, r.right - S * 0.035f, r.top + ih * 0.36f, S * 0.036f, if (lvl == 0) GOLD else col, Paint.Align.RIGHT)
        text(c, Up.name(id), tx, r.top + ih * 0.38f, S * 0.055f, Color.WHITE, Paint.Align.LEFT, maxW = r.right - tx - S * 0.2f)
        text(c, Up.desc(id, lvl + 1), tx, r.top + ih * 0.66f, S * 0.035f, 0xFFD0D0EA.toInt(), Paint.Align.LEFT, maxW = r.right - tx - S * 0.035f)
        if (id >= 0) {
            text(c, Up.KIND_NAMES[Up.KIND[id]], tx, r.top + ih * 0.88f, S * 0.026f, withAlpha(col, 210), Paint.Align.LEFT)
            val pr = S * 0.009f
            for (p in 0 until Up.MAX) {
                val px = r.right - S * 0.04f - (Up.MAX - 1 - p) * pr * 3f
                val py = r.top + ih * 0.86f
                fill.color = when { p < lvl -> col; p == lvl -> Color.WHITE; else -> 0x40FFFFFF }
                c.drawCircle(px, py, pr, fill)
            }
        }
    }

    private fun drawIcon(c: Canvas, id: Int, x: Float, y: Float, r: Float) {
        val col = Up.color(id)
        fill.shader = null
        fill.color = withAlpha(col, 45)
        c.drawCircle(x, y, r, fill)
        stroke.strokeWidth = r * 0.09f
        stroke.color = col
        c.drawCircle(x, y, r, stroke)
        val s = r * 0.58f
        fill.color = col
        stroke.strokeWidth = r * 0.13f
        when (id) {
            Up.SPARK -> {
                path.reset()
                path.moveTo(x + s * 0.2f, y - s); path.lineTo(x - s * 0.5f, y + s * 0.12f)
                path.lineTo(x - s * 0.02f, y + s * 0.12f); path.lineTo(x - s * 0.2f, y + s)
                path.lineTo(x + s * 0.5f, y - s * 0.12f); path.lineTo(x + s * 0.02f, y - s * 0.12f); path.close()
                c.drawPath(path, fill)
            }
            Up.BLADES -> {
                c.drawCircle(x, y, s * 0.28f, fill)
                for (k in 0 until 3) {
                    val a = t * 3f + k * TAU / 3
                    c.drawCircle(x + cos(a) * s * 0.78f, y + sin(a) * s * 0.78f, s * 0.2f, fill)
                }
            }
            Up.MINES -> {
                c.drawCircle(x, y, s * 0.45f, fill)
                for (k in 0 until 8) {
                    val a = k * TAU / 8
                    c.drawLine(x + cos(a) * s * 0.45f, y + sin(a) * s * 0.45f, x + cos(a) * s * 0.88f, y + sin(a) * s * 0.88f, stroke)
                }
            }
            Up.VENOM -> {
                c.drawCircle(x, y + s * 0.28f, s * 0.5f, fill)
                path.reset()
                path.moveTo(x, y - s * 0.95f); path.lineTo(x + s * 0.47f, y + s * 0.12f); path.lineTo(x - s * 0.47f, y + s * 0.12f); path.close()
                c.drawPath(path, fill)
            }
            Up.NOVA -> {
                c.drawCircle(x, y, s * 0.25f, fill)
                c.drawCircle(x, y, s * 0.58f, stroke)
                c.drawCircle(x, y, s * 0.92f, stroke)
            }
            Up.INFERNO -> {
                path.reset()
                path.moveTo(x, y - s)
                path.quadTo(x + s * 0.85f, y, x + s * 0.4f, y + s * 0.75f)
                path.quadTo(x, y + s * 1.05f, x - s * 0.4f, y + s * 0.75f)
                path.quadTo(x - s * 0.85f, y, x, y - s)
                c.drawPath(path, fill)
            }
            Up.CHAIN -> {
                path.reset()
                path.moveTo(x - s * 0.85f, y - s * 0.6f); path.lineTo(x - s * 0.1f, y - s * 0.15f)
                path.lineTo(x - s * 0.35f, y + s * 0.15f); path.lineTo(x + s * 0.85f, y + s * 0.7f)
                c.drawPath(path, stroke)
            }
            Up.SWIFT -> {
                for (k in 0..1) {
                    val ox = x - s * 0.45f + k * s * 0.6f
                    c.drawLine(ox, y - s * 0.6f, ox + s * 0.45f, y, stroke)
                    c.drawLine(ox + s * 0.45f, y, ox, y + s * 0.6f, stroke)
                }
            }
            Up.MAGNET -> {
                tmp.set(x - s * 0.7f, y - s * 0.6f, x + s * 0.7f, y + s * 0.8f)
                stroke.strokeWidth = r * 0.2f
                c.drawArc(tmp, 0f, 180f, false, stroke)
                c.drawLine(x - s * 0.7f, y + s * 0.1f, x - s * 0.7f, y - s * 0.7f, stroke)
                c.drawLine(x + s * 0.7f, y + s * 0.1f, x + s * 0.7f, y - s * 0.7f, stroke)
            }
            Up.GROWTH -> {
                c.drawLine(x, y + s * 0.85f, x, y - s * 0.6f, stroke)
                c.drawLine(x, y - s * 0.85f, x - s * 0.55f, y - s * 0.25f, stroke)
                c.drawLine(x, y - s * 0.85f, x + s * 0.55f, y - s * 0.25f, stroke)
            }
            Up.REGEN -> {
                c.drawCircle(x - s * 0.33f, y - s * 0.2f, s * 0.38f, fill)
                c.drawCircle(x + s * 0.33f, y - s * 0.2f, s * 0.38f, fill)
                path.reset()
                path.moveTo(x - s * 0.7f, y - s * 0.05f); path.lineTo(x + s * 0.7f, y - s * 0.05f); path.lineTo(x, y + s * 0.8f); path.close()
                c.drawPath(path, fill)
            }
            else -> {
                c.drawRect(x - s * 0.75f, y - s * 0.22f, x + s * 0.75f, y + s * 0.22f, fill)
                c.drawRect(x - s * 0.22f, y - s * 0.75f, x + s * 0.22f, y + s * 0.75f, fill)
            }
        }
    }

    // ------------------------- pause / over -------------------------

    private fun drawPause(c: Canvas, wd: World) {
        dim(c, 205)
        val ty = top() + h * 0.1f
        title(c, "PAUSED", w / 2, ty, S * 0.12f, Color.WHITE)
        text(c, "YOUR BUILD", w / 2, ty + S * 0.1f, S * 0.036f, GOLD)
        var n = 0
        val colW = (w - S * 0.12f) / 2
        for (id in 0 until Up.COUNT) {
            if (wd.ups[id] <= 0) continue
            val col = n % 2; val row = n / 2
            val x = S * 0.06f + col * colW
            val y = ty + S * 0.17f + row * S * 0.1f
            drawIcon(c, id, x + S * 0.04f, y, S * 0.035f)
            text(c, Up.NAMES[id], x + S * 0.095f, y - S * 0.002f, S * 0.034f, Color.WHITE, Paint.Align.LEFT, maxW = colW - S * 0.12f)
            text(c, "LV ${wd.ups[id]}", x + S * 0.095f, y + S * 0.034f, S * 0.026f, Up.COLORS[id], Paint.Align.LEFT)
            n++
        }
        val bw = S * 0.62f; val bh = S * 0.14f
        val by = max(ty + S * 0.25f + ((n + 1) / 2) * S * 0.1f, h * 0.62f)
        button(c, "resume", w / 2, by, bw, bh, "RESUME", wd.skin.head, filled = true)
        button(c, "quit", w / 2, by + bh * 1.25f, bw, bh * 0.8f, "END RUN", GREY)
    }

    private fun drawOver(c: Canvas, wd: World) {
        val k = min(1f, overT * 3f)
        dim(c, (215 * k).toInt())
        val a = (255 * k).toInt()
        var y = top() + h * 0.1f
        if (wd.victory) title(c, "VICTORY!", w / 2, y, S * 0.14f, GOLD, a)
        else title(c, "DEFEATED", w / 2, y, S * 0.13f, PINK, a)
        y += S * 0.17f
        text(c, fmtTime(wd.time), w / 2, y, S * 0.15f, Color.WHITE, alpha = a)
        y += S * 0.065f
        if (newRecordTime) text(c, "NEW BEST TIME!", w / 2, y, S * 0.045f, GOLD, alpha = a)
        else text(c, "BEST ${fmtTime(store.bestTime.toFloat())}", w / 2, y, S * 0.04f, GREY, alpha = a)
        if (!wd.victory && wd.killedBy >= 0) {
            y += S * 0.06f
            text(c, "SLAIN BY ${World.SRC_NAMES[wd.killedBy]}", w / 2, y, S * 0.032f, PINK, alpha = a)
        }
        y += S * 0.11f
        val col1 = w * 0.3f; val col2 = w * 0.7f
        fun stat(x: Float, yy: Float, v: String, label: String, hl: Boolean) {
            text(c, v, x, yy, S * 0.075f, if (hl) GOLD else Color.WHITE, alpha = a)
            text(c, label, x, yy + S * 0.04f, S * 0.028f, if (hl) GOLD else GREY, alpha = a)
        }
        stat(col1, y, "${wd.kills}", "KILLS", false)
        stat(col2, y, "${wd.bestCoil}", if (newRecordCoil) "BIGGEST COIL · BEST!" else "BIGGEST COIL", newRecordCoil)
        y += S * 0.14f
        stat(col1, y, "${wd.level}", "LEVEL", false)
        stat(col2, y, "${wd.bossesKilled}", "BOSSES", false)
        y += S * 0.13f
        text(c, "+$awarded ◆", w / 2, y, S * 0.08f, CYAN, alpha = a)
        text(c, "${store.crystals} ◆ TOTAL", w / 2, y + S * 0.045f, S * 0.03f, GREY, alpha = a)
        if (overT < 0.6f) return
        val bw = S * 0.66f; val bh = S * 0.13f
        var by = max(y + S * 0.15f, h * 0.68f)
        by = min(by, h - insetBottom - bh * 3.9f)
        if (canRevive(wd)) {
            val free = store.perk(Perk.REVIVE) > 0
            button(c, "revive", w / 2, by, bw, bh, "REVIVE", GOLD,
                sub = if (free) "SECOND SKIN · FREE" else "$REVIVE_COST ◆ · KEEP YOUR BUILD", filled = true)
            by += bh * 1.2f
        }
        button(c, "retry", w / 2, by, bw, bh, "PLAY AGAIN", wd.skin.head, filled = !canRevive(wd))
        by += bh * 1.2f
        val half = bw * 0.48f
        button(c, "upgrades", w / 2 - bw / 2 + half / 2, by, half, bh * 0.8f, "UPGRADES", VIOLET)
        button(c, "menu", w / 2 + bw / 2 - half / 2, by, half, bh * 0.8f, "MENU", GREY)
    }

    // ------------------------- menu / shop -------------------------

    private fun drawMenu(c: Canvas) {
        crystalsLabel(c)
        val ty = top() + h * 0.2f
        val sk = skin()
        glow(c, w / 2, ty - S * 0.05f, S * 0.55f, sk.colorAt(0f, t), 70)
        title(c, "NEON", w / 2, ty - S * 0.12f, S * 0.2f, sk.colorAt(0f, t))
        title(c, "COIL", w / 2, ty + S * 0.07f, S * 0.2f, sk.colorAt(1f, t))
        text(c, "LOOP YOUR TAIL · CRUSH THE SWARM", w / 2, ty + S * 0.15f, S * 0.042f, 0xFFD0D0EA.toInt())
        if (store.runs > 0) {
            text(c, "BEST ${fmtTime(store.bestTime.toFloat())}  ·  BIGGEST COIL ${store.bestCoil}  ·  WINS ${store.victories}",
                w / 2, ty + S * 0.21f, S * 0.032f, GREY, maxW = w * 0.9f)
        }
        val bw = S * 0.72f; val bh = S * 0.15f
        var y = max(h * 0.6f, ty + S * 0.45f)
        button(c, "play", w / 2, y, bw, bh, "PLAY", sk.head, filled = true)
        y += bh * 1.22f
        button(c, "upgrades", w / 2, y, bw, bh * 0.85f, "UPGRADES", VIOLET,
            sub = if (affordablePerk()) "SOMETHING TO BUY!" else "PERMANENT POWER")
        y += bh * 1.1f
        button(c, "skins", w / 2, y, bw, bh * 0.85f, "SKINS", GOLD)
        y += bh * 1.05f
        val sbw = bw * 0.48f
        button(c, "sound", w / 2 - bw / 2 + sbw / 2, y, sbw, bh * 0.6f, if (store.sound) "SOUND ON" else "SOUND OFF", GREY)
        button(c, "music", w / 2 + bw / 2 - sbw / 2, y, sbw, bh * 0.6f, if (store.music) "MUSIC ON" else "MUSIC OFF", GREY)
    }

    private fun affordablePerk(): Boolean {
        for (i in 0 until Perk.COUNT) {
            val l = store.perk(i)
            if (l < Perk.MAX[i] && store.crystals >= Perk.cost(i, l)) return true
        }
        return false
    }

    private fun drawShop(c: Canvas) {
        crystalsLabel(c)
        val ty = top() + S * 0.17f
        title(c, if (shopTab == 0) "UPGRADES" else "SKINS", w / 2, ty, S * 0.1f, Color.WHITE)
        val tw = S * 0.4f; val th = S * 0.09f
        val tabY = ty + S * 0.1f
        button(c, "tab0", w / 2 - tw / 2 - S * 0.01f, tabY, tw, th, "UPGRADES", VIOLET, filled = shopTab == 0)
        button(c, "tab1", w / 2 + tw / 2 + S * 0.01f, tabY, tw, th, "SKINS", GOLD, filled = shopTab == 1)
        val listTop = tabY + th
        val backY = h - insetBottom - S * 0.11f
        if (shopTab == 0) drawPerks(c, listTop + S * 0.03f, backY - S * 0.09f) else drawSkins(c, listTop + S * 0.03f, backY - S * 0.09f)
        button(c, "back", w / 2, backY, S * 0.5f, S * 0.11f, "BACK", GREY)
    }

    private fun drawPerks(c: Canvas, y0: Float, y1: Float) {
        val rowH = min(S * 0.13f, (y1 - y0) / Perk.COUNT)
        for (i in 0 until Perk.COUNT) {
            val lvl = store.perk(i)
            val maxed = lvl >= Perk.MAX[i]
            val cost = if (maxed) 0 else Perk.cost(i, lvl)
            val afford = !maxed && store.crystals >= cost
            val r = RectF(S * 0.05f, y0 + i * rowH, w - S * 0.05f, y0 + (i + 1) * rowH - S * 0.018f)
            if (!maxed) btns["perk$i"] = r
            fill.shader = null
            fill.color = if (pressed == "perk$i") withAlpha(VIOLET, 80) else 0xD00E0E20.toInt()
            c.drawRoundRect(r, S * 0.025f, S * 0.025f, fill)
            stroke.strokeWidth = S * 0.004f
            stroke.color = if (afford) GOLD else 0x40FFFFFF
            c.drawRoundRect(r, S * 0.025f, S * 0.025f, stroke)
            val tx = r.left + S * 0.03f
            text(c, Perk.NAMES[i], tx, r.top + r.height() * 0.42f, r.height() * 0.3f, Color.WHITE, Paint.Align.LEFT)
            text(c, Perk.DESC[i], tx, r.top + r.height() * 0.78f, r.height() * 0.22f, 0xFFB0B0CC.toInt(), Paint.Align.LEFT)
            val pr = r.height() * 0.06f
            for (p in 0 until Perk.MAX[i]) {
                fill.color = if (p < lvl) VIOLET else 0x40FFFFFF
                c.drawCircle(r.left + r.width() * 0.52f + p * pr * 3f, r.top + r.height() * 0.38f, pr, fill)
            }
            val label = if (maxed) "MAXED" else "$cost ◆"
            text(c, label, r.right - S * 0.03f, r.top + r.height() * 0.62f, r.height() * 0.3f,
                when { maxed -> GREY; afford -> GOLD; else -> 0xFF6C6C90.toInt() }, Paint.Align.RIGHT)
        }
    }

    private fun drawSkins(c: Canvas, y0: Float, y1: Float) {
        val gap = S * 0.035f
        val cw = (w - gap * 3) / 2
        val ch = min(S * 0.26f, (y1 - y0 - gap * 3) / 4)
        for ((i, s) in SKINS.withIndex()) {
            val col = i % 2; val row = i / 2
            val l = gap + col * (cw + gap)
            val tp = y0 + row * (ch + gap)
            val r = RectF(l, tp, l + cw, tp + ch)
            btns["skin$i"] = r
            val owned = store.owns(i)
            val equipped = store.skin == i
            fill.shader = null
            fill.color = if (pressed == "skin$i") withAlpha(s.colorAt(0f, t), 70) else 0xD00E0E20.toInt()
            c.drawRoundRect(r, S * 0.03f, S * 0.03f, fill)
            stroke.strokeWidth = if (equipped) S * 0.008f else S * 0.004f
            stroke.color = if (equipped) s.colorAt(0f, t) else withAlpha(s.colorAt(0f, t), if (owned) 140 else 60)
            c.drawRoundRect(r, S * 0.03f, S * 0.03f, stroke)
            drawSnakePreview(c, s, r.left + cw * 0.15f, r.right - cw * 0.12f, r.top + ch * 0.38f, ch * 0.1f, ch * 0.13f, if (owned) 255 else 120)
            text(c, s.name, r.left + cw * 0.08f, r.top + ch * 0.8f, ch * 0.17f, Color.WHITE, Paint.Align.LEFT, if (owned) 255 else 160)
            val (label, lc) = when {
                equipped -> "EQUIPPED" to s.colorAt(0f, t)
                owned -> "EQUIP" to GREY
                store.crystals >= s.price -> "${s.price} ◆" to GOLD
                else -> "${s.price} ◆" to 0xFF6C6C90.toInt()
            }
            text(c, label, r.right - cw * 0.06f, r.top + ch * 0.8f, ch * 0.14f, lc, Paint.Align.RIGHT)
        }
    }

    private fun drawSnakePreview(c: Canvas, s: Skin, x0: Float, x1: Float, y: Float, amp: Float, width: Float, alpha: Int) {
        val n = 22
        var px = x0; var py = y + sin(t * 3f) * amp
        for (k in 1..n) {
            val f = k / n.toFloat()
            val nx = x0 + (x1 - x0) * f
            val ny = y + sin(t * 3f + f * 6f) * amp
            stroke.strokeWidth = width * (1f - 0.5f * f)
            stroke.color = withAlpha(s.colorAt(f, t), alpha)
            c.drawLine(px, py, nx, ny, stroke)
            px = nx; py = ny
        }
        fill.shader = null
        fill.color = withAlpha(s.colorAt(0f, t), alpha)
        c.drawCircle(x0, y + sin(t * 3f) * amp, width * 0.75f, fill)
    }
}
