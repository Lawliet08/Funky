package com.funky.neoncoil

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

class Haptics(ctx: Context) {
    private val v: Vibrator? = ctx.getSystemService(Vibrator::class.java)

    fun buzz(ms: Long, amp: Int = VibrationEffect.DEFAULT_AMPLITUDE) {
        val vib = v ?: return
        if (!vib.hasVibrator()) return
        try { vib.vibrate(VibrationEffect.createOneShot(ms, amp.coerceIn(1, 255))) } catch (_: Exception) { }
    }
}
