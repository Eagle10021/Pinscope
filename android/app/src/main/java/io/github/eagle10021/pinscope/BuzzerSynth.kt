package io.github.eagle10021.pinscope

// Turns the pitches heard right now into samples: one soft square wave per buzzer.
class BuzzerSynth(private val rate: Int) {
    private val phase = DoubleArray(VOICES)
    private val pitch = FloatArray(VOICES)
    private val gain = FloatArray(VOICES)
    private var filtered = 0f

    // Fills the buffer and reports whether anything in it can be heard.
    fun fill(buf: ShortArray, tones: FloatArray): Boolean {
        val ramp = 1f / (rate * 0.003f) // 3 ms fade in and out, so notes do not click
        var audible = false
        for (i in buf.indices) {
            var mix = 0f
            for (v in 0 until VOICES) {
                val hz = tones.getOrElse(v) { 0f }
                if (hz > 0f) pitch[v] = hz // the last pitch is kept while the note fades out
                gain[v] = if (hz > 0f) minOf(1f, gain[v] + ramp) else maxOf(0f, gain[v] - ramp)
                if (gain[v] <= 0f) continue
                phase[v] = (phase[v] + pitch[v] / rate) % 1.0
                mix += (if (phase[v] < 0.5) LEVEL else -LEVEL) * gain[v]
                audible = true
            }
            filtered += (mix - filtered) * 0.55f // takes the harsh edge off the square wave
            buf[i] = (filtered.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
        }
        return audible
    }

    companion object {
        const val VOICES = 4
        private const val LEVEL = 0.22f
    }
}
