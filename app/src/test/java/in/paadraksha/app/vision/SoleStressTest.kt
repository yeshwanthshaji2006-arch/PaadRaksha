package `in`.paadraksha.app.vision

import org.junit.Test
import org.junit.Assert.*

/** Deterministic colour/geometry stress cases. These are not skin-tone labels or clinical data. */
class SoleStressTest {
    @Test fun exposureAndTextureGrid() {
        val tones = listOf(0x855238, 0xb97455, 0xd19773, 0xe3b991)
        var pairs = 0
        for (tone in tones) for (shift in listOf(-12,0,12)) for (gradient in listOf(-10,10)) {
            val clean = IntArray(120*160) {
                val x = it%120
                val y = it/120
                val variation = shift + gradient*(y-80)/80 + (x*17+y*13)%11-5
                if (x in 24..96 && y in 12..148) tone+variation*0x010101 else 0x254660
            }
            val patch = clean.copyOf()
            for (y in 65..81) for (x in 50..66) patch[y*120+x] = 0x801015
            for (pixels in listOf(clean,patch)) {
                val region = checkNotNull(SoleRegion.find(BooleanArray(pixels.size) {
                    val p = pixels[it]
                    PhotoQuality.isSkin(p shr 16 and 255,p shr 8 and 255,p and 255)
                },120,160))
                assertEquals(pixels === patch, SoleAnomaly.locate(pixels,120,160,region)!=null)
            }
            pairs++
        }
        assertEquals(24,pairs)
    }

    @Test fun everyVotePatternRequiresBothSourcesAndFourMatches() {
        val area = Patch(.4f,.4f,.5f,.5f)
        for (scoreMask in 0..31) for (areaMask in 0..31) {
            val frames = List(5) { i ->
                val bit = 1 shl i
                SkinFrame(WoundClassifier.checkedResult(if (scoreMask and bit != 0) .90f else .1f),
                    area.takeIf { areaMask and bit != 0 })
            }
            val vote = BurstReview.decide(frames)
            val count = Integer.bitCount(scoreMask and areaMask)
            when {
                count >= 4 -> assertTrue(vote!!.reading.flagged && frames[vote.index].patch == area)
                areaMask == 0 -> assertFalse(vote!!.reading.flagged)
                else -> assertNull(vote)
            }
        }
    }
}
