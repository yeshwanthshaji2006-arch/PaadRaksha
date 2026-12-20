package `in`.paadraksha.app.ui

/** Serialized on the main thread. A timeout, a callback or disposal owns completion once. */
internal class CaptureRequests {
    private var generation = 0L
    fun start(): Long = ++generation
    fun invalidate() { generation++ }
    fun finish(ticket: Long): Boolean {
        if (ticket != generation) return false
        invalidate()
        return true
    }
}
