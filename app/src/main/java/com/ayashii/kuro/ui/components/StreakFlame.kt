package com.ayashii.kuro.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ayashii.kuro.R
import com.ayashii.kuro.ui.theme.KuroAppTheme
import com.ayashii.kuro.ui.theme.Typography
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Satu gaya api. [tier] menentukan jumlah lidah api dan percikan. */
class FlameStyle(
    val minHours: Int,
    val nameRes: Int,
    val tier: Int,
    val outerTop: Color,
    val outerBottom: Color,
    val mid: Color,
    val midBottom: Color,
    val core: Color,
    val coreBottom: Color,
    val glow: Color,
    val spark: Color,
    val ring: Boolean = false
)

val FlameStyles: List<FlameStyle> = listOf(
    FlameStyle(1, R.string.streak_level_1, 0, Color(0xFFFF9A3C), Color(0xFFFF8A2A), Color(0xFFFFB45C), Color(0xFFFFA040), Color(0xFFFFF3C4), Color(0xFFFFE08A), Color(0xFFFF9A3C), Color(0xFFFFC27A)),
    FlameStyle(3, R.string.streak_level_2, 1, Color(0xFFFF7A22), Color(0xFFFF6A1A), Color(0xFFFFA040), Color(0xFFFF9030), Color(0xFFFFF3C4), Color(0xFFFFE08A), Color(0xFFFF7A22), Color(0xFFFFB066)),
    FlameStyle(7, R.string.streak_level_3, 2, Color(0xFFF4501E), Color(0xFFFF6A2A), Color(0xFFFF8A3C), Color(0xFFFF7A2A), Color(0xFFFFF0B8), Color(0xFFFFD87A), Color(0xFFFF5A1E), Color(0xFFFFA070)),
    FlameStyle(14, R.string.streak_level_4, 3, Color(0xFFE5303F), Color(0xFFFF5A3A), Color(0xFFFF8040), Color(0xFFFF7038), Color(0xFFFFF0B8), Color(0xFFFFD87A), Color(0xFFE5303F), Color(0xFFFF9A5A)),
    FlameStyle(30, R.string.streak_level_5, 4, Color(0xFFE91E63), Color(0xFFFF4F7A), Color(0xFFFF7A59), Color(0xFFFF6A6A), Color(0xFFFFF0D0), Color(0xFFFFC9A0), Color(0xFFE91E63), Color(0xFFFF8AA8)),
    FlameStyle(50, R.string.streak_level_6, 5, Color(0xFF1E4DFF), Color(0xFF2E7DFF), Color(0xFF4FB0FF), Color(0xFF3F9AFF), Color(0xFFF0FBFF), Color(0xFFBFE9FF), Color(0xFF2E7DFF), Color(0xFF7FD0FF)),
    FlameStyle(100, R.string.streak_level_7, 6, Color(0xFF8B3DFF), Color(0xFFA86BFF), Color(0xFFC09CFF), Color(0xFFB080FF), Color(0xFFFAF2FF), Color(0xFFE0C8FF), Color(0xFF8B3DFF), Color(0xFFD0B0FF), true),
    FlameStyle(365, R.string.streak_level_8, 7, Color(0xFFF5A800), Color(0xFFFFC52E), Color(0xFFFFD866), Color(0xFFFFCB45), Color(0xFFFFF8D8), Color(0xFFFFEBA0), Color(0xFFF5A800), Color(0xFFFFE08A), true),
    FlameStyle(1000, R.string.streak_level_9, 8, Color(0xFFFF3DBA), Color(0xFF3D6BFF), Color(0xFF6A8BFF), Color(0xFF2EC8E6), Color(0xFFE8FFF8), Color(0xFF7FF0E0), Color(0xFF3DC8FF), Color(0xFF7FE8FF), true)
)

fun flameStyleFor(hours: Int): FlameStyle =
    FlameStyles.lastOrNull { hours >= it.minHours } ?: FlameStyles.first()

private fun basePath(k: Float, tipDx: Float = 0f, rightDx: Float = 0f, leftDx: Float = 0f): Path {
    val p = Path()
    p.moveTo((56f + tipDx) * k, 2f * k)
    p.cubicTo((62f + tipDx * 0.5f) * k, 26f * k, (92f + rightDx) * k, 40f * k, 90f * k, 68f * k)
    p.cubicTo(89f * k, 88f * k, 72f * k, 100f * k, 50f * k, 100f * k)
    p.cubicTo(28f * k, 100f * k, 10f * k, 88f * k, 10f * k, 66f * k)
    p.cubicTo((10f + leftDx) * k, 50f * k, (30f + leftDx) * k, 40f * k, (42f + leftDx * 0.5f) * k, 30f * k)
    p.cubicTo((48f + tipDx * 0.3f) * k, 22f * k, (52f + tipDx * 0.6f) * k, 12f * k, (56f + tipDx) * k, 2f * k)
    p.close()
    return p
}

