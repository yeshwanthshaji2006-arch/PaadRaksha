package `in`.paadraksha.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.paadraksha.app.R

@Composable
internal fun ScreeningIntro() {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(Brush.linearGradient(listOf(Brand.DeepTeal, Color(0xFF07675F))))) {
        Canvas(Modifier.matchParentSize()) {
            val center = Offset(size.width * .89f, size.height * .21f)
            for (i in 1..6) drawCircle(Color.White.copy(alpha = .09f), i * 24.dp.toPx(), center, style = Stroke(1.dp.toPx()))
        }
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.tagline), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Box(Modifier.size(64.dp).background(Brand.TealSoft, CircleShape), contentAlignment = Alignment.Center) {
                    FootprintIcon(Modifier.size(40.dp), Brand.DeepTeal)
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = .28f))
            Text(stringResource(R.string.screening_scope), style = MaterialTheme.typography.bodyMedium, color = Color.White)
        }
    }
}

@Composable
internal fun LanguageChoice(code: String, title: String, select: () -> Unit) {
    Surface(onClick = select, color = Color.White, shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, Brand.CardBorder), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.sizeIn(minWidth = 40.dp, minHeight = 40.dp).background(Brand.TealSoft, CircleShape), contentAlignment = Alignment.Center) {
                Text(code, color = Brand.Teal, fontWeight = FontWeight.Bold)
            }
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Brand.DeepTeal)
            Icon(painterResource(R.drawable.ic_arrow_forward), null, tint = Brand.Teal)
        }
    }
}

@Composable
internal fun CaptureTrack(elapsed: Double, limit: Int) {
    val fraction = (elapsed / limit).toFloat().coerceIn(0f, 1f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.weight(1f).height(6.dp).clip(CircleShape),
            color = Brand.Teal, trackColor = Brand.Sand)
        Text("%02d:%02d / %02d:%02d".format(elapsed.toInt()/60, elapsed.toInt()%60, limit/60, limit%60),
            style = MaterialTheme.typography.bodySmall, color = Brand.DeepTeal)
    }
}
