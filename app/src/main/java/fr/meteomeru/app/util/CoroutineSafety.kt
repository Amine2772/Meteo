package fr.meteomeru.app.util

import kotlinx.coroutines.CancellationException

/**
 * Coroutine-safe equivalent of [runCatching] that always rethrows [CancellationException]
 * so structured cancellation is never swallowed.
 */
internal inline fun <T> runSuspendCatching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (ce: CancellationException) {
    throw ce
} catch (e: Throwable) {
    Result.failure(e)
}

/**
 * Best-effort non-coroutine call that swallows any exception without producing an unused Result warning.
 */
internal inline fun runQuietly(block: () -> Unit) {
    try {
        block()
    } catch (_: Throwable) {
    }
}

/**
 * Best-effort coroutine-safe call that always rethrows [CancellationException] and ignores other failures.
 */
internal inline fun runSuspendQuietly(block: () -> Unit) {
    try {
        block()
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
    }
}
