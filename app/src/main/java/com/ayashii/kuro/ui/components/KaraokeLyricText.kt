package com.ayashii.kuro.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Baris lirik aktif dengan efek karaoke. Posisi lagu dibaca langsung dari pemutar tiap frame
 * (bukan dari nilai yang diperbarui per 100 ms), dan sapuan digambar dengan memotong teks terang
 * per baris teks, jadi bergerak halus tanpa loncat per huruf dan tidak memicu recomposition tiap frame.
 */
@Composable
fun KaraokeLyricText(
    text: String,
    startMs: Long,
    endMs: Long,
    positionReader: () -> Long,
    sungColor: Color,
    restColor: Color,
    fontWeight: FontWeight
) {
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    var progress by remember(text, startMs) { mutableStateOf(0f) }
    val readPosition by rememberUpdatedState(positionReader)
    val gapMs = (endMs - startMs).coerceAtLeast(600L).toFloat()
    val sweepMs = minOf(gapMs * 0.95f, maxOf(1500f, text.length * 180f))

    LaunchedEffect(text, startMs, endMs) {
        while (true) {
            withFrameNanos { }
            progress = ((readPosition() - startMs).toFloat() / sweepMs).coerceIn(0f, 1f)
        }
    }

    Box {
        Text(
            text = text,
            fontSize = 23.sp,
            fontWeight = fontWeight,
            lineHeight = 31.sp,
            color = restColor,
            onTextLayout = { layout = it }
        )
        Text(
            text = text,
            fontSize = 23.sp,
            fontWeight = fontWeight,
            lineHeight = 31.sp,
            color = sungColor,
            modifier = Modifier.drawWithContent {
                val l = layout
                val p = progress
                if (l == null || p <= 0f) return@drawWithContent
                if (p >= 1f) {
                    drawContent()
                    return@drawWithContent
                }
                var total = 0f
                for (i in 0 until l.lineCount) total += l.getLineRight(i) - l.getLineLeft(i)
                var remaining = p * total
                for (i in 0 until l.lineCount) {
                    if (remaining <= 0f) break
                    val left = l.getLineLeft(i)
                    val w = minOf(remaining, l.getLineRight(i) - left)
                    clipRect(
                        left = left,
                        top = l.getLineTop(i),
                        right = left + w,
                        bottom = l.getLineBottom(i)
                    ) {
                        this@drawWithContent.drawContent()
                    }
                    remaining -= w
                }
            }
        )
    }
}
