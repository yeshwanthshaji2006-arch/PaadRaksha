package `in`.paadraksha.app.vision

import kotlin.math.abs

/** Measure position and exposure across previews, independent of frame rate. */
internal class PreviewStability {
    private var anchor: PhotoQuality.Report? = null
    private var last = 0L
    private var count = 0

    fun reset() {
        anchor = null
        count = 0
    }

    fun offer(q: PhotoQuality.Report?, now: Long): Boolean {
        if (q == null || !q.ready) {
            reset()
            return false
        }
        val first = anchor
        if (first == null || now-last !in 200..850 ||
            abs(first.centreX-q.centreX) > .045 || abs(first.centreY-q.centreY) > .045 ||
            abs(first.meanLuma-q.meanLuma) > 14 || abs(first.skinShare-q.skinShare) > .12) {
            anchor = q
            count = 0
        }
        last = now
        count++
        if (count < 4) return false
        reset()
        return true
    }
}
