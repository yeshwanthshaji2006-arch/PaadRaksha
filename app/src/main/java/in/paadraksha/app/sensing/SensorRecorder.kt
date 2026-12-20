package `in`.paadraksha.app.sensing

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Process

/**
 * Records accelerometer and gyroscope at the fastest rate into ring buffers, on its own
 * high-priority HandlerThread (never the UI thread). Uses SensorEvent.timestamp
 * (elapsedRealtimeNanos clock) so samples line up with buzz onset times.
 *
 * Call [start] only while a test/bench/calibration is running and [stop] afterwards:
 * fastest-rate sensors cost battery.
 */
class SensorRecorder(context: Context, capacity: Int = 4096) {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val hasAccelerometer: Boolean get() = accelSensor != null
    val hasGyroscope: Boolean get() = gyroSensor != null
    val accelName: String get() = accelSensor?.let { "${it.name} (min delay ${it.minDelay} µs)" } ?: "none"
    val gyroName: String get() = gyroSensor?.let { "${it.name} (min delay ${it.minDelay} µs)" } ?: "none"

    private val accel = Ring(capacity)
    private val gyro = Ring(capacity)
    private var thread: HandlerThread? = null

    @Volatile var isRunning: Boolean = false
        private set

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val v = event.values
            when (event.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> accel.add(event.timestamp, v[0], v[1], v[2])
                Sensor.TYPE_GYROSCOPE -> gyro.add(event.timestamp, v[0], v[1], v[2])
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    @Synchronized
    fun start() {
        if (isRunning) return
        val t = HandlerThread("paadraksha-sensors", Process.THREAD_PRIORITY_URGENT_DISPLAY).also { it.start() }
        val h = Handler(t.looper)
        accel.clear(); gyro.clear()
        // samplingPeriodUs = 0 → fastest rate. Above 200 Hz needs HIGH_SAMPLING_RATE_SENSORS (declared).
        accelSensor?.let { sensorManager.registerListener(listener, it, 0, h) }
        gyroSensor?.let { sensorManager.registerListener(listener, it, 0, h) }
        thread = t
        isRunning = true
    }

    @Synchronized
    fun stop() {
        if (!isRunning) return
        sensorManager.unregisterListener(listener)
        thread?.quitSafely()
        thread = null
        isRunning = false
    }

    fun accelWindow(fromNs: Long, toNs: Long): Samples3 = accel.window(fromNs, toNs)
    fun gyroWindow(fromNs: Long, toNs: Long): Samples3 = gyro.window(fromNs, toNs)
    fun latestAccelTimestamp(): Long = accel.latest()

    /** Fixed-size ring buffer of timestamped 3-axis samples. Writer = sensor thread, readers = coroutines. */
    private class Ring(private val cap: Int) {
        private val t = LongArray(cap)
        private val x = FloatArray(cap)
        private val y = FloatArray(cap)
        private val z = FloatArray(cap)
        private var head = 0
        private var count = 0

        @Synchronized fun clear() { head = 0; count = 0 }

        @Synchronized fun add(ts: Long, a: Float, b: Float, c: Float) {
            t[head] = ts; x[head] = a; y[head] = b; z[head] = c
            head = (head + 1) % cap
            if (count < cap) count++
        }

        @Synchronized fun latest(): Long = if (count == 0) 0L else t[(head - 1 + cap) % cap]

        @Synchronized fun window(fromNs: Long, toNs: Long): Samples3 {
            val tt = ArrayList<Long>(); val xx = ArrayList<Float>(); val yy = ArrayList<Float>(); val zz = ArrayList<Float>()
            val start = (head - count + cap) % cap
            for (k in 0 until count) {
                val i = (start + k) % cap
                if (t[i] in fromNs..toNs) { tt += t[i]; xx += x[i]; yy += y[i]; zz += z[i] }
            }
            return Samples3(tt.toLongArray(), xx.toFloatArray(), yy.toFloatArray(), zz.toFloatArray())
        }
    }
}
