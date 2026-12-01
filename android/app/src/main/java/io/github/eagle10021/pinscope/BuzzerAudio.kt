package io.github.eagle10021.pinscope

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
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
        val format = AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(min, buf.size * 2 * 4))
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        val synth = BuzzerSynth(rate)
        var quiet = 0
        var playing = false
        try {
            while (!stopped && !sim.stopped) {
                val voices = sim.buzzers
                val tones = if (sim.running && !sim.muted) FloatArray(voices.size) { voices[it].sound } else FloatArray(0)
                quiet = if (synth.fill(buf, tones)) 0 else quiet + 1
                // the track idles after half a second of silence
                if (quiet < 50) {
                    if (!playing) { track.play(); playing = true }
                    track.write(buf, 0, buf.size)
                } else {
                    if (playing) { track.stop(); playing = false }
                    Thread.sleep(10)
                }
            }
        } finally {
            track.release()
        }
    }
}
