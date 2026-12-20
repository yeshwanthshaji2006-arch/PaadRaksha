package `in`.paadraksha.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.paadraksha.app.R

/** The app's motif: concentric vibration rings around a point. */
fun DrawScope.rings(center: Offset, maxRadius: Float, color: Color, count: Int = 3, strokeDp: Float = 3f) {
    for (i in 1..count) {
        drawCircle(
            color.copy(alpha = 0.18f + 0.6f * (count - i + 1) / count),
            radius = maxRadius * i / count,
            center = center,
            style = Stroke(width = strokeDp * density),
        )
    }
}

@Composable
fun VibrationRings(modifier: Modifier = Modifier, color: Color = Brand.Teal) {
    Canvas(modifier.clearAndSetSemantics { }) { rings(center, size.minDimension / 2, color) }
}

/** Custom vector icons drawn with Compose Canvas (no emoji inconsistencies, zero external deps). */
@Composable
fun FootprintIcon(modifier: Modifier = Modifier, color: Color = Brand.DeepTeal) {
    Canvas(modifier.clearAndSetSemantics { }) {
        val w = size.width; val h = size.height
        val sole = Path().apply {
            moveTo(w * 0.50f, h * 0.24f)
            cubicTo(w * 0.72f, h * 0.24f, w * 0.76f, h * 0.44f, w * 0.69f, h * 0.58f)
            cubicTo(w * 0.64f, h * 0.69f, w * 0.66f, h * 0.84f, w * 0.56f, h * 0.90f)
            cubicTo(w * 0.46f, h * 0.95f, w * 0.35f, h * 0.88f, w * 0.34f, h * 0.76f)
            cubicTo(w * 0.33f, h * 0.64f, w * 0.31f, h * 0.54f, w * 0.29f, h * 0.44f)
            cubicTo(w * 0.27f, h * 0.32f, w * 0.33f, h * 0.24f, w * 0.50f, h * 0.24f)
            close()
        }
        drawPath(sole, color)
        // Five toes across the top arc
        val toes = listOf(
            Triple(0.32f, 0.16f, 0.085f),
            Triple(0.45f, 0.14f, 0.056f),
            Triple(0.56f, 0.16f, 0.048f),
            Triple(0.65f, 0.21f, 0.042f),
            Triple(0.73f, 0.28f, 0.036f),
        )
        for ((tx, ty, tr) in toes) {
            drawCircle(color, radius = w * tr, center = Offset(w * tx, h * ty))
        }
    }
}

@Composable
fun SpeakerIcon(modifier: Modifier = Modifier, color: Color = Color.White) {
    Canvas(modifier.size(22.dp).clearAndSetSemantics { }) {
        val w = size.width; val h = size.height
        val cone = Path().apply {
            moveTo(w * 0.12f, h * 0.36f)
            lineTo(w * 0.32f, h * 0.36f)
            lineTo(w * 0.55f, h * 0.16f)
            lineTo(w * 0.55f, h * 0.84f)
            lineTo(w * 0.32f, h * 0.64f)
            lineTo(w * 0.12f, h * 0.64f)
            close()
        }
        drawPath(cone, color)
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        drawArc(color, -42f, 84f, false, topLeft = Offset(w * 0.44f, h * 0.26f), size = Size(w * 0.32f, h * 0.48f), style = stroke)
        drawArc(color, -45f, 90f, false, topLeft = Offset(w * 0.48f, h * 0.12f), size = Size(w * 0.44f, h * 0.76f), style = stroke)
    }
}

@Composable
fun MicIcon(modifier: Modifier = Modifier, color: Color = Brand.DeepTeal) {
    Canvas(modifier.size(20.dp).clearAndSetSemantics { }) {
        val w = size.width; val h = size.height
        val sw = 2.dp.toPx()
        drawRoundRect(color, Offset(w * 0.35f, h * 0.10f), Size(w * 0.30f, h * 0.48f), CornerRadius(w * 0.15f))
        drawArc(color, 0f, 180f, false, topLeft = Offset(w * 0.22f, h * 0.30f), size = Size(w * 0.56f, h * 0.40f), style = Stroke(sw, cap = StrokeCap.Round))
        drawLine(color, Offset(w * 0.50f, h * 0.70f), Offset(w * 0.50f, h * 0.88f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.32f, h * 0.88f), Offset(w * 0.68f, h * 0.88f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun GearIcon(modifier: Modifier = Modifier, color: Color = Brand.DeepTeal) {
    Canvas(modifier.size(20.dp).clearAndSetSemantics { }) {
        val sw = 2.dp.toPx()
        drawCircle(color, radius = size.minDimension * 0.18f, style = Stroke(sw))
        drawCircle(color, radius = size.minDimension * 0.34f, style = Stroke(sw, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f))))
    }
}

enum class Step(val label: Int) {
    PATIENT(R.string.step_patient), NERVES(R.string.step_nerves), BLOOD(R.string.step_blood),
    SKIN(R.string.step_skin), QUESTIONS(R.string.step_questions), RESULT(R.string.step_result),
}

/** Compact progress with an explicit localized step number and title. */
@Composable
fun Stepper(current: Step) {
    val all = Step.entries
    val desc = stringResource(R.string.step_of, current.ordinal + 1, all.size, stringResource(current.label))
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(desc, style = MaterialTheme.typography.titleSmall, color = Brand.DeepTeal)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            all.forEach { step ->
                Box(Modifier.weight(1f).height(6.dp).background(
                    when {
                        step == current -> Brand.DeepTeal
                        step.ordinal < current.ordinal -> Brand.Teal
                        else -> Brand.Sand
                    }, CircleShape))
            }
        }
    }
}

enum class BannerKind { INFO, WARN, GOOD }

