package `in`.paadraksha.app.vision

import kotlin.math.abs
import kotlin.math.pow

/** Coordinates relative to the upright photo. */
internal data class Patch(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun matches(other: Patch): Boolean =
        abs(left + right - other.left - other.right) < .14f &&
            abs(top + bottom - other.top - other.bottom) < .14f
}

internal object SoleAnomaly {
    private val linear = DoubleArray(256) {
        val c = it / 255.0
        if (c <= .04045) c / 12.92 else ((c + .055) / 1.055).pow(2.4)
    }
    private fun f(t: Double) = if (t > .008856) Math.cbrt(t) else 7.787*t + 16.0/116
    private fun median(v: DoubleArray): Double {
        v.sort()
        return v[v.size/2]
    }

    /** CIELAB D65. Robust global deviations must also contrast with the immediate surround. */
    fun locate(px: IntArray, w: Int, h: Int, region: SoleRegion): Patch? {
        val channels = Array(3) { DoubleArray(w*h) }
        val (l,a,b) = channels
        for (i in px.indices) {
            if (!region.inside[i]) continue
            val red = linear[px[i] shr 16 and 255]
            val green = linear[px[i] shr 8 and 255]
            val blue = linear[px[i] and 255]
            val x = f((.4124564*red + .3575761*green + .1804375*blue)/.95047)
            val y = f(.2126729*red + .7151522*green + .072175*blue)
            val z = f((.0193339*red + .119192*green + .9503041*blue)/1.08883)
            l[i] = 116*y - 16
            a[i] = 500*(x-y)
            b[i] = 200*(y-z)
        }
        val mid = DoubleArray(3)
        val mad = DoubleArray(3)
        for (k in channels.indices) {
            val values = DoubleArray(region.area)
            var n = 0
            for (i in px.indices) if (region.skin[i]) values[n++] = channels[k][i]
            mid[k] = median(values)
            mad[k] = median(DoubleArray(n) { abs(values[it] - mid[k]) })
        }
        val dark = maxOf(22.0,3.5*mad[0])
        val red = maxOf(15.0,4*mad[1])
        val blue = maxOf(15.0,4*mad[2])
        val candidates = BooleanArray(w*h)
        val redness = BooleanArray(w*h)
        val margin = maxOf(3, minOf(w,h)/35)
        for (y in region.top+margin..region.bottom-margin) for (x in region.left+margin..region.right-margin) {
            val i = y*w+x
            if (!region.inside[i]) continue
            var dl = 0.0
            var da = 0.0
            var db = 0.0
            var interior = true
            for (dy in -1..1) for (dx in -1..1) {
                val d = dy*w+dx
                if (!region.inside[i+margin*d] || !region.inside[i+d]) interior = false
                dl += mid[0]-l[i+d]
                da += a[i+d]-mid[1]
                db += mid[2]-b[i+d]
            }
            redness[i] = interior && da > 9*maxOf(13.0,3*mad[1]) && a[i] >= 23
            candidates[i] = interior && (dl > 9*dark || da > 9*red || (db > 9*blue && dl > 90))
        }
        var best: Patch? = null
        var size = 0
        // Red lesions can have irregular borders. Test chroma independently of luminance
        // so a neighbouring shadow cannot merge into the candidate.
        for (redOnly in listOf(true,false)) {
            SoleRegion.components(if (redOnly) redness else candidates,w,h) { q,n ->
                if (n <= size || n < maxOf(16.0, w*h*.0015,region.area*.003)) return@components
                var left = w
                var right = 0
                var top = h
                var bottom = 0
                val core = DoubleArray(3)
                for (k in 0 until n) {
                    val i = q[k]
                    left = minOf(left,i%w)
                    right = maxOf(right,i%w)
                    top = minOf(top,i/w)
                    bottom = maxOf(bottom,i/w)
                    for (c in channels.indices) core[c] += channels[c][i]/n
                }
                val width = right-left+1
                val height = bottom-top+1
                val aspect = maxOf(width,height).toDouble()/minOf(width,height)
                val density = n.toDouble()/(width*height)
                if (minOf(width,height) < 4) return@components
                if (redOnly && (aspect > 3 || density < .35)) return@components
                if (!redOnly && (aspect > 1.9 || density < .60)) return@components
                // A crease usually continues beyond the candidate, or runs into a toe gap.
                // Require contrasting skin around the blob rather than one bright neighbour.
                val cx = (left+right)/2.0
                val cy = (top+bottom)/2.0
                var surrounding = 0
                for (ray in 0 until 16) {
                    val angle = ray*Math.PI/8
                    var votes = 0
                    for (step in 7..10) {
                        val x = Math.round(cx+Math.cos(angle)*width*step/10).toInt()
                        val y = Math.round(cy+Math.sin(angle)*height*step/10).toInt()
                        if (x !in 0 until w || y !in 0 until h) continue
                        val i = y*w+x
                        if (redOnly && region.inside[i] && core[1]-a[i] >= 8) votes++
                        if (!redOnly && region.skin[i] && (l[i]-core[0] >= 13 || core[1]-a[i] >= 10 ||
                                (l[i]-core[0] >= 6 && b[i]-core[2] >= 10))) votes++
                    }
                    if (votes >= 2) surrounding++
                }
                if (surrounding < (if (redOnly) 10 else 15)) return@components
                val ring = DoubleArray(3)
                var samples = 0
                val pad = maxOf(3,minOf(width,height)/3)
                for (y in maxOf(0,top-pad)..minOf(h-1,bottom+pad)) {
                    for (x in maxOf(0,left-pad)..minOf(w-1,right+pad)) {
                        val i = y*w+x
                        if (x in left..right && y in top..bottom || !region.inside[i]) continue
                        samples++
                        for (c in channels.indices) ring[c] += channels[c][i]
                    }
                }
                if (samples < (width+height)*pad) return@components
                val contrast = ring[0]/samples - core[0]
                val redContrast = core[1]-ring[1]/samples
                if (redOnly && redContrast < 10) return@components
                if (redOnly || contrast >= 23 || redContrast >= 12 ||
                    (contrast >= 7 && ring[2]/samples-core[2] >= 12)) {
                    size = n
                    best = Patch(left.toFloat()/w,top.toFloat()/h,(right+1f)/w,(bottom+1f)/h)
                }
            }
        }
        return best
    }
}
