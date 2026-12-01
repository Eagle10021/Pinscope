package io.github.eagle10021.pinscope

import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.concurrent.thread

// Plays the simulator's buzzers through the speakers.
// A passive buzzer sounds at the pitch the sketch drives it with; a pin held HIGH sounds like an active buzzer.
class BuzzerAudio(private val sim: Simulator) {
    @Volatile private var stopped = false

    fun start() {
        thread(name = "pinscope-audio", isDaemon = true) { runCatching { play() } }
    }

    fun stop() { stopped = true }

    private fun play() {
        val rate = 48_000
        val buf = ShortArray(rate / 100) // 10 ms
        val bytes = ByteArray(buf.size * 2)
        val line: SourceDataLine = AudioSystem.getSourceDataLine(AudioFormat(rate.toFloat(), 16, 1, true, false))
        line.open(AudioFormat(rate.toFloat(), 16, 1, true, false), rate / 5 * 2)
        val synth = BuzzerSynth(rate)
        var quiet = 0
        var playing = false
        try {
            while (!stopped && !sim.stopped) {
                val voices = sim.buzzers
                val tones = if (sim.running && !sim.muted) FloatArray(voices.size) { voices[it].sound } else FloatArray(0)
                quiet = if (synth.fill(buf, tones)) 0 else quiet + 1
                // the line idles after half a second of silence
                if (quiet < 50) {
                    if (!playing) { line.start(); playing = true }
                    for (i in buf.indices) { bytes[2 * i] = (buf[i].toInt() and 0xFF).toByte(); bytes[2 * i + 1] = (buf[i].toInt() shr 8).toByte() }
                    line.write(bytes, 0, bytes.size)
                } else {
                    if (playing) { line.stop(); line.flush(); playing = false }
                    Thread.sleep(10)
                }
            }
        } finally {
            line.close()
        }
    }
}
