package com.ayashii.kuro.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.ayashii.kuro.MainActivity
import com.ayashii.kuro.R
import com.ayashii.kuro.data.settings.SettingsManager
import com.ayashii.kuro.ui.theme.KuroAppTheme
import com.ayashii.kuro.ui.theme.KuroTheme
import com.ayashii.kuro.ui.theme.Typography
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private const val LW_PREFS = "kuro_lyrics_widget"
private const val LW_DEFAULT_ACCENT = 0xFF2A2B33.toInt()
private val lwScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Mode latar: 0 transparan, 1 hitam, 2 putih, 3 ikut warna sampul. */
internal fun lyricsWidgetBgMode(context: Context, id: Int): Int =
    context.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE).getInt("bg_$id", 0)

/** Jumlah baris yang tampil: 1, 3, atau 5. */
internal fun lyricsWidgetLines(context: Context, id: Int): Int {
    val n = context.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE).getInt("lines_$id", 3)
    return if (n == 1 || n == 5) n else 3
}

internal fun lyricsWidgetShowRomaji(context: Context, id: Int): Boolean =
    context.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE).getBoolean("rom_$id", false)

internal fun lyricsWidgetShowTranslation(context: Context, id: Int): Boolean =
    context.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE).getBoolean("tr_$id", false)

internal fun saveLyricsWidgetSettings(context: Context, id: Int, mode: Int, lines: Int, romaji: Boolean, translation: Boolean) {
    context.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE).edit()
        .putInt("bg_$id", mode)
        .putInt("lines_$id", lines)
        .putBoolean("rom_$id", romaji)
        .putBoolean("tr_$id", translation)
        .apply()
}

/**
 * Dipanggil saat baris lirik aktif berganti.
 * rows = 5 baris: [dua sebelum, sebelum, SEKARANG, sesudah, dua sesudah]
 * romaji / translation = tambahan untuk baris aktif (boleh kosong)
 */
fun pushLyricsWidget(context: Context, trackId: String?, thumbUrl: String?, rows: List<String>, romaji: String, translation: String) {
    val app = context.applicationContext
    val p = app.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE)
    val trackChanged = p.getString("track", null) != trackId
    val edit = p.edit().putString("track", trackId)
    for (k in 0..4) edit.putString("row$k", rows.getOrNull(k).orEmpty())
    edit.putString("x_rom", romaji).putString("x_tr", translation)
    if (trackChanged) edit.remove("accent")
    edit.apply()
    if (trackChanged) loadLyricsAccent(app, trackId, thumbUrl)
    renderAllLyricsWidgets(app)
}

private fun loadLyricsAccent(app: Context, trackId: String?, url: String?) {
    if (trackId == null || url.isNullOrBlank()) return
    lwScope.launch {
        try {
            val request = ImageRequest.Builder(app).data(url).allowHardware(false).size(128).build()
            val result = Coil.imageLoader(app).execute(request)
            val bitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return@launch
            val palette = Palette.from(bitmap).maximumColorCount(16).generate()
            val base = palette.getDarkMutedColor(palette.getMutedColor(palette.getDominantColor(LW_DEFAULT_ACCENT)))
            val accent = ColorUtils.blendARGB(base, AndroidColor.BLACK, 0.2f) or (0xFF shl 24)
            val p = app.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE)
            if (p.getString("track", null) == trackId) {
                p.edit().putInt("accent", accent).apply()
                renderAllLyricsWidgets(app)
            }
        } catch (_: Exception) {
        }
    }
}

internal fun renderAllLyricsWidgets(context: Context) {
    try {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, KuroLyricsWidgetProvider::class.java))
        ids.forEach { renderLyricsWidget(context, manager, it) }
    } catch (_: Exception) {
    }
}

private val LW_ROWS = intArrayOf(R.id.lw_r1, R.id.lw_r2, R.id.lw_r3, R.id.lw_r4, R.id.lw_r5)

