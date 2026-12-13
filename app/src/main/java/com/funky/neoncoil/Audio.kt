package com.funky.neoncoil

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.SoundPool
import android.os.SystemClock
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * All audio is synthesized at startup (no asset files): SFX go through SoundPool,
 * the music is a seamless 15-second synthwave loop played by a static AudioTrack.
 */
class Audio(ctx: Context) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(12)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        ).build()
    private val ids = ConcurrentHashMap<String, Int>()
    private val lastPlay = ConcurrentHashMap<String, Long>()
    @Volatile var soundOn = true
    private var track: AudioTrack? = null
    private var musicOn = false
    private var paused = false
    private var rate = 1f

    init {
        val dir = File(ctx.cacheDir, "nc_sfx_v1").apply { mkdirs() }
        Thread({
            try { genSfx(dir) } catch (_: Throwable) { }
            try { buildMusic() } catch (_: Throwable) { }
        }, "audio-gen").start()
    }

    fun play(name: String, vol: Float = 1f, rate: Float = 1f, gapMs: Long = 0L) {
        if (!soundOn) return
        val id = ids[name] ?: return
        if (gapMs > 0L) {
            val now = SystemClock.uptimeMillis()
            val l = lastPlay[name]
            if (l != null && now - l < gapMs) return
            lastPlay[name] = now
        }
        pool.play(id, vol, vol, 1, 0, rate.coerceIn(0.5f, 2f))
    }

    fun setMusic(on: Boolean) {
        synchronized(this) {
            musicOn = on
            val tr = track ?: return
            try { if (on && !paused) tr.play() else tr.pause() } catch (_: Exception) { }
        }
    }

    fun musicRate(r: Float) {
        synchronized(this) {
            rate = r
            try { track?.playbackRate = (MUSIC_SR * r).toInt() } catch (_: Exception) { }
        }
    }

    fun pause() {
        pool.autoPause()
        synchronized(this) {
            paused = true
            try { track?.pause() } catch (_: Exception) { }
        }
    }

    fun resume() {
        pool.autoResume()
        synchronized(this) {
            paused = false
            try { if (musicOn) track?.play() } catch (_: Exception) { }
        }
    }

    private fun buildMusic() {
        val data = genMusic()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val fmt = AudioFormat.Builder()
            .setSampleRate(MUSIC_SR)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val tr = AudioTrack(attrs, fmt, data.size * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE)
        tr.write(data, 0, data.size)
        tr.setLoopPoints(0, data.size, -1)
        tr.setVolume(0.5f)
        synchronized(this) {
            track = tr
            tr.playbackRate = (MUSIC_SR * rate).toInt()
            if (musicOn && !paused) tr.play()
        }
    }

    // ------------------------------------------------------------------
    // synthesis
    // ------------------------------------------------------------------

    private fun genSfx(dir: File) {
        val sr = 44100
        fun add(name: String, sec: Double, gen: (Double, Int) -> Double) {
            val f = File(dir, "$name.wav")
            if (!f.exists()) {
                val n = (sr * sec).toInt()
                val a = FloatArray(n)
                for (i in 0 until n) a[i] = gen(i.toDouble() / sr, i).toFloat()
                writeWav(f, a, sr)
            }
            ids[name] = pool.load(f.absolutePath, 1)
        }
        val r = Random(1)
        var lp = 0.0
        var ph = 0.0

        add("shot", 0.07) { t, _ ->
            val f = 1500 - 9000 * t
            (sq(f * t) * 0.25 + sin(2 * PI * f * t) * 0.3) * exp(-t * 45)
        }
        add("hit", 0.05) { t, _ -> (r.nextGaussian() * 0.4 + sin(2 * PI * 900 * t) * 0.4) * exp(-t * 110) }
        add("kill", 0.14) { t, _ ->
            val f = 700 * exp(-t * 14) + 150
            (sin(2 * PI * f * t) * 0.6 + r.nextGaussian() * 0.25 * exp(-t * 40)) * exp(-t * 22)
        }
        lp = 0.0
        add("coil", 1.0) { t, _ ->
            lp += (r.nextGaussian() - lp) * (0.02 + 0.2 * exp(-t * 4))
            val boom = sin(2 * PI * (40 + 60 * exp(-t * 6)) * t) * exp(-t * 4)
            val swoosh = lp * 1.6 * exp(-t * 5)
            val shimmer = (sin(2 * PI * 1318.5 * t) + sin(2 * PI * 1760 * t) * 0.7) * 0.18 * exp(-t * 6) * min(1.0, t * 30)
            boom + swoosh + shimmer
        }
        add("gem", 0.07) { t, _ -> (sin(2 * PI * 1480 * t) * 0.7 + sin(2 * PI * 2960 * t) * 0.2) * exp(-t * 55) }
        add("level", 0.8) { t, _ ->
            val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.5)
            var s = 0.0
            for ((k, f) in notes.withIndex()) {
                val st = k * 0.085
                if (t >= st) s += (sin(2 * PI * f * (t - st)) + sin(4 * PI * f * (t - st)) * 0.3) * exp(-(t - st) * 5) * 0.28
            }
            s
        }
        add("hurt", 0.28) { t, _ -> (sq(120 * t) * 0.5 + r.nextGaussian() * 0.3) * exp(-t * 12) }
        lp = 0.0
        add("boom", 0.7) { t, _ ->
            lp += (r.nextGaussian() - lp) * 0.06
            (lp * 2.2 + sin(2 * PI * (55 + 40 * exp(-t * 8)) * t) * 0.8) * exp(-t * 6) * min(1.0, t * 500)
        }
        ph = 0.0
        add("horn", 1.4) { t, _ ->
            val f = 110 + 6 * t
            ph += f / sr
            val saw = 2 * (ph - floor(ph + 0.5)) + 2 * (ph * 1.013 - floor(ph * 1.013 + 0.5))
            saw * 0.25 * min(1.0, t * 8) * min(1.0, (1.4 - t) * 4)
        }
        add("zap", 0.2) { t, _ -> r.nextGaussian() * sq(70 * t) * 0.4 * exp(-t * 18) + sin(2 * PI * 2200 * t) * 0.15 * exp(-t * 30) }
        add("select", 0.06) { t, _ -> sin(2 * PI * 1000 * t) * exp(-t * 80) * 0.6 }
        ph = 0.0
        add("death", 1.1) { t, _ ->
            val f = 40 + 260 * exp(-t * 3)
            ph += f / sr
            (2 * (ph - floor(ph + 0.5)) * 0.5 + r.nextGaussian() * 0.3 * exp(-t * 5)) * exp(-t * 2.8)
        }
        add("win", 1.8) { t, _ ->
            val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.5)
            var s = 0.0
            for ((k, f) in notes.withIndex()) {
                val st = k * 0.14
                if (t >= st) {
                    val tt = t - st
                    val decay = if (k == 3) exp(-tt * 1.5) else exp(-tt * 6)
                    s += (sin(2 * PI * f * tt) + sin(2 * PI * f * 1.5 * tt) * 0.25) * decay * 0.3
                }
            }
            s
        }
        add("power", 0.35) { t, _ -> sin(2 * PI * (500 + 2600 * t) * t) * exp(-t * 6) * 0.6 }
    }

    private fun sq(phaseCycles: Double): Double = if (phaseCycles - floor(phaseCycles) < 0.5) 1.0 else -1.0

    private fun genMusic(): ShortArray {
        val sr = MUSIC_SR
        val beat = 60.0 / 124.0
        val bars = 8
        val total = (bars * 4 * beat * sr).toInt()
        val out = FloatArray(total)
        val rng = Random(42)
        val bassRoots = doubleArrayOf(110.0, 87.31, 130.81, 98.0)
        val arpNotes = arrayOf(
            doubleArrayOf(440.0, 523.25, 659.25, 880.0),
            doubleArrayOf(349.23, 440.0, 523.25, 698.46),
            doubleArrayOf(523.25, 659.25, 783.99, 1046.5),
            doubleArrayOf(392.0, 493.88, 587.33, 783.99),
        )
        fun duck(t: Double): Double {
            val inBeat = t % beat
            return 1.0 - 0.6 * exp(-inBeat * 12)
        }
        // drums
        for (b in 0 until bars * 4) {
            val s0 = (b * beat * sr).toInt()
            var ph = 0.0
            for (i in 0 until (0.28 * sr).toInt()) {
                val idx = s0 + i; if (idx >= total) break
                val t = i.toDouble() / sr
                ph += (48 + 110 * exp(-t * 28)) / sr
                out[idx] += (sin(2 * PI * ph) * exp(-t * 9) * 0.95).toFloat()
            }
            if (b % 2 == 1) {
                for (i in 0 until (0.22 * sr).toInt()) {
                    val idx = s0 + i; if (idx >= total) break
                    val t = i.toDouble() / sr
                    out[idx] += ((rng.nextGaussian() * 0.32 * exp(-t * 16)) + sin(2 * PI * 190 * t) * 0.22 * exp(-t * 26)).toFloat()
                }
            }
            for (half in 0..1) {
                val hs = s0 + if (half == 0) (0.5 * beat * sr).toInt() else 0
                var prev = 0.0
                for (i in 0 until (0.05 * sr).toInt()) {
                    val idx = hs + i; if (idx >= total || idx < 0) break
                    val t = i.toDouble() / sr
                    val n = rng.nextGaussian()
                    out[idx] += ((n - prev) * 0.07 * exp(-t * 70) * (if (half == 0) 1.0 else 0.6)).toFloat()
                    prev = n
                }
            }
        }
        // bass: eighth notes
        for (s in 0 until bars * 8) {
            val t0 = s * beat / 2
            val chord = (s / 16) % 4
            val f = bassRoots[chord] * (if (s % 4 == 2) 2.0 else 1.0)
            val s0 = (t0 * sr).toInt()
            val len = (beat / 2 * 0.92 * sr).toInt()
            for (i in 0 until len) {
                val idx = s0 + i; if (idx >= total) break
                val t = i.toDouble() / sr
                val env = min(1.0, t * 300) * exp(-t * 5)
                var v = 0.0
                for (h in 1..5) v += sin(2 * PI * f * h * t) / h
                out[idx] += (v * 0.22 * env * duck(t0 + t)).toFloat()
            }
        }
        // arpeggio: sixteenth notes
        val pattern = intArrayOf(0, 1, 2, 3, 2, 1, 2, 3)
        for (s in 0 until bars * 16) {
            val t0 = s * beat / 4
            val chord = (s / 32) % 4
            val f = arpNotes[chord][pattern[s % 8]]
            val s0 = (t0 * sr).toInt()
            val len = (beat / 4 * sr).toInt()
            for (i in 0 until len) {
                val idx = s0 + i; if (idx >= total) break
                val t = i.toDouble() / sr
                val env = min(1.0, t * 400) * exp(-t * 16)
                out[idx] += ((sin(2 * PI * f * t) + sin(6 * PI * f * t) * 0.25) * 0.085 * env).toFloat()
            }
        }
        // pad
        for (i in 0 until total) {
            val t = i.toDouble() / sr
            val chord = ((t / (beat * 8)).toInt()) % 4
            val ct = t % (beat * 8)
            val env = min(1.0, ct / 0.3) * min(1.0, (beat * 8 - ct) / 0.3)
            val n = arpNotes[chord]
            val v = sin(2 * PI * n[0] / 2 * t) + sin(2 * PI * n[1] / 2 * t) * 0.7 + sin(2 * PI * n[2] / 2 * t) * 0.5
            out[i] += (v * 0.045 * env * duck(t)).toFloat()
        }
        var peak = 0f
        for (v in out) peak = max(peak, abs(v))
        val g = if (peak > 0f) 0.85f / peak else 1f
        return ShortArray(total) { (out[it] * g * 32767).toInt().coerceIn(-32768, 32767).toShort() }
    }

    private fun writeWav(f: File, data: FloatArray, sr: Int) {
        var peak = 0f
        for (v in data) peak = max(peak, abs(v))
        val norm = if (peak > 0f) 0.9f / peak else 1f
        val bb = ByteBuffer.allocate(44 + data.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()).putInt(36 + data.size * 2).put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(sr).putInt(sr * 2)
            .putShort(2).putShort(16)
        bb.put("data".toByteArray()).putInt(data.size * 2)
        for (v in data) bb.putShort((v * norm * 32767).toInt().coerceIn(-32768, 32767).toShort())
        FileOutputStream(f).use { it.write(bb.array()) }
    }

    companion object {
        const val MUSIC_SR = 22050
    }
}
