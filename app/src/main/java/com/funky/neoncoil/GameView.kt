package com.funky.neoncoil

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView

/** Hosts the game loop: fixed 60 Hz simulation, render every vsync. */
class GameView(ctx: Context) : SurfaceView(ctx), SurfaceHolder.Callback {
    val game = Game(ctx)
    @Volatile private var running = false
    private var thread: Thread? = null

    init {
        holder.addCallback(this)
        isFocusable = true
        keepScreenOn = true
        setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= 28) {
                val cut = insets.displayCutout
                synchronized(game) {
                    game.setInsets((cut?.safeInsetTop ?: 0).toFloat(), (cut?.safeInsetBottom ?: 0).toFloat())
                }
            }
            insets
        }
    }

    override fun surfaceCreated(h: SurfaceHolder) = start()
    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {
        synchronized(game) { game.resize(width, height) }
    }
    override fun surfaceDestroyed(h: SurfaceHolder) = stop()

    private fun start() {
        if (running) return
        running = true
        thread = Thread(::loop, "neoncoil-game").also { it.start() }
    }

    private fun stop() {
        running = false
        try { thread?.join(500) } catch (_: InterruptedException) { }
        thread = null
    }

    private fun loop() {
        val step = 1.0 / 60.0
        var last = System.nanoTime()
        var acc = 0.0
        while (running) {
            val now = System.nanoTime()
            acc += ((now - last) / 1e9).coerceAtMost(0.1)
            last = now
            synchronized(game) {
                var n = 0
                while (acc >= step && n < 4) { game.update(step.toFloat()); acc -= step; n++ }
                if (n == 4) acc = 0.0
            }
            val c = try { holder.lockHardwareCanvas() } catch (_: Exception) { null }
            if (c == null) { Thread.sleep(8); continue }
            try { synchronized(game) { game.draw(c) } }
            finally { try { holder.unlockCanvasAndPost(c) } catch (_: Exception) { } }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        synchronized(game) { game.touch(e) }
        return true
    }
}
