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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Screens, HUD and input. The simulation itself lives in [World]. */
class Game(ctx: Context) {
    companion object {
        const val REVIVE_COST = 75
        /** Clearing this level (the first boss) unlocks endless mode. */
        const val ENDLESS_AFTER = STAGES
        private const val GREY = 0xFF8C8CB0.toInt()
        private const val PINK = 0xFFFF3B6B.toInt()
        private const val VIOLET = 0xFFC86BFF.toInt()
        private const val CYAN = 0xFF4DE8FF.toInt()
        private const val GREEN = 0xFF5CFF8A.toInt()
        private const val SOFT = 0xFFD0D0EA.toInt()
        private const val PANEL = 0xE60C0C1C.toInt()
    }

    enum class St { MENU, MAP, BRIEF, PLAY, LEVELUP, PAUSE, OVER, CLEAR, SHOP }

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
    private var newRecordCoil = false
    private var newEndlessBest = false
    private var shopTab = 0
    private var shopFrom = St.MENU
    private var toast = ""
    private var toastT = 0f
    private var starsTotal = 0

    // world map and level briefing
    var mapPage = 0
        private set
    private var mapSlide = 0f
    var brief: LevelDef? = null
        private set
    private var briefFrom = St.MAP
    private var briefT = 0f

    // result of the last level clear
    var clearStars = 0
        private set
    private var newStars = 0
    private var clearT = 0f
    private var starsShown = 0
    private var rewardBonus = 0
    private var rewardStars = 0
    private var firstClear = false
    private var unlockedWorld = -1
    private var endlessUnlocked = false

    // input
    private var pid = -1
    private var ax = 0f
    private var ay = 0f
    private var jx = 0f
    private var jy = 0f
    private var joy = false
    private var pressed: String? = null
    private var downX = 0f
    private var downY = 0f
    private var swiping = false
    private var dragX = 0f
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
    private val vignettes = arrayOfNulls<Shader>(THEMES.size)
    private var hurtVignette: Shader? = null
    private var xpShader: Shader? = null
    private val path = Path()
    private val tmp = RectF()
    private val pos = FloatArray(2)
    private var dimColor = 0xFF03030A.toInt()
    private val starPath = Path().apply {
        for (k in 0 until 10) {
            val a = -PIF / 2f + k * PIF / 5f
            val rr = if (k % 2 == 0) 1f else 0.46f
            if (k == 0) moveTo(cos(a) * rr, sin(a) * rr) else lineTo(cos(a) * rr, sin(a) * rr)
        }
        close()
    }

    init {
        audio.soundOn = store.sound
        audio.setMusic(store.music)
        demo.skin = skin()
        val p = nextLevel().world
        demo.themeIdx = p
        mapPage = p
        audio.setTheme(p)
        starsTotal = store.totalStars()
    }

    fun skin(): Skin = SKINS[store.skin.coerceIn(0, SKINS.size - 1)]

    /** The level PLAY leads to: the first one not cleared yet. */
    fun nextLevel(): LevelDef = LEVELS[(store.unlocked - 1).coerceIn(0, LEVELS.size - 1)]

    fun endlessOpen() = store.unlocked > ENDLESS_AFTER

    private fun campaignDone() = store.unlocked > LEVELS.size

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
        vignettes.fill(null)
        hurtVignette = RadialGradient(w / 2, h / 2, hypot(w, h) * 0.6f,
            intArrayOf(Color.TRANSPARENT, 0x00FF1030, 0xD0FF1030.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        xpShader = LinearGradient(S * 0.04f, 0f, w - S * 0.04f, 0f, CYAN, VIOLET, Shader.TileMode.CLAMP)
    }

    private fun vignette(th: Int): Shader = vignettes[th] ?: RadialGradient(w / 2, h / 2, hypot(w, h) * 0.62f,
        intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, withAlpha(THEMES[th].deep, 0xC8)),
        floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP).also { vignettes[th] = it }

    private fun top() = max(insetTop, S * 0.03f)

    fun onPause() {
        if (st == St.PLAY) st = St.PAUSE
        releaseJoy()
        audio.pause()
    }

    fun onResume() = audio.resume()

    /** @return true if the back press was consumed. */
    fun onBack(): Boolean {
        when (st) {
            St.PLAY -> { st = St.PAUSE; releaseJoy() }
            St.LEVELUP -> {}
            St.PAUSE -> st = St.PLAY
            St.OVER, St.CLEAR -> leaveRun()
            St.SHOP -> if (shopFrom == St.MAP) openMap(mapPage) else goMenu()
            St.BRIEF -> if (briefFrom == St.MAP) openMap(mapPage) else goMenu()
            St.MAP -> goMenu()
            St.MENU -> return false
        }
        return true
    }

    private fun releaseJoy() {
        pid = -1; joy = false; pressed = null
        if (swiping) { swiping = false; mapSlide += dragX; dragX = 0f }
        world?.steering = false
    }

    // =====================================================================
    // navigation
    // =====================================================================

    fun goMenu() {
        st = St.MENU
        world = null
        val p = nextLevel().world
        demo.themeIdx = p
        starsTotal = store.totalStars()
        audio.setTheme(p)
        audio.musicRate(1f)
    }

    fun openMap(page: Int) {
        st = St.MAP
        world = null
        mapPage = page.coerceIn(0, THEMES.size - 1)
        mapSlide = 0f; dragX = 0f
        demo.themeIdx = mapPage
        starsTotal = store.totalStars()
        audio.setTheme(mapPage)
        audio.musicRate(1f)
    }

    private fun changePage(d: Int) {
        val np = (mapPage + d).coerceIn(0, THEMES.size - 1)
        if (np == mapPage) { mapSlide += dragX; dragX = 0f; return }
        mapSlide += dragX + d * w
        dragX = 0f
        mapPage = np
        demo.themeIdx = np
        audio.setTheme(np)
        haptics.buzz(10, 60)
    }

    fun openBrief(l: LevelDef, from: St) {
        brief = l
        briefFrom = from
        briefT = 0f
        mapPage = l.world
        demo.themeIdx = l.world
        audio.setTheme(l.world)
        audio.musicRate(1f)
        world = null
        st = St.BRIEF
    }

    private fun playNext() {
        if (campaignDone()) { openMap(THEMES.size - 1); return }
        val l = nextLevel()
        // a brand-new player goes straight into the action
        if (l.num == 1 && store.runs == 0) startLevel(l) else openBrief(l, St.MENU)
    }

    private fun tapNode(num: Int) {
        val l = LEVELS[num - 1]
        if (num > store.unlocked) {
            showToast(if (l.stage == 0 && l.world > 0) "DEFEAT ${THEMES[l.world - 1].boss.name} FIRST" else "CLEAR LEVEL ${num - 1} FIRST")
            haptics.buzz(20, 80)
            return
        }
        openBrief(l, St.MAP)
    }