internal fun renderLyricsWidget(context: Context, manager: AppWidgetManager, id: Int) {
    val p = context.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE)
    val mode = p.getInt("bg_$id", 0)
    val count = lyricsWidgetLines(context, id)
    val accent = p.getInt("accent", LW_DEFAULT_ACCENT)
    val bgColor: Int
    val bgAlpha: Int
    when (mode) {
        1 -> { bgColor = AndroidColor.BLACK; bgAlpha = 240 }
        2 -> { bgColor = AndroidColor.WHITE; bgAlpha = 240 }
        3 -> { bgColor = accent; bgAlpha = 240 }
        else -> { bgColor = AndroidColor.WHITE; bgAlpha = 0 }
    }
    val lightBg = mode == 2
    val base = if (lightBg) 0x1B1B1F else 0xFFFFFF
    val mainColor = 0xFF000000.toInt() or base
    val dimColor = 0x99000000.toInt() or base
    val faintColor = 0x59000000.toInt() or base

    val rows = MutableList(5) { p.getString("row$it", "") ?: "" }
    var romaji = p.getString("x_rom", "") ?: ""
    var translation = p.getString("x_tr", "") ?: ""
    if (rows.all { it.isBlank() }) {
        rows[2] = "Lirik akan tampil di sini"
        rows[3] = "saat lagu diputar"
        romaji = ""
        translation = ""
    }
    val shown = when (count) {
        1 -> setOf(2)
        3 -> setOf(1, 2, 3)
        else -> setOf(0, 1, 2, 3, 4)
    }

    val views = RemoteViews(context.packageName, R.layout.widget_kuro_lyrics)
    for (k in 0..4) {
        if (k !in shown) {
            views.setViewVisibility(LW_ROWS[k], View.GONE)
            continue
        }
        views.setViewVisibility(LW_ROWS[k], View.VISIBLE)
        views.setTextViewText(LW_ROWS[k], rows[k].ifBlank { " " })
        val color = when (k) {
            2 -> mainColor
            1, 3 -> dimColor
            else -> faintColor
        }
        val size = when (count) {
            1 -> 22f
            3 -> if (k == 2) 19f else 13f
            else -> when (k) { 2 -> 17f; 1, 3 -> 13f; else -> 11f }
        }
        views.setTextColor(LW_ROWS[k], color)
        views.setTextViewTextSize(LW_ROWS[k], TypedValue.COMPLEX_UNIT_SP, size)
    }

    // tambahan di bawah baris aktif: romaji dan terjemahan (opsional per widget)
    val extraSize = when (count) { 1 -> 14f; 3 -> 12f; else -> 11f }
    val showRom = p.getBoolean("rom_$id", false) && romaji.isNotBlank()
    val showTr = p.getBoolean("tr_$id", false) && translation.isNotBlank()
    views.setViewVisibility(R.id.lw_rom, if (showRom) View.VISIBLE else View.GONE)
    views.setViewVisibility(R.id.lw_tr, if (showTr) View.VISIBLE else View.GONE)
    if (showRom) {
        views.setTextViewText(R.id.lw_rom, romaji)
        views.setTextColor(R.id.lw_rom, dimColor)
        views.setTextViewTextSize(R.id.lw_rom, TypedValue.COMPLEX_UNIT_SP, extraSize)
    }
    if (showTr) {
        views.setTextViewText(R.id.lw_tr, translation)
        views.setTextColor(R.id.lw_tr, dimColor)
        views.setTextViewTextSize(R.id.lw_tr, TypedValue.COMPLEX_UNIT_SP, extraSize)
    }

    views.setInt(R.id.lw_bg, "setColorFilter", bgColor)
    views.setInt(R.id.lw_bg, "setImageAlpha", bgAlpha)

    val open = Intent(context, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        putExtra(MainActivity.EXTRA_EXPAND_PLAYER, true)
    }
    views.setOnClickPendingIntent(
        R.id.lw_root,
        PendingIntent.getActivity(context, 2, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    )
    manager.updateAppWidget(id, views)
}

class KuroLyricsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { renderLyricsWidget(context, appWidgetManager, it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        renderLyricsWidget(context, appWidgetManager, appWidgetId)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val edit = context.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE).edit()
        appWidgetIds.forEach { id ->
            edit.remove("bg_$id").remove("lines_$id").remove("rom_$id").remove("tr_$id")
        }
        edit.apply()
    }
}

/** Layar pengaturan widget lirik. Bisa dibuka lagi lewat tekan-lama widget (Android 12+). */
class KuroLyricsWidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val startMode = lyricsWidgetBgMode(this, widgetId)
        val startLines = lyricsWidgetLines(this, widgetId)
        val startRomaji = lyricsWidgetShowRomaji(this, widgetId)
        val startTranslation = lyricsWidgetShowTranslation(this, widgetId)
        val accent = getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE).getInt("accent", LW_DEFAULT_ACCENT)
        val themeMode = try {
            SettingsManager.getInstance().themeMode.value
        } catch (_: Throwable) {
            SettingsManager.init(applicationContext).themeMode.value
        }
        setContent {
            KuroTheme(themeMode = themeMode) {
                var mode by remember { mutableStateOf(startMode) }
                var lines by remember { mutableStateOf(startLines) }
                var romaji by remember { mutableStateOf(startRomaji) }
                var translation by remember { mutableStateOf(startTranslation) }
                LyricsWidgetConfigScreen(
                    mode = mode,
                    lines = lines,
                    romaji = romaji,
                    translation = translation,
                    accent = accent,
                    onMode = { mode = it },
                    onLines = { lines = it },
                    onRomaji = { romaji = it },
                    onTranslation = { translation = it },
                    onSave = {
                        saveLyricsWidgetSettings(this@KuroLyricsWidgetConfigActivity, widgetId, mode, lines, romaji, translation)
                        renderLyricsWidget(
                            this@KuroLyricsWidgetConfigActivity,
                            AppWidgetManager.getInstance(this@KuroLyricsWidgetConfigActivity),
                            widgetId
                        )
                        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                        finish()
                    },
                    onCancel = { finish() }
                )
            }
        }
    }
}