// Lidah api melengkung: P0, C1a, C1b, ujung, C2a, C2b, P1 (7 titik)
private val Spikes = listOf(
    floatArrayOf(20f, 62f, 12f, 48f, 11f, 34f, 15f, 18f, 22f, 30f, 32f, 38f, 38f, 48f),
    floatArrayOf(68f, 44f, 80f, 42f, 90f, 36f, 95f, 22f, 97f, 36f, 95f, 52f, 88f, 66f),
    floatArrayOf(30f, 50f, 27f, 36f, 29f, 20f, 35f, 3f, 40f, 14f, 46f, 22f, 52f, 30f),
    floatArrayOf(60f, 34f, 70f, 28f, 76f, 18f, 80f, 6f, 85f, 20f, 86f, 36f, 80f, 52f),
    floatArrayOf(12f, 76f, 6f, 68f, 3f, 56f, 4f, 42f, 12f, 48f, 20f, 52f, 26f, 58f)
)
private val SpikeTier = intArrayOf(1, 2, 3, 5, 7)

private fun spikePath(k: Float, v: FloatArray, dx: Float = 0f): Path {
    val p = Path()
    p.moveTo(v[0] * k, v[1] * k)
    p.cubicTo(v[2] * k, v[3] * k, (v[4] + dx * 0.6f) * k, v[5] * k, (v[6] + dx) * k, v[7] * k)
    p.cubicTo((v[8] + dx * 0.6f) * k, v[9] * k, v[10] * k, v[11] * k, v[12] * k, v[13] * k)
    p.close()
    return p
}

private val Grey = listOf(
    Color(0xFF8A8A92), Color(0xFF5E5E66), Color(0xFFA0A0A8), Color(0xFF7A7A82),
    Color(0xFFD0D0D6), Color(0xFFA8A8B0)
)

/** Api animasi (digambar dengan kode, satu jam animasi untuk semua gerak). */
@Composable
fun StreakFlame(style: FlameStyle, active: Boolean, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "flame")
    val clock by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing), RepeatMode.Restart),
        label = "clock"
    )
    Canvas(modifier) {
        val time = clock
        val a = 0.5f + 0.5f * sin(2f * PI.toFloat() * time * 12f)
        val b = 0.5f + 0.5f * sin(2f * PI.toFloat() * time * 20f)
        val c = 0.5f + 0.5f * sin(2f * PI.toFloat() * time * 8f)
        val w1 = sin(2f * PI.toFloat() * time * 12f)
        val w2 = sin(2f * PI.toFloat() * time * 15f)
        val w3 = sin(2f * PI.toFloat() * time * 9f)
        val part = (time * 5f) % 1f
        val rot = time * 2f * 2f * PI.toFloat()

        val s = size.minDimension
        val fl = s * (if (style.ring) 0.56f else 0.62f)
        val ox = (size.width - fl) / 2f
        val oy = s * 0.80f - fl
        val k = fl / 100f

        val oT = if (active) style.outerTop else Grey[0]
        val oB = if (active) style.outerBottom else Grey[1]
        val mT = if (active) style.mid else Grey[2]
        val mB = if (active) style.midBottom else Grey[3]
        val cT = if (active) style.core else Grey[4]
        val cB = if (active) style.coreBottom else Grey[5]
        val glow = if (active) style.glow else Grey[1]

        // cahaya di tanah
        val gc = Offset(size.width / 2f, oy + fl)
        withTransform({ scale(1f, 0.22f, gc) }) {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(glow.copy(alpha = if (active) 0.55f else 0.2f), Color.Transparent),
                    center = gc, radius = fl * 0.65f
                ),
                radius = fl * 0.65f, center = gc
            )
        }

        val sway = (a - 0.5f) * 4f
        val sy = 0.97f + 0.06f * b
        val sx = 1.02f - 0.03f * b
        val pivot = Offset(fl / 2f, fl)

        withTransform({
            translate(ox, oy)
            rotate(sway, pivot)
            scale(sx, sy, pivot)
        }) {
            val back = Brush.verticalGradient(
                listOf(
                    androidx.compose.ui.graphics.lerp(oT, Color.Black, 0.12f),
                    androidx.compose.ui.graphics.lerp(oB, Color.Black, 0.16f)
                ),
                startY = 0f, endY = fl
            )
            for (i in Spikes.indices) {
                if (style.tier >= SpikeTier[i]) {
                    val dx = 3f * sin(2f * PI.toFloat() * time * (10f + i * 3f) + i)
                    drawPath(spikePath(k, Spikes[i], dx), back)
                }
            }
            val brush = Brush.verticalGradient(listOf(oT, oB), startY = 0f, endY = fl)
            drawPath(basePath(k, 4f * w1, 3f * w2, 3f * w3), brush)
        }

        // lapisan tengah
        val m = 0.68f
        val mp = Offset(fl * m / 2f, fl * m)
        withTransform({
            translate(ox + fl * (1f - m) / 2f, oy + fl * (1f - m))
            rotate(-sway * 1.3f, mp)
            scale(1f, 0.93f + 0.12f * c, mp)
        }) {
            drawPath(
                basePath(k * m, -2.5f * w2, 2f * w3, -2f * w1),
                Brush.verticalGradient(listOf(mT, mB), startY = 0f, endY = fl * m)
            )
        }

        // inti
        val n = 0.38f
        val np = Offset(fl * n / 2f, fl * n)
        withTransform({
            translate(ox + fl * (1f - n) / 2f, oy + fl * (1f - n) - fl * 0.02f)
            rotate(sway * 1.6f, np)
            scale(1f, 0.88f + 0.2f * b, np)
        }) {
            drawPath(
                basePath(k * n, 2f * w3, 1.5f * w1, 0f),
                Brush.verticalGradient(listOf(cT, cB), startY = 0f, endY = fl * n)
            )
        }

        if (active) {
            // percikan naik
            val count = (3 + style.tier).coerceAtMost(9)
            for (j in 0 until count) {
                val p = (part + j.toFloat() / count) % 1f
                val fx = 0.18f + 0.64f * (((j * 37) % 10) / 10f)
                val x = ox + fl * fx + sin((p + j) * 2f * PI.toFloat()) * fl * 0.04f
                val y = oy + fl * 0.75f - p * fl * 0.95f
                val alpha = (1f - p) * minOf(p * 6f, 1f)
                drawCircle(
                    color = style.spark.copy(alpha = alpha),
                    radius = fl * (0.014f + 0.012f * (j % 3)),
                    center = Offset(x, y)
                )
            }
            // cincin berputar
            if (style.ring) {
                val rc = Offset(size.width / 2f, oy + fl * 0.5f)
                val rr = fl * 0.78f
                drawCircle(
                    color = style.spark.copy(alpha = 0.45f),
                    radius = rr, center = rc, style = Stroke(width = fl * 0.018f)
                )
                for (d in 0 until 3) {
                    val ang = rot + d * (2f * PI.toFloat() / 3f)
                    drawCircle(
                        color = Color.White.copy(alpha = 0.9f),
                        radius = fl * (if (d == 0) 0.032f else 0.022f),
                        center = Offset(rc.x + cos(ang) * rr, rc.y + sin(ang) * rr)
                    )
                }
            }
        }
    }
}

