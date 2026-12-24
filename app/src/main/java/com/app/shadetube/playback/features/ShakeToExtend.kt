package com.app.shadetube.playback.features

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.app.shadetube.core.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Finds shakes in accelerometer samples: [needed] jolts stronger than [thresholdG] within [windowMs] make one shake.
 * Samples of one jolt (closer than [minGapMs]) count once, and after a shake nothing counts for [cooldownMs], so one
 * shake never extends the timer twice. A phone lying still reads 1 g.
 */
class ShakeCounter(
    private val thresholdG: Float = 2.3f,
    private val needed: Int = 3,
    private val windowMs: Long = 1200,
    private val minGapMs: Long = 100,
    private val cooldownMs: Long = 2500,
) {
    private val jolts = ArrayDeque<Long>()
    private var lastJolt = Long.MIN_VALUE / 2
    private var lastShake = Long.MIN_VALUE / 2

    /** One sample in m/s² at [timeMs]; true when it completes a shake. */
    fun onSample(x: Float, y: Float, z: Float, timeMs: Long): Boolean {
        val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
        if (g < thresholdG || timeMs - lastJolt < minGapMs) return false
        lastJolt = timeMs
        if (timeMs - lastShake < cooldownMs) return false
        jolts.addLast(timeMs)
        while (jolts.first() < timeMs - windowMs) jolts.removeFirst()
        if (jolts.size < needed) return false
        jolts.clear()
        lastShake = timeMs
        return true
    }
}

/**
 * Shake to extend the sleep timer: the accelerometer is read only while the timer is [SleepTimer.ending] and the
 * setting is on; a shake adds [SleepTimer.EXTEND_MINUTES] and the phone buzzes, since the screen is usually off.
 */
class ShakeToExtend(
    context: Context,
    private val timer: SleepTimer,
    private val enabled: Flow<Boolean>,
    private val scope: CoroutineScope,
) : SensorEventListener {
    private val app = context.applicationContext
    private val sensors = app.getSystemService(SensorManager::class.java)
    private val accelerometer: Sensor? = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val main = Handler(Looper.getMainLooper())
    private var counter = ShakeCounter()
    private var listening = false

    /** Call once. */
    fun start() {
        if (accelerometer == null) return // no sensor: the setting just does nothing
        scope.launch {
            combine(timer.ending, enabled) { ending, on -> ending && on }.distinctUntilChanged().collect { listen(it) }
        }
    }

    private fun listen(on: Boolean) {
        if (on == listening) return
        listening = on
        if (on) {
            counter = ShakeCounter()
            sensors?.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME, main)
        } else {
            sensors?.unregisterListener(this)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        if (!counter.onSample(v[0], v[1], v[2], SystemClock.elapsedRealtime())) return
        if (timer.extend()) {
            Log.i("sleep", "shaken: ${SleepTimer.EXTEND_MINUTES} min more")
            buzz()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun buzz() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                app.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                app.getSystemService(Vibrator::class.java)
            }
            vibrator?.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}
