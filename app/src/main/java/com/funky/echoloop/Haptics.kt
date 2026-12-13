package com.funky.echoloop

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

class Haptics(ctx: Context) {
    private val v: Vibrator? = ctx.getSystemService(Vibrator::class.java)
    var enabled = true

    fun buzz(ms: Long, amp: Int = VibrationEffect.DEFAULT_AMPLITUDE) {
        if (!enabled) return
        val vib = v ?: return
        if (!vib.hasVibrator()) return
        try { vib.vibrate(VibrationEffect.createOneShot(ms, amp)) } catch (_: Exception) { }
    }
}
