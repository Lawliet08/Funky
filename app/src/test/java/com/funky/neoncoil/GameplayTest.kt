package com.funky.neoncoil

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.Random
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/**
 * Headless playthrough of the real game: a bot steers the snake in loops around
 * enemies ("coils"), picks level-up cards, clears campaign levels, fights bosses and
 * dies. Verifies the core rules and the campaign flow, renders every screen and every
 * world to screenshots/, and runs a balance simulation over the campaign.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class GameplayTest {
    private val W = 1080
    private val H = 2340
    private var game = newGame()
    private fun newGame() = Game(ApplicationProvider.getApplicationContext()).apply { resize(W, H) }
    private val rnd = Random(7)
    private val scratch = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)

    private fun frame() = game.draw(Canvas(scratch))

    /** Presses a button the way a finger would: it must be on screen. */
    private fun click(id: String) {
        frame()
        assertTrue("button '$id' should be on screen in ${game.st}", game.click(id))
    }

    private fun ev(action: Int, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(t, t, action, x, y, 0)
        game.touch(e); e.recycle()
    }

    private fun swipe(dx: Float) {
        frame()
        val x0 = W * 0.5f; val y0 = H * 0.55f
        ev(MotionEvent.ACTION_DOWN, x0, y0)
        for (k in 1..6) { ev(MotionEvent.ACTION_MOVE, x0 + dx * k / 6f, y0); tick() }
        ev(MotionEvent.ACTION_UP, x0 + dx, y0)
    }

    private fun tick(n: Int = 1) = repeat(n) { game.update(1f / 60f) }

    private fun shot(name: String, dir: String = "") {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        game.draw(Canvas(bmp))
        val root = File(System.getProperty("screenshotDir") ?: "screenshots")
        val d = if (dir.isEmpty()) root else File(root, dir)
        d.mkdirs()
        FileOutputStream(File(d, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun world() = game.world!!

    /** Orbit around the nearest group of enemies so the body closes loops around them. */
    private fun botSteer(wd: World) {
        var sx = 0f; var sy = 0f; var n = 0
        for (e in wd.es) {
            if (!e.alive || e.type == World.BOSS) continue
            if (hypot(e.x - wd.hx, e.y - wd.hy) < 420f) { sx += e.x; sy += e.y; n++ }
        }
        val b = wd.boss
        val (cx, cy) = when {
            b != null && b.alive && hypot(b.x - wd.hx, b.y - wd.hy) < 600f -> b.x to b.y
            n >= 2 -> (sx / n) to (sy / n)
            else -> {
                val near = wd.es.filter { it.alive }.minByOrNull { hypot(it.x - wd.hx, it.y - wd.hy) }
                if (near == null) { wd.steering = false; return }
                near.x to near.y
            }
        }
        val R = if (b != null && b.alive && cx == b.x) b.r + 90f else min(170f, wd.length / 6.6f).coerceAtLeast(100f)
        val vx = wd.hx - cx; val vy = wd.hy - cy
        val d = hypot(vx, vy).coerceAtLeast(1f)
        val tx = -vy / d; val ty = vx / d
        val radial = ((d - R) / R).coerceIn(-1.5f, 1.5f)
        var gx = tx - vx / d * radial * 1.3f
        var gy = ty - vy / d * radial * 1.3f
        if (dodge) {
            // like a careful player: veer away from big enemies about to touch the head
            for (e in wd.es) {
                if (!e.alive || e.type == World.DRONE || e.type == World.RUNNER) continue
                val ex = wd.hx - e.x; val ey = wd.hy - e.y
                val ed = hypot(ex, ey)
                val reach = e.r + 120f
                if (ed < reach && ed > 1f) {
                    val k = (1f - ed / reach) * 2.2f
                    gx += ex / ed * k; gy += ey / ed * k
                }
            }
        }
        wd.steering = true
        wd.steerAng = atan2(gy, gx)
    }

    /** Whether the bot veers away from enemies its head can't eat. */
    private var dodge = false

    private fun handleLevelUp() {
        if (game.st != Game.St.LEVELUP) return
        tick(40)
        click("card${rnd.nextInt(3)}")
    }

    /** Plays with the bot for [seconds] (or until the run stops), optionally never dropping under 60% HP. */
    private fun play(seconds: Float, keepAlive: Boolean = false, onFrame: (World) -> Unit = {}) {
        var frames = (seconds * 60).toInt()
        while (frames-- > 0) {
            if (game.st == Game.St.LEVELUP) handleLevelUp()
            if (game.st != Game.St.PLAY) return
            val wd = world()
            botSteer(wd)
            tick()
            if (keepAlive) wd.hp = maxOf(wd.hp, wd.maxHp * 0.6f)
            onFrame(wd)
        }
    }

    /** Plays until the next coil lands, then a few frames more so its flash is on screen. */
    private fun playUntilCoil(maxSeconds: Float) {
        val wd = world()
        val c0 = wd.coils
        var frames = (maxSeconds * 60).toInt()
        while (frames-- > 0 && wd.coils == c0) {
            if (game.st == Game.St.LEVELUP) handleLevelUp()
            if (game.st != Game.St.PLAY) return
            botSteer(wd); tick()
            wd.hp = maxOf(wd.hp, wd.maxHp * 0.6f)
        }
        tick(3)
        while (game.st == Game.St.LEVELUP) handleLevelUp()
    }

    @Test
    fun campaignFlow() {
        tick(150)
        shot("01_menu")
        assertEquals(1, game.store.unlocked)
        assertTrue("endless starts locked", !game.endlessOpen())

        click("play") // a brand-new player goes straight into level 1
        assertEquals(Game.St.PLAY, game.st)
        val wd = world()
        assertEquals(1, wd.lvl?.num)
        assertTrue("first runs start with the tutorial cluster", wd.tutorial)
        tick(20)
        shot("02_start")

        var coilShot = false
        play(14f) { w ->
            if (!coilShot && w.coils > 0 && w.kills >= 5) { coilShot = true; tick(3); shot("03_first_coil") }
        }
        assertTrue("closing a loop crushes enemies (kills=${wd.kills}, coils=${wd.coils})", wd.coils >= 1 && wd.kills >= 5)

        // play on until the objective (slay N) is done
        var sawLevelUp = false
        var guard = 0
        while (game.st != Game.St.CLEAR && guard++ < 60 * 300) {
            if (game.st == Game.St.LEVELUP) {
                if (!sawLevelUp) { sawLevelUp = true; tick(40); shot("04_level_up") }
                handleLevelUp(); continue
            }
            if (game.st != Game.St.PLAY) break
            botSteer(wd); tick()
            wd.hp = maxOf(wd.hp, wd.maxHp * 0.6f)
        }
        assertTrue("got a level-up", sawLevelUp)
        assertEquals("level 1 cleared", Game.St.CLEAR, game.st)
        assertTrue("slay target reached", wd.kills >= LEVELS[0].target)
        tick(150)
        shot("05_level_clear")
        assertTrue("first star earned", game.store.stars(1) and 1 != 0)
        assertEquals("level 2 unlocked", 2, game.store.unlocked)
        assertTrue("earned crystals", game.store.crystals > 0)

        click("next")
        assertEquals(Game.St.BRIEF, game.st)
        assertEquals(2, game.brief?.num)
        tick(30)
        shot("06_brief")

        click("back")
        assertEquals(Game.St.MAP, game.st)
        tick(30)
        shot("07_map")
        swipe(-420f)
        assertEquals("swiping changes the world page", 1, game.mapPage)
        tick(40)
        shot("08_map_locked")
        frame()
        assertTrue("locked levels can't be started", game.click("node6") && game.st == Game.St.MAP)
        tick(120) // let the "defeat the boss first" toast fade

        // jump ahead: a player halfway through world 3
        val s = game.store
        s.unlocked = 13
        for (n in 1..12) s.setStars(n, if (n % 4 == 0) 3 else 7)
        game.openMap(1)
        tick(40)
        shot("09_map_world2")
        click("node10")
        assertEquals(Game.St.BRIEF, game.st)
        tick(40)
        shot("10_brief_boss")

        click("start")
        assertEquals(Game.St.PLAY, game.st)
        val bw = world()
        assertEquals(10, bw.lvl?.num)
        play(8f, true)
        bw.time = bw.lvl!!.bossAt - 0.02f
        play(0.6f, true)
        val boss = bw.boss
        assertNotNull("the boss arrives on time", boss)
        boss!!.x = bw.hx + 300f; boss.y = bw.hy - 320f
        bw.hp = bw.maxHp
        play(2.4f, true)
        while (game.st == Game.St.LEVELUP) handleLevelUp()
        shot("11_boss_fight")

        // die: stop steering and let the horde do the rest
        guard = 0
        while (game.st == Game.St.PLAY && guard++ < 60 * 60) {
            bw.hp = min(bw.hp, 8f)
            bw.steering = false
            tick()
            if (game.st == Game.St.LEVELUP) handleLevelUp()
        }
        assertTrue("player died", bw.dead)
        tick(160)
        assertEquals(Game.St.OVER, game.st)
        shot("12_defeat")
        assertEquals("a defeat doesn't unlock anything", 13, s.unlocked)

        click("map")
        assertEquals(Game.St.MAP, game.st)
        assertEquals(1, game.mapPage)
        game.goMenu()
        tick(40)
        shot("13_menu_progress")
        assertTrue(game.endlessOpen())

        click("endless")
        assertEquals(Game.St.PLAY, game.st)
        assertTrue(world().endless)
        play(30f, true)
        while (game.st == Game.St.LEVELUP) handleLevelUp()
        shot("14_endless")
        // endless cycles through the worlds
        world().time = World.ENDLESS_THEME_T * 3 - 0.05f
        play(0.5f, true)
        assertEquals(3, world().themeIdx)
        play(1.5f, true)
        while (game.st == Game.St.LEVELUP) handleLevelUp()
        shot("15_endless_world4")
        frame()
        game.onBack()
        assertEquals(Game.St.PAUSE, game.st)
        click("quit")
        assertEquals(Game.St.MENU, game.st)
        assertTrue("endless best recorded", s.endlessBest >= 300)

        click("upgrades")
        assertEquals(Game.St.SHOP, game.st)
        s.crystals = s.crystals + 900
        tick(20)
        shot("16_upgrades")
        click("tab1")
        tick(20)
        shot("17_skins")
        click("back")
        assertEquals(Game.St.MENU, game.st)
    }

    @Test
    fun worldsGallery() {
        val s = game.store
        s.runs = 5
        s.unlocked = LEVELS.size + 1
        for (wi in THEMES.indices) {
            val n = wi + 1
            game.startLevel(LEVELS[wi * STAGES + 1])
            play(22f, true)
            playUntilCoil(8f)
            assertEquals(Game.St.PLAY, game.st)
            shot("w${n}_play", "worlds")

            game.startLevel(LEVELS[wi * STAGES + STAGES - 1])
            val bw = world()
            play(5f, true)
            bw.time = bw.lvl!!.bossAt - 0.02f
            play(0.6f, true)
            val b = bw.boss
            assertNotNull("world $n boss spawns", b)
            b!!.x = bw.hx + 280f; b.y = bw.hy - 340f
            b.state = 0; b.cd = 0.5f
            play(2.6f, true)
            while (game.st == Game.St.LEVELUP) handleLevelUp()
            shot("w${n}_boss", "worlds")

            game.openMap(wi)
            tick(45)
            shot("w${n}_map", "worlds")
        }
    }

    /** Perk levels a typical player can afford when they reach a world. */
    private val perksByWorld = intArrayOf(0, 1, 1, 2, 2, 3, 3, 4)

    @Test
    fun balanceSimulation() {
        val out = StringBuilder()
        val only = System.getProperty("balanceLevels")?.takeIf { it.isNotBlank() }?.split(",")?.map { it.trim().toInt() }
        val levels = only ?: listOf(1, 2, 3, 4, 5, 6, 8, 10, 12, 15, 17, 20, 22, 25, 28, 30, 32, 35, 37, 40)
        var clears = 0; var runs = 0
        for (num in levels) {
            val l = LEVELS[num - 1]
            val reps = System.getProperty("balanceReps")?.toIntOrNull()?.takeIf { it > 0 } ?: 2
            repeat(reps) { rep ->
                game = newGame()
                dodge = rep % 2 == 1
                val s = game.store
                s.runs = 5
                s.seen = -1
                for (i in 0 until 6) s.setPerk(i, perksByWorld[l.world])
                game.startLevel(num)
                val wd = world()
                var frames = 0
                var maxEnemies = 0
                val t0 = System.nanoTime()
                var bossT = -1f
                while (wd.time < 420f && !wd.dead && !wd.victory) {
                    if (game.st == Game.St.LEVELUP) { game.update(0.6f); handleLevelUp(); continue }
                    botSteer(wd); tick(); frames++
                    if (bossT < 0f && wd.boss != null) bossT = wd.time
                    if (frames % 60 == 0) maxEnemies = maxOf(maxEnemies, wd.es.count { it.alive })
                }
                val ms = (System.nanoTime() - t0) / 1e6 / frames.coerceAtLeast(1)
                runs++
                if (wd.victory) clears++
                val stars = 1 + (if (wd.hpAtClear >= 0.5f) 1 else 0) + (if (wd.bestCoil >= l.star3) 1 else 0)
                val res = if (wd.victory) "CLEAR ${"%5.1f".format(wd.time)}s ${stars}*  hp=${(wd.hpAtClear * 100).toInt()}%"
                else "DIED  ${"%5.1f".format(wd.time)}s     progress=${wd.goalCount()}/${l.target}"
                out.append("L%-2d w%d %s %-13s %-34s lv=%-2d kills=%-4d coil=%-3d(%d) big=%d elites=%d boss=%s maxE=%d %.2fms killedBy=%s\n".format(
                    num, l.world + 1, if (dodge) "D" else "-", arrayOf("SLAY", "SURVIVE", "BIGCOILS", "ELITES", "BOSS")[l.goal] + "(${l.target})", res,
                    wd.level, wd.kills, wd.bestCoil, l.star3, wd.bigCoils, wd.elitesKilled,
                    if (bossT >= 0f) "${bossT.toInt()}s" else "-", maxEnemies, ms, wd.killerName().ifEmpty { "-" }))
                out.append("      dmg taken: " + (0 until 10).filter { wd.dmgBy[it] > 0f }
                    .joinToString(" ") { (if (it == 9) "SHOT" else ENEMY_NAMES[it]) + "=" + wd.dmgBy[it].toInt() } + "\n")
                if (rep == reps - 1) out.append("\n")
            }
        }
        out.append("cleared $clears of $runs runs\n")
        println("BALANCE\n$out")
        val root = File(System.getProperty("screenshotDir") ?: "screenshots").absoluteFile.parentFile
        File(root, "build/balance.txt").apply { parentFile?.mkdirs() }.writeText(out.toString())
    }
}
