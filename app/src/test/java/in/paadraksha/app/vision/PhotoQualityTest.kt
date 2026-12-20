package `in`.paadraksha.app.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PhotoQualityTest {
    private val w = 160
    private val h = 120

    private fun img(f: (x: Int, y: Int) -> Triple<Int, Int, Int>) = IntArray(w * h) { i ->
        val (r, g, b) = f(i % w, i / w)
        (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    }

    /** Skin-coloured base with grey texture added equally to R, G, B (keeps Cb/Cr unchanged). */
    private fun textured(base: Triple<Int, Int, Int>, amp: Int, seed: Int = 1): IntArray {
        val rnd = Random(seed)
        return img { _, _ -> val d = rnd.nextInt(-amp, amp + 1); Triple(base.first + d, base.second + d, base.third + d) }
    }

    private val sole = Triple(190, 140, 110)

    @Test fun sharpWellLitSoleIsOk() {
        val r = PhotoQuality.check(textured(sole, 30), w, h)
        assertNull(r.problem)
        assertTrue(r.ok)
    }

    @Test fun darkerSkinToneStillOk() {
        val r = PhotoQuality.check(textured(Triple(120, 80, 60), 25), w, h)
        assertNull("skin share ${r.skinShare} mean ${r.meanLuma}", r.problem)
    }

    @Test fun darkFrameIsTooDark() {
        assertEquals(PhotoQuality.Problem.TOO_DARK, PhotoQuality.check(textured(Triple(30, 20, 15), 10), w, h).problem)
    }

    @Test fun washedOutFrameIsTooBright() {
        assertEquals(PhotoQuality.Problem.TOO_BRIGHT, PhotoQuality.check(img { _, _ -> Triple(255, 255, 255) }, w, h).problem)
    }

    @Test fun smoothFrameIsBlurred() {
        val r = PhotoQuality.check(img { x, _ -> Triple(170 + x / 8, 125 + x / 8, 95 + x / 8) }, w, h)
        assertEquals(PhotoQuality.Problem.BLURRED, r.problem)
    }

    @Test fun sharpBackgroundCannotHideBlurredCentre() {
        val pixels = textured(sole, 30)
        for (y in h / 4 until 3 * h / 4) for (x in w / 4 until 3 * w / 4) {
            pixels[y * w + x] = 0xffbe8c6e.toInt()
        }
        val report = PhotoQuality.check(pixels, w, h)
        assertTrue(report.sharpness > PhotoQuality.Config().minSharpness)
        assertTrue(report.checkCentreFocus)
        assertTrue(report.ok)
    }

    @Test fun sharpCentreWithPlainBackgroundPasses() {
        val pixels = textured(sole, 30)
        for (y in 0 until h) for (x in 0 until w) {
            if (x !in w / 4 until 3 * w / 4 || y !in h / 4 until 3 * h / 4) {
                pixels[y * w + x] = 0xff888888.toInt()
            }
        }
        val report = PhotoQuality.check(pixels, w, h)
        assertTrue(report.ok)
        assertTrue(!report.checkCentreFocus)
    }

    @Test fun strongLightingDifferencePromptsReviewWithoutBlocking() {
        val pixels = img { x, y ->
            val d = (if (x < w / 2) -45 else 45) + (if ((x+y)%2 == 0) 8 else -8)
            Triple(170+d, 130+d, 100+d)
        }
        val report = PhotoQuality.check(pixels, w, h)
        assertTrue(report.ok && report.unevenLight)
    }

    @Test fun evenLightOnDarkSkinDoesNotPrompt() {
        assertTrue(!PhotoQuality.check(textured(Triple(120,80,60),25),w,h).unevenLight)
    }

    @Test fun greenFloorIsNoSole() {
        assertEquals(PhotoQuality.Problem.NO_SOLE, PhotoQuality.check(textured(Triple(60, 140, 70), 30), w, h).problem)
    }

    @Test fun largeFramesAreSampled() {
        val big = 1600; val bh = 1200
        val rnd = Random(3)
        val px = IntArray(big * bh) { val d = rnd.nextInt(-30, 31); (0xFF shl 24) or ((190 + d) shl 16) or ((140 + d) shl 8) or (110 + d) }
        assertNull(PhotoQuality.check(px, big, bh).problem)
    }

    @Test fun centralGlareBlocksCapture() {
        val px = textured(Triple(180,125,98),15)
        for (y in h*4/10..h*6/10) for (x in w*4/10..w*6/10) px[y*w+x] = -1
        assertEquals(PhotoQuality.Problem.GLARE, PhotoQuality.check(px,w,h).problem)
    }
}
