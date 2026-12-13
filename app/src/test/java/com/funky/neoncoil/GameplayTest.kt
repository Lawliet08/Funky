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
 * enemies ("coils"), picks level-up cards, fights the boss and dies. Verifies the
 * core rules, runs balance simulations, and renders every screen to screenshots/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class GameplayTest {
    private val W = 1080
    private val H = 2340
    private val S = 1080f
    private var game = newGame()
    private fun newGame() = Game(ApplicationProvider.getApplicationContext()).apply { resize(W, H) }
    private val rnd = Random(7)

    private fun ev(action: Int, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(t, t, action, x, y, 0)
        game.touch(e); e.recycle()
    }

    private fun tap(x: Float, y: Float) {
        game.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888))) // registers button rects
        ev(MotionEvent.ACTION_DOWN, x, y); ev(MotionEvent.ACTION_UP, x, y)
    }

    private fun tick(n: Int = 1) = repeat(n) { game.update(1f / 60f) }

    private fun shot(name: String) {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        game.draw(Canvas(bmp))
        val dir = File(System.getProperty("screenshotDir") ?: "screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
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
        wd.steering = true
        wd.steerAng = atan2(ty - vy / d * radial * 1.3f, tx - vx / d * radial * 1.3f)
    }

    private fun handleLevelUp() {
        if (game.st != Game.St.LEVELUP) return
        tick(40)
        // card k centres: see Game.drawLevelUp layout
        val top = maxOf(0f, S * 0.03f)
        val ty = top + H * 0.12f
        val y0 = ty + S * 0.13f
        val k = rnd.nextInt(3)
        tap(W / 2f, y0 + k * (S * 0.21f + S * 0.04f) + S * 0.105f)
    }

    private fun play(seconds: Float, onFrame: (World) -> Unit = {}) {
        var frames = (seconds * 60).toInt()
        while (frames-- > 0) {
            if (game.st == Game.St.LEVELUP) handleLevelUp()
            if (game.st != Game.St.PLAY) return
            val wd = world()
            botSteer(wd)
            tick()
            onFrame(wd)
        }
    }

    @Test
    fun fullPlaythrough() {
        tick(150)
        shot("1_menu")

        tap(W / 2f, H * 0.6f) // PLAY
        assertEquals(Game.St.PLAY, game.st)
        val wd = world()
        assertTrue("first runs start with the tutorial cluster", wd.tutorial)
        tick(20)
        shot("2_start")

        // Steer around the sleeping tutorial cluster until a coil crushes it
        var coilShot = false
        play(14f) { w ->
            if (!coilShot && w.coils > 0 && w.kills >= 5) { coilShot = true; tick(3); shot("3_first_coil") }
        }
        assertTrue("closing a loop crushes enemies (kills=${wd.kills}, coils=${wd.coils})", wd.coils >= 1 && wd.kills >= 5)

        // Keep playing: level-ups must come quickly and be pickable
        var sawLevelUp = false
        repeat(60 * 70) {
            if (game.st == Game.St.LEVELUP && !sawLevelUp) { sawLevelUp = true; tick(40); shot("4_level_up") }
            if (game.st == Game.St.LEVELUP) handleLevelUp()
            if (game.st != Game.St.PLAY) return@repeat
            botSteer(world()); tick()
            // keep the bot alive here so the later screens can be captured (balance is tested separately)
            world().hp = maxOf(world().hp, world().maxHp * 0.5f)
        }
        assertTrue("got a level-up", sawLevelUp)
        assertTrue("picked upgrades", wd.ups.sum() > 1)
        if (game.st == Game.St.PLAY) { wd.hp = wd.maxHp; shot("5_midgame") }

        // Jump to the boss fight
        if (game.st == Game.St.PLAY) {
            wd.time = World.BOSS1_T - 0.5f
            play(1.5f)
            val b = wd.boss
            assertNotNull("boss spawns at 2:30", b)
            b!!.x = wd.hx + 330f; b.y = wd.hy - 260f
            wd.hp = wd.maxHp
            play(2.5f)
            if (game.st == Game.St.PLAY) shot("6_boss")
        }

        // Die: stop steering and let the horde do the rest
        var guard = 0
        while (game.st == Game.St.PLAY && guard++ < 60 * 60) {
            world().hp = min(world().hp, 8f)
            world().steering = false
            tick()
            if (game.st == Game.St.LEVELUP) handleLevelUp()
        }
        assertTrue("player died", wd.dead)
        tick(8)
        shot("7_death")
        tick(160)
        assertEquals(Game.St.OVER, game.st)
        shot("8_results")
        assertTrue("earned crystals", game.store.crystals > 0)

        game.onBack()
        assertEquals(Game.St.MENU, game.st)
        tick(30)
        // UPGRADES button on the menu sits 1.22 button-heights below PLAY
        tap(W / 2f, H * 0.6f + S * 0.15f * 1.22f)
        assertEquals(Game.St.SHOP, game.st)
        game.store.crystals = game.store.crystals + 500
        tick(20)
        shot("9_upgrades")
        tap(W / 2f + S * 0.21f, maxOf(0f, S * 0.03f) + S * 0.27f) // SKINS tab
        tick(20)
        shot("10_skins")
    }

    @Test
    fun balanceSimulation() {
        val results = StringBuilder()
        repeat(4) { run ->
            game = newGame()
            game.store.runs = 5 // skip tutorial
            tick(30)
            tap(W / 2f, H * 0.6f)
            assertEquals(Game.St.PLAY, game.st)
            val wd = world()
            var frames = 0
            var maxEnemies = 0
            val t0 = System.nanoTime()
            val log = StringBuilder()
            var bossSeen: Enemy? = null; var bossT0 = 0f; var coilDmg = 0f; var otherDmg = 0f
            while (wd.time < 420f && !wd.dead && !wd.victory) {
                if (game.st == Game.St.LEVELUP) { game.update(0.6f); handleLevelUp(); continue }
                val b = wd.boss
                val hpBefore = b?.hp ?: 0f
                val coilsBefore = wd.coils
                botSteer(wd); tick(); frames++
                if (b != null && bossSeen !== b) { bossSeen = b; bossT0 = wd.time; coilDmg = 0f; otherDmg = 0f }
                if (b != null) {
                    val drop = hpBefore - maxOf(0f, b.hp)
                    if (wd.coils > coilsBefore) coilDmg += drop else otherDmg += drop
                    if (!b.alive || wd.boss == null) log.append("    boss(hp=${b.maxHp.toInt()}) at ${bossT0.toInt()}s killed in ${"%.1f".format(wd.time - bossT0)}s: coil=${coilDmg.toInt()} weapons=${otherDmg.toInt()}\n")
                }
                if (frames % 60 == 0) maxEnemies = maxOf(maxEnemies, wd.es.count { it.alive })
                if (frames % (60 * 30) == 0) log.append("    t=${wd.time.toInt()} lv=${wd.level} len=${wd.length.toInt()} hp=${wd.hp.toInt()}/${wd.maxHp.toInt()} alive=${wd.es.count { it.alive }} kills=${wd.kills}\n")
            }
            val ms = (System.nanoTime() - t0) / 1e6 / frames
            results.append("run $run: survived ${"%.0f".format(wd.time)}s victory=${wd.victory} level=${wd.level} kills=${wd.kills} coils=${wd.coils} bestCoil=${wd.bestCoil} bosses=${wd.bossesKilled} maxEnemies=$maxEnemies length=${wd.length.toInt()} avgFrame=${"%.2f".format(ms)}ms ups=${wd.ups.joinToString(",")}\n" +
                "    damage by drone/runner/brute/spitter/splitter/boss/shot = ${wd.dmgBy.joinToString("/") { it.toInt().toString() }} killedBy=${wd.killedBy}\n" + log)
        }
        println("BALANCE\n$results")
        File(System.getProperty("screenshotDir") ?: "screenshots").apply { mkdirs() }
        File(File(System.getProperty("screenshotDir") ?: "screenshots").parentFile, "build/balance.txt").apply { parentFile?.mkdirs() }.writeText(results.toString())
    }
}
