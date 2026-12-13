package com.funky.neoncoil

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import java.util.Random
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Draws each world's look in world coordinates: the background pattern and a layer of
 * ambient particles (bubbles, snow, embers, stars...) that drift around the camera.
 */
class Backdrop {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowCache = HashMap<Int, Shader>()
    private var buf = FloatArray(8192)
    private var n = 0
    private val path = Path()
    private val hexUnit = Path().apply {
        for (k in 0 until 6) {
            val a = -PIF / 2f + k * TAU / 6f
            if (k == 0) moveTo(cos(a), sin(a)) else lineTo(cos(a), sin(a))
        }
        close()
    }

    private val poolX = FloatArray(40)
    private val poolY = FloatArray(40)
    private val poolH = FloatArray(40)
    private val cornersX = FloatArray(4)
    private val cornersY = FloatArray(4)
    private val layerF = floatArrayOf(0.25f, 0.5f, 0.8f)
    private val layerN = intArrayOf(8, 5, 3)
    private val layerSize = floatArrayOf(2.5f, 3.6f, 5.2f)
    private val layerA = intArrayOf(90, 150, 220)

    private val na = 64
    private val ax = FloatArray(na)
    private val ay = FloatArray(na)
    private val avx = FloatArray(na)
    private val avy = FloatArray(na)
    private val asz = FloatArray(na)
    private val aph = FloatArray(na)
    private var ambStyle = -1
    private val rnd = Random(11)

    private fun hash(i: Int, j: Int): Int {
        var h = i * 374761393 + j * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return h xor (h ushr 16)
    }

    private fun hf(i: Int, j: Int) = (hash(i, j) and 0xFFFF) / 65535f

    private fun seg(x0: Float, y0: Float, x1: Float, y1: Float) {
        if (n + 4 > buf.size) buf = buf.copyOf(buf.size * 2)
        buf[n] = x0; buf[n + 1] = y0; buf[n + 2] = x1; buf[n + 3] = y1
        n += 4
    }

    private fun point(x: Float, y: Float) {
        if (n + 2 > buf.size) buf = buf.copyOf(buf.size * 2)
        buf[n] = x; buf[n + 1] = y
        n += 2
    }

    private fun lines(c: Canvas, color: Int, width: Float, keep: Boolean = false) {
        if (n == 0) return
        stroke.color = color
        stroke.strokeWidth = width
        c.drawLines(buf, 0, n, stroke)
        if (!keep) n = 0
    }

    private fun points(c: Canvas, color: Int, size: Float) {
        if (n == 0) return
        dots.color = color
        dots.strokeWidth = size
        c.drawPoints(buf, 0, n, dots)
        n = 0
    }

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

    // =====================================================================
    // background patterns
    // =====================================================================

    fun draw(c: Canvas, th: Theme, cx: Float, cy: Float, hw: Float, hh: Float, t: Float) {
        val l = cx - hw - 80f; val r = cx + hw + 80f
        val tp = cy - hh - 80f; val b = cy + hh + 80f
        n = 0
        when (th.style) {
            Style.HEX -> hex(c, th, l, r, tp, b, t)
            Style.LATTICE -> lattice(c, th, cx, cy, l, r, tp, b, t)
            Style.MAGMA -> magma(c, th, l, r, tp, b, t)
            Style.WAVES -> waves(c, th, l, r, tp, b, t)
            Style.DECO -> deco(c, th, l, r, tp, b, t)
            Style.COSMOS -> cosmos(c, th, cx, cy, hw, hh, t)
            Style.GLITCH -> glitch(c, th, l, r, tp, b, t)
            else -> grid(c, th, l, r, tp, b)
        }
    }

    private fun grid(c: Canvas, th: Theme, l: Float, r: Float, tp: Float, b: Float, g: Float = 125f,
                     minorA: Int = 0x12, majorA: Int = 0x26) {
        for (pass in 0..1) {
            var x = floor(l / g) * g
            while (x < r) {
                val major = Math.floorMod(Math.round(x / g), 4) == 0
                if (major == (pass == 1)) seg(x, tp, x, b)
                x += g
            }
            var y = floor(tp / g) * g
            while (y < b) {
                val major = Math.floorMod(Math.round(y / g), 4) == 0
                if (major == (pass == 1)) seg(l, y, r, y)
                y += g
            }
            lines(c, withAlpha(th.line, if (pass == 1) majorA else minorA), 2f)
        }
    }