/** Gentle banner: icon badge + text, soft tinted surface with border. */
@Composable
fun Banner(text: String, kind: BannerKind = BannerKind.INFO, modifier: Modifier = Modifier) {
    val (bg, border, fg, badgeBg, icon) = when (kind) {
        BannerKind.INFO -> listOf(Brand.Sand.copy(alpha = 0.7f), Brand.CardBorder, Brand.DeepTeal, Color.White, "i")
        BannerKind.WARN -> listOf(Brand.OrangeSoft, Brand.Orange.copy(alpha = 0.55f), Brand.Ink, Brand.Orange, "!")
        BannerKind.GOOD -> listOf(Brand.TealSoft, Brand.Teal.copy(alpha = 0.35f), Brand.DeepTeal, Brand.Teal, "✓")
    }
    Surface(
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp).semantics(mergeDescendants = true) {
            if (kind == BannerKind.WARN) liveRegion = LiveRegionMode.Polite
        },
        shape = RoundedCornerShape(14.dp),
        color = bg as Color,
        border = BorderStroke(1.dp, border as Color),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(28.dp).background(badgeBg as Color, CircleShape).clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    icon as String,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (kind == BannerKind.GOOD) Color.White else fg as Color,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text,
                style = MaterialTheme.typography.titleSmall,
                color = fg as Color,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

enum class Placement { NERVE, TOE, PHOTO }

/** Illustrated placement guide card: refined foot + phone diagram and plain-language instruction. */
@Composable
fun PlacementGuide(kind: Placement) {
    val desc = stringResource(when (kind) { Placement.NERVE -> R.string.guide_nerve; Placement.TOE -> R.string.guide_toe; Placement.PHOTO -> R.string.guide_photo })
    Card {
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(1.85f)
                .background(Brand.Background.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .semantics { contentDescription = desc },
        ) {
            val w = size.width; val h = size.height
            fun foot(cx: Float, cy: Float, len: Float) {
                val skin = Color(0xFFE7C5AA)
                val outline = Stroke(width = 2.5.dp.toPx(), join = StrokeJoin.Round)
                val p = Path().apply {
                    moveTo(cx - len * 0.46f, cy + len * 0.02f)
                    cubicTo(cx - len * 0.46f, cy - len * 0.16f, cx + len * 0.05f, cy - len * 0.22f, cx + len * 0.30f, cy - len * 0.16f)
                    cubicTo(cx + len * 0.40f, cy - len * 0.11f, cx + len * 0.40f, cy + len * 0.13f, cx + len * 0.28f, cy + len * 0.18f)
                    cubicTo(cx + len * 0.02f, cy + len * 0.24f, cx - len * 0.46f, cy + len * 0.18f, cx - len * 0.46f, cy + len * 0.02f)
                    close()
                }
                drawPath(p, skin)
                drawPath(p, Brand.DeepTeal, style = outline)
                // Five toes at the right end of the foot
                val toes = listOf(
                    Triple(0.41f, -0.11f, 0.064f),
                    Triple(0.41f, -0.02f, 0.044f),
                    Triple(0.39f, 0.055f, 0.038f),
                    Triple(0.36f, 0.115f, 0.033f),
                    Triple(0.32f, 0.165f, 0.028f),
                )
                for ((dx, dy, r) in toes) {
                    val c = Offset(cx + len * dx, cy + len * dy)
                    drawCircle(skin, radius = len * r, center = c)
                    drawCircle(Brand.DeepTeal, radius = len * r, center = c, style = outline)
                }
            }
            fun phone(x: Float, y: Float, pw: Float, ph: Float, light: Boolean) {
                drawRoundRect(Brand.DeepTeal, Offset(x, y), Size(pw, ph), CornerRadius(pw * 0.16f))
                drawRoundRect(Color(0xFFB5DDD6), Offset(x + pw * 0.08f, y + ph * 0.06f), Size(pw * 0.84f, ph * 0.88f), CornerRadius(pw * 0.1f))
                if (light) {
                    drawCircle(Brand.Ink, radius = pw * 0.11f, center = Offset(x + pw * 0.30f, y + ph * 0.15f))
                    drawCircle(Color(0xFFFFD86B), radius = pw * 0.08f, center = Offset(x + pw * 0.64f, y + ph * 0.15f))
                }
            }
            when (kind) {
                Placement.NERVE -> {
                    phone(w * 0.52f, h * 0.14f, w * 0.25f, h * 0.72f, light = false)
                    val spot = Offset(w * 0.64f, h * 0.36f)
                    rings(spot, h * 0.28f, Brand.Teal)
                    foot(w * 0.36f, h * 0.50f, w * 0.58f)
                    drawCircle(Brand.Orange.copy(alpha = 0.85f), radius = 6.dp.toPx(), center = spot, style = Stroke(2.5.dp.toPx()))
                }
                Placement.TOE -> {
                    phone(w * 0.56f, h * 0.10f, w * 0.24f, h * 0.80f, light = true)
                    rings(Offset(w * 0.63f, h * 0.22f), h * 0.20f, Brand.Orange, count = 2)
                    foot(w * 0.31f, h * 0.36f, w * 0.58f)
                }
                Placement.PHOTO -> {
                    foot(w * 0.48f, h * 0.58f, w * 0.66f)
                    phone(w * 0.39f, h * 0.05f, w * 0.18f, h * 0.34f, light = true)
                    drawLine(
                        Brand.Orange,
                        Offset(w * 0.48f, h * 0.39f),
                        Offset(w * 0.48f, h * 0.52f),
                        strokeWidth = 3.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                    )
                }
            }
        }
        Text(
            desc,
            style = MaterialTheme.typography.bodyMedium,
            color = Brand.Ink,
            textAlign = TextAlign.Start,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}
