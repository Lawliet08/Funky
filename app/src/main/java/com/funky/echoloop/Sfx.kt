package com.funky.echoloop

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Procedurally synthesized sound effects and music loop — no audio assets needed. */
class Sfx(ctx: Context) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(10)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        ).build()
    private val ids = HashMap<String, Int>()
    private var musicStream = 0
    private var musicLoaded = false
    private var wantMusic = false
    var soundOn = true
    var musicVolume = 0.35f

    init {
        val dir = File(ctx.cacheDir, "sfx_v2").apply { mkdirs() }
        val sr = 44100
        fun add(name: String, rate: Int = sr, gen: () -> FloatArray) {
            val f = File(dir, "$name.wav")
            if (!f.exists()) writeWav(f, gen(), rate)
            ids[name] = pool.load(f.absolutePath, 1)
        }
        add("pickup") { pickup(sr) }
        add("near") { near(sr) }
        add("death") { death(sr) }
        add("shatter") { shatter(sr) }
        add("tap") { tap(sr) }
        add("buy") { buy(sr) }
        add("smash") { smash(sr) }
        add("hunt") { hunt(sr) }
        add("power") { power(sr) }
        add("tick") { tick(sr) }
        add("music", 22050) { music(22050) }
        pool.setOnLoadCompleteListener { _, id, status ->
            if (status == 0 && id == ids["music"]) {
                musicLoaded = true
                if (wantMusic) startMusicNow()
            }
        }
    }

    fun play(name: String, vol: Float = 1f, rate: Float = 1f) {
        if (!soundOn) return
        val id = ids[name] ?: return
        pool.play(id, vol, vol, 1, 0, rate.coerceIn(0.5f, 2f))
    }

    fun setMusic(on: Boolean) {
        wantMusic = on
        if (on) { if (musicStream == 0 && musicLoaded) startMusicNow() }
        else if (musicStream != 0) { pool.stop(musicStream); musicStream = 0 }
    }

    fun musicVol(v: Float) {
        musicVolume = v
        if (musicStream != 0) pool.setVolume(musicStream, v, v)
    }

    private fun startMusicNow() {
        val id = ids["music"] ?: return
        musicStream = pool.play(id, musicVolume, musicVolume, 0, -1, 1f)
    }

    fun musicRate(r: Float) {
        if (musicStream != 0) pool.setRate(musicStream, r.coerceIn(0.5f, 2f))
    }

    fun pause() = pool.autoPause()
    fun resume() = pool.autoResume()

    // ---------------- synthesis ----------------

    private fun buf(sr: Int, sec: Double) = FloatArray((sr * sec).toInt())

    private fun pickup(sr: Int): FloatArray {
        val a = buf(sr, 0.22)
        for (i in a.indices) {
            val t = i.toDouble() / sr
            val f = if (t < 0.06) 880.0 else 1318.5
            val env = exp(-t * 18) * min(1.0, t * 400)
            a[i] = (sin(2 * PI * f * t) * 0.6 + sin(4 * PI * f * t) * 0.2).toFloat() * env.toFloat()
        }
        return a
    }

    private fun near(sr: Int): FloatArray {
        val a = buf(sr, 0.25); val r = Random(3); var lp = 0.0
        for (i in a.indices) {
            val t = i.toDouble() / sr
            val k = 0.05 + 0.4 * (t / 0.25)
            lp += (r.nextGaussian() * 0.5 - lp) * k
            val env = sin(PI * t / 0.25).pow(2)
            a[i] = (lp * env * 1.4 + sin(2 * PI * (600 + 1800 * t) * t) * 0.15 * env).toFloat()
        }
        return a
    }

    private fun death(sr: Int): FloatArray {
        val a = buf(sr, 0.9); val r = Random(7); var ph = 0.0; var lp = 0.0
        for (i in a.indices) {
            val t = i.toDouble() / sr
            val f = 60 + 340 * exp(-t * 5)
            ph += f / sr
            val saw = 2 * (ph - Math.floor(ph + 0.5))
            lp += (r.nextGaussian() - lp) * 0.08
            val env = exp(-t * 3.2) * min(1.0, t * 300)
            a[i] = ((saw * 0.5 + lp * 0.6 * exp(-t * 6)) * env).toFloat()
        }
        return a
    }

    private fun shatter(sr: Int): FloatArray {
        val a = buf(sr, 0.6); val r = Random(11)
        val notes = doubleArrayOf(1568.0, 2093.0, 2637.0, 3136.0)
        for (i in a.indices) {
            val t = i.toDouble() / sr
            var s = 0.0
            for ((n, f) in notes.withIndex()) {
                val st = n * 0.045
                if (t >= st) s += sin(2 * PI * f * (t - st)) * exp(-(t - st) * 9) * 0.25
            }
            s += r.nextGaussian() * 0.25 * exp(-t * 25)
            a[i] = s.toFloat()
        }
        return a
    }

    private fun tap(sr: Int): FloatArray {
        val a = buf(sr, 0.05)
        for (i in a.indices) {
            val t = i.toDouble() / sr
            a[i] = (sin(2 * PI * 1200 * t) * exp(-t * 90) * 0.5).toFloat()
        }
        return a
    }

    private fun buy(sr: Int): FloatArray {
        val a = buf(sr, 0.45)
        val notes = doubleArrayOf(659.25, 830.6, 987.8, 1318.5)
        for (i in a.indices) {
            val t = i.toDouble() / sr
            var s = 0.0
            for ((n, f) in notes.withIndex()) {
                val st = n * 0.07
                if (t >= st) s += sin(2 * PI * f * (t - st)) * exp(-(t - st) * 10) * 0.3
            }
            a[i] = s.toFloat()
        }
        return a
    }

    private fun smash(sr: Int): FloatArray {
        val a = buf(sr, 0.35); val r = Random(5); var lp = 0.0
        for (i in a.indices) {
            val t = i.toDouble() / sr
            val f = 50 + 180 * exp(-t * 30)
            lp += (r.nextGaussian() - lp) * 0.3
            val thump = sin(2 * PI * f * t) * exp(-t * 14)
            val crack = lp * exp(-t * 22) * 0.7
            val ping = sin(2 * PI * 1760 * t) * exp(-t * 16) * 0.2
            a[i] = ((thump + crack + ping) * min(1.0, t * 800)).toFloat()
        }
        return a
    }

    private fun hunt(sr: Int): FloatArray {
        val a = buf(sr, 0.7); var ph = 0.0
        for (i in a.indices) {
            val t = i.toDouble() / sr
            val f = 300 + 900 * (t / 0.7) + 60 * sin(2 * PI * 14 * t)
            ph += f / sr
            val sq = if (ph - Math.floor(ph) < 0.5) 1.0 else -1.0
            val env = min(1.0, t * 50) * min(1.0, (0.7 - t) * 8)
            a[i] = (sq * 0.3 * env + sin(2 * PI * ph * 2) * 0.2 * env).toFloat()
        }
        return a
    }

    private fun power(sr: Int): FloatArray {
        val a = buf(sr, 0.4)
        for (i in a.indices) {
            val t = i.toDouble() / sr
            val f = 440 * 2.0.pow(t / 0.15)
            a[i] = (sin(2 * PI * f * t) * exp(-t * 7) * min(1.0, t * 300) * 0.6).toFloat()
        }
        return a
    }

    private fun tick(sr: Int): FloatArray {
        val a = buf(sr, 0.06)
        for (i in a.indices) {
            val t = i.toDouble() / sr
            a[i] = (sin(2 * PI * 2400 * t) * exp(-t * 120) * 0.6).toFloat()
        }
        return a
    }

    /** 8-second seamless ambient arpeggio loop: Am - F - C - G. */
    private fun music(sr: Int): FloatArray {
        val a = buf(sr, 8.0)
        val chords = arrayOf(
            doubleArrayOf(220.0, 261.63, 329.63, 440.0),
            doubleArrayOf(174.61, 220.0, 261.63, 349.23),
            doubleArrayOf(261.63, 329.63, 392.0, 523.25),
            doubleArrayOf(196.0, 246.94, 293.66, 392.0),
        )
        val pattern = intArrayOf(0, 1, 2, 3, 2, 1, 2, 3)
        val noteLen = 0.25
        for (i in a.indices) {
            val t = i.toDouble() / sr
            val ci = min(3, (t / 2.0).toInt())
            val ct = t - ci * 2.0
            val ch = chords[ci]
            // arpeggio
            val ni = (ct / noteLen).toInt().coerceIn(0, 7)
            val nt = ct - ni * noteLen
            val f = ch[pattern[ni]] * 2
            val env = (1 - nt / noteLen).pow(2) * min(1.0, nt * 200)
            var s = (sin(2 * PI * f * nt) * 0.6 + sin(4 * PI * f * nt) * 0.12) * env * 0.35
            // pad
            val padEnv = min(1.0, ct / 0.4) * min(1.0, (2.0 - ct) / 0.4)
            s += (sin(2 * PI * ch[0] / 2 * t) * 0.35 + sin(2 * PI * ch[2] / 2 * t) * 0.15) * padEnv * 0.5
            a[i] = s.toFloat()
        }
        return a
    }

    private fun writeWav(f: File, data: FloatArray, sr: Int) {
        var peak = 0f
        for (v in data) peak = max(peak, kotlin.math.abs(v))
        val norm = if (peak > 0) 0.9f / peak else 1f
        val bb = ByteBuffer.allocate(44 + data.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()).putInt(36 + data.size * 2).put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(sr).putInt(sr * 2)
            .putShort(2).putShort(16)
        bb.put("data".toByteArray()).putInt(data.size * 2)
        for (v in data) bb.putShort((v * norm * 32767).toInt().coerceIn(-32768, 32767).toShort())
        FileOutputStream(f).use { it.write(bb.array()) }
    }
}
