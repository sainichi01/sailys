package com.ayashii.kuro.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.StateFlow

/**
 * Baris lirik aktif dengan efek karaoke: warna terang menyapu dari kiri ke kanan
 * mengikuti waktu lagu. Hanya baris aktif yang membaca posisi lagu, jadi bagian lain tidak ikut berubah.
 */
@Composable
fun KaraokeLyricText(
    text: String,
    startMs: Long,
    endMs: Long,
    positionFlow: StateFlow<Long>,
    sungColor: Color,
    restColor: Color,
    fontWeight: FontWeight
) {
    val pos by positionFlow.collectAsState()
    val span = (endMs - startMs).coerceAtLeast(600L)
    // sapuan selesai di ~85% durasi baris supaya terisi penuh sebelum baris berikutnya
    val progress = ((pos - startMs).toFloat() / (span * 0.85f)).coerceIn(0f, 1f)
    val count = (progress * text.length).toInt().coerceIn(0, text.length)
    val annotated = remember(text, count, sungColor, restColor) {
        buildAnnotatedString {
            if (count > 0) {
                withStyle(SpanStyle(color = sungColor)) { append(text.substring(0, count)) }
            }
            if (count < text.length) {
                withStyle(SpanStyle(color = restColor)) { append(text.substring(count)) }
            }
        }
    }
    Text(
        text = annotated,
        fontSize = 23.sp,
        fontWeight = fontWeight,
        lineHeight = 31.sp
    )
}
