package fr.meteomeru.app.ui.components

import java.util.concurrent.atomic.AtomicLong

/**
 * Lock-free ring buffer of normalized viewport wipe gestures `(normX, normY, radiusNorm)`
 * emitted from touch/drag handlers on the Main Thread and consumed by [WeatherGlRenderThread]
 * without ever blocking the UI thread or allocating per event.
 */
object WeatherGlassWipeBus {
    @PublishedApi
    internal const val CAPACITY = 32
    @PublishedApi
    internal const val MASK = CAPACITY - 1

    private val bufX = FloatArray(CAPACITY)
    private val bufY = FloatArray(CAPACITY)
    private val bufRadius = FloatArray(CAPACITY)

    private val writeSeq = AtomicLong(0L)
    private val publishedSeq = AtomicLong(0L)
    private val readSeq = AtomicLong(0L)

    /**
     * Publishes a glass wipe event in normalized screen coordinates `[0..1]`.
     * Non-blocking, zero heap allocations. Non-finite inputs are ignored.
     */
    fun emitWipe(normX: Float, normY: Float, radiusNorm: Float = 0.11f) {
        if (!normX.isFinite() || !normY.isFinite() || !radiusNorm.isFinite()) return
        val cx = normX.coerceIn(0f, 1f)
        val cy = normY.coerceIn(0f, 1f)
        val cr = radiusNorm.coerceIn(0.02f, 0.45f)

        val seq = writeSeq.getAndIncrement()
        val idx = (seq and MASK.toLong()).toInt()
        bufX[idx] = cx
        bufY[idx] = cy
        bufRadius[idx] = cr

        while (!publishedSeq.compareAndSet(seq, seq + 1L)) {
            Thread.yield()
        }
    }

    /**
     * Drains all pending wipe events into [consumer] on the GL render thread.
     * Returns the number of events consumed.
     */
    inline fun drain(consumer: (normX: Float, normY: Float, radiusNorm: Float) -> Unit): Int {
        val head = currentPublishedSeq()
        var tail = currentReadSeq()
        if (head <= tail) return 0
        if (head - tail > CAPACITY) {
            tail = head - CAPACITY
        }
        var count = 0
        var cur = tail
        while (cur < head) {
            val idx = (cur and MASK.toLong()).toInt()
            consumer(readX(idx), readY(idx), readRadius(idx))
            cur++
            count++
        }
        advanceReadSeq(head)
        return count
    }

    /** Discards any pending unread wipe events. */
    fun clear() {
        readSeq.set(publishedSeq.get())
    }

    @PublishedApi
    internal fun currentPublishedSeq(): Long = publishedSeq.get()

    @PublishedApi
    internal fun currentReadSeq(): Long = readSeq.get()

    @PublishedApi
    internal fun advanceReadSeq(newSeq: Long) {
        readSeq.set(newSeq)
    }

    @PublishedApi
    internal fun readX(idx: Int): Float = bufX[idx]

    @PublishedApi
    internal fun readY(idx: Int): Float = bufY[idx]

    @PublishedApi
    internal fun readRadius(idx: Int): Float = bufRadius[idx]
}