    private fun hex(c: Canvas, th: Theme, l: Float, r: Float, tp: Float, b: Float, t: Float) {
        val R = 72f
        val w = 1.7320508f * R
        val vh = 1.5f * R
        val r0 = floor(tp / vh).toInt() - 1
        val r1 = ceil(b / vh).toInt() + 1
        var pools = 0
        for (row in r0..r1) {
            val off = if (row and 1 == 1) w / 2f else 0f
            val c0 = floor((l - off) / w).toInt() - 1
            val c1 = ceil((r - off) / w).toInt() + 1
            for (col in c0..c1) {
                val x = col * w + off
                val y = row * vh
                seg(x, y - R, x + 0.866f * R, y - 0.5f * R)
                seg(x + 0.866f * R, y - 0.5f * R, x + 0.866f * R, y + 0.5f * R)
                seg(x + 0.866f * R, y + 0.5f * R, x, y + R)
                val h = hash(col, row)
                if (Math.floorMod(h, 9) == 0 && pools < poolX.size) {
                    poolX[pools] = x; poolY[pools] = y; poolH[pools] = (h and 0xFF) / 40f; pools++
                }
            }
        }
        lines(c, withAlpha(th.line, 0x26), 2.5f)
        for (k in 0 until pools) {
            val a = (16 + 14 * sin(t * 1.8f + poolH[k])).toInt()
            fill.color = withAlpha(th.accent, a)
            c.save(); c.translate(poolX[k], poolY[k]); c.scale(R * 0.9f, R * 0.9f)
            c.drawPath(hexUnit, fill)
            c.restore()
        }
    }

    private fun lattice(c: Canvas, th: Theme, cx: Float, cy: Float, l: Float, r: Float, tp: Float, b: Float, t: Float) {
        val sp = 150f
        val len = (r - l) + (b - tp)
        for (fam in 0..2) {
            val a = fam * PIF / 3f
            val dx = cos(a); val dy = sin(a)
            val nx = -dy; val ny = dx
            var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
            cornersX[0] = l; cornersY[0] = tp; cornersX[1] = r; cornersY[1] = tp
            cornersX[2] = l; cornersY[2] = b; cornersX[3] = r; cornersY[3] = b
            for (q in 0 until 4) {
                val p = cornersX[q] * nx + cornersY[q] * ny
                lo = min(lo, p); hi = max(hi, p)
            }
            val s = cx * dx + cy * dy
            var k = floor(lo / sp).toInt()
            while (k * sp <= hi) {
                val ox = nx * k * sp + dx * s
                val oy = ny * k * sp + dy * s
                seg(ox - dx * len, oy - dy * len, ox + dx * len, oy + dy * len)
                k++
            }
        }
        lines(c, withAlpha(th.line, 0x18), 2f)
        // glinting ice crystals at some lattice nodes
        val rowH = sp * 0.8660254f
        val j0 = floor(tp / rowH).toInt(); val j1 = ceil(b / rowH).toInt()
        for (j in j0..j1) {
            val y = j * rowH
            val shift = j * sp * 0.5f
            val i0 = floor((l - shift) / sp).toInt(); val i1 = ceil((r - shift) / sp).toInt()
            for (i in i0..i1) {
                val h = hash(i, j)
                if (Math.floorMod(h, 6) != 0) continue
                val x = i * sp + shift
                val tw = 0.5f + 0.5f * sin(t * 2.2f + (h and 0xFF) * 0.1f)
                val s = 7f + 9f * tw
                seg(x - s, y, x + s, y); seg(x, y - s, x, y + s)
                seg(x - s * 0.6f, y - s * 0.6f, x + s * 0.6f, y + s * 0.6f)
                seg(x - s * 0.6f, y + s * 0.6f, x + s * 0.6f, y - s * 0.6f)
            }
        }
        lines(c, withAlpha(th.accent, 0x50), 2.5f)
    }

