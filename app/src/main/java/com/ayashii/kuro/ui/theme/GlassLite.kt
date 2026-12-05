package com.ayashii.kuro.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Efek kaca RINGAN (tanpa library, tanpa blur realtime): kilau gradasi putih
 * + garis tepi bercahaya. Hanya aktif jika [enabled]; kalau mati tidak mengubah apa pun.
 */
fun Modifier.glassLite(shape: Shape, enabled: Boolean): Modifier =
    if (!enabled) this else this
        .background(
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.04f))
            ),
            shape
        )
        .border(
            1.dp,
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.55f),
                    Color.White.copy(alpha = 0.06f),
                    Color.White.copy(alpha = 0.32f)
                )
            ),
            shape
        )
