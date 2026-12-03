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
import com.ayashii.kuro.data.lyrics.LyricWord

/**
 * Baris lirik aktif dengan efek karaoke. Posisi lagu dibaca langsung dari pemutar tiap frame.
 * Kalau sumber lirik punya waktu per kata, sapuan mengikuti waktu tiap kata (seperti Metrolist);
 * kalau tidak, sapuan diperkirakan dari panjang teks dan jarak ke baris berikutnya.
 */
@Composable
fun KaraokeLyricText(
    text: String,
    startMs: Long,
    endMs: Long,
    positionReader: () -> Long,
    sungColor: Color,
    restColor: Color,
    fontWeight: FontWeight,
    words: List<LyricWord>? = null
) {
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    var progress by remember(text, startMs) { mutableStateOf(0f) }
    var charProgress by remember(text, startMs) { mutableStateOf(0f) }
    val readPosition by rememberUpdatedState(positionReader)
    val gapMs = (endMs - startMs).coerceAtLeast(600L).toFloat()
    val sweepMs = minOf(gapMs * 0.95f, maxOf(1500f, text.length * 180f))
    val useWords = !words.isNullOrEmpty() && words.joinToString("") { it.text } == text

    LaunchedEffect(text, startMs, endMs, words) {
        while (true) {
            withFrameNanos { }
            val pos = readPosition()
            if (useWords && words != null) {
                var acc = 0f
                var result = -1f
                for (w in words) {
                    val len = w.text.length
                    if (pos >= w.endMs) {
                        acc += len
                    } else {
                        result = if (pos > w.startMs) {
                            val dur = (w.endMs - w.startMs).coerceAtLeast(1L)
                            acc + len * ((pos - w.startMs).toFloat() / dur)
                        } else {
                            acc
                        }
                        break
                    }
                }
                charProgress = if (result < 0f) acc else result
            } else {
                progress = ((pos - startMs).toFloat() / sweepMs).coerceIn(0f, 1f)
            }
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
                val l = layout ?: return@drawWithContent
                if (useWords) {
                    val c = charProgress
                    if (c <= 0f) return@drawWithContent
                    if (c >= text.length) {
                        drawContent()
                        return@drawWithContent
                    }
                    val idx = c.toInt().coerceIn(0, text.length - 1)
                    val frac = c - idx
                    for (i in 0 until l.lineCount) {
                        val ls = l.getLineStart(i)
                        val le = l.getLineEnd(i)
                        if (idx < ls) break
                        val left = l.getLineLeft(i)
                        val right = l.getLineRight(i)
                        val edge = if (idx >= le) {
                            right
                        } else {
                            val x0 = l.getHorizontalPosition(idx, true)
                            val x1 = if (idx + 1 >= le) right else l.getHorizontalPosition(idx + 1, true)
                            x0 + (x1 - x0) * frac
                        }
                        clipRect(
                            left = left,
                            top = l.getLineTop(i),
                            right = edge.coerceAtLeast(left),
                            bottom = l.getLineBottom(i)
                        ) {
                            this@drawWithContent.drawContent()
                        }
                    }
                    return@drawWithContent
                }
                val p = progress
                if (p <= 0f) return@drawWithContent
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