    private fun magma(c: Canvas, th: Theme, l: Float, r: Float, tp: Float, b: Float, t: Float) {
        val cs = 170f
        val i0 = floor(l / cs).toInt() - 1; val i1 = ceil(r / cs).toInt() + 1
        val j0 = floor(tp / cs).toInt() - 1; val j1 = ceil(b / cs).toInt() + 1
        fun px(i: Int, j: Int) = i * cs + (hf(i, j) - 0.5f) * 95f
        fun py(i: Int, j: Int) = j * cs + (hf(j * 7 + 3, i * 13 + 1) - 0.5f) * 95f
        for (i in i0..i1) for (j in j0..j1) {
            val x = px(i, j); val y = py(i, j)
            seg(x, y, px(i + 1, j), py(i + 1, j))
            seg(x, y, px(i, j + 1), py(i, j + 1))
        }
        val pulse = 0.75f + 0.25f * sin(t * 1.4f)
        lines(c, withAlpha(th.line, (0x22 * pulse).toInt()), 13f, keep = true)
        lines(c, withAlpha(th.accent, (0x58 * pulse).toInt()), 3f)
        for (i in i0..i1) for (j in j0..j1) {
            val h = hash(i * 3 + 1, j * 5 + 2)
            if (Math.floorMod(h, 11) != 0) continue
            val a = (40 + 25 * sin(t * 2f + (h and 0xFF) * 0.2f)).toInt()
            glow(c, px(i, j), py(i, j), 70f, th.accent2, a)
        }
    }

    private fun waves(c: Canvas, th: Theme, l: Float, r: Float, tp: Float, b: Float, t: Float) {
        // drifting caustic light pools
        val tile = 700f
        val i0 = floor(l / tile).toInt(); val i1 = ceil(r / tile).toInt()
        val j0 = floor(tp / tile).toInt(); val j1 = ceil(b / tile).toInt()
        for (i in i0..i1) for (j in j0..j1) {
            val x = (i + hf(i, j)) * tile + sin(t * 0.3f + i) * 60f
            val y = (j + hf(j, i * 3)) * tile + cos(t * 0.25f + j) * 60f
            glow(c, x, y, 320f, if ((i + j) and 1 == 0) th.accent else th.accent2, 34)
        }
        val gap = 95f
        var y0 = floor(tp / gap) * gap
        while (y0 < b) {
            var x = floor(l / 45f) * 45f
            var lx = x
            var ly = y0 + wave(x, y0, t)
            x += 45f
            while (x <= r + 45f) {
                val y = y0 + wave(x, y0, t)
                seg(lx, ly, x, y)
                lx = x; ly = y
                x += 45f
            }
            y0 += gap
        }
        lines(c, withAlpha(th.line, 0x1E), 3f)
    }

    private fun wave(x: Float, y0: Float, t: Float) =
        sin(x * 0.007f + t * 0.9f + y0 * 0.013f) * 16f + sin(x * 0.013f - t * 0.6f) * 8f

    private fun deco(c: Canvas, th: Theme, l: Float, r: Float, tp: Float, b: Float, t: Float) {
        val T = 260f
        val i0 = floor(l / T).toInt() - 1; val i1 = ceil(r / T).toInt()
        val j0 = floor(tp / T).toInt() - 1; val j1 = ceil(b / T).toInt()
        for (i in i0..i1) for (j in j0..j1) {
            val x0 = i * T; val y0 = j * T
            seg(x0, y0, x0 + T, y0); seg(x0, y0, x0, y0 + T)
        }
        lines(c, withAlpha(th.line, 0x12), 2f)
        for (i in i0..i1) for (j in j0..j1) {
            val x0 = i * T; val y0 = j * T; val m = T / 2f
            seg(x0 + m, y0, x0 + T, y0 + m); seg(x0 + T, y0 + m, x0 + m, y0 + T)
            seg(x0 + m, y0 + T, x0, y0 + m); seg(x0, y0 + m, x0 + m, y0)
            if ((i + j) and 1 == 0) {
                val q = T * 0.22f
                seg(x0 + m - q, y0 + m, x0 + m, y0 + m - q); seg(x0 + m, y0 + m - q, x0 + m + q, y0 + m)
                seg(x0 + m + q, y0 + m, x0 + m, y0 + m + q); seg(x0 + m, y0 + m + q, x0 + m - q, y0 + m)
            }
        }
        lines(c, withAlpha(th.line, 0x2C), 2.5f)
        stroke.strokeWidth = 2.5f
        stroke.color = withAlpha(th.accent2, 0x30)
        for (i in i0..i1) for (j in j0..j1) {
            if ((i + j) and 1 == 1) c.drawCircle(i * T + T / 2f, j * T + T / 2f, 28f, stroke)
        }
        // a slow golden gleam sweeping across
        val period = 7f
        val ph = (t % period) / period
        val gx = l + (r - l + (b - tp)) * ph - (b - tp)
        stroke.strokeWidth = 140f
        stroke.color = withAlpha(th.accent, 0x10)
        c.drawLine(gx, b, gx + (b - tp) * 0.6f, tp, stroke)
    }

