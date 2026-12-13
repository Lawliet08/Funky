package com.funky.echoloop

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.hypot

/**
 * Headless playthrough: drives the real game with touch events, checks the core
 * rules (orbs create echoes, prism orbs shatter them, touching an echo kills you)
 * and renders screenshots of each screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class GameplayTest {
    private val W = 1080
    private val H = 2340
    private val game = Game(ApplicationProvider.getApplicationContext())
    private var fingerX = W / 2f
    private var fingerY = H / 2f

    init { game.resize(W, H) }

    private fun f(name: String): Float = Game::class.java.getDeclaredField(name).let { it.isAccessible = true; it.getFloat(game) }
    private fun i(name: String): Int = Game::class.java.getDeclaredField(name).let { it.isAccessible = true; it.getInt(game) }
    @Suppress("UNCHECKED_CAST")
    private fun echoes(): List<Echo> = Game::class.java.getDeclaredField("echoes").let { it.isAccessible = true; it.get(game) as List<Echo> }

    private fun ev(action: Int, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(t, t, action, x, y, 0)
        game.touch(e); e.recycle()
    }

    private fun tick(n: Int = 1) = repeat(n) { game.update(1f / 60f) }

    private fun tapButton(x: Float, y: Float) { ev(MotionEvent.ACTION_DOWN, x, y); ev(MotionEvent.ACTION_UP, x, y) }

    private fun shot(name: String) {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        game.draw(Canvas(bmp))
        val dir = File(System.getProperty("screenshotDir") ?: "screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Moves the player toward a target, one finger step per frame, dodging nothing. */
    private fun steerTo(tx: Float, ty: Float, maxFrames: Int = 600, stepPx: Float = 9f): Boolean {
        val startRound = i("round")
        ev(MotionEvent.ACTION_DOWN, fingerX, fingerY)
        repeat(maxFrames) {
            if (game.st != Game.St.PLAY || i("round") != startRound) { ev(MotionEvent.ACTION_UP, fingerX, fingerY); return true }
            val dx = tx - f("px"); val dy = ty - f("py")
            val d = hypot(dx, dy)
            val s = minOf(stepPx, d / Game.SENS)
            if (d > 0.5f) {
                fingerX += dx / d * s; fingerY += dy / d * s
                ev(MotionEvent.ACTION_MOVE, fingerX, fingerY)
            }
            tick()
        }
        ev(MotionEvent.ACTION_UP, fingerX, fingerY)
        return false
    }

    private fun setF(name: String, v: Float) = Game::class.java.getDeclaredField(name).let { it.isAccessible = true; it.setFloat(game, v) }

    /** Collects the orb (invulnerable, so the test checks rules rather than bot skill). */
    private fun collectSafely(): Boolean {
        setF("invuln", 999f)
        try { return collectInner() } finally { setF("invuln", 0f) }
    }

    private fun collectInner(): Boolean {
        val startRound = i("round")
        ev(MotionEvent.ACTION_DOWN, fingerX, fingerY)
        repeat(900) {
            if (game.st != Game.St.PLAY) return false
            if (i("round") != startRound) { ev(MotionEvent.ACTION_UP, fingerX, fingerY); return true }
            val px = f("px"); val py = f("py")
            var vx = f("ox") - px; var vy = f("oy") - py
            val d = hypot(vx, vy); vx /= d; vy /= d
            for (e in echoes()) {
                val ex = px - e.x; val ey = py - e.y
                val ed = hypot(ex, ey)
                if (ed < 260f) { vx += ex / ed * (260f / ed) * 1.5f; vy += ey / ed * (260f / ed) * 1.5f }
            }
            val l = hypot(vx, vy).coerceAtLeast(0.001f)
            fingerX += vx / l * 9f; fingerY += vy / l * 9f
            ev(MotionEvent.ACTION_MOVE, fingerX, fingerY)
            tick()
        }
        ev(MotionEvent.ACTION_UP, fingerX, fingerY)
        return false
    }

    @Test
    fun fullPlaythrough() {
        tick(90)
        shot("1_menu")

        // Tap PLAY (first menu button at h*0.52)
        tapButton(W / 2f, H * 0.52f)
        assertEquals(Game.St.PLAY, game.st)
        tick(30)
        shot("2_round1")

        // Collect 4 orbs -> 4 echoes
        for (r in 1..4) {
            assertTrue("collect orb $r", collectSafely())
            assertEquals(r, echoes().size)
        }
        tick(50)
        // Round index 4 is the gold prism orb: collecting it starts HUNT mode
        assertTrue(collectSafely())
        assertEquals(5, echoes().size)
        assertTrue("hunt started", f("huntT") > 0f)
        tick(20)
        shot("3a_hunt")
        // During the hunt, touching echoes smashes them instead of killing you
        repeat(12) {
            if (f("huntT") <= 0f || game.st != Game.St.PLAY) return@repeat
            val target = echoes().filter { it.fade > 0.3f }.minByOrNull { hypot(it.x - f("px"), it.y - f("py")) }
                ?: run { tick(); return@repeat }
            steerTo(target.x, target.y, maxFrames = 12, stepPx = 22f)
        }
        assertEquals(Game.St.PLAY, game.st)
        assertTrue("smashed some echoes", i("smashed") > 0)
        assertTrue(echoes().size < 5)
        // wait out the hunt
        while (f("huntT") > 0f && game.st == Game.St.PLAY) { if (!collectSafely()) break }

        // Build up a busier arena for a nice screenshot
        var rounds = 0
        while (rounds < 5 && game.st == Game.St.PLAY && collectSafely()) rounds++
        tick(40)
        if (game.st == Game.St.PLAY) shot("3_midgame")
        assertTrue("score accrued", i("score") > 0)

        // Deliberately walk into the nearest active echo -> death
        repeat(40) {
            if (game.st != Game.St.PLAY) return@repeat
            val target = echoes().filter { it.fade >= 1f }.minByOrNull { hypot(it.x - f("px"), it.y - f("py")) }
                ?: run { tick(); return@repeat }
            steerTo(target.x, target.y, maxFrames = 20, stepPx = 20f)
        }
        assertEquals(Game.St.DEAD, game.st)
        tick(10)
        shot("4_death_fx")
        tick(80)
        shot("5_game_over")

        // Back to menu, open shop
        game.onBack()
        assertEquals(Game.St.MENU, game.st)
        tick(5); game.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        tapButton(W / 2f, H * 0.52f + 1080 * 0.15f * 2.6f)
        assertEquals(Game.St.SHOP, game.st)
        tick(30)
        shot("6_shop")
    }

    @Test
    fun fuseBurnsOutIfYouStandStill() {
        val m = Game::class.java.getDeclaredMethod("startRun", Boolean::class.java).apply { isAccessible = true }
        m.invoke(game, false)
        tick(60 * 5)
        assertEquals(Game.St.PLAY, game.st)
        tick(60 * 3)
        assertEquals(Game.St.DEAD, game.st)
        tick(90)
        shot("7_fuse_out")
    }

    @Test
    fun dailyChallengeIsDeterministic() {
        fun firstOrbs(): List<Pair<Float, Float>> {
            val g = Game(ApplicationProvider.getApplicationContext()); g.resize(W, H)
            val m = Game::class.java.getDeclaredMethod("startRun", Boolean::class.java).apply { isAccessible = true }
            m.invoke(g, true)
            val ox = Game::class.java.getDeclaredField("ox").apply { isAccessible = true }
            val oy = Game::class.java.getDeclaredField("oy").apply { isAccessible = true }
            return listOf(ox.getFloat(g) to oy.getFloat(g))
        }
        assertEquals(firstOrbs(), firstOrbs())
    }
}
