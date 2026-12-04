package com.example.dynamicisland

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class HapticFeedbackHelper(context: Context) {
    private val vibrator: Vibrator =
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java).defaultVibrator
        else context.getSystemService(Vibrator::class.java)

    fun tick() = vibratePrimitive(0.4f, 10L)
    fun click() = vibratePrimitive(0.8f, 18L)

    fun thud() {
        if (!vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= 29) {
            try { vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)) }
            catch (_: RuntimeException) { vibrator.vibrate(VibrationEffect.createOneShot(24L, VibrationEffect.DEFAULT_AMPLITUDE)) }
        } else vibrator.vibrate(24L)
    }

    private fun vibratePrimitive(scale: Float, fallbackMs: Long) {
        if (!vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val primitive = VibrationEffect.Composition.PRIMITIVE_TICK
                if (vibrator.arePrimitivesSupported(primitive).firstOrNull() == true) {
                    vibrator.vibrate(VibrationEffect.startComposition().addPrimitive(primitive, scale).compose())
                } else {
                    vibrator.vibrate(VibrationEffect.createOneShot(fallbackMs, VibrationEffect.DEFAULT_AMPLITUDE))
                }
            } catch (_: RuntimeException) {
                vibrator.vibrate(VibrationEffect.createOneShot(fallbackMs, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } else if (Build.VERSION.SDK_INT >= 26) {
            vibrator.vibrate(VibrationEffect.createOneShot(fallbackMs, VibrationEffect.DEFAULT_AMPLITUDE))
        } else vibrator.vibrate(fallbackMs)
    }
}