    private fun cosmos(c: Canvas, th: Theme, cx: Float, cy: Float, hw: Float, hh: Float, t: Float) {
        // nebulae, far back
        run {
            val f = 0.15f; val tile = 1300f
            val lx = cx * f; val ly = cy * f
            val i0 = floor((lx - hw - 900f) / tile).toInt(); val i1 = ceil((lx + hw + 900f) / tile).toInt()
            val j0 = floor((ly - hh - 900f) / tile).toInt(); val j1 = ceil((ly + hh + 900f) / tile).toInt()
            for (i in i0..i1) for (j in j0..j1) {
                val sx = (i + hf(i, j * 5)) * tile
                val sy = (j + hf(i * 7, j)) * tile
                val col = if (hash(i, j) and 1 == 0) th.accent else th.accent2
                glow(c, sx + cx * (1f - f), sy + cy * (1f - f), 520f + 300f * hf(j, i), col, 46)
            }
        }
        val fs = layerF; val counts = layerN; val sizes = layerSize; val alphas = layerA
        val tile = 420f
        for (L in 0..2) {
            val f = fs[L]
            val lx = cx * f; val ly = cy * f
            val i0 = floor((lx - hw - 60f) / tile).toInt(); val i1 = ceil((lx + hw + 60f) / tile).toInt()
            val j0 = floor((ly - hh - 60f) / tile).toInt(); val j1 = ceil((ly + hh + 60f) / tile).toInt()
            for (twin in 0..1) {
                for (i in i0..i1) for (j in j0..j1) {
                    for (s in 0 until counts[L]) {
                        if ((s and 1) != twin) continue
                        val sx = (i + hf(i * 31 + s, j * 17 + L)) * tile
                        val sy = (j + hf(j * 13 + s, i * 29 + L * 7)) * tile
                        point(sx + cx * (1f - f), sy + cy * (1f - f))
                    }
                }
                val tw = 0.7f + 0.3f * sin(t * (1.3f + L) + twin * 2f)
                points(c, withAlpha(if (L == 2 && twin == 1) th.accent else Color.WHITE, (alphas[L] * tw).toInt()), sizes[L])
            }
        }
    }

    private fun glitch(c: Canvas, th: Theme, l: Float, r: Float, tp: Float, b: Float, t: Float) {
        grid(c, th, l, r, tp, b, 125f, 0x0C, 0x1A)
        var y = floor(tp / 9f) * 9f
        while (y < b) { seg(l, y, r, y); y += 9f }
        lines(c, withAlpha(Color.WHITE, 0x08), 2f)
        val tick = (t * 7f).toInt()
        for (k in 0 until 5) {
            val h = hash(tick, k)
            if (Math.floorMod(h, 3) != 0) continue
            val x = l + (r - l) * hf(tick * 3, k)
            val yy = tp + (b - tp) * hf(k, tick * 5)
            val bw = 60f + 260f * hf(k * 7, tick)
            val bh = 6f + 34f * hf(tick, k * 11)
            fill.color = withAlpha(if (h and 4 == 0) th.accent2 else 0xFF2EF2FF.toInt(), 0x38)
            c.drawRect(x, yy, x + bw, yy + bh, fill)
        }
    }

    // =====================================================================
    // ambient particles
    // =====================================================================