@Composable
private fun LyricsWidgetConfigScreen(
    mode: Int,
    lines: Int,
    romaji: Boolean,
    translation: Boolean,
    accent: Int,
    onMode: (Int) -> Unit,
    onLines: (Int) -> Unit,
    onRomaji: (Boolean) -> Unit,
    onTranslation: (Boolean) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = KuroAppTheme.colors
    val none = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .clickable(interactionSource = none, indication = null) { onCancel() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(colors.surface)
                .clickable(interactionSource = none, indication = null) { }
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Widget lirik",
                style = Typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )

            WidgetPreview(mode = mode, lines = lines, romaji = romaji, translation = translation, accent = accent)

            Text("Latar", style = Typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("Transparan", "Hitam", "Putih", "Sampul").forEachIndexed { i, label ->
                    OptionChip(label, mode == i, { onMode(i) }, Modifier.weight(1f))
                }
            }

            Text("Jumlah baris", style = Typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(1, 3, 5).forEach { n ->
                    OptionChip("$n baris", lines == n, { onLines(n) }, Modifier.weight(1f))
                }
            }

            Text("Tambahan di baris aktif", style = Typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OptionChip("Romaji", romaji, { onRomaji(!romaji) }, Modifier.weight(1f))
                OptionChip("Terjemahan", translation, { onTranslation(!translation) }, Modifier.weight(1f))
            }
            Text(
                "Terjemahan memakai bahasa dari pengaturan aplikasi dan baru muncul jika terjemahan aktif di layar lirik.",
                style = Typography.bodySmall,
                color = colors.textMuted
            )

            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.accent)
                    .clickable { onSave() }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Simpan",
                    style = Typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.background
                )
            }
        }
    }
}

@Composable
private fun OptionChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = KuroAppTheme.colors
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.accent else colors.card)
            .border(1.dp, if (selected) colors.accent else colors.border, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = Typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = if (selected) colors.background else colors.textPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun WidgetPreview(mode: Int, lines: Int, romaji: Boolean, translation: Boolean, accent: Int) {
    val sample = listOf("Dua baris lalu", "Baris sebelumnya", "Baris yang sedang dinyanyikan", "Baris berikutnya", "Dua baris lagi")
    val shown = when (lines) {
        1 -> listOf(2)
        3 -> listOf(1, 2, 3)
        else -> listOf(0, 1, 2, 3, 4)
    }
    val bgModifier = when (mode) {
        1 -> Modifier.background(Color.Black)
        2 -> Modifier.background(Color.White)
        3 -> Modifier.background(Color(accent))
        else -> Modifier.background(Brush.linearGradient(listOf(Color(0xFF3A5A8C), Color(0xFF8C3A6A))))
    }
    val textBase = if (mode == 2) Color(0xFF1B1B1F) else Color.White
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(RoundedCornerShape(20.dp))
            .then(bgModifier),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            shown.forEach { k ->
                val alpha = when (k) { 2 -> 1f; 1, 3 -> 0.6f; else -> 0.35f }
                val size = when (lines) {
                    1 -> 20f
                    3 -> if (k == 2) 17f else 12f
                    else -> when (k) { 2 -> 15f; 1, 3 -> 12f; else -> 10f }
                }
                Text(
                    text = sample[k],
                    color = textBase.copy(alpha = alpha),
                    fontSize = size.sp,
                    fontWeight = if (k == 2) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 2.dp, horizontal = 12.dp)
                )
                if (k == 2) {
                    val extra = when (lines) { 1 -> 13f; 3 -> 11f; else -> 10f }
                    if (romaji) {
                        Text(
                            text = "Romaji baris ini",
                            color = textBase.copy(alpha = 0.6f),
                            fontSize = extra.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.padding(vertical = 1.dp)
                        )
                    }
                    if (translation) {
                        Text(
                            text = "Terjemahan baris ini",
                            color = textBase.copy(alpha = 0.6f),
                            fontSize = extra.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.padding(vertical = 1.dp)
                        )
                    }
                }
            }
        }
    }
}
