package `in`.paadraksha.app.vision

/** Largest connected YCbCr component. The bounds delimit analysis in original frame coordinates. */
internal class SoleRegion private constructor(
    val skin: BooleanArray, val inside: BooleanArray, val area: Int,
    val left: Int, val right: Int, val top: Int, val bottom: Int,
) {
    companion object {
        fun find(mask: BooleanArray, w: Int, h: Int): SoleRegion? {
            val remaining = mask.copyOf()
            var largest = IntArray(0)
            components(remaining,w,h) { queue, count ->
                if (count > largest.size) largest = queue.copyOf(count)
            }
            if (largest.size < w*h*.12) return null
            val skin = BooleanArray(w*h)
            var left = w
            var right = 0
            var top = h
            var bottom = 0
            var central = false
            for (i in largest) {
                skin[i] = true
                val x = i%w
                val y = i/w
                if (x in w/3..2*w/3 && y in h/3..2*h/3) central = true
                left = minOf(left,x)
                right = maxOf(right,x)
                top = minOf(top,y)
                bottom = maxOf(bottom,y)
            }
            if (!central || right-left+1 < w*.3 || bottom-top+1 < h*.3) return null
            // Include enclosed non-skin islands for analysis only. Dark patches can fall outside YCbCr.
            val inside = skin.copyOf()
            components(BooleanArray(w*h) { !skin[it] }, w,h) { queue,n ->
                var enclosed = true
                for (k in 0 until n) {
                    val i = queue[k]
                    if (i%w == 0 || i%w == w-1 || i < w || i >= w*(h-1)) enclosed = false
                }
                if (enclosed) for (k in 0 until n) inside[queue[k]] = true
            }
            return SoleRegion(skin,inside,largest.size,left,right,top,bottom)
        }

        fun components(mask: BooleanArray, w: Int, h: Int, visit: (IntArray,Int) -> Unit) {
            val queue = IntArray(mask.size)
            for (i in mask.indices) {
                if (!mask[i]) continue
                var tail = 0
                var head = 0
                fun add(j: Int) {
                    if (mask[j]) {
                        mask[j] = false
                        queue[tail++] = j
                    }
                }
                add(i)
                while (head < tail) {
                    val j = queue[head++]
                    if (j%w > 0) add(j-1)
                    if (j%w < w-1) add(j+1)
                    if (j >= w) add(j-w)
                    if (j < w*(h-1)) add(j+w)
                }
                visit(queue,tail)
            }
        }
    }
}