    private fun openShop(tab: Int) {
        shopFrom = when (st) {
            St.OVER, St.CLEAR -> if (world?.lvl != null) St.MAP else St.MENU
            St.MAP -> St.MAP
            else -> St.MENU
        }
        if (st == St.OVER || st == St.CLEAR) {
            settleRun()
            world?.lvl?.let { mapPage = it.world; demo.themeIdx = it.world }
            world = null
        }
        st = St.SHOP
        shopTab = tab
    }

    // =====================================================================
    // run flow
    // =====================================================================

    fun startLevel(l: LevelDef) {
        audio.setTheme(l.world)
        beginRun(World(false, store, audio, haptics, l))
    }

    fun startLevel(num: Int) = startLevel(LEVELS[num - 1])

    fun startEndless() {
        audio.setTheme(0)
        beginRun(World(false, store, audio, haptics, null, true))
    }

    private fun beginRun(wd: World) {
        wd.skin = skin()
        wd.setView(w / (2f * U), h / (2f * U))
        world = wd
        awarded = 0; runCounted = false
        newRecordCoil = false; newEndlessBest = false
        st = St.PLAY
        releaseJoy()
        audio.musicRate(1f)
    }

    private fun restart() {
        val wd = world ?: return
        settleRun()
        val l = wd.lvl
        if (l != null) startLevel(l) else startEndless()
    }

    /** Leaves a finished or abandoned run: to the map for levels, to the menu for endless. */
    private fun leaveRun() {
        val wd = world
        settleRun()
        val l = wd?.lvl
        when {
            l == null -> goMenu()
            st == St.CLEAR && unlockedWorld >= 0 -> openMap(unlockedWorld)
            else -> openMap(l.world)
        }
    }

    private fun runReward(wd: World) =
        wd.kills / 5 + (wd.time / 6f).toInt() + wd.bossesKilled * 50 + wd.level * 2

    /** Pays out crystals and records for the run so far (safe to call more than once). */
    private fun settleRun() {
        val wd = world ?: return
        val r = runReward(wd)
        if (r > awarded) { store.crystals = store.crystals + (r - awarded); awarded = r }
        if (!runCounted) { runCounted = true; store.runs = store.runs + 1 }
        if (wd.bestCoil > store.bestCoil) { store.bestCoil = wd.bestCoil; newRecordCoil = true }
        if (wd.kills > store.bestKills) store.bestKills = wd.kills
        if (wd.endless && wd.time.toInt() > store.endlessBest) { store.endlessBest = wd.time.toInt(); newEndlessBest = true }
    }

    private fun enterOver() {
        st = St.OVER
        overT = 0f
        releaseJoy()
        settleRun()
    }

    private fun enterClear() {
        val wd = world ?: return
        val l = wd.lvl ?: return
        settleRun()
        var mask = 1
        if (wd.hpAtClear >= 0.5f) mask = mask or 2
        if (wd.bestCoil >= l.star3) mask = mask or 4
        val old = store.stars(l.num)
        clearStars = mask
        newStars = mask and old.inv()
        firstClear = old == 0
        store.setStars(l.num, old or mask)
        rewardBonus = if (firstClear) 40 + 6 * (l.num - 1) else 10 + (l.num - 1) / 2
        rewardStars = 20 * Integer.bitCount(newStars)
        store.crystals = store.crystals + rewardBonus + rewardStars
        store.victories = store.victories + 1
        unlockedWorld = -1
        endlessUnlocked = false
        if (l.num >= store.unlocked) {
            store.unlocked = l.num + 1
            if (l.isBoss && l.world + 1 < THEMES.size) unlockedWorld = l.world + 1
            if (l.num == ENDLESS_AFTER) endlessUnlocked = true
        }
        starsTotal = store.totalStars()
        st = St.CLEAR
        clearT = 0f
        starsShown = 0
        releaseJoy()
    }

