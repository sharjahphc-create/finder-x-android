package com.finderx.app.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finderx.app.data.model.FileCategory
import com.finderx.app.data.model.FileItem
import java.util.Locale

@Composable
fun FinderItemIcon(item: FileItem, size: Dp = 36.dp, accentColor: Color = MaterialTheme.colorScheme.primary) {
    if (item.isDirectory) OriginalFolderGlyph(size, if (item.isArchiveEntry) Color(0xFFFF9500) else accentColor)
    else OriginalFileGlyph(item.category, item.extension, size)
}

@Composable
fun OriginalFolderGlyph(size: Dp = 36.dp, tint: Color = Color(0xFF007AFF)) {
    val backTone = tint.copy(alpha = 0.72f)
    val frontTop = tint.copy(alpha = 0.94f)
    val frontBottom = Color((tint.red * 0.78f).coerceIn(0f, 1f), (tint.green * 0.78f).coerceIn(0f, 1f), (tint.blue * 0.88f).coerceIn(0f, 1f), 1f)
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width; val h = this.size.height; val r = w * 0.12f
        val tab = Path().apply {
            moveTo(w * 0.08f, h * 0.24f); lineTo(w * 0.36f, h * 0.24f); lineTo(w * 0.46f, h * 0.33f)
            lineTo(w * 0.92f, h * 0.33f); lineTo(w * 0.92f, h * 0.82f); lineTo(w * 0.08f, h * 0.82f); close()
        }
        drawPath(tab, color = backTone)
        drawRoundRect(Color.White.copy(alpha = 0.85f), Offset(w * 0.14f, h * 0.31f), Size(w * 0.72f, h * 0.16f), CornerRadius(r * 0.5f, r * 0.5f))
        drawRoundRect(Brush.verticalGradient(listOf(frontTop, frontBottom)), Offset(w * 0.06f, h * 0.37f), Size(w * 0.88f, h * 0.49f), CornerRadius(r, r))
        drawLine(Color.White.copy(alpha = 0.36f), Offset(w * 0.14f, h * 0.41f), Offset(w * 0.86f, h * 0.41f), (w * 0.03f).coerceAtLeast(1f), StrokeCap.Round)
    }
}

@Composable
fun OriginalFileGlyph(category: FileCategory, extension: String, size: Dp = 36.dp) {
    val badgeColor = when (category) {
        FileCategory.IMAGE -> Color(0xFF34C759); FileCategory.VIDEO -> Color(0xFFAF52DE)
        FileCategory.AUDIO -> Color(0xFFFF2D55); FileCategory.PDF -> Color(0xFFFF3B30)
        FileCategory.ARCHIVE -> Color(0xFFFF9500); FileCategory.CODE -> Color(0xFF5856D6)
        FileCategory.HTML -> Color(0xFF0A84FF); FileCategory.APK -> Color(0xFF30B0C7)
        FileCategory.DOCUMENT -> Color(0xFF007AFF); else -> Color(0xFF8E8E93)
    }
    val label = extension.take(4).uppercase(Locale.ROOT).ifBlank {
        when (category) { FileCategory.IMAGE -> "IMG"; FileCategory.VIDEO -> "VID"; FileCategory.AUDIO -> "AUD"; FileCategory.ARCHIVE -> "ARC"; else -> "FILE" }
    }
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width; val h = this.size.height; val fold = w * 0.24f
            val sheet = Path().apply {
                moveTo(w * 0.16f, h * 0.08f); lineTo(w * 0.84f - fold, h * 0.08f); lineTo(w * 0.84f, h * 0.08f + fold)
                lineTo(w * 0.84f, h * 0.92f); lineTo(w * 0.16f, h * 0.92f); close()
            }
            drawPath(sheet, Color(0xFFFAFAFC))
            drawPath(sheet, Color(0x28000000), style = Stroke((w * 0.03f).coerceAtLeast(1f)))
            val corner = Path().apply { moveTo(w * 0.84f - fold, h * 0.08f); lineTo(w * 0.84f - fold, h * 0.08f + fold); lineTo(w * 0.84f, h * 0.08f + fold); close() }
            drawPath(corner, Color(0xFFE2E2E8))
            drawRoundRect(badgeColor, Offset(w * 0.12f, h * 0.56f), Size(w * 0.76f, h * 0.28f), CornerRadius(w * 0.09f, w * 0.09f))
            drawLine(badgeColor.copy(alpha = 0.35f), Offset(w * 0.26f, h * 0.32f), Offset(w * 0.56f, h * 0.32f), (w * 0.045f).coerceAtLeast(1.5f), StrokeCap.Round)
            drawLine(badgeColor.copy(alpha = 0.35f), Offset(w * 0.26f, h * 0.44f), Offset(w * 0.70f, h * 0.44f), (w * 0.045f).coerceAtLeast(1.5f), StrokeCap.Round)
        }
        Text(label, color = Color.White, fontSize = (size.value * 0.21f).coerceIn(7f, 12f).sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.align(Alignment.BottomCenter))
    }
}
