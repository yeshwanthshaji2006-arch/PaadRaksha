package `in`.paadraksha.app.vision

import android.graphics.Bitmap

internal data class SkinFrame(val model: WoundClassifier.Result, val patch: Patch?)
internal data class SkinVote(val reading: WoundClassifier.Result, val index: Int)

internal object BurstReview {
    const val CONFIRM = .80f
    const val DISAGREEMENT = .98f

    /** Caller must check quality before inference. Index identifies the matching display photo. */
    fun decide(frames: List<SkinFrame>): SkinVote? {
        if (frames.size != 5 || frames.any { it.model.score !in 0f..1f }) return null
        if (frames.none { it.patch != null }) {
            // Border-dependent evidence cannot establish a clear photo.
            if (frames.any { it.model.edgeSensitive == true }) return null
            // Extreme full-frame disagreement abstains. It cannot produce a mark.
            if (frames.count { it.model.score >= DISAGREEMENT } >= 4) return null
            val i = frames.indices.sortedBy { frames[it].model.score }[2]
            return SkinVote(frames[i].model.copy(flagged = false),i)
        }
        val support = frames.indices.filter { frames[it].patch != null && frames[it].model.score >= CONFIRM }
        for (i in support) {
            if (support.count { frames[i].patch!!.matches(frames[it].patch!!) } >= 4) {
                return SkinVote(frames[i].model.copy(flagged = true),i)
            }
        }
        return null
    }
}

internal class SkinSample(bitmap: Bitmap) {
    private val scaled = (200f / maxOf(bitmap.width,bitmap.height)).coerceAtMost(1f)
    private val w = maxOf(3,(bitmap.width*scaled).toInt())
    private val h = maxOf(3,(bitmap.height*scaled).toInt())
    private val pixels = IntArray(w*h)
    init {
        Bitmap.createScaledBitmap(bitmap,w,h,true).getPixels(pixels,0,w,0,0,w,h)
    }
    val quality = PhotoQuality.check(pixels,w,h)

    fun evaluate(bitmap: Bitmap, infer: (Bitmap) -> WoundClassifier.Result): SkinFrame? {
        if (!quality.ready) return null
        val mask = BooleanArray(pixels.size) {
            val p = pixels[it]
            PhotoQuality.isSkin(p shr 16 and 255,p shr 8 and 255,p and 255)
        }
        val region = SoleRegion.find(mask,w,h) ?: return null
        val patch = SoleAnomaly.locate(pixels,w,h,region)
        // Keep surrounding skin in view while excluding distant background from confirmation.
        if (patch == null) return SkinFrame(infer(bitmap),null)
        val span = maxOf((patch.right-patch.left)*bitmap.width, (patch.bottom-patch.top)*bitmap.height)
        val side = (span*3f).toInt().coerceIn(1,minOf(bitmap.width,bitmap.height))
        val x = (((patch.left+patch.right)*bitmap.width-side)/2).toInt().coerceIn(0,bitmap.width-side)
        val y = (((patch.top+patch.bottom)*bitmap.height-side)/2).toInt().coerceIn(0,bitmap.height-side)
        return SkinFrame(infer(Bitmap.createBitmap(bitmap,x,y,side,side)),patch)
    }
}
