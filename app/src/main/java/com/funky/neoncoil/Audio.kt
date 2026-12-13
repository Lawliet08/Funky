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
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * All audio is synthesized on the device (no asset files): SFX go through SoundPool,
 * and each world has its own procedurally generated music loop, played by a static
 * AudioTrack and swapped when the world changes.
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

    /** Generation happens off the UI thread, one job at a time, in submission order. */
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "audio-gen").apply { isDaemon = true } }
    @Volatile private var wanted = -1
    @Volatile private var released = false
    private var playing = -1
    private val cache = LinkedHashMap<Int, ShortArray>()

    init {
        val dir = File(ctx.cacheDir, "nc_sfx_v1").apply { mkdirs() }
        worker.execute { try { genSfx(dir) } catch (_: Throwable) { } }
        setTheme(0)
    }

    /** Switches the music to world [i]'s track (generated in the background on first use). */
    fun setTheme(i: Int) {
        val idx = i.coerceIn(0, THEMES.size - 1)
        if (idx == wanted || released) return
        wanted = idx
        if (!worker.isShutdown) worker.execute {
            if (wanted != idx) return@execute
            try {
                val data = cache[idx] ?: genMusic(THEMES[idx].music).also {
                    cache[idx] = it
                    while (cache.size > 3) cache.remove(cache.keys.first())
                }
                if (wanted == idx) startTrack(idx, data)
            } catch (_: Throwable) { }
        }
    }

    fun play(name: String, vol: Float = 1f, rate: Float = 1f, gapMs: Long = 0L) {
        if (!soundOn || released) return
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

    /** Frees the music track, the sound pool and the generator thread (when the activity goes away). */
    fun release() {
        released = true
        worker.shutdownNow()
        synchronized(this) {
            try { track?.stop() } catch (_: Exception) { }
            try { track?.release() } catch (_: Exception) { }
            track = null
            playing = -1
        }
        try { pool.release() } catch (_: Exception) { }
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

    private fun startTrack(idx: Int, data: ShortArray) {
        if (idx == playing) return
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
        val old: AudioTrack?
        synchronized(this) {
            if (released) { tr.release(); return }
            old = track
            track = tr
            playing = idx
            try { tr.playbackRate = (MUSIC_SR * rate).toInt() } catch (_: Exception) { }
            if (musicOn && !paused) tr.play()
        }
        try { old?.stop() } catch (_: Exception) { }
        try { old?.release() } catch (_: Exception) { }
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

    /**
     * Renders one seamless loop for a world: drums, bass, arpeggio and pad over a
     * four-chord progression. Every note wraps around the loop end, so it loops cleanly.
     */
    private fun genMusic(m: MusicDef): ShortArray {
        val sr = MUSIC_SR
        val beat = 60.0 / m.bpm
        val bars = if (m.bpm >= 110.0) 8 else 4
        val chordLen = beat * 4 * (bars / 4)
        val total = (bars * 4 * beat * sr).toInt()
        val out = FloatArray(total)
        val rng = Random(m.bpm.toLong() * 7919 + m.root.toLong())
        fun hz(semi: Int, base: Double) = base * 2.0.pow(semi / 12.0)
        fun chordAt(t: Double) = m.chords[(t / chordLen).toInt() % m.chords.size]
        fun note(ch: IntArray, k: Int) = ch[k % ch.size] + 12 * (k / ch.size)
        val duckDepth = if (m.drums == 0) 0.6 else 0.4
        fun duck(t: Double) = 1.0 - duckDepth * exp(-(t % beat) * 12)
        fun put(i: Int, v: Double) { out[i % total] += v.toFloat() }

        // drums, on a sixteenth-note grid
        fun kick(t0: Double, vol: Double) {
            val s0 = (t0 * sr).toInt()
            var ph = 0.0
            for (i in 0 until (0.28 * sr).toInt()) {
                val t = i.toDouble() / sr
                ph += (48 + 110 * exp(-t * 28)) / sr
                put(s0 + i, sin(2 * PI * ph) * exp(-t * 9) * 0.95 * vol)
            }
        }
        fun snare(t0: Double, vol: Double) {
            val s0 = (t0 * sr).toInt()
            for (i in 0 until (0.22 * sr).toInt()) {
                val t = i.toDouble() / sr
                put(s0 + i, (rng.nextGaussian() * 0.32 * exp(-t * 16) + sin(2 * PI * 190 * t) * 0.22 * exp(-t * 26)) * vol)
            }
        }
        fun hat(t0: Double, vol: Double) {
            val s0 = (t0 * sr).toInt()
            var prev = 0.0
            for (i in 0 until (0.05 * sr).toInt()) {
                val t = i.toDouble() / sr
                val n = rng.nextGaussian()
                put(s0 + i, (n - prev) * 0.07 * exp(-t * 70) * vol)
                prev = n
            }
        }
        val six = beat / 4
        for (step in 0 until bars * 16) {
            val t0 = step * six
            val p = step % 16
            when (m.drums) {
                0 -> { // four on the floor
                    if (p % 4 == 0) kick(t0, 1.0)
                    if (p == 4 || p == 12) snare(t0, 1.0)
                    if (p % 4 == 2) hat(t0, 1.0) else if (p % 4 == 0) hat(t0, 0.6)
                }
                1 -> { // half-time
                    if (p == 0 || p == 10) kick(t0, 1.0)
                    if (p == 8) snare(t0, 1.15)
                    if (p % 2 == 0) hat(t0, if (p % 4 == 2) 0.9 else 0.45)
                }
                else -> { // broken beat
                    if (p == 0 || p == 6 || p == 10) kick(t0, if (p == 0) 1.0 else 0.8)
                    if (p == 4 || p == 12) snare(t0, 1.0)
                    if (p == 15 && (step / 16) % 2 == 1) snare(t0, 0.45)
                    hat(t0, if (p % 4 == 2) 0.95 else if (p % 2 == 0) 0.55 else 0.3)
                }
            }
        }

        // bass, on eighth notes
        for (s in 0 until bars * 8) {
            val t0 = s * beat / 2
            val pos = s % 8
            if (m.drums == 1 && pos != 0 && pos != 3 && pos != 4 && pos != 6) continue
            val ch = chordAt(t0 + 1e-6)
            val oct = when (m.drums) {
                0 -> if (s % 4 == 2) 2.0 else 1.0
                2 -> if (pos == 3 || pos == 7) 2.0 else 1.0
                else -> 1.0
            }
            val f = hz(ch[0], m.root) * oct
            val s0 = (t0 * sr).toInt()
            val len = (beat / 2 * (if (m.drums == 1) 1.7 else 0.92) * sr).toInt()
            val decay = if (m.drums == 1) 3.0 else 5.0
            for (i in 0 until len) {
                val t = i.toDouble() / sr
                val env = min(1.0, t * 300) * exp(-t * decay) * min(1.0, (len - i) / 200.0)
                var v = 0.0
                when (m.bassWave) {
                    0 -> for (h in 1..5) v += sin(2 * PI * f * h * t) / h
                    1 -> { var h = 1; while (h <= 9) { v += sin(2 * PI * f * h * t) / h; h += 2 } }
                    else -> { for (h in 1..8) v += sin(2 * PI * f * h * t) / h; v += sin(2 * PI * f * 1.006 * t) * 0.5 }
                }
                put(s0 + i, v * 0.22 * env * duck(t0 + t))
            }
        }

        // arpeggio, on sixteenth notes
        val arpBase = m.root * m.arpOct
        val arp = FloatArray(total)
        for (s in 0 until bars * 16) {
            val t0 = s * six
            val ch = chordAt(t0 + 1e-6)
            val f = hz(note(ch, m.arp[s % m.arp.size]), arpBase)
            val s0 = (t0 * sr).toInt()
            val len = (six * sr).toInt()
            for (i in 0 until len) {
                val t = i.toDouble() / sr
                val env = min(1.0, t * 400) * exp(-t * 16) * min(1.0, (len - i) / 60.0)
                arp[(s0 + i) % total] += ((sin(2 * PI * f * t) + sin(6 * PI * f * t) * m.bright) * 0.085 * env).toFloat()
            }
        }

        // pad: the chord an octave under the arpeggio
        val padBase = arpBase / 2
        for (i in 0 until total) {
            val t = i.toDouble() / sr
            val ch = chordAt(t)
            val ct = t % chordLen
            val env = min(1.0, ct / 0.3) * min(1.0, (chordLen - ct) / 0.3)
            val v = sin(2 * PI * hz(ch[0], padBase) * t) + sin(2 * PI * hz(ch[1], padBase) * t) * 0.7 +
                sin(2 * PI * hz(ch[2], padBase) * t) * 0.5
            arp[i] += (v * 0.045 * env * duck(t)).toFloat()
        }
        if (m.crush) {
            // sample-and-hold plus 5-bit steps: a broken-cartridge sound for the glitch world
            var held = 0f
            for (i in 0 until total) {
                if (i % 3 == 0) held = Math.round(arp[i] * 24f) / 24f
                arp[i] = held
            }
        }
        for (i in 0 until total) out[i] += arp[i]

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
