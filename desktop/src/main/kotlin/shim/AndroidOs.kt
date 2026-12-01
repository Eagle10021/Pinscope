package android.os

object SystemClock {
    fun elapsedRealtimeNanos(): Long = System.nanoTime()
    fun elapsedRealtime(): Long = System.nanoTime() / 1_000_000
    fun uptimeMillis(): Long = System.nanoTime() / 1_000_000
}
