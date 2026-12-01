package android.hardware

// A desktop has no motion sensors; these types only let the shared code compile (getSystemService returns nothing).
class Sensor(val type: Int) {
    companion object {
        const val TYPE_ACCELEROMETER = 1
        const val TYPE_GYROSCOPE = 4
    }
}

class SensorEvent(val sensor: Sensor, val values: FloatArray)

interface SensorEventListener {
    fun onSensorChanged(e: SensorEvent)
    fun onAccuracyChanged(s: Sensor?, a: Int)
}

class SensorManager {
    fun getDefaultSensor(type: Int): Sensor? = null
    fun registerListener(l: SensorEventListener, s: Sensor, rate: Int): Boolean = false
    fun unregisterListener(l: SensorEventListener) {}
    companion object { const val SENSOR_DELAY_GAME = 1 }
}
