package fr.meteomeru.app.ui.screens

/**
 * Single-source-of-truth coordinator for programmatic city switches on the HorizontalPager.
 * Uses a monotonically increasing request ID so a cancelled older scroll coroutine can NEVER
 * clear [isProgrammaticScroll] or overwrite the latest selected city index in its `finally` block.
 */
class CityPagerScrollCoordinator {
    private var currentRequestId: Long = 0L

    @Volatile
    var isProgrammaticScroll: Boolean = false
        private set

    @Volatile
    var latestTargetIndex: Int = 0
        private set

    fun beginRequest(targetIndex: Int): Long {
        currentRequestId += 1L
        latestTargetIndex = targetIndex
        isProgrammaticScroll = true
        return currentRequestId
    }

    /**
     * Completes a scroll request ONLY if [requestId] is still the latest active request.
     * Returns `true` if this completion owns the commit, or `false` if a newer switch superseded it.
     */
    fun completeIfCurrent(requestId: Long): Boolean {
        if (requestId != currentRequestId) return false
        isProgrammaticScroll = false
        return true
    }

    fun isCurrent(requestId: Long): Boolean = requestId == currentRequestId
}
