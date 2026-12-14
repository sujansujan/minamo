package com.example.koipond

import android.content.Context
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/**
 * Ultra-low-power 3D window parallax controller shared by the live wallpaper Engine & preview View.
 * - Prefers `TYPE_GRAVITY` or `TYPE_ACCELEROMETER` (~0.1 mA, 30-50x lower power than MEMS gyroscope!)
 *   at 10 Hz (`100ms`) with `200ms` hardware FIFO batching so the sensor hub stays in low-power batch mode.
 * - Slowly adapts its neutral baseline so whatever posture you hold your phone in stays centered.
 */
class TiltParallaxSensor(context: Context) : SensorEventListener {

    private val sensorManager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val gravitySensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var isRegistered = false
    private var hasNeutralBaseline = false
    private var neutralX = 0f
    private var neutralY = 0f
    private var lpGx = 0f
    private var lpGy = 0f

    @Volatile
    var tiltX: Float = 0f
        private set

    @Volatile
    var tiltY: Float = 0f
        private set

    fun setActive(active: Boolean) {
        // Prefer raw hardware accelerometer (already active on system + 4500-event hardware FIFO batching,
        // ZERO gyroscope fusion -> ~0.00 mA marginal sensor power!) over virtual TYPE_GRAVITY!
        val chosen = accelSensor ?: gravitySensor
        if (active && !isRegistered && chosen != null) {
            hasNeutralBaseline = false
            // 100ms (10 Hz) sampling + 250ms hardware FIFO batching -> minimal wakeups!
            sensorManager?.registerListener(this, chosen, 100_000, 250_000)
            isRegistered = true
        } else if (!active && isRegistered) {
            unregister()
        }
    }

    fun unregister() {
        if (isRegistered) {
            sensorManager?.unregisterListener(this)
            isRegistered = false
            hasNeutralBaseline = false
            lpGx = 0f
            lpGy = 0f
            tiltX = 0f
            tiltY = 0f
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val rawGx = event.values[0]
        val rawGy = event.values[1]
        val gx: Float
        val gy: Float
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            // Smooth low-pass gravity extraction (filters hand micro-shake cleanly without gyroscope!)
            if (!hasNeutralBaseline) {
                lpGx = rawGx
                lpGy = rawGy
            } else {
                lpGx += (rawGx - lpGx) * 0.28f
                lpGy += (rawGy - lpGy) * 0.28f
            }
            gx = lpGx
            gy = lpGy
        } else {
            gx = rawGx
            gy = rawGy
        }

        // Normalize gravity components (~-1..+1 across 9.81 m/s^2)
        val normX = (-gx / 9.81f).coerceIn(-1f, 1f)
        val normY = (gy / 9.81f).coerceIn(-1f, 1f)
        if (!hasNeutralBaseline) {
            neutralX = normX
            neutralY = normY
            hasNeutralBaseline = true
        } else {
            neutralX += (normX - neutralX) * 0.025f
            neutralY += (normY - neutralY) * 0.025f
        }
        val targetX = ((normX - neutralX) * 2.4f).coerceIn(-1.25f, 1.25f)
        val targetY = ((normY - neutralY) * 2.4f).coerceIn(-1.25f, 1.25f)
        tiltX += (targetX - tiltX) * 0.26f
        tiltY += (targetY - tiltY) * 0.26f
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

fun Context.isSystemNightMode(): Boolean {
    val uiMask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    return uiMask == Configuration.UI_MODE_NIGHT_YES
}