    fun update(dt: Float, th: Theme, cx: Float, cy: Float, hw: Float, hh: Float, t: Float) {
        val st = th.style
        val mw = hw + 90f; val mh = hh + 90f
        if (st != ambStyle) {
            ambStyle = st
            for (i in 0 until na) {
                ax[i] = cx + (rnd.nextFloat() * 2f - 1f) * mw
                ay[i] = cy + (rnd.nextFloat() * 2f - 1f) * mh
                aph[i] = rnd.nextFloat() * TAU
                val q = rnd.nextFloat()
                when (st) {
                    Style.HEX -> { avx[i] = 0f; avy[i] = -40f - q * 45f; asz[i] = 4f + q * 9f }
                    Style.LATTICE -> { avx[i] = 18f + q * 22f; avy[i] = 45f + q * 50f; asz[i] = 2.5f + q * 3.5f }
                    Style.MAGMA -> { avx[i] = (q - 0.5f) * 40f; avy[i] = -70f - q * 90f; asz[i] = 2f + q * 3f }
                    Style.WAVES -> { avx[i] = 0f; avy[i] = -28f - q * 34f; asz[i] = 3f + q * 6f }
                    Style.DECO -> { avx[i] = 6f + q * 6f; avy[i] = -5f - q * 6f; asz[i] = 1.6f + q * 2.4f }
                    Style.COSMOS -> { avx[i] = (q - 0.5f) * 12f; avy[i] = (rnd.nextFloat() - 0.5f) * 12f; asz[i] = 4f + q * 6f }
                    Style.GLITCH -> { avx[i] = 0f; avy[i] = 0f; asz[i] = 6f + q * 10f }
                    else -> { avx[i] = (q - 0.5f) * 16f; avy[i] = -12f - q * 18f; asz[i] = 2f + q * 2.5f }
                }
            }
        }
        for (i in 0 until na) {
            var vx = avx[i]
            if (st == Style.HEX || st == Style.WAVES || st == Style.LATTICE) vx += sin(t * 1.6f + aph[i]) * 22f
            ax[i] += vx * dt
            ay[i] += avy[i] * dt
            if (st == Style.GLITCH && rnd.nextFloat() < dt * 0.9f) {
                ax[i] = cx + (rnd.nextFloat() * 2f - 1f) * mw
                ay[i] = cy + (rnd.nextFloat() * 2f - 1f) * mh
            }
            if (ax[i] < cx - mw) ax[i] += 2f * mw else if (ax[i] > cx + mw) ax[i] -= 2f * mw
            if (ay[i] < cy - mh) ay[i] += 2f * mh else if (ay[i] > cy + mh) ay[i] -= 2f * mh
        }
    }

    fun drawAmbient(c: Canvas, th: Theme, t: Float) {
        if (ambStyle != th.style) return
        when (th.style) {
            Style.HEX, Style.WAVES -> {
                stroke.strokeWidth = 2.2f
                for (i in 0 until na) {
                    stroke.color = withAlpha(if (i % 3 == 0) th.accent2 else th.accent, 80)
                    c.drawCircle(ax[i], ay[i], asz[i], stroke)
                }
            }
            Style.LATTICE -> {
                for (i in 0 until na) point(ax[i], ay[i])
                points(c, withAlpha(Color.WHITE, 190), 5f)
            }
            Style.MAGMA -> {
                for (i in 0 until na) {
                    val f = 0.5f + 0.5f * sin(t * 9f + aph[i])
                    fill.color = withAlpha(lerpColor(th.accent2, 0xFFFFE14D.toInt(), f), (140 + 100 * f).toInt())
                    c.drawCircle(ax[i], ay[i], asz[i], fill)
                }
            }
            Style.COSMOS -> {
                for (i in 0 until na step 2) {
                    val tw = 0.5f + 0.5f * sin(t * 2.5f + aph[i])
                    val s = asz[i] * tw
                    seg(ax[i] - s, ay[i], ax[i] + s, ay[i]); seg(ax[i], ay[i] - s, ax[i], ay[i] + s)
                }
                lines(c, withAlpha(Color.WHITE, 170), 2f)
            }
            Style.GLITCH -> {
                for (i in 0 until na step 2) {
                    if (((t * 6f).toInt() + i) % 5 == 0) continue
                    fill.color = withAlpha(when (i % 3) { 0 -> th.accent2; 1 -> 0xFF2EF2FF.toInt(); else -> Color.WHITE }, 110)
                    c.drawRect(ax[i], ay[i], ax[i] + asz[i], ay[i] + asz[i], fill)
                }
            }
            else -> {
                for (i in 0 until na) {
                    val tw = 0.4f + 0.6f * (0.5f + 0.5f * sin(t * 2f + aph[i]))
                    fill.color = withAlpha(if (i % 2 == 0) th.accent else th.accent2, (110 * tw).toInt())
                    c.drawCircle(ax[i], ay[i], asz[i], fill)
                }
            }
        }
    }
}
