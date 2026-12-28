package fr.meteomeru.app.ui.components

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray

/**
 * Lock-free ring buffer of normalized viewport wipe gestures `(normX, normY, radiusNorm)`
 * emitted from touch/drag handlers on the Main Thread and consumed by [WeatherGlRenderThread]
 * without ever blocking the UI thread or allocating per event.
 *
 * Each slot packs `(cx, cy, cr)` into a single 64-bit `Long` (3 × 21-bit unsigned fields,
 * precision ~4.8e-7) stored in an [AtomicLongArray] so concurrent reads and writes can never
 * tear a tuple across fields.
 */
object WeatherGlassWipeBus {
    @PublishedApi
    internal const val CAPACITY = 32
    @PublishedApi
    internal const val MASK = CAPACITY - 1

    private const val FIELD_MASK = 0x1FFFFFL // 21 bits
    private const val FIELD_SCALE = 2_097_151f
    @PublishedApi
    internal const val INV_FIELD_SCALE = 1f / 2_097_151f
    @PublishedApi
    internal const val FIELD_MASK_LONG = FIELD_MASK

    private val packedSlots = AtomicLongArray(CAPACITY)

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

        val qx = (cx * FIELD_SCALE + 0.5f).toLong() and FIELD_MASK
        val qy = (cy * FIELD_SCALE + 0.5f).toLong() and FIELD_MASK
        val qr = (cr * FIELD_SCALE + 0.5f).toLong() and FIELD_MASK
        val packed = (qx shl 42) or (qy shl 21) or qr

        val seq = writeSeq.getAndIncrement()
        val idx = (seq and MASK.toLong()).toInt()
        packedSlots.set(idx, packed)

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
            val packed = readPacked(idx)
            val cx = ((packed ushr 42) and FIELD_MASK_LONG).toFloat() * INV_FIELD_SCALE
            val cy = ((packed ushr 21) and FIELD_MASK_LONG).toFloat() * INV_FIELD_SCALE
            val cr = (packed and FIELD_MASK_LONG).toFloat() * INV_FIELD_SCALE
            consumer(cx, cy, cr)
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
    internal fun readPacked(idx: Int): Long = packedSlots.get(idx)
}