    private fun nextAfterClear() {
        val l = world?.lvl ?: return
        if (l.num >= LEVELS.size) startEndless() else openBrief(LEVELS[l.num], St.MAP)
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

    private fun starTime(k: Int) = 0.45f + k * 0.38f

    fun update(dt: Float) {
        t += dt
        toastT -= dt
        mapSlide *= exp(-dt * 13f)
        if (abs(mapSlide) < 0.5f) mapSlide = 0f
        when (st) {
            St.MENU, St.SHOP, St.MAP -> demo.update(dt)
            St.BRIEF -> { demo.update(dt); briefT += dt }
            St.PLAY -> {
                val wd = world ?: return
                wd.update(dt)
                if (wd.pendingLevels > 0 && !wd.dead && !wd.victory) openLevelUp()
                else if (wd.dead && wd.deadT > 1.3f) enterOver()
                else if (wd.victory && wd.victoryT > 2.2f) { if (wd.lvl != null) enterClear() else enterOver() }
            }
            St.LEVELUP -> cardsT += dt
            St.OVER -> { overT += dt; world?.update(dt) }
            St.CLEAR -> {
                clearT += dt
                world?.update(dt)
                while (starsShown < 3 && clearT >= starTime(starsShown)) {
                    if (clearStars and (1 shl starsShown) != 0) {
                        audio.play("gem", 1f, 1f + 0.2f * starsShown)
                        haptics.buzz(25, 120 + 40 * starsShown)
                    }
                    starsShown++
                }
            }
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
                    downX = x; downY = y; swiping = false; dragX = 0f
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (pid == -1) return
                val i = e.findPointerIndex(pid)
                if (i < 0) return
                val x = e.getX(i); val y = e.getY(i)
                if (st == St.PLAY) {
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
                } else if (st == St.MAP) {
                    val dx = x - downX
                    if (!swiping && abs(dx) > S * 0.04f && abs(dx) > abs(y - downY)) { swiping = true; pressed = null }
                    if (swiping) dragX = dx
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                if (e.getPointerId(i) == pid) {
                    pid = -1
                    when {
                        st == St.PLAY -> { joy = false; world?.steering = false }
                        swiping -> {
                            swiping = false
                            when {
                                dragX < -S * 0.12f -> changePage(1)
                                dragX > S * 0.12f -> changePage(-1)
                                else -> { mapSlide += dragX; dragX = 0f }
                            }
                        }
                        else -> {
                            val b = btnAt(e.getX(i), e.getY(i))
                            if (b != null && b == pressed) onButton(b)
                            pressed = null
                        }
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
        if (st == St.CLEAR && clearT < 1.4f) return null
        for ((k, r) in btns) if (k != "pause" && hit(r, x, y)) return k
        return null
    }

    /** Presses an on-screen button by id, if the last frame drew it (used by tests). */
    fun click(id: String): Boolean {
        if (!btns.containsKey(id)) return false
        onButton(id)
        return true
    }

    private fun onButton(id: String) {
        audio.play("select")
        when {
            id == "play" -> playNext()
            id == "levels" -> openMap(nextLevel().world)
            id == "endless" -> {
                if (endlessOpen()) startEndless()
                else { showToast("DEFEAT ${THEMES[0].boss.name} TO UNLOCK"); haptics.buzz(20, 80) }
            }
            id == "upgrades" -> openShop(0)
            id == "skins" -> openShop(1)
            id == "tab0" -> shopTab = 0
            id == "tab1" -> shopTab = 1
            id == "sound" -> { store.sound = !store.sound; audio.soundOn = store.sound }
            id == "music" -> { store.music = !store.music; audio.setMusic(store.music) }
            id == "prev" -> changePage(-1)
            id == "next" && st == St.MAP -> changePage(1)
            id.startsWith("node") -> tapNode(id.removePrefix("node").toInt())
            id == "start" -> brief?.let { startLevel(it) }
            id == "back" -> onBack()
            id == "resume" -> st = St.PLAY
            id == "restart" || id == "retry" || id == "replay" -> restart()
            id == "quit" || id == "map" -> leaveRun()
            id == "menu" -> { settleRun(); goMenu() }
            id == "next" -> nextAfterClear()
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
    // text helpers
    // =====================================================================

    private fun fmtTime(sec: Float): String {
        val s = sec.toInt().coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }

    private fun goalShort(l: LevelDef): String = when (l.goal) {
        Goal.SLAY -> "SLAY ${l.target}"
        Goal.SURVIVE -> "SURVIVE ${fmtTime(l.target.toFloat())}"
        Goal.BIG_COILS -> "${l.target} COILS OF ${l.coilSize}+"
        Goal.ELITES -> "${l.target} ELITES"
        else -> "BOSS · ${l.theme.boss.name}"
    }

    private fun goalHint(l: LevelDef): String = when (l.goal) {
        Goal.SLAY -> "BITES AND COILS BOTH COUNT"
        Goal.SURVIVE -> "STAY ALIVE UNTIL THE CLOCK RUNS OUT"
        Goal.BIG_COILS -> "LOOP ${l.coilSize} OR MORE ENEMIES IN ONE COIL"
        Goal.ELITES -> "ELITES WEAR A GOLD RING · LOOP THEM"
        else -> l.theme.boss.title
    }

    /** Enemy types in [l] the player has never met (most dangerous last). */
    private fun newThreats(l: LevelDef): List<Int> {
        val out = ArrayList<Int>()
        val seen = store.seen
        for (type in intArrayOf(World.BRUTE, World.SPITTER, World.SPLITTER, World.DASHER, World.BOMBER, World.TOTEM)) {
            val inLevel = l.weights[type] > 0f || (l.isBoss && l.theme.boss.minion == type)
            if (inLevel && (seen and (1 shl type)) == 0) out.add(type)
        }
        return out
    }

    private fun easeOutBack(x: Float): Float {
        val c1 = 1.70158f; val c3 = c1 + 1f
        val k = x - 1f
        return 1f + c3 * k * k * k + c1 * k * k
    }

    // =====================================================================
    // drawing helpers
    // =====================================================================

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
        fill.color = withAlpha(dimColor, a)
        c.drawRect(0f, 0f, w, h, fill)
    }

    private fun panel(c: Canvas, r: RectF, accent: Int, alpha: Int = 255) {
        fill.shader = null
        fill.color = withAlpha(PANEL, Color.alpha(PANEL) * alpha / 255)
        c.drawRoundRect(r, S * 0.035f, S * 0.035f, fill)
        stroke.strokeWidth = S * 0.004f
        stroke.color = withAlpha(accent, 150 * alpha / 255)
        c.drawRoundRect(r, S * 0.035f, S * 0.035f, stroke)
    }

    private fun button(c: Canvas, id: String, cx: Float, cy: Float, bw: Float, bh: Float, label: String,
                       accent: Int, enabled: Boolean = true, sub: String? = null, filled: Boolean = false,
                       dimmed: Boolean = false) {
        val r = RectF(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2)
        if (enabled) btns[id] = r
        val isPressed = pressed == id
        val rad = bh * 0.3f
        fill.shader = null
        fill.color = when {
            isPressed -> withAlpha(accent, 120)
            filled && enabled && !dimmed -> withAlpha(accent, 60)
            else -> 0xD00C0C1C.toInt()
        }
        c.drawRoundRect(r, rad, rad, fill)
        stroke.strokeWidth = S * 0.006f
        stroke.color = withAlpha(accent, if (enabled && !dimmed) 255 else 70)
        c.drawRoundRect(r, rad, rad, stroke)
        val a = if (enabled && !dimmed) 255 else 110
        if (sub == null) {
            text(c, label, cx, cy + bh * 0.14f, bh * 0.4f, Color.WHITE, alpha = a, maxW = bw * 0.9f)
        } else {
            text(c, label, cx, cy + bh * 0.04f, bh * 0.34f, Color.WHITE, alpha = a, maxW = bw * 0.9f)
            text(c, sub, cx, cy + bh * 0.32f, bh * 0.2f, accent, alpha = a, maxW = bw * 0.9f)
        }
    }

    private fun drawStar(c: Canvas, x: Float, y: Float, r: Float, color: Int, filled: Boolean, alpha: Int = 255) {
        c.save(); c.translate(x, y); c.scale(r, r)
        fill.shader = null
        if (filled) {
            fill.color = withAlpha(color, alpha)
            c.drawPath(starPath, fill)
        } else {
            fill.color = withAlpha(0x000000, alpha * 2 / 5)
            c.drawPath(starPath, fill)
            stroke.strokeWidth = 0.12f
            stroke.color = withAlpha(color, alpha * 3 / 5)
            c.drawPath(starPath, stroke)
        }
        c.restore()
    }

    private fun drawStars(c: Canvas, x: Float, y: Float, r: Float, mask: Int, alpha: Int = 255) {
        for (k in 0..2) drawStar(c, x + (k - 1) * r * 2.3f, y, r, GOLD, mask and (1 shl k) != 0, alpha)
    }

    private fun drawLock(c: Canvas, x: Float, y: Float, s: Float, color: Int) {
        fill.shader = null
        fill.color = color
        tmp.set(x - s * 0.7f, y - s * 0.1f, x + s * 0.7f, y + s * 0.9f)
        c.drawRoundRect(tmp, s * 0.18f, s * 0.18f, fill)
        stroke.color = color
        stroke.strokeWidth = s * 0.24f
        tmp.set(x - s * 0.45f, y - s * 0.8f, x + s * 0.45f, y + s * 0.2f)
        c.drawArc(tmp, 180f, 180f, false, stroke)
        c.drawLine(x - s * 0.45f, y - s * 0.3f, x - s * 0.45f, y, stroke)
        c.drawLine(x + s * 0.45f, y - s * 0.3f, x + s * 0.45f, y, stroke)
    }

    private fun drawCheck(c: Canvas, x: Float, y: Float, s: Float, ok: Boolean) {
        stroke.strokeWidth = s * 0.3f
        if (ok) {
            stroke.color = GREEN
            path.reset()
            path.moveTo(x - s * 0.6f, y); path.lineTo(x - s * 0.15f, y + s * 0.45f); path.lineTo(x + s * 0.65f, y - s * 0.5f)
            c.drawPath(path, stroke)
        } else {
            stroke.color = 0xFF6C6C90.toInt()
            c.drawLine(x - s * 0.45f, y - s * 0.45f, x + s * 0.45f, y + s * 0.45f, stroke)
            c.drawLine(x + s * 0.45f, y - s * 0.45f, x - s * 0.45f, y + s * 0.45f, stroke)
        }
    }

    private fun arrowButton(c: Canvas, id: String, x: Float, y: Float, dir: Int, color: Int) {
        val r = S * 0.058f
        btns[id] = RectF(x - r * 1.3f, y - r * 1.3f, x + r * 1.3f, y + r * 1.3f)
        fill.shader = null
        fill.color = if (pressed == id) withAlpha(color, 110) else PANEL
        c.drawCircle(x, y, r, fill)
        stroke.strokeWidth = S * 0.005f
        stroke.color = withAlpha(color, 200)
        c.drawCircle(x, y, r, stroke)
        path.reset()
        path.moveTo(x + dir * r * 0.45f, y)
        path.lineTo(x - dir * r * 0.3f, y - r * 0.45f)
        path.lineTo(x - dir * r * 0.3f, y + r * 0.45f)
        path.close()
        fill.color = color
        c.drawPath(path, fill)
    }

    /** A boss drawn at screen scale, eyes drifting idly. */
    private fun portrait(c: Canvas, def: BossDef, x: Float, y: Float, r: Float) {
        val k = r / def.r
        c.save(); c.translate(x, y); c.scale(k, k)
        demo.drawBossBody(c, def, 0f, 0f, def.r, def.color, cos(t * 0.8f) * 0.6f, 0.5f + 0.3f * sin(t * 1.1f), t)
        c.restore()
    }

    private fun crystalsLabel(c: Canvas) {
        text(c, "${store.crystals} ◆", w - S * 0.05f, top() + S * 0.07f, S * 0.055f, CYAN, Paint.Align.RIGHT)
    }

    private fun starsLabel(c: Canvas) {
        val y = top() + S * 0.07f
        drawStar(c, S * 0.075f, y - S * 0.018f, S * 0.03f, GOLD, true)
        text(c, "$starsTotal / ${LEVELS.size * 3}", S * 0.12f, y, S * 0.05f, GOLD, Paint.Align.LEFT)
    }

    // =====================================================================
    // drawing
    // =====================================================================

    fun draw(c: Canvas) {
        btns.clear()
        val wd = world
        val th = when {
            wd != null && (st == St.PLAY || st == St.LEVELUP || st == St.PAUSE || st == St.OVER || st == St.CLEAR) -> wd.themeIdx
            else -> demo.themeIdx
        }
        dimColor = THEMES[th].deep
        c.drawColor(THEMES[th].bg)
        when (st) {
            St.MENU -> { demo.draw(c, w, h, U); overlay(c, th); dim(c, 95); drawMenu(c) }
            St.MAP -> { demo.draw(c, w, h, U); overlay(c, th); dim(c, 150); drawMap(c) }
            St.BRIEF -> { demo.draw(c, w, h, U); overlay(c, th); dim(c, 205); drawBrief(c) }
            St.SHOP -> { demo.draw(c, w, h, U); overlay(c, th); dim(c, 205); drawShop(c) }
            else -> {
                if (wd == null) return
                wd.draw(c, w, h, U)
                overlay(c, th)
                val low = wd.hp < wd.maxHp * 0.3f && !wd.dead && !wd.victory
                val hurtA = max(wd.hurtFlash, if (low) 0.35f + 0.25f * sin(t * 6f) else 0f)
                if (hurtA > 0f) {
                    fill.shader = hurtVignette
                    fill.alpha = (hurtA * 255).toInt().coerceIn(0, 255)
                    c.drawRect(0f, 0f, w, h, fill)
                    fill.shader = null; fill.alpha = 255
                }
                if (st != St.CLEAR && st != St.OVER) drawHud(c, wd)
                if (st == St.PLAY && joy) drawJoystick(c)
                when (st) {
                    St.LEVELUP -> drawLevelUp(c, wd)
                    St.PAUSE -> drawPause(c, wd)
                    St.OVER -> drawOver(c, wd)
                    St.CLEAR -> drawClear(c, wd)
                    else -> {}
                }
            }
        }
        if (toastT > 0f) {
            val a = (min(1f, toastT * 3f) * 255).toInt()
            tmp.set(w * 0.1f, h * 0.86f, w * 0.9f, h * 0.92f)
            fill.shader = null
            fill.color = withAlpha(0x15152A, (a * 0.95f).toInt())
            c.drawRoundRect(tmp, S * 0.03f, S * 0.03f, fill)
            text(c, toast, w / 2, h * 0.9f, S * 0.042f, Color.WHITE, alpha = a, maxW = w * 0.74f)
        }
    }

    private fun overlay(c: Canvas, th: Int) {
        fill.shader = vignette(th)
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

    // ------------------------- HUD -------------------------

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

        // objective
        val l = wd.lvl
        var big: String
        var small: String
        var done = false
        if (l == null) {
            big = fmtTime(wd.time)
            small = if (store.endlessBest > 0) "ENDLESS · BEST ${fmtTime(store.endlessBest.toFloat())}" else "ENDLESS"
        } else when (l.goal) {
            Goal.SLAY -> { big = "${min(wd.kills, l.target)} / ${l.target}"; small = "SLAY"; done = wd.kills >= l.target }
            Goal.SURVIVE -> { big = fmtTime((l.target - wd.time).coerceAtLeast(0f) + 0.999f); small = "SURVIVE" }
            Goal.BIG_COILS -> { big = "${min(wd.bigCoils, l.target)} / ${l.target}"; small = "COILS OF ${l.coilSize}+" }
            Goal.ELITES -> { big = "${min(wd.elitesKilled, l.target)} / ${l.target}"; small = "ELITES" }
            else -> {
                val eta = wd.bossEta()
                if (eta > 0f) { big = fmtTime(eta + 0.999f); small = "${l.theme.boss.name} IN" }
                else { big = fmtTime(wd.time); small = "DEFEAT THE BOSS" }
            }
        }
        if (wd.victory) { big = "CLEAR!"; done = true }
        text(c, big, w / 2, rowY + S * 0.022f, S * 0.07f, if (done) GOLD else Color.WHITE)
        text(c, small, w / 2, rowY + S * 0.06f, S * 0.026f, l?.theme?.accent ?: GREY, maxW = S * 0.5f)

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

        // right: the third star's coil target in levels, kills in endless
        val rx = w - S * 0.05f
        if (l != null) {
            val got = wd.bestCoil >= l.star3
            text(c, "${wd.bestCoil}", rx, rowY + S * 0.015f, S * 0.055f, if (got) GOLD else Color.WHITE, Paint.Align.RIGHT)
            text(c, "COIL", rx - S * 0.03f, rowY + S * 0.048f, S * 0.026f, if (got) GOLD else GREY, Paint.Align.RIGHT)
            drawStar(c, rx - S * 0.012f, rowY + S * 0.039f, S * 0.012f, GOLD, got)
            text(c, "${l.star3}", rx - S * 0.03f, rowY + S * 0.078f, S * 0.022f, GREY, Paint.Align.RIGHT)
        } else {
            text(c, "${wd.kills}", rx, rowY + S * 0.015f, S * 0.055f, Color.WHITE, Paint.Align.RIGHT)
            text(c, "KILLS", rx, rowY + S * 0.048f, S * 0.026f, GREY, Paint.Align.RIGHT)
        }

        // boss bar
        val b = wd.boss
        if (b != null && b.alive) {
            val by = hy + hh + S * 0.075f
            val bc = wd.bossDef.color
            text(c, wd.bossName, w / 2, by, S * 0.042f, bc)
            fill.color = 0x40FFFFFF
            tmp.set(S * 0.1f, by + S * 0.018f, w - S * 0.1f, by + S * 0.042f)
            c.drawRoundRect(tmp, S * 0.012f, S * 0.012f, fill)
            fill.color = if (b.enraged && (t * 8f).toInt() % 2 == 0) Color.WHITE else bc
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
            if (wd.bannerSub.isNotEmpty()) text(c, wd.bannerSub, w / 2, y + S * 0.07f, S * 0.042f, Color.WHITE, alpha = a, maxW = w * 0.9f)
        }

        if (st == St.PLAY && l?.num == 1 && store.stars(1) == 0 && wd.time < 16f) {
            val a = (170 + 80 * sin(t * 4f)).toInt()
            val first = wd.time < 8f
            text(c, if (first) "DRAG ANYWHERE TO STEER" else "YOUR HEAD EATS THE SMALL ONES",
                w / 2, h - insetBottom - S * 0.14f, S * 0.045f, Color.WHITE, alpha = a)
            text(c, if (first) "CROSS YOUR OWN BODY TO CLOSE A LOOP" else "BIG ONES HURT · LOOP AROUND THEM",
                w / 2, h - insetBottom - S * 0.09f, S * 0.034f, CYAN, alpha = a)
        }
    }

    // ------------------------- menu -------------------------

    private fun drawMenu(c: Canvas) {
        crystalsLabel(c)
        starsLabel(c)
        val ty = top() + h * 0.2f
        val sk = skin()
        val next = nextLevel()
        val th = THEMES[demo.themeIdx]
        glow(c, w / 2, ty - S * 0.05f, S * 0.55f, sk.colorAt(0f, t), 70)
        title(c, "NEON", w / 2, ty - S * 0.12f, S * 0.2f, sk.colorAt(0f, t))
        title(c, "COIL", w / 2, ty + S * 0.07f, S * 0.2f, sk.colorAt(1f, t))
        text(c, "LOOP YOUR TAIL · CRUSH THE SWARM", w / 2, ty + S * 0.15f, S * 0.042f, SOFT)
        text(c, if (campaignDone()) "CAMPAIGN COMPLETE" else "WORLD ${next.world + 1} · ${next.theme.name}",
            w / 2, ty + S * 0.215f, S * 0.036f, th.accent)

        val bw = S * 0.76f; val bh = S * 0.15f
        var y = max(h * 0.57f, ty + S * 0.42f)
        button(c, "play", w / 2, y, bw, bh, "PLAY", sk.head, filled = true,
            sub = if (campaignDone()) "REPLAY LEVELS FOR STARS" else "LEVEL ${next.num} · ${goalShort(next)}")
        y += bh * 1.2f
        val half = bw * 0.485f
        val lx = w / 2 - bw / 2 + half / 2; val rx = w / 2 + bw / 2 - half / 2
        button(c, "levels", lx, y, half, bh * 0.85f, "LEVELS", th.accent, sub = "${THEMES.size} WORLDS")
        val open = endlessOpen()
        button(c, "endless", rx, y, half, bh * 0.85f, "ENDLESS", PINK, dimmed = !open,
            sub = when {
                !open -> "BEAT WORLD 1"
                store.endlessBest > 0 -> "BEST ${fmtTime(store.endlessBest.toFloat())}"
                else -> "NO LIMITS"
            })
        if (!open) drawLock(c, rx + half * 0.36f, y - bh * 0.2f, S * 0.022f, 0xA0FFFFFF.toInt())
        y += bh * 1.02f
        button(c, "upgrades", lx, y, half, bh * 0.85f, "UPGRADES", VIOLET,
            sub = if (affordablePerk()) "SOMETHING TO BUY!" else "PERMANENT POWER")
        var owned = 0
        for (i in SKINS.indices) if (store.owns(i)) owned++
        button(c, "skins", rx, y, half, bh * 0.85f, "SKINS", GOLD, sub = "$owned / ${SKINS.size} OWNED")
        y += bh * 1.0f
        button(c, "sound", lx, y, half, bh * 0.6f, if (store.sound) "SOUND ON" else "SOUND OFF", GREY)
        button(c, "music", rx, y, half, bh * 0.6f, if (store.music) "MUSIC ON" else "MUSIC OFF", GREY)
    }

    // ------------------------- world map -------------------------

    private fun nodePos(s: Int, out: FloatArray) {
        val yTop = h * 0.31f; val yBot = h * 0.765f
        out[0] = w * when (s) { 0, 2 -> 0.29f; 1, 3 -> 0.71f; else -> 0.5f }
        out[1] = yBot - (yBot - yTop) * s / (STAGES - 1)
    }

    private fun drawMap(c: Canvas) {
        crystalsLabel(c)
        starsLabel(c)
        val p = mapPage
        val th = THEMES[p]
        val off = mapSlide + dragX
        val firstNum = p * STAGES + 1
        val worldOpen = firstNum <= store.unlocked

        c.save()
        c.translate(off, 0f)
        val hy = top() + S * 0.27f
        text(c, "WORLD ${p + 1} OF ${THEMES.size}", w / 2, hy - S * 0.1f, S * 0.036f, GREY)
        title(c, th.name, w / 2, hy, S * 0.115f, th.accent)
        text(c, th.tagline, w / 2, hy + S * 0.058f, S * 0.034f, SOFT)
        val ws = store.worldStars(p)
        drawStar(c, w / 2 - S * 0.07f, hy + S * 0.112f, S * 0.024f, GOLD, ws > 0)
        text(c, "$ws / ${STAGES * 3}", w / 2 - S * 0.035f, hy + S * 0.127f, S * 0.042f, GOLD, Paint.Align.LEFT)

        // trail between nodes
        for (s in 0 until STAGES - 1) {
            nodePos(s, pos)
            val x0 = pos[0]; val y0 = pos[1]
            nodePos(s + 1, pos)
            val x1 = pos[0]; val y1 = pos[1]
            val lit = firstNum + s + 1 <= store.unlocked
            val len = hypot(x1 - x0, y1 - y0)
            val n = (len / (S * 0.034f)).toInt()
            fill.shader = null
            fill.color = if (lit) withAlpha(th.accent, 210) else 0x40FFFFFF
            for (k in 1 until n) {
                val f = k / n.toFloat()
                c.drawCircle(x0 + (x1 - x0) * f, y0 + (y1 - y0) * f, S * 0.0075f, fill)
            }
        }

        // level nodes
        for (s in 0 until STAGES) {
            val l = LEVELS[p * STAGES + s]
            nodePos(s, pos)
            val x = pos[0]; val y = pos[1]
            val r = if (l.isBoss) S * 0.105f else S * 0.07f
            val open = l.num <= store.unlocked
            val cur = l.num == store.unlocked
            val id = "node${l.num}"
            btns[id] = RectF(x - r * 1.25f + off, y - r * 1.25f, x + r * 1.25f + off, y + r * 1.6f)
            if (cur) {
                glow(c, x, y, r * 2.3f, th.accent, (100 + 60 * sin(t * 4f)).toInt())
                val ph = (t * 0.9f) % 1f
                stroke.strokeWidth = S * 0.006f
                stroke.color = withAlpha(th.accent, (200 * (1f - ph)).toInt())
                c.drawCircle(x, y, r * (1f + 0.55f * ph), stroke)
            }
            fill.shader = null
            fill.color = if (pressed == id) withAlpha(th.accent, 110) else PANEL
            c.drawCircle(x, y, r, fill)
            if (l.isBoss) {
                portrait(c, th.boss, x, y, r * 0.66f)
                if (!open) {
                    fill.color = 0xC8060610.toInt()
                    c.drawCircle(x, y, r, fill)
                    drawLock(c, x, y - r * 0.05f, r * 0.3f, 0xB0FFFFFF.toInt())
                }
            } else if (open) {
                text(c, "${l.num}", x, y + r * 0.27f, r * 0.78f, Color.WHITE)
            } else {
                drawLock(c, x, y - r * 0.08f, r * 0.42f, 0x90FFFFFF.toInt())
            }
            stroke.strokeWidth = S * if (cur) 0.009f else 0.006f
            stroke.color = if (open) th.accent else 0x50FFFFFF
            c.drawCircle(x, y, r, stroke)
            drawStars(c, x, y + r + S * 0.032f, S * 0.019f, store.stars(l.num), if (open) 255 else 110)
            if (l.isBoss) {
                text(c, th.boss.name, x, y - r - S * 0.03f, S * 0.042f, if (open) th.boss.color else GREY)
            } else {
                val left = pos[0] < w / 2
                text(c, goalShort(l), if (left) x + r + S * 0.035f else x - r - S * 0.035f, y + S * 0.013f,
                    S * 0.036f, if (open) Color.WHITE else GREY, if (left) Paint.Align.LEFT else Paint.Align.RIGHT,
                    maxW = w / 2 - r - S * 0.08f)
            }
        }

        if (!worldOpen && p > 0) {
            tmp.set(S * 0.15f, h * 0.505f, w - S * 0.15f, h * 0.585f)
            panel(c, tmp, th.accent)
            text(c, "LOCKED", w / 2, tmp.top + tmp.height() * 0.45f, S * 0.05f, Color.WHITE)
            text(c, "DEFEAT ${THEMES[p - 1].boss.name} IN ${THEMES[p - 1].name} TO ENTER",
                w / 2, tmp.top + tmp.height() * 0.78f, S * 0.03f, th.accent, maxW = tmp.width() * 0.9f)
        }
        c.restore()

        // fixed chrome: page arrows, dots, back
        val ay = h * 0.535f
        if (p > 0) arrowButton(c, "prev", S * 0.07f, ay, -1, THEMES[p - 1].accent)
        if (p < THEMES.size - 1) arrowButton(c, "next", w - S * 0.07f, ay, 1, THEMES[p + 1].accent)
        val dy = h - insetBottom - S * 0.25f
        val gap = S * 0.05f
        for (k in THEMES.indices) {
            val x = w / 2 + (k - (THEMES.size - 1) / 2f) * gap
            val open = k * STAGES + 1 <= store.unlocked
            fill.color = when {
                k == p -> THEMES[k].accent
                open -> withAlpha(THEMES[k].accent, 120)
                else -> 0x30FFFFFF
            }
            c.drawCircle(x, dy, if (k == p) S * 0.014f else S * 0.009f, fill)
        }
        button(c, "back", w / 2, h - insetBottom - S * 0.12f, S * 0.5f, S * 0.11f, "BACK", GREY)
    }

    // ------------------------- level briefing -------------------------

    private fun drawBrief(c: Canvas) {
        val l = brief ?: return
        val th = l.theme
        crystalsLabel(c)
        val k = easeOutBack(min(1f, briefT * 3.5f))
        var y = top() + S * 0.25f
        text(c, "WORLD ${l.world + 1} · ${th.name}", w / 2, y - S * 0.13f, S * 0.038f, th.accent)
        title(c, "LEVEL ${l.num}", w / 2, y, S * 0.13f * (0.7f + 0.3f * k), Color.WHITE)
        y += S * 0.07f
        if (l.isBoss) {
            val py = y + S * 0.2f
            glow(c, w / 2, py, S * 0.36f, th.boss.color, 120)
            portrait(c, th.boss, w / 2, py, S * 0.15f)
            y = py + S * 0.255f
            title(c, th.boss.name, w / 2, y, S * 0.085f, th.boss.color)
            text(c, th.boss.title, w / 2, y + S * 0.05f, S * 0.034f, SOFT)
            y += S * 0.12f
        } else {
            val r = RectF(S * 0.06f, y, w - S * 0.06f, y + S * 0.235f)
            panel(c, r, th.accent)
            text(c, "OBJECTIVE", w / 2, r.top + S * 0.058f, S * 0.032f, th.accent)
            text(c, goalText(l), w / 2, r.top + S * 0.142f, S * 0.072f, Color.WHITE, maxW = r.width() * 0.9f)
            text(c, goalHint(l), w / 2, r.top + S * 0.197f, S * 0.03f, GREY, maxW = r.width() * 0.9f)
            y = r.bottom + S * 0.075f
        }
        val news = newThreats(l)
        for (type in news.take(2)) {
            text(c, "NEW ENEMY · ${ENEMY_NAMES[type]}", w / 2, y, S * 0.04f, th.enemy[type])
            text(c, ENEMY_TIPS[type], w / 2, y + S * 0.043f, S * 0.03f, SOFT, maxW = w * 0.9f)
            y += S * 0.105f
        }
        y += S * 0.01f
        val have = store.stars(l.num)
        val sr = RectF(S * 0.06f, y, w - S * 0.06f, y + S * 0.29f)
        panel(c, sr, GOLD)
        text(c, if (have == 7) "ALL STARS EARNED" else "STARS", w / 2, sr.top + S * 0.055f, S * 0.032f, GOLD)
        for (s in 0..2) {
            val ry = sr.top + S * 0.125f + s * S * 0.065f
            val got = have and (1 shl s) != 0
            drawStar(c, sr.left + S * 0.075f, ry - S * 0.012f, S * 0.026f, GOLD, got)
            text(c, starText(l, s), sr.left + S * 0.125f, ry, S * 0.038f, if (got) Color.WHITE else SOFT, Paint.Align.LEFT)
        }
        y = sr.bottom
        val bw = S * 0.7f; val bh = S * 0.15f
        var by = max(y + S * 0.15f, h * 0.78f)
        by = min(by, h - insetBottom - bh * 1.95f)
        button(c, "start", w / 2, by, bw, bh, "START", th.accent, filled = true,
            sub = if (have != 0) "PLAY AGAIN FOR STARS" else null)
        button(c, "back", w / 2, by + bh * 1.12f, bw * 0.6f, bh * 0.68f, "BACK", GREY)
    }

    // ------------------------- level clear -------------------------

    private fun drawClear(c: Canvas, wd: World) {
        val l = wd.lvl ?: return
        val th = l.theme
        val k = min(1f, clearT * 3f)
        dim(c, (215 * k).toInt())
        val a = (255 * k).toInt()
        var y = top() + h * 0.1f
        val last = l.num == LEVELS.size
        val head = when { last -> "CAMPAIGN COMPLETE!"; l.isBoss -> "BOSS DEFEATED!"; else -> "LEVEL COMPLETE!" }
        glow(c, w / 2, y - S * 0.04f, S * 0.5f, GOLD, (80 * k).toInt())
        title(c, head, w / 2, y, S * 0.105f, GOLD, a)
        text(c, "LEVEL ${l.num} · ${th.name}", w / 2, y + S * 0.065f, S * 0.036f, th.accent, alpha = a)

        y += S * 0.26f
        for (s in 0..2) {
            val sx = w / 2 + (s - 1) * S * 0.25f
            val sy = y - if (s == 1) S * 0.04f else 0f
            val big = S * if (s == 1) 0.105f else 0.085f
            drawStar(c, sx, sy, big, 0xFF9090B0.toInt(), false, a)
            val st0 = starTime(s)
            if (clearStars and (1 shl s) != 0 && clearT >= st0) {
                val e = easeOutBack(min(1f, (clearT - st0) * 4f))
                glow(c, sx, sy, big * 2.3f * e, GOLD, 110)
                drawStar(c, sx, sy, big * e, GOLD, true)
                if (newStars and (1 shl s) != 0 && clearT - st0 > 0.25f) {
                    text(c, "NEW!", sx, sy + big + S * 0.045f, S * 0.03f, Color.WHITE)
                }
            }
        }
        y += S * 0.19f
        for (s in 0..2) {
            val ry = y + s * S * 0.066f
            val got = clearStars and (1 shl s) != 0
            val detail = when (s) {
                1 -> "  (${(wd.hpAtClear * 100).toInt()}%)"
                2 -> "  (BEST ${wd.bestCoil})"
                else -> ""
            }
            drawCheck(c, S * 0.13f, ry - S * 0.012f, S * 0.03f, got)
            text(c, starText(l, s) + detail, S * 0.19f, ry, S * 0.038f, if (got) Color.WHITE else GREY, Paint.Align.LEFT, a)
        }
        y += S * 0.26f
        val total = awarded + rewardBonus + rewardStars
        text(c, "+$total ◆", w / 2, y, S * 0.085f, CYAN, alpha = a)
        val parts = StringBuilder("RUN +$awarded")
        parts.append(if (firstClear) " · FIRST CLEAR +$rewardBonus" else " · REPLAY +$rewardBonus")
        if (rewardStars > 0) parts.append(" · NEW STARS +$rewardStars")
        text(c, parts.toString(), w / 2, y + S * 0.048f, S * 0.029f, GREY, alpha = a, maxW = w * 0.9f)
        y += S * 0.13f
        if (unlockedWorld >= 0) {
            val ut = THEMES[unlockedWorld]
            text(c, "NEW WORLD UNLOCKED", w / 2, y, S * 0.034f, Color.WHITE, alpha = a)
            title(c, ut.name, w / 2, y + S * 0.08f, S * 0.075f, ut.accent, a)
            y += S * 0.13f
        }
        if (endlessUnlocked) {
            text(c, "ENDLESS MODE UNLOCKED!", w / 2, y, S * 0.042f, PINK, alpha = a)
            y += S * 0.06f
        }
        if (clearT < 1.4f) return
        val bw = S * 0.72f; val bh = S * 0.14f
        var by = max(y + S * 0.08f, h * 0.73f)
        by = min(by, h - insetBottom - bh * 1.75f)
        if (!last) {
            val nl = LEVELS[l.num]
            button(c, "next", w / 2, by, bw, bh, "NEXT LEVEL", nl.theme.accent, filled = true,
                sub = "LEVEL ${nl.num} · ${goalShort(nl)}")
        } else {
            button(c, "endless", w / 2, by, bw, bh, "ENDLESS MODE", PINK, filled = true, sub = "HOW LONG CAN YOU LAST?")
        }
        by += bh * 1.14f
        val half = bw * 0.485f
        button(c, "replay", w / 2 - bw / 2 + half / 2, by, half, bh * 0.78f, "REPLAY", GREY)
        button(c, "map", w / 2 + bw / 2 - half / 2, by, half, bh * 0.78f, "MAP", th.accent)
    }

    // ------------------------- pause / defeat -------------------------

    private fun drawPause(c: Canvas, wd: World) {
        dim(c, 205)
        val ty = top() + h * 0.1f
        val l = wd.lvl
        title(c, "PAUSED", w / 2, ty, S * 0.12f, Color.WHITE)
        text(c, if (l != null) "LEVEL ${l.num} · ${goalText(l)}" else "ENDLESS · ${fmtTime(wd.time)}",
            w / 2, ty + S * 0.07f, S * 0.036f, wd.theme.accent, maxW = w * 0.9f)
        text(c, "YOUR BUILD", w / 2, ty + S * 0.15f, S * 0.036f, GOLD)
        var n = 0
        val colW = (w - S * 0.12f) / 2
        for (id in 0 until Up.COUNT) {
            if (wd.ups[id] <= 0) continue
            val col = n % 2; val row = n / 2
            val x = S * 0.06f + col * colW
            val y = ty + S * 0.22f + row * S * 0.1f
            drawIcon(c, id, x + S * 0.04f, y, S * 0.035f)
            text(c, Up.NAMES[id], x + S * 0.095f, y - S * 0.002f, S * 0.034f, Color.WHITE, Paint.Align.LEFT, maxW = colW - S * 0.12f)
            text(c, "LV ${wd.ups[id]}", x + S * 0.095f, y + S * 0.034f, S * 0.026f, Up.COLORS[id], Paint.Align.LEFT)
            n++
        }
        val bw = S * 0.62f; val bh = S * 0.14f
        var by = max(ty + S * 0.3f + ((n + 1) / 2) * S * 0.1f, h * 0.6f)
        by = min(by, h - insetBottom - bh * 2.8f)
        button(c, "resume", w / 2, by, bw, bh, "RESUME", wd.skin.head, filled = true)
        button(c, "restart", w / 2, by + bh * 1.2f, bw, bh * 0.8f, "RESTART", GREY)
        button(c, "quit", w / 2, by + bh * 2.2f, bw, bh * 0.8f, if (l != null) "QUIT TO MAP" else "END RUN", GREY)
    }

    private fun drawOver(c: Canvas, wd: World) {
        val k = min(1f, overT * 3f)
        dim(c, (215 * k).toInt())
        val a = (255 * k).toInt()
        var y = top() + h * 0.1f
        val l = wd.lvl
        if (l != null) {
            title(c, "DEFEATED", w / 2, y, S * 0.13f, PINK, a)
            text(c, "LEVEL ${l.num} · ${l.theme.name}", w / 2, y + S * 0.07f, S * 0.036f, l.theme.accent, alpha = a)
            y += S * 0.21f
            val b = wd.boss
            val (label, frac) = when (l.goal) {
                Goal.SLAY -> "SLAIN ${min(wd.kills, l.target)} / ${l.target}" to wd.kills / l.target.toFloat()
                Goal.SURVIVE -> "SURVIVED ${fmtTime(wd.time)} / ${fmtTime(l.target.toFloat())}" to wd.time / l.target
                Goal.BIG_COILS -> "BIG COILS ${wd.bigCoils} / ${l.target}" to wd.bigCoils / l.target.toFloat()
                Goal.ELITES -> "ELITES ${wd.elitesKilled} / ${l.target}" to wd.elitesKilled / l.target.toFloat()
                else -> if (b != null && b.alive) "${wd.bossName} AT ${(100 * b.hp / b.maxHp).toInt().coerceAtLeast(1)}%" to (1f - b.hp / b.maxHp)
                else "THE BOSS WAS COMING" to (wd.time / l.bossAt.coerceAtLeast(1f)) * 0.5f
            }
            val f = frac.coerceIn(0f, 1f)
            text(c, label, w / 2, y, S * 0.05f, Color.WHITE, alpha = a, maxW = w * 0.9f)
            val bw = S * 0.7f; val bh = S * 0.03f
            fill.shader = null
            fill.color = withAlpha(0xFFFFFF, 0x38 * a / 255)
            tmp.set(w / 2 - bw / 2, y + S * 0.03f, w / 2 + bw / 2, y + S * 0.03f + bh)
            c.drawRoundRect(tmp, bh / 2, bh / 2, fill)
            fill.color = withAlpha(l.theme.accent, a)
            tmp.right = tmp.left + max(bh, bw * f)
            c.drawRoundRect(tmp, bh / 2, bh / 2, fill)
            if (f >= 0.7f) text(c, "SO CLOSE!", w / 2, y + S * 0.115f, S * 0.042f, GOLD, alpha = a)
            y += S * 0.07f
        } else {
            title(c, "RUN OVER", w / 2, y, S * 0.13f, PINK, a)
            y += S * 0.17f
            text(c, fmtTime(wd.time), w / 2, y, S * 0.15f, Color.WHITE, alpha = a)
            y += S * 0.065f
            if (newEndlessBest) text(c, "NEW BEST TIME!", w / 2, y, S * 0.045f, GOLD, alpha = a)
            else text(c, "BEST ${fmtTime(store.endlessBest.toFloat())} · REACHED ${wd.theme.name}", w / 2, y, S * 0.036f, GREY, alpha = a, maxW = w * 0.9f)
        }
        if (wd.killedBy >= 0) {
            y += S * 0.11f
            text(c, "SLAIN BY ${wd.killerName()}", w / 2, y, S * 0.034f, PINK, alpha = a)
        }
        y += S * 0.12f
        val col1 = w * 0.3f; val col2 = w * 0.7f
        fun stat(x: Float, yy: Float, v: String, label: String, hl: Boolean) {
            text(c, v, x, yy, S * 0.075f, if (hl) GOLD else Color.WHITE, alpha = a)
            text(c, label, x, yy + S * 0.04f, S * 0.028f, if (hl) GOLD else GREY, alpha = a)
        }
        stat(col1, y, "${wd.kills}", "KILLS", false)
        stat(col2, y, "${wd.bestCoil}", if (newRecordCoil) "BIGGEST COIL · BEST!" else "BIGGEST COIL", newRecordCoil)
        y += S * 0.15f
        text(c, "+$awarded ◆", w / 2, y, S * 0.075f, CYAN, alpha = a)
        text(c, if (affordablePerk()) "UPGRADES AVAILABLE · GET STRONGER" else "${store.crystals} ◆ TOTAL",
            w / 2, y + S * 0.045f, S * 0.03f, if (affordablePerk()) VIOLET else GREY, alpha = a)
        if (overT < 0.6f) return
        val bw = S * 0.68f; val bh = S * 0.13f
        var by = max(y + S * 0.15f, h * 0.68f)
        by = min(by, h - insetBottom - bh * 3.3f)
        val rev = canRevive(wd)
        if (rev) {
            val free = store.perk(Perk.REVIVE) > 0
            button(c, "revive", w / 2, by, bw, bh, "REVIVE", GOLD,
                sub = if (free) "SECOND SKIN · FREE" else "$REVIVE_COST ◆ · KEEP YOUR PROGRESS", filled = true)
            by += bh * 1.18f
        }
        button(c, "retry", w / 2, by, bw, bh, if (l != null) "RETRY" else "PLAY AGAIN", wd.skin.head, filled = !rev)
        by += bh * 1.16f
        val half = bw * 0.485f
        button(c, "upgrades", w / 2 - bw / 2 + half / 2, by, half, bh * 0.8f, "UPGRADES", VIOLET)
        if (l != null) button(c, "map", w / 2 + bw / 2 - half / 2, by, half, bh * 0.8f, "MAP", l.theme.accent)
        else button(c, "menu", w / 2 + bw / 2 - half / 2, by, half, bh * 0.8f, "MENU", GREY)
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

    // ------------------------- shop -------------------------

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
