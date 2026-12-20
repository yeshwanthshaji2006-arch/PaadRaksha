package `in`.paadraksha.app.vision

import `in`.paadraksha.app.Draft

/** Same screening only. Keep the original flagged score when a retake disagrees.
 * Never combine probabilities or store a bitmap. */
internal fun Draft.recordPhoto(reading: WoundClassifier.Result): Draft {
    val conflict = woundFlag != null && woundFlag != reading.flagged
    return copy(
        woundFlag = woundFlag == true || reading.flagged,
        woundScore = if (woundFlag == true && !reading.flagged) woundScore else reading.score,
        photoEdgeSensitive = photoEdgeSensitive || reading.edgeSensitive == true,
        photoConflict = photoConflict || conflict,
    )
}
