package `in`.paadraksha.app.vision

import kotlin.math.max
import kotlin.math.min

/**
 * Photo quality gate (UPGRADE_PROMPT A3). Runs before the wound model so a dark, blurred or
 * off-target photo gives "please retake" instead of a misleading answer.
 *
 * Pure Kotlin on ARGB pixels so it is unit-tested on the JVM. All cut-offs are PROVISIONAL:
 * chosen on synthetic images and the public dataset, not tuned on real clinic photos yet.
 */
object PhotoQuality {
    enum class Problem { TOO_DARK, TOO_BRIGHT, BLURRED, NO_SOLE, GLARE }

    data class Config(
        val minMeanLuma: Double = 55.0,
        val maxMeanLuma: Double = 225.0,
        val maxClippedShare: Double = 0.35,       // share of pixels with luma >= 250
        val minSharpness: Double = 40.0,          // variance of the 4-neighbour Laplacian on luma
        val minSkinShare: Double = 0.30,          // skin-coloured share of the centre region
    )

    data class Report(
        val meanLuma: Double,
        val clippedShare: Double,
        val sharpness: Double,
        val skinShare: Double,
        val problem: Problem?,
        val checkCentreFocus: Boolean = false,
        val unevenLight: Boolean = false,
        val centreX: Double = .5,
        val centreY: Double = .5,
    ) {
        val ok get() = problem == null
        val ready get() = ok && !checkCentreFocus && !unevenLight
    }

    /**
     * [argb] is row-major, [width] × [height]. Large frames are sampled on a grid of at most
     * ~200 px on the long side, so this is cheap enough to run on every preview frame.
     */
    fun check(argb: IntArray, width: Int, height: Int, config: Config = Config()): Report {
        require(argb.size >= width * height && width > 2 && height > 2)
        val step = max(1, max(width, height) / 200)
        val w = (width + step - 1) / step
        val h = (height + step - 1) / step
        val luma = DoubleArray(w * h)
        var sum = 0.0
        var clipped = 0
        val skinMask = BooleanArray(w*h)
        var skin = 0
        var centre = 0
        var glare = 0
        val quadrantSum = DoubleArray(4)
        val quadrantCount = IntArray(4)
        val x0 = w / 4; val x1 = w - w / 4; val y0 = h / 4; val y1 = h - h / 4
        for (yy in 0 until h) for (xx in 0 until w) {
            val p = argb[min(height - 1, yy * step) * width + min(width - 1, xx * step)]
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            val y = 0.299 * r + 0.587 * g + 0.114 * b
            luma[yy * w + xx] = y
            sum += y
            if (y >= 250) clipped++
            skinMask[yy*w+xx] = isSkin(r,g,b)
            if (xx in x0 until x1 && yy in y0 until y1) {
                centre++
                if (min(r,min(g,b)) >= 247) glare++
                if (skinMask[yy*w+xx]) skin++
            }
        }
        val n = (w * h).toDouble()
        val mean = sum / n
        val clippedShare = clipped / n
        val sharp = laplacianVariance(luma, w, h)
        val skinShare = if (centre == 0) 0.0 else skin.toDouble() / centre
        val region = SoleRegion.find(skinMask, w, h)
        var sx = 0.0
        var sy = 0.0
        if (region != null) {
            for (i in region.skin.indices) {
                if (!region.skin[i]) continue
                val x = i%w
                val y = i/w
                sx += x
                sy += y
                if (x !in x0 until x1 || y !in y0 until y1) continue
                val q = (if (x < w/2) 1 else 0) + (if (y < h/2) 2 else 0)
                quadrantSum[q] += luma[i]
                quadrantCount[q]++
            }
        }
        val area = region?.area?.toDouble() ?: 1.0
        val problem = when {
            mean < config.minMeanLuma -> Problem.TOO_DARK
            mean > config.maxMeanLuma || clippedShare > config.maxClippedShare -> Problem.TOO_BRIGHT
            glare > centre * .035 && skinShare >= config.minSkinShare -> Problem.GLARE
            sharp < config.minSharpness -> Problem.BLURRED
            skinShare < config.minSkinShare || region == null -> Problem.NO_SOLE
            else -> null
        }
        // Floor texture can mask a blurred centre. Smooth skin can also have low
        // variance, so retakes may also occur on smooth skin.
        val checkFocus = problem == null && x1 - x0 >= 3 && y1 - y0 >= 3 &&
            laplacianVariance(luma, w, h, w / 4, h / 4) < config.minSharpness
        // Compare skin instead of background in each sufficiently populated quadrant.
        val levels = quadrantSum.indices.filter { quadrantCount[it] >= centre*.015 }.map { quadrantSum[it] / quadrantCount[it].coerceAtLeast(1) }
        val uneven = problem == null && levels.size >= 2 && levels.max() - levels.min() > 70.0
        return Report(mean, clippedShare, sharp, skinShare, problem, checkFocus, uneven, sx/area/w, sy/area/h)
    }

    /** Classic YCbCr skin box (Chai & Ngan), wide enough for darker and lighter soles. */
    fun isSkin(r: Int, g: Int, b: Int): Boolean {
        val cb = 128 - 0.168736 * r - 0.331264 * g + 0.5 * b
        val cr = 128 + 0.5 * r - 0.418688 * g - 0.081312 * b
        val y = 0.299 * r + 0.587 * g + 0.114 * b
        return y > 40 && cb in 77.0..127.0 && cr in 133.0..173.0
    }

    private fun laplacianVariance(l: DoubleArray, w: Int, h: Int, insetX: Int = 0, insetY: Int = 0): Double {
        if (w < 3 || h < 3) return 0.0
        var s = 0.0; var s2 = 0.0; var n = 0
        for (y in insetY + 1 until h - insetY - 1) for (x in insetX + 1 until w - insetX - 1) {
            val i = y * w + x
            val v = l[i - 1] + l[i + 1] + l[i - w] + l[i + w] - 4 * l[i]
            s += v; s2 += v * v; n++
        }
        val m = s / n
        return s2 / n - m * m
    }
}