@Composable
fun flameLevelName(style: FlameStyle): String = stringResource(style.nameRes)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreakStylesSheet(currentHours: Int, totalMs: Long = 0L, bestDays: Int = 0, onDismiss: () -> Unit) {
    val colors = KuroAppTheme.colors
    val here = flameStyleFor(currentHours)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.background,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.border)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            Text(
                text = stringResource(R.string.streak_styles_title),
                style = Typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = colors.textPrimary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.streak_styles_desc),
                style = Typography.bodyLarge,
                color = colors.textMuted
            )
            if (totalMs > 0L) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(
                        R.string.streak_total,
                        (totalMs / 3_600_000L).toInt(),
                        ((totalMs / 60_000L) % 60L).toInt()
                    ),
                    style = Typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary
                )
            }
            if (bestDays > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.streak_best, bestDays),
                    style = Typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary
                )
            }
            Spacer(Modifier.height(16.dp))
            FlameStyles.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { st ->
                        StyleTile(
                            st = st,
                            isHere = st === here,
                            unlocked = currentHours >= st.minHours,
                            hoursLeft = st.minHours - currentHours,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StyleTile(
    st: FlameStyle,
    isHere: Boolean,
    unlocked: Boolean,
    hoursLeft: Int,
    modifier: Modifier
) {
    val colors = KuroAppTheme.colors
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.card)
            .drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        listOf(st.glow.copy(alpha = 0.28f), Color.Transparent),
                        startY = 0f, endY = size.height * 0.75f
                    )
                )
            }
            .then(if (isHere) Modifier.border(2.dp, colors.textPrimary.copy(alpha = 0.85f), shape) else Modifier)
            .padding(bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StreakFlame(
            style = st,
            active = true,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.05f)
        )
        Text(
            text = stringResource(st.nameRes),
            style = Typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
            color = colors.textPrimary,
            textAlign = TextAlign.Center
        )
        Text(
            text = stringResource(R.string.streak_day_count, st.minHours),
            style = Typography.titleMedium.copy(fontSize = 17.sp),
            color = colors.textMuted
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (unlocked) Icons.Filled.Check else Icons.Filled.Lock,
                contentDescription = null,
                tint = colors.textPrimary.copy(alpha = if (isHere) 1f else 0.7f),
                modifier = Modifier.width(16.dp).height(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = when {
                    isHere -> stringResource(R.string.streak_here)
                    unlocked -> stringResource(R.string.streak_unlocked)
                    else -> stringResource(R.string.streak_left, hoursLeft)
                },
                style = Typography.bodyMedium.copy(
                    fontWeight = if (isHere) FontWeight.Bold else FontWeight.Normal
                ),
                color = colors.textPrimary.copy(alpha = if (isHere) 1f else 0.75f)
            )
        }
    }
}
